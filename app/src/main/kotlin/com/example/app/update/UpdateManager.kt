package com.example.app.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import com.example.app.BuildConfig
import com.example.app.MainActivity
import com.example.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

enum class UpdatePhase {
    IDLE,
    CHECKING,
    AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    READY,
    UP_TO_DATE,
    FAILED,
}

data class UpdateState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val latestVersion: String? = null,
    val progressPercent: Int = 0,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val releaseNotes: String = "",
    val releasePageUrl: String = "",
    val errorMessage: String? = null,
    val apkPath: String? = null,
    val autoDownload: Boolean = true,
    val installModalDismissed: Boolean = false,
    val lastCheckedAt: Long = 0L,
)

private data class ReleaseInfo(
    val version: String,
    val tag: String,
    val notes: String,
    val pageUrl: String,
    val assetName: String,
    val assetUrl: String,
    val assetSize: Long,
    val sha256: String?,
)

private class UpdateException(message: String) : Exception(message)

/**
 * A downloaded APK failed verification (integrity, package,
 * version or signing key). Unlike a network failure this is
 * deterministic — downloading the same release again would
 * fail the same way — so the automatic path must not retry
 * it every minute.
 */
private class VerifyException(message: String) : Exception(message)

/**
 * Automatic updates from GitHub Releases.
 *
 * Flow: when the app opens, this checks the GitHub releases of
 * [BuildConfig.GITHUB_UPDATE_REPO] in the background. If a newer
 * version exists, its APK (the asset matching this phone's CPU
 * architecture) downloads in the background with live progress.
 * Settings shows the percentage while it downloads, and when the
 * download is finished and verified the app shows an install
 * sheet. The downloaded APK is verified before it is offered:
 * SHA-256 when GitHub provides one, package name, a higher
 * version code than the installed app, and the same signing key
 * as the installed app — so Android never rejects the install
 * for a reason the app could have known about first.
 */
class UpdateManager(
    context: Context,
    // True while a call is active: an automatic download
    // waits for the call to end instead of competing with
    // it for the network. Manual downloads never wait.
    private val callActive: () -> Boolean = { false },
) {

    private val appContext: Context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // Built on first use (v4.2.8), not while the app is
    // still drawing its first frame.
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    // Same client, but redirects are left for us to read: the
    // "latest release" web address answers with a redirect to the
    // newest tag, and that tag is all the update check needs.
    private val noRedirectClient: OkHttpClient by lazy {
        client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val _state = MutableStateFlow(restoreState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var job: Job? = null

    // One check-or-download at a time. The guard is claimed
    // atomically before the coroutine launches, so the main
    // thread and the every-minute timer can never both slip
    // past a plain "is the job active" test and start two.
    private val workActive = AtomicBoolean(false)

    @Volatile
    private var downloadCall: okhttp3.Call? = null

    // The version whose download the user cancelled: the
    // automatic path leaves it alone (stays AVAILABLE)
    // instead of resuming it on the next minute tick.
    // Cleared by a manual check or a manual download.
    @Volatile
    private var autoResumeSuppressedFor: String? = null

    private var pending: ReleaseInfo? = restorePending()

    private var periodicJob: Job? = null

    /**
     * Cold start: a known newer release whose download was
     * interrupted resumes right away; otherwise GitHub is
     * checked. While the app stays open, the check repeats
     * every minute, so an update published mid-session is
     * found and downloads on its own within a minute. A
     * ready-to-install update is re-checked too (a still
     * newer release replaces it), but the same ready
     * version never re-offers itself.
     */
    fun start() {
        val current = _state.value
        if (current.phase == UpdatePhase.AVAILABLE && current.autoDownload) {
            downloadNow()
        } else {
            check(auto = true)
        }
        if (periodicJob?.isActive == true) return
        periodicJob = scope.launch {
            while (true) {
                delay(FOREGROUND_RECHECK_MS)
                val state = _state.value
                val busy = workActive.get() ||
                    state.phase == UpdatePhase.DOWNLOADING ||
                    state.phase == UpdatePhase.VERIFYING
                if (!busy) check(auto = true)
            }
        }
    }

    /**
     * The app came back to the front. A downloaded update offers
     * itself again, and a stale check refreshes in the background.
     */
    fun onForeground() {
        val current = _state.value
        if (current.phase == UpdatePhase.READY && current.installModalDismissed) {
            _state.update { it.copy(installModalDismissed = false) }
        }
        val stale = System.currentTimeMillis() - current.lastCheckedAt > FOREGROUND_RECHECK_MS
        if (stale && !workActive.get()) check(auto = true)
    }

    /** Manual "Check for updates" from Settings. */
    fun checkNow() {
        check(auto = false)
    }

    /** Start (or resume) downloading the known newer release. */
    fun downloadNow() {
        if (!workActive.compareAndSet(false, true)) return
        val release = pending ?: restorePending()
        if (release == null) {
            workActive.set(false)
            check(auto = false)
            return
        }
        pending = release
        // A manual download overrides both suppressions:
        // the user asked for this version explicitly.
        autoResumeSuppressedFor = null
        clearVerifyFailure()
        job = scope.launch {
            try {
                download(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: VerifyException) {
                recordVerifyFailure(release.version, e.message)
                fail(e.message ?: "The downloaded update failed verification. Download it again.")
            } catch (e: Exception) {
                fail(e.message ?: "Download failed. Check your connection and try again.")
            } finally {
                workActive.set(false)
            }
        }
    }

    fun cancelDownload() {
        downloadCall?.cancel()
        job?.cancel()
        job = null
        // Stay cancelled: the every-minute automatic check
        // must not quietly resume what the user stopped.
        autoResumeSuppressedFor = pending?.version ?: _state.value.latestVersion
        val release = pending
        val partBytes = if (release != null) partFile(release.version).length() else 0L
        val total = release?.assetSize ?: 0L
        _state.update {
            it.copy(
                phase = if (release != null) UpdatePhase.AVAILABLE else UpdatePhase.IDLE,
                downloadedBytes = partBytes,
                totalBytes = total,
                progressPercent = percentOf(partBytes, total),
                errorMessage = null,
            )
        }
    }

    fun setAutoDownload(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO, enabled).apply()
        _state.update { it.copy(autoDownload = enabled) }
        if (enabled && _state.value.phase == UpdatePhase.AVAILABLE) downloadNow()
    }

    fun dismissInstallModal() {
        _state.update { it.copy(installModalDismissed = true) }
    }

    fun showInstallModal() {
        _state.update { it.copy(installModalDismissed = false) }
    }

    fun canInstall(): Boolean {
        return if (Build.VERSION.SDK_INT >= 26) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallPermissionSettings() {
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            )
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${appContext.packageName}"),
            )
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
    }

    /**
     * Opens the Android installer for the downloaded APK. When the
     * install permission is missing, opens the system permission
     * screen instead and returns false.
     */
    fun launchInstaller(): Boolean {
        val path = _state.value.apkPath ?: return false
        val file = File(path)
        if (!file.exists()) {
            fail("The downloaded update file is missing. Download it again.")
            return false
        }
        if (!canInstall()) {
            openInstallPermissionSettings()
            return false
        }
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching { appContext.startActivity(intent) }.isSuccess
    }

    fun openReleasePage() {
        val url = _state.value.releasePageUrl.ifBlank {
            "https://github.com/${BuildConfig.GITHUB_UPDATE_REPO}/releases"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
    }

    // ------------------------------------------------------------------
    // Check
    // ------------------------------------------------------------------

    private fun check(auto: Boolean) {
        if (!workActive.compareAndSet(false, true)) return
        // A manual check overrides both suppressions: the
        // user asked to look again, so a version that
        // failed verification (or was cancelled) may retry.
        if (!auto) {
            autoResumeSuppressedFor = null
            clearVerifyFailure()
        }
        job = scope.launch {
            // The whole state as this check found it. A
            // failed automatic check puts this back exactly
            // — phase, offered version and APK path
            // together — so a half-finished newer download
            // can never leave the sheet naming one version
            // while the installer would open another.
            val snapshot = _state.value
            var release: ReleaseInfo? = null
            var checkedAt = 0L
            // Keep a ready install offer (or a manual
            // failure) on screen while a background
            // re-check runs, instead of flickering it
            // through CHECKING every minute.
            val keepVisible = snapshot.phase == UpdatePhase.READY ||
                (auto && snapshot.phase == UpdatePhase.FAILED)
            if (!keepVisible) {
                _state.update {
                    it.copy(phase = UpdatePhase.CHECKING, errorMessage = null)
                }
            }
            try {
                val found = fetchLatestRelease()
                release = found
                val now = System.currentTimeMillis()
                checkedAt = now
                prefs.edit().putLong(KEY_LAST_CHECKED, now).apply()
                _state.update { it.copy(lastCheckedAt = now) }

                if (compareVersions(found.version, BuildConfig.VERSION_NAME) <= 0) {
                    clearDownloadedIfNotNewer()
                    pending = null
                    clearPending()
                    clearVerifyFailure()
                    _state.update {
                        it.copy(
                            phase = UpdatePhase.UP_TO_DATE,
                            latestVersion = found.version,
                            releaseNotes = found.notes,
                            releasePageUrl = found.pageUrl,
                            progressPercent = 0,
                            downloadedBytes = 0L,
                            totalBytes = 0L,
                            apkPath = null,
                            errorMessage = null,
                        )
                    }
                    return@launch
                }

                pending = found
                savePending(found)

                // A version that failed verification fails
                // the same way every time, so the automatic
                // path does not download it again — it waits
                // for a newer release or a manual check.
                // A different version clears the record.
                val failedVersion = prefs.getString(KEY_FAILED_VERSION, null)
                if (failedVersion != null && failedVersion != found.version) {
                    clearVerifyFailure()
                }
                if (auto && failedVersion == found.version) {
                    restoreSnapshot(snapshot, now)
                    if (snapshot.phase != UpdatePhase.READY) {
                        val partBytes = partFile(found.version).length()
                        _state.update {
                            it.copy(
                                phase = UpdatePhase.AVAILABLE,
                                latestVersion = found.version,
                                releaseNotes = found.notes,
                                releasePageUrl = found.pageUrl,
                                totalBytes = found.assetSize,
                                downloadedBytes = partBytes,
                                progressPercent = percentOf(partBytes, found.assetSize),
                                errorMessage = null,
                            )
                        }
                    }
                    return@launch
                }

                val existing = finalFile(found.version)
                if (existing.exists()) {
                    // The every-minute re-check found the same
                    // update that is already downloaded and
                    // offered: leave the offer exactly as it
                    // is — no re-verifying the whole APK and
                    // no re-popping the install sheet and
                    // notification every minute.
                    val state = _state.value
                    if (state.phase == UpdatePhase.READY &&
                        state.latestVersion == found.version &&
                        state.apkPath == existing.absolutePath
                    ) {
                        return@launch
                    }
                    if (verifyApk(existing, found) == null) {
                        markReady(found, existing)
                        return@launch
                    }
                }

                val partBytes = partFile(found.version).length()
                _state.update {
                    it.copy(
                        latestVersion = found.version,
                        releaseNotes = found.notes,
                        releasePageUrl = found.pageUrl,
                        totalBytes = found.assetSize,
                        downloadedBytes = partBytes,
                        progressPercent = percentOf(partBytes, found.assetSize),
                        errorMessage = null,
                    )
                }

                val suppressed = auto && autoResumeSuppressedFor == found.version
                // An automatic download also waits while a
                // call is active; the next minute tick
                // starts it once the call is over.
                val callBusy = auto && callActive()
                if (_state.value.autoDownload && !suppressed && !callBusy) {
                    download(found)
                } else {
                    _state.update { it.copy(phase = UpdatePhase.AVAILABLE) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: VerifyException) {
                // Deterministic: remember this version so
                // the automatic path stops re-downloading
                // it. A manual check still shows the failure.
                recordVerifyFailure(release?.version, e.message)
                if (auto) {
                    restoreSnapshot(snapshot, checkedAt)
                } else {
                    fail(e.message ?: "The downloaded update failed verification. Download it again.")
                }
            } catch (e: Exception) {
                if (auto) {
                    // The every-minute background check fails
                    // quietly: it restores the state it
                    // found (only the last-checked time
                    // moves, when the check itself got an
                    // answer) instead of flashing an error
                    // every minute while the network is
                    // down. A manual check reports its
                    // failure below, and a manual failure
                    // stays visible until a check succeeds.
                    restoreSnapshot(snapshot, checkedAt)
                } else {
                    fail(
                        when (e) {
                            is UpdateException -> e.message
                            is IOException ->
                                "Could not reach GitHub. Check your internet connection and try again."
                            else -> e.message
                        } ?: "Could not check for updates. Check your connection and try again.",
                    )
                }
            } finally {
                workActive.set(false)
            }
        }
    }

    /**
     * Puts back the state a check started from, keeping
     * only a newer last-checked time when the check itself
     * reached GitHub before failing.
     */
    private fun restoreSnapshot(snapshot: UpdateState, checkedAt: Long) {
        _state.value = snapshot.copy(
            phase = if (snapshot.phase == UpdatePhase.CHECKING) UpdatePhase.IDLE else snapshot.phase,
            lastCheckedAt = maxOf(snapshot.lastCheckedAt, checkedAt),
        )
    }

    private fun recordVerifyFailure(version: String?, reason: String?) {
        if (version == null) return
        prefs.edit()
            .putString(KEY_FAILED_VERSION, version)
            .putString(KEY_FAILED_REASON, reason)
            .apply()
    }

    private fun clearVerifyFailure() {
        prefs.edit()
            .remove(KEY_FAILED_VERSION)
            .remove(KEY_FAILED_REASON)
            .apply()
    }

    /**
     * Finds the newest GitHub release without spending GitHub API
     * quota. The unauthenticated API allows only 60 requests an
     * hour per network address, which phones on shared carrier
     * addresses burn through quickly — that is what produced the
     * "rate-limiting" error. The ordinary github.com release pages
     * carry the same facts (newest tag, APK files, SHA-256
     * digests) and have no such hourly cap, so they are read
     * first; the API stays only as a fallback if the web pages
     * ever change shape.
     */
    private fun fetchLatestRelease(): ReleaseInfo {
        return try {
            fetchLatestReleaseWeb()
        } catch (e: UpdateException) {
            // A clear web answer (for example "no release yet" or
            // "release has no APK") is final; only an unexpected
            // web failure falls through to the API below.
            if (e.message?.startsWith("GitHub web check failed") == true) {
                fetchLatestReleaseApi()
            } else {
                throw e
            }
        } catch (e: IOException) {
            // No connection: the API would fail the same way, so
            // let the caller show its "could not reach GitHub"
            // message instead of spending a second request.
            throw e
        }
    }

    private fun fetchLatestReleaseWeb(): ReleaseInfo {
        val repo = BuildConfig.GITHUB_UPDATE_REPO
        val latestRequest = Request.Builder()
            .url("https://github.com/$repo/releases/latest")
            .header("User-Agent", "Tabut/${BuildConfig.VERSION_NAME} (Android)")
            .build()
        val tag: String
        val pageUrl: String
        noRedirectClient.newCall(latestRequest).execute().use { response ->
            when (response.code) {
                404 -> throw UpdateException(
                    "No GitHub release found yet. Publish a release with an APK file, then check again.",
                )
                301, 302, 307, 308 -> Unit
                else -> throw UpdateException(
                    "GitHub web check failed (HTTP ${response.code}).",
                )
            }
            val location = response.header("Location")
                ?: throw UpdateException("GitHub web check failed (no redirect).")
            val rawTag = location.substringAfter("/tag/", "")
                .substringBefore('?').substringBefore('#')
            if (rawTag.isBlank()) {
                throw UpdateException("GitHub web check failed (no tag in redirect).")
            }
            tag = Uri.decode(rawTag)
            pageUrl = if (location.startsWith("http")) location
            else "https://github.com/$repo/releases/tag/$tag"
        }
        val version = versionFromTag(tag)
        if (compareVersions(version, BuildConfig.VERSION_NAME) <= 0) {
            // Already current: no asset details are needed.
            return ReleaseInfo(
                version = version,
                tag = tag,
                notes = "",
                pageUrl = pageUrl,
                assetName = "",
                assetUrl = "",
                assetSize = 0L,
                sha256 = null,
            )
        }
        val assetsRequest = Request.Builder()
            .url("https://github.com/$repo/releases/expanded_assets/${Uri.encode(tag)}")
            .header("User-Agent", "Tabut/${BuildConfig.VERSION_NAME} (Android)")
            .build()
        val assets = client.newCall(assetsRequest).execute().use { response ->
            if (!response.isSuccessful) {
                throw UpdateException(
                    "GitHub web check failed (HTTP ${response.code} for release files).",
                )
            }
            val body = response.body?.string()
                ?: throw UpdateException("GitHub web check failed (empty release files).")
            parseWebAssets(body)
        }
        val picked = pickBestAsset(assets)
            ?: throw UpdateException(
                "Release $tag has no APK file attached. Upload the release APK to the GitHub release, then check again.",
            )
        return ReleaseInfo(
            version = version,
            tag = tag,
            notes = "",
            pageUrl = pageUrl,
            assetName = picked.name,
            assetUrl = picked.url,
            assetSize = exactAssetSize(picked.url),
            sha256 = picked.sha256,
        )
    }

    /** Reads APK links and their SHA-256 digests from the release files page. */
    private fun parseWebAssets(html: String): List<Asset> {
        val hrefRegex = Regex("href=\"(/[^\"]+/releases/download/[^\"]+\\.apk)\"")
        val shaRegex = Regex("""sha256:([0-9a-fA-F]{64})""")
        val result = mutableListOf<Asset>()
        val matches = hrefRegex.findAll(html).toList()
        for ((index, match) in matches.withIndex()) {
            val path = match.groupValues[1]
            val name = Uri.decode(path.substringAfterLast('/'))
            if (result.any { it.name == name }) continue
            // The digest for this file is printed right after its
            // link, before the next file's link starts — the
            // search stops at that next link so one file can
            // never borrow another file's digest.
            val windowEnd = minOf(
                html.length,
                match.range.last + 1 + 6000,
                matches.getOrNull(index + 1)?.range?.first ?: html.length,
            )
            val after = html.substring(match.range.last + 1, windowEnd)
            val sha = shaRegex.find(after)?.groupValues?.get(1)?.lowercase()
            result += Asset(name, "https://github.com$path", 0L, sha)
        }
        return result
    }

    /** Exact APK size from a HEAD request; 0 when GitHub does not say. */
    private fun exactAssetSize(url: String): Long {
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .head()
                .header("User-Agent", "Tabut/${BuildConfig.VERSION_NAME} (Android)")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) 0L
                else response.header("Content-Length")?.toLongOrNull()
                    ?: response.body?.contentLength()?.takeIf { it > 0L }
                    ?: 0L
            }
        }.getOrDefault(0L)
    }

    private fun fetchLatestReleaseApi(): ReleaseInfo {
        val url = "https://api.github.com/repos/${BuildConfig.GITHUB_UPDATE_REPO}/releases?per_page=10"
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Tabut/${BuildConfig.VERSION_NAME} (Android)")
            .build()
        client.newCall(request).execute().use { response ->
            when (response.code) {
                404 -> throw UpdateException(
                    "No GitHub release found yet. Publish a release with an APK file, then check again.",
                )
                403, 429 -> {
                    val resetSeconds = response.header("X-RateLimit-Reset")?.toLongOrNull()
                    val waitMinutes = if (resetSeconds != null) {
                        ((resetSeconds * 1000L - System.currentTimeMillis()) / 60000L)
                            .coerceIn(1L, 60L)
                    } else {
                        0L
                    }
                    throw UpdateException(
                        if (waitMinutes > 0L) {
                            "GitHub is rate-limiting update checks on this network right now. Try again in about $waitMinutes minutes, or switch network (Wi-Fi / mobile data) and tap Try again."
                        } else {
                            "GitHub is rate-limiting update checks right now. Try again in a few minutes."
                        },
                    )
                }
            }
            if (!response.isSuccessful) {
                throw UpdateException("GitHub returned HTTP ${response.code} while checking for updates.")
            }
            val body = response.body?.string()
                ?: throw UpdateException("GitHub sent an empty reply while checking for updates.")
            val releases = JSONArray(body)
            val candidates = mutableListOf<JSONObject>()
            for (i in 0 until releases.length()) {
                val item = releases.optJSONObject(i) ?: continue
                if (!item.optBoolean("draft", false)) candidates += item
            }
            if (candidates.isEmpty()) {
                throw UpdateException(
                    "No GitHub release found yet. Publish a release with an APK file, then check again.",
                )
            }
            val stable = candidates.filter { !it.optBoolean("prerelease", false) }
            val pool = if (stable.isNotEmpty()) stable else candidates
            val best = pool.maxWithOrNull { a, b ->
                compareVersions(
                    versionFromTag(a.optString("tag_name")),
                    versionFromTag(b.optString("tag_name")),
                )
            } ?: throw UpdateException("No GitHub release found yet.")

            val tag = best.optString("tag_name")
            val version = versionFromTag(tag)
            val asset = pickApkAsset(best.optJSONArray("assets"))
                ?: throw UpdateException(
                    "Release $tag has no APK file attached. Upload the release APK to the GitHub release, then check again.",
                )
            return ReleaseInfo(
                version = version,
                tag = tag,
                notes = best.optString("body").trim(),
                pageUrl = best.optString("html_url"),
                assetName = asset.name,
                assetUrl = asset.url,
                assetSize = asset.size,
                sha256 = asset.sha256,
            )
        }
    }

    private data class Asset(val name: String, val url: String, val size: Long, val sha256: String?)

    private fun pickApkAsset(assets: JSONArray?): Asset? {
        if (assets == null) return null
        val parsed = mutableListOf<Asset>()
        for (i in 0 until assets.length()) {
            val item = assets.optJSONObject(i) ?: continue
            val name = item.optString("name")
            if (!name.lowercase().endsWith(".apk")) continue
            val url = item.optString("browser_download_url")
            if (url.isBlank()) continue
            val size = item.optLong("size", 0L)
            val digest = item.optString("digest").removePrefix("sha256:")
                .takeIf { it.isNotBlank() && it != item.optString("digest") }
            parsed += Asset(name, url, size, digest)
        }
        return pickBestAsset(parsed)
    }

    /** Picks the APK matching this phone's CPU architecture. */
    private fun pickBestAsset(assets: List<Asset>): Asset? {
        val abis = Build.SUPPORTED_ABIS.toList()
        var best: Asset? = null
        var bestScore = Int.MIN_VALUE
        for (asset in assets) {
            if (!asset.name.lowercase().endsWith(".apk")) continue
            if (asset.url.isBlank()) continue
            val lower = asset.name.lowercase()
            var score = 0
            if (abis.isNotEmpty() && lower.contains(abis.first())) score += 100
            else if (abis.any { lower.contains(it) }) score += 80
            if (lower.contains("universal")) score += 60
            if (lower.contains("release")) score += 10
            if (lower.contains("debug")) score -= 30
            if (score > bestScore || (score == bestScore && asset.size > (best?.size ?: 0L))) {
                best = asset
                bestScore = score
            }
        }
        return best
    }

    // ------------------------------------------------------------------
    // Download
    // ------------------------------------------------------------------

    private suspend fun download(release: ReleaseInfo) {
        val dir = updatesDir()
        val finalApk = finalFile(release.version)
        if (finalApk.exists()) {
            if (verifyApk(finalApk, release) == null) {
                markReady(release, finalApk)
                return
            }
            finalApk.delete()
        }
        val part = partFile(release.version)
        var attempt = 0
        while (true) {
            attempt++
            val existing = if (part.exists()) part.length() else 0L
            _state.update {
                it.copy(
                    phase = UpdatePhase.DOWNLOADING,
                    latestVersion = release.version,
                    releaseNotes = release.notes,
                    releasePageUrl = release.pageUrl,
                    downloadedBytes = existing,
                    totalBytes = release.assetSize,
                    progressPercent = percentOf(existing, release.assetSize),
                    errorMessage = null,
                )
            }
            val requestBuilder = Request.Builder()
                .url(release.assetUrl)
                .header("User-Agent", "Tabut/${BuildConfig.VERSION_NAME} (Android)")
            if (existing > 0L) requestBuilder.header("Range", "bytes=$existing-")
            val call = client.newCall(requestBuilder.build())
            downloadCall = call
            var restartWithoutRange = false
            try {
                call.execute().use { response ->
                    when {
                        response.code == 416 && existing > 0L -> {
                            part.delete()
                            restartWithoutRange = true
                        }
                        response.code == 206 -> streamToPart(response, part, append = true, release = release)
                        response.isSuccessful -> streamToPart(response, part, append = false, release = release)
                        else -> throw UpdateException(
                            "Download failed (HTTP ${response.code}). Tap Try again to resume.",
                        )
                    }
                }
            } catch (e: CancellationException) {
                val kept = if (part.exists()) part.length() else 0L
                _state.update {
                    it.copy(
                        phase = UpdatePhase.AVAILABLE,
                        downloadedBytes = kept,
                        progressPercent = percentOf(kept, release.assetSize),
                        errorMessage = null,
                    )
                }
                throw e
            } catch (e: IOException) {
                val kept = if (part.exists()) part.length() else 0L
                throw UpdateException(
                    "Download interrupted at ${percentOf(kept, release.assetSize)}%. " +
                        "Check your connection, then tap Try again to resume.",
                )
            } finally {
                downloadCall = null
            }
            if (restartWithoutRange) {
                if (attempt >= 2) throw UpdateException("Download failed. Tap Try again to restart it.")
                continue
            }
            break
        }

        val downloaded = part.length()
        if (release.assetSize > 0L && downloaded != release.assetSize) {
            throw UpdateException(
                "Download stopped at ${percentOf(downloaded, release.assetSize)}%. Tap Try again to resume.",
            )
        }

        _state.update {
            it.copy(
                phase = UpdatePhase.VERIFYING,
                downloadedBytes = downloaded,
                progressPercent = 100,
            )
        }
        val problem = verifyApk(part, release)
        if (problem != null) {
            part.delete()
            // Verification failures are deterministic —
            // the same release would fail again — so they
            // travel as VerifyException and the automatic
            // path stops retrying this version.
            throw VerifyException(problem)
        }
        if (finalApk.exists()) finalApk.delete()
        if (!part.renameTo(finalApk)) {
            part.copyTo(finalApk, overwrite = true)
            part.delete()
        }
        // Remove APKs of other versions so old downloads never pile up.
        dir.listFiles()?.forEach { file ->
            if (file != finalApk && file.name.startsWith("tabut-")) file.delete()
        }
        markReady(release, finalApk)
    }

    private suspend fun streamToPart(
        response: okhttp3.Response,
        part: File,
        append: Boolean,
        release: ReleaseInfo,
    ) {
        val body = response.body ?: throw UpdateException("Download failed. Tap Try again to resume.")
        val total = when {
            release.assetSize > 0L -> release.assetSize
            append -> part.length() + body.contentLength().coerceAtLeast(0L)
            else -> body.contentLength().coerceAtLeast(0L)
        }
        var downloaded = if (append) part.length() else 0L
        var lastPercent = percentOf(downloaded, total)
        FileOutputStream(part, append).use { out ->
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    downloaded += read
                    val percent = percentOf(downloaded, total)
                    if (percent != lastPercent) {
                        lastPercent = percent
                        _state.update {
                            it.copy(
                                downloadedBytes = downloaded,
                                totalBytes = total,
                                progressPercent = percent,
                            )
                        }
                    }
                }
            }
        }
        _state.update {
            it.copy(downloadedBytes = downloaded, totalBytes = total, progressPercent = percentOf(downloaded, total))
        }
    }

    private fun markReady(release: ReleaseInfo, file: File) {
        clearVerifyFailure()
        prefs.edit()
            .putString(KEY_DOWNLOADED_VERSION, release.version)
            .putString(KEY_DOWNLOADED_PATH, file.absolutePath)
            .apply()
        _state.update {
            it.copy(
                phase = UpdatePhase.READY,
                latestVersion = release.version,
                releaseNotes = release.notes,
                releasePageUrl = release.pageUrl,
                downloadedBytes = file.length(),
                totalBytes = file.length(),
                progressPercent = 100,
                apkPath = file.absolutePath,
                errorMessage = null,
                installModalDismissed = false,
            )
        }
        notifyReady(release.version)
    }

    // ------------------------------------------------------------------
    // Verification
    // ------------------------------------------------------------------

    /** Returns null when the APK is safe to offer, else the problem. */
    private fun verifyApk(file: File, release: ReleaseInfo): String? {
        if (!file.exists() || file.length() == 0L) {
            return "The downloaded update file is missing. Download it again."
        }
        val expectedSha = release.sha256
        if (!expectedSha.isNullOrBlank()) {
            val actual = sha256Hex(file)
            if (!actual.equals(expectedSha, ignoreCase = true)) {
                return "The downloaded file failed its integrity check, so it was deleted. Download it again."
            }
        }
        val pm = appContext.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(file.absolutePath, flags)
            ?: return "The downloaded file is not a valid APK, so it was deleted. Download it again."
        if (archive.packageName != appContext.packageName) {
            return "This update file belongs to a different app, so it was deleted."
        }
        if (versionCodeOf(archive) <= BuildConfig.VERSION_CODE.toLong()) {
            return "The downloaded APK is not newer than the installed Tabut, so it was deleted."
        }
        val installed = runCatching {
            pm.getPackageInfo(appContext.packageName, flags)
        }.getOrNull()
        if (installed != null) {
            val installedCerts = certDigests(installed)
            val archiveCerts = certDigests(archive)
            if (installedCerts.isNotEmpty() && archiveCerts.isNotEmpty() &&
                installedCerts.intersect(archiveCerts).isEmpty()
            ) {
                return "This update was signed with a different key than the installed Tabut, so Android would refuse it. " +
                    "Publish the release with the same signing key (see AUTO_UPDATE.md), or uninstall Tabut first — uninstalling deletes local data."
            }
        }
        return null
    }

    private fun versionCodeOf(info: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
    }

    private fun certDigests(info: PackageInfo): Set<String> {
        val certs: List<ByteArray> = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners?.map { it.toByteArray() } ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() } ?: emptyList()
        }
        return certs.map { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    // ------------------------------------------------------------------
    // Notification
    // ------------------------------------------------------------------

    private fun notifyReady(version: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = NotificationManagerCompat.from(appContext)
        if (!manager.areNotificationsEnabled()) return
        val notificationManager =
            appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (notificationManager.getNotificationChannel(CHANNEL) == null) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Tabut update downloads"
                },
            )
        }
        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("tabut://update")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(appContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_tabut)
            .setColor(androidx.core.content.ContextCompat.getColor(appContext, R.color.notification_icon_tint))
            .setContentTitle("Tabut update ready")
            .setContentText("Version $version is downloaded. Tap to install.")
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    // ------------------------------------------------------------------
    // Persistence and helpers
    // ------------------------------------------------------------------

    private fun restoreState(): UpdateState {
        val auto = prefs.getBoolean(KEY_AUTO, true)
        val lastChecked = prefs.getLong(KEY_LAST_CHECKED, 0L)
        val downloadedVersion = prefs.getString(KEY_DOWNLOADED_VERSION, null)
        val downloadedPath = prefs.getString(KEY_DOWNLOADED_PATH, null)
        if (downloadedVersion != null && downloadedPath != null) {
            val file = File(downloadedPath)
            if (compareVersions(downloadedVersion, BuildConfig.VERSION_NAME) > 0 && file.exists()) {
                val restoredPending = restorePending()
                return UpdateState(
                    phase = UpdatePhase.READY,
                    latestVersion = downloadedVersion,
                    progressPercent = 100,
                    downloadedBytes = file.length(),
                    totalBytes = file.length(),
                    releaseNotes = restoredPending?.notes ?: "",
                    releasePageUrl = restoredPending?.pageUrl ?: "",
                    apkPath = downloadedPath,
                    autoDownload = auto,
                    lastCheckedAt = lastChecked,
                )
            }
            // The update was installed (or its file is gone): clean up.
            file.delete()
            prefs.edit()
                .remove(KEY_DOWNLOADED_VERSION)
                .remove(KEY_DOWNLOADED_PATH)
                .apply()
        }
        val restoredPending = restorePending()
        if (restoredPending != null &&
            compareVersions(restoredPending.version, BuildConfig.VERSION_NAME) > 0
        ) {
            val partBytes = partFile(restoredPending.version).length()
            return UpdateState(
                phase = UpdatePhase.AVAILABLE,
                latestVersion = restoredPending.version,
                progressPercent = percentOf(partBytes, restoredPending.assetSize),
                downloadedBytes = partBytes,
                totalBytes = restoredPending.assetSize,
                releaseNotes = restoredPending.notes,
                releasePageUrl = restoredPending.pageUrl,
                autoDownload = auto,
                lastCheckedAt = lastChecked,
            )
        }
        return UpdateState(autoDownload = auto, lastCheckedAt = lastChecked)
    }

    private fun savePending(release: ReleaseInfo) {
        prefs.edit()
            .putString(KEY_PENDING_VERSION, release.version)
            .putString(KEY_PENDING_TAG, release.tag)
            .putString(KEY_PENDING_NOTES, release.notes)
            .putString(KEY_PENDING_PAGE, release.pageUrl)
            .putString(KEY_PENDING_ASSET, release.assetName)
            .putString(KEY_PENDING_URL, release.assetUrl)
            .putLong(KEY_PENDING_SIZE, release.assetSize)
            .putString(KEY_PENDING_SHA, release.sha256)
            .apply()
    }

    private fun restorePending(): ReleaseInfo? {
        val version = prefs.getString(KEY_PENDING_VERSION, null) ?: return null
        val url = prefs.getString(KEY_PENDING_URL, null) ?: return null
        return ReleaseInfo(
            version = version,
            tag = prefs.getString(KEY_PENDING_TAG, "") ?: "",
            notes = prefs.getString(KEY_PENDING_NOTES, "") ?: "",
            pageUrl = prefs.getString(KEY_PENDING_PAGE, "") ?: "",
            assetName = prefs.getString(KEY_PENDING_ASSET, "") ?: "",
            assetUrl = url,
            assetSize = prefs.getLong(KEY_PENDING_SIZE, 0L),
            sha256 = prefs.getString(KEY_PENDING_SHA, null),
        )
    }

    private fun clearPending() {
        prefs.edit()
            .remove(KEY_PENDING_VERSION)
            .remove(KEY_PENDING_TAG)
            .remove(KEY_PENDING_NOTES)
            .remove(KEY_PENDING_PAGE)
            .remove(KEY_PENDING_ASSET)
            .remove(KEY_PENDING_URL)
            .remove(KEY_PENDING_SIZE)
            .remove(KEY_PENDING_SHA)
            .apply()
    }

    private fun clearDownloadedIfNotNewer() {
        val downloadedVersion = prefs.getString(KEY_DOWNLOADED_VERSION, null) ?: return
        if (compareVersions(downloadedVersion, BuildConfig.VERSION_NAME) <= 0) {
            prefs.getString(KEY_DOWNLOADED_PATH, null)?.let { File(it).delete() }
            prefs.edit()
                .remove(KEY_DOWNLOADED_VERSION)
                .remove(KEY_DOWNLOADED_PATH)
                .apply()
        }
    }

    private fun fail(message: String) {
        _state.update {
            it.copy(phase = UpdatePhase.FAILED, errorMessage = message)
        }
    }

    private fun updatesDir(): File {
        return File(appContext.filesDir, "updates").apply { mkdirs() }
    }

    private fun finalFile(version: String): File = File(updatesDir(), "tabut-$version.apk")

    private fun partFile(version: String): File = File(updatesDir(), "tabut-$version.apk.part")

    private fun percentOf(done: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((done * 100L) / total).toInt().coerceIn(0, 100)
    }

    private fun versionFromTag(tag: String): String {
        val cleaned = tag.trim().removePrefix("v").removePrefix("V")
        val numeric = cleaned.takeWhile { it.isDigit() || it == '.' }.trim('.')
        return numeric.ifBlank { cleaned }
    }

    private fun parseVersion(version: String): List<Int> {
        val numeric = version.trim().removePrefix("v").removePrefix("V")
            .takeWhile { it.isDigit() || it == '.' }
        return numeric.split('.').mapNotNull { it.toIntOrNull() }.ifEmpty { listOf(0) }
    }

    private fun compareVersions(a: String, b: String): Int {
        val left = parseVersion(a)
        val right = parseVersion(b)
        val size = maxOf(left.size, right.size)
        for (i in 0 until size) {
            val l = left.getOrElse(i) { 0 }
            val r = right.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    private companion object {
        const val PREFS = "tabut_update"
        const val CHANNEL = "tabut_updates"
        const val NOTIFICATION_ID = 7101
        // Update checks repeat every minute while the app
        // is open, and a found update downloads on its own.
        const val FOREGROUND_RECHECK_MS = 60L * 1000L
        const val KEY_AUTO = "auto_download"
        const val KEY_LAST_CHECKED = "last_checked_at"
        const val KEY_DOWNLOADED_VERSION = "downloaded_version"
        const val KEY_DOWNLOADED_PATH = "downloaded_path"
        const val KEY_PENDING_VERSION = "pending_version"
        const val KEY_PENDING_TAG = "pending_tag"
        const val KEY_PENDING_NOTES = "pending_notes"
        const val KEY_PENDING_PAGE = "pending_page"
        const val KEY_PENDING_ASSET = "pending_asset"
        const val KEY_PENDING_URL = "pending_url"
        const val KEY_PENDING_SIZE = "pending_size"
        const val KEY_PENDING_SHA = "pending_sha"
        const val KEY_FAILED_VERSION = "failed_version"
        const val KEY_FAILED_REASON = "failed_reason"
    }
}
