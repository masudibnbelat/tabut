package com.example.app.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.app.data.model.PrekeyBundle
import com.example.app.data.model.ServerDevice
import com.example.app.data.local.LinkedDevicesStore
import com.example.app.data.local.LegacySecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedText(val text: String, val replyTo: String?)

/** What a sync copy carries: the real recipient, kind and text
 * of my own sent message, so my other device files it as sent
 * (never as incoming) under the same message id. Media copies
 * also carry the media id and the key material — the payload
 * itself is sealed for that one device, so the material
 * inside it is protected by the payload's own encryption. */
data class SyncPayload(
    val to: String,
    val kind: String,
    val text: String,
    val syncOf: String,
    val ts: Long,
    val mediaId: String? = null,
    val mediaKind: String? = null,
    val material: String? = null,
)

private const val DEVICE_OPK_BASE = 100_000
data class DecryptedGroupText(val text: String, val replyTo: String?, val mediaKey: String?)

private data class PeerKey(val key: String, val fetchedAt: Long)

private data class RatchetState(
    var root: ByteArray,
    var myDhPriv: ByteArray,
    var myDhPub: ByteArray,
    var sendChain: ByteArray? = null,
    var recvChain: ByteArray? = null,
    var sendCounter: Int = 0,
    var recvCounter: Int = 0,
    var peerDhPub: ByteArray? = null,
    var needsRatchet: Boolean = false,
    var skipped: MutableMap<Int, ByteArray> = mutableMapOf(),
    var prevRecvChain: ByteArray? = null,
    var prevRecvCounter: Int = 0,
    var prevRecvDhPub: ByteArray? = null,
    var prevSkipped: MutableMap<Int, ByteArray> = mutableMapOf(),
    var x3dhSpkPub: ByteArray? = null,
    var x3dhSpkId: Int = 0,
    var x3dhOpkId: Int = 0,
    // Root and DH private from before my last send-side
    // ratchet step. When both sides ratchet at the same
    // time (rapid two-way chat), the peer's new chain was
    // derived against my PREVIOUS public key and root —
    // deriving with only the current pair fails, so the
    // receive path retries once with these.
    var prevRoot: ByteArray? = null,
    var prevMyDhPriv: ByteArray? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("root", b64(root)); put("myDhPriv", b64(myDhPriv)); put("myDhPub", b64(myDhPub))
        put("sendChain", b64n(sendChain)); put("recvChain", b64n(recvChain))
        put("sendCounter", sendCounter); put("recvCounter", recvCounter)
        put("peerDhPub", b64n(peerDhPub)); put("needsRatchet", needsRatchet)
        put("skipped", skippedJson(skipped)); put("prevRecvChain", b64n(prevRecvChain))
        put("prevRecvCounter", prevRecvCounter); put("prevRecvDhPub", b64n(prevRecvDhPub))
        put("prevSkipped", skippedJson(prevSkipped)); put("x3dhSpkPub", b64n(x3dhSpkPub))
        put("x3dhSpkId", x3dhSpkId); put("x3dhOpkId", x3dhOpkId)
        put("prevRoot", b64n(prevRoot)); put("prevMyDhPriv", b64n(prevMyDhPriv))
    }

    companion object {
        fun fromJson(raw: String): RatchetState {
            val j = JSONObject(raw)
            return RatchetState(
                root = unb64(j.getString("root"))!!,
                myDhPriv = unb64(j.getString("myDhPriv"))!!,
                myDhPub = unb64(j.getString("myDhPub"))!!,
                sendChain = unb64n(j.optString("sendChain")),
                recvChain = unb64n(j.optString("recvChain")),
                sendCounter = j.optInt("sendCounter", 0),
                recvCounter = j.optInt("recvCounter", 0),
                peerDhPub = unb64n(j.optString("peerDhPub")),
                needsRatchet = j.optBoolean("needsRatchet", false),
                skipped = readSkipped(j.optJSONObject("skipped")),
                prevRecvChain = unb64n(j.optString("prevRecvChain")),
                prevRecvCounter = j.optInt("prevRecvCounter", 0),
                prevRecvDhPub = unb64n(j.optString("prevRecvDhPub")),
                prevSkipped = readSkipped(j.optJSONObject("prevSkipped")),
                x3dhSpkPub = unb64n(j.optString("x3dhSpkPub")),
                x3dhSpkId = j.optInt("x3dhSpkId", 0),
                x3dhOpkId = j.optInt("x3dhOpkId", 0),
                prevRoot = unb64n(j.optString("prevRoot")),
                prevMyDhPriv = unb64n(j.optString("prevMyDhPriv")),
            )
        }

        private fun readSkipped(j: JSONObject?): MutableMap<Int, ByteArray> {
            val out = mutableMapOf<Int, ByteArray>()
            if (j != null) for (key in j.keys()) out[key.toIntOrNull() ?: continue] = unb64(j.getString(key))!!
            return out
        }
    }
}

/** Wire-compatible with the Flutter build's X25519 + HKDF + AES-GCM ratchet protocol. */
class E2eeService(
    context: Context,
    private val api: ApiClient,
    private val tokenProvider: suspend () -> String?,
    private val usernameProvider: () -> String? = { null },
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
    private val secure: SharedPreferences = openSecurePreferences()
    private val random = SecureRandom()
    private val peerKeys = ConcurrentHashMap<String, PeerKey>()
    private val states = ConcurrentHashMap<String, RatchetState>()
    private val peerLocks = ConcurrentHashMap<String, Mutex>()
    private val peerFetchLocks = ConcurrentHashMap<String, Mutex>()
    private val ensureMutex = Mutex()
    private val prekeyMutex = Mutex()

    @Volatile private var ownPriv: ByteArray? = null
    @Volatile private var ownPub: ByteArray? = null
    @Volatile private var ownUploaded = false
    @Volatile private var prekeysLoaded = false

    // Server-directory heal (v4.4.2): the persisted "uploaded /
    // ready" flags describe whichever server the install last
    // talked to. After a server move (Render → Cloudflare, fresh
    // database) they stayed true while the new server held no
    // identity key, no signed prekey and no device prekeys, so
    // peers sealed for keys this phone could not open and every
    // message/call landed undecryptable. These in-memory flags
    // force one verification against THIS server per process;
    // the persisted server stamp forces a full heal whenever
    // the base URL changes.
    @Volatile private var ownKeyVerifiedThisProcess = false
    @Volatile private var prekeysVerifiedThisProcess = false
    @Volatile private var deviceVerifiedThisProcess = false
    @Volatile private var devicePrekeysVerifiedThisProcess = false
    @Volatile private var lastHealAttemptAt = 0L
    @Volatile private var lastHealToken: String? = null
    private var spkId = 0
    private var spkSeed: ByteArray? = null
    private var nextOpkId = 1
    private val opkSeeds = mutableMapOf<Int, ByteArray>()

    // Multi-device (server 1.5.0): this phone is also a
    // registered device, with the SAME identity key as the
    // legacy slot. Its device one-time prekeys live in a
    // separate id range so a legacy bundle fetch and a device
    // bundle fetch can never consume the same one-time key.
    private var nextDeviceOpkId = DEVICE_OPK_BASE + 1
    @Volatile private var deviceReady = false
    @Volatile private var ownDeviceIdCache: String? = null
    @Volatile private var ownDevicesCache: Pair<Long, List<ServerDevice>>? = null
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deviceMutex = Mutex()

    private fun openSecurePreferences(): SharedPreferences {
        // Never open FlutterSecureStorage here: flutter_secure_storage uses its own
        // RSA/AES value format, not EncryptedSharedPreferences. A separate store keeps
        // the Flutter installation intact if the user ever switches back.
        val master = MasterKey.Builder(appContext, "tabut_secure_master_key")
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            "tabut_secure",
            master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private fun serverStampMismatch(): Boolean =
        prefs.getString("e2ee_server_stamp_v1", null) != ApiConfig.BASE_URL

    /** The base URL changed since the E2EE directory state was
     * last verified: every "already uploaded / already ready"
     * flag now describes a different server, and cached peer
     * keys/devices may name accounts that do not exist here.
     * Drop them so the heal below re-uploads and re-fetches
     * against this server. Ratchet states stay — identity keys
     * do not change with the server, and a changed peer identity
     * is handled by the key-refresh paths. */
    private fun resetServerScopedE2eeState() {
        ownUploaded = false
        ownKeyVerifiedThisProcess = false
        prekeysVerifiedThisProcess = false
        deviceVerifiedThisProcess = false
        devicePrekeysVerifiedThisProcess = false
        deviceReady = false
        ownDevicesCache = null
        peerKeys.clear()
        val editor = prefs.edit()
            .putBoolean("flutter.e2ee_pubkey_uploaded_v1", false)
            .putBoolean("e2ee_device_ready_v1", false)
            .putBoolean("e2ee_device_prekeys_uploaded_v1", false)
            .putLong("flutter.e2ee_prekey_check_at_v1", 0L)
            .putLong("e2ee_device_attempt_at_v1", 0L)
            .putLong("e2ee_device_prekey_topup_at_v1", 0L)
            .remove("flutter.e2ee_peer_keys_v1")
        prefs.all.keys
            .filter { it.startsWith("e2ee_peer_devices_v1_") || it.startsWith("e2ee_last_device_v1_") }
            .forEach { editor.remove(it) }
        editor.apply()
    }

    suspend fun ensureOwnKey(): Boolean = withContext(Dispatchers.IO) {
        ensureMutex.withLock {
            if (ownPriv == null) {
                LegacySecureStorage.migrate(appContext, secure)
                val stored = secure.getString("e2ee_privkey_v1", null)
                val seed = stored?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() }
                    ?.takeIf { it.size == 32 }
                val priv = seed ?: randomBytes(32).also {
                    secure.edit().putString("e2ee_privkey_v1", Base64.encodeToString(it, Base64.NO_WRAP)).commit()
                    prefs.edit().putBoolean("flutter.e2ee_pubkey_uploaded_v1", false).apply()
                }
                ownPriv = priv
                ownPub = publicFromPrivate(priv)
                ownUploaded = prefs.getBoolean("flutter.e2ee_pubkey_uploaded_v1", false)
            }
            // Heal the key directory against THIS server once per
            // process (and in full after a server move). A failed
            // attempt (offline, logged out) retries at most once
            // a minute instead of on every encrypt/decrypt, and
            // never blocks local decrypting with the key we hold.
            // A different session token means a different account
            // (or the first login after a logged-out start): the
            // directory entries belong to the account, so verify
            // again instead of riding the previous account's heal.
            val currentToken = tokenProvider()
            if (currentToken != lastHealToken) {
                val hadToken = lastHealToken != null
                lastHealToken = currentToken
                lastHealAttemptAt = 0L
                if (currentToken != null) {
                    ownKeyVerifiedThisProcess = false
                    prekeysVerifiedThisProcess = false
                    deviceVerifiedThisProcess = false
                    devicePrekeysVerifiedThisProcess = false
                    if (hadToken) deviceReady = false
                }
            }
            // Restore the persisted device slot immediately so a
            // throttled/offline heal never leaves the phone unable
            // to seal per-device envelopes it could seal before.
            if (!deviceReady) {
                var bypassAttemptThrottle = false
            val persistedId = secure.getString("e2ee_phone_device_id_v1", null)
                val persistedPub = prefs.getString("e2ee_device_pub_v1", null)
                val currentPub = ownPub?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
                if (prefs.getBoolean("e2ee_device_ready_v1", false) &&
                    !persistedId.isNullOrBlank() && persistedPub != null && persistedPub == currentPub
                ) {
                    ownDeviceIdCache = persistedId
                    deviceReady = true
                }
            }
            val stampMismatch = serverStampMismatch()
            val healNeeded = stampMismatch || !ownKeyVerifiedThisProcess ||
                !prekeysVerifiedThisProcess || !deviceVerifiedThisProcess ||
                !devicePrekeysVerifiedThisProcess
            if (healNeeded) {
                val now = System.currentTimeMillis()
                if (lastHealAttemptAt == 0L || now - lastHealAttemptAt >= 60_000L) {
                    lastHealAttemptAt = now
                    if (stampMismatch) resetServerScopedE2eeState()
                    if (!ownUploaded || !ownKeyVerifiedThisProcess) uploadOwnKey()
                    val prekeysOk = ensurePrekeys(force = stampMismatch)
                    val deviceOk = ensurePhoneDevice(force = stampMismatch)
                    if (stampMismatch && ownKeyVerifiedThisProcess && prekeysOk && deviceOk &&
                        devicePrekeysVerifiedThisProcess
                    ) {
                        prefs.edit().putString("e2ee_server_stamp_v1", ApiConfig.BASE_URL).apply()
                    }
                }
            }
            true
        }
    }

    private suspend fun uploadOwnKey(): Boolean {
        val token = tokenProvider() ?: return false
        val pub = ownPub ?: return false
        // Idempotent upsert on the server: safe to repeat, and
        // the only way to know this server actually holds the
        // key peers will fetch.
        return runCatching { api.uploadIdentityKey(token, Base64.encodeToString(pub, Base64.NO_WRAP)) }
            .onSuccess {
                ownUploaded = true
                ownKeyVerifiedThisProcess = true
                prefs.edit().putBoolean("flutter.e2ee_pubkey_uploaded_v1", true).apply()
            }
            .isSuccess
    }

    suspend fun warmPeerKey(username: String) {
        runCatching { peerPublicKey(username) }
    }

    // ---- Multi-device (server 1.5.0) -------------------------------------

    fun ownDeviceId(): String? =
        ownDeviceIdCache ?: secure.getString("e2ee_phone_device_id_v1", null)?.also { ownDeviceIdCache = it }

    /** True once this phone is registered + approved as a
     * device and can seal per-device envelopes. */
    fun ownDeviceReady(): Boolean = deviceReady

    suspend fun warmPeerDevices(username: String) {
        runCatching { peerDevices(username) }
    }

    /** Drops cached device lists so the next send sees a
     * just-linked (or just-unlinked) device right away. */
    fun invalidateDeviceCaches() {
        ownDevicesCache = null
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("e2ee_peer_devices_v1_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    /** Approved devices of a peer, cached briefly. The cache
     * is short (5 minutes) so a newly linked web device is
     * sealed for promptly; a failed fetch falls back to the
     * cached list instead of silently dropping devices. */
    suspend fun peerDevices(username: String, force: Boolean = false): List<ServerDevice> {
        val peer = username.lowercase()
        if (peer.isBlank()) return emptyList()
        val cached = readPeerDevicesCache(peer)
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.first < 5 * 60 * 1000L) return cached.second
        if (!force && cached != null) {
            // Stale-while-revalidate (v3.14.6): a send must
            // never wait on this network call — seal for the
            // known devices now, refresh the list behind it
            // so the next message sees any new device.
            bgScope.launch { runCatching { peerDevices(peer, force = true) } }
            return cached.second
        }
        val token = tokenProvider() ?: return cached?.second.orEmpty()
        val fresh = runCatching { api.listUserDevices(token, peer) }.getOrNull()
            ?: return cached?.second.orEmpty()
        // A device whose identity key changed (browser storage
        // cleared, new keypair) invalidates its old session.
        cached?.second?.forEach { old ->
            val updated = fresh.firstOrNull { it.deviceId == old.deviceId }
            if (updated != null && updated.publicKey != old.publicKey) {
                resetPeerRatchet(peer, old.deviceId)
            }
        }
        writePeerDevicesCache(peer, fresh)
        return fresh
    }

    /** Cached peer devices without any network call. */
    fun cachedPeerDevices(username: String): List<ServerDevice> =
        readPeerDevicesCache(username.lowercase())?.second.orEmpty()

    /** True when a device list for this peer was fetched
     * successfully at least once (so an absent device in
     * the cache means "unlinked", not "never looked"). */
    fun peerDevicesKnown(username: String): Boolean =
        readPeerDevicesCache(username.lowercase()) != null

    fun ownDevicesKnown(): Boolean = ownDevicesCache != null

    private fun readPeerDevicesCache(peer: String): Pair<Long, List<ServerDevice>>? {
        val raw = prefs.getString("e2ee_peer_devices_v1_" + peer, null) ?: return null
        return runCatching {
            val j = JSONObject(raw)
            val array = j.optJSONArray("devices") ?: JSONArray()
            val devices = (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val id = item.optString("device_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                ServerDevice(
                    deviceId = id,
                    name = item.optString("name").takeIf { it.isNotBlank() && it != "null" },
                    platform = item.optString("platform").takeIf { it.isNotBlank() && it != "null" },
                    publicKey = item.optString("public_key"),
                    approved = true,
                )
            }
            j.optLong("at", 0L) to devices
        }.getOrNull()
    }

    private fun writePeerDevicesCache(peer: String, devices: List<ServerDevice>) {
        val array = JSONArray()
        devices.forEach { device ->
            array.put(
                JSONObject()
                    .put("device_id", device.deviceId)
                    .put("name", device.name)
                    .put("platform", device.platform)
                    .put("public_key", device.publicKey),
            )
        }
        val j = JSONObject().put("at", System.currentTimeMillis()).put("devices", array)
        prefs.edit().putString("e2ee_peer_devices_v1_" + peer, j.toString()).apply()
    }

    /** My own devices (approved and waiting), cached for a
     * minute. Sync copies go to the approved ones. */
    suspend fun ownDevices(force: Boolean = false): List<ServerDevice> {
        val now = System.currentTimeMillis()
        val cached = ownDevicesCache
        if (!force && cached != null && now - cached.first < 60 * 1000L) return cached.second
        if (!force && cached != null) {
            // Stale-while-revalidate (v3.14.6), same as
            // peerDevices: sync copies seal for the known
            // devices now; the refresh lands for next time.
            bgScope.launch { runCatching { ownDevices(force = true) } }
            return cached.second
        }
        val token = tokenProvider() ?: return cached?.second.orEmpty()
        val fresh = runCatching { api.listDevices(token) }.getOrNull()
            ?: return cached?.second.orEmpty()
        ownDevicesCache = now to fresh
        return fresh
    }

    /**
     * Registers this phone as a device on the server and
     * approves it (the phone is the primary device, so it
     * approves itself), then uploads its device prekeys.
     * The device identity is the phone's existing identity
     * key — the same key the legacy slot uses — so peers can
     * seal for this phone per device while old clients keep
     * reaching it through the legacy slot. Safe to call
     * repeatedly; a pre-1.5.0 server simply leaves the phone
     * in legacy-only mode until the next retry.
     */
    suspend fun ensurePhoneDevice(force: Boolean = false): Boolean {
        if (deviceReady && deviceVerifiedThisProcess && !force) return true
        return deviceMutex.withLock {
            if (deviceReady && deviceVerifiedThisProcess && !force) return@withLock true
            // A registration that already succeeded stays ready
            // across process restarts (v3.14.4): deviceReady is
            // in-memory, so without this the 10-minute attempt
            // throttle below left a freshly restarted app with
            // deviceReady=false — its device socket never
            // connected and web sync copies queued on the
            // server, looking exactly like "sync doesn't work".
            // The persisted identity key must still match, so a
            // reinstall with restored prefs re-registers below.
            //
            // v4.4.2: the persisted flag alone is no longer proof.
            // It described the OLD server after a move, so the
            // phone believed its device existed on a fresh
            // database that had never seen it. Verify against
            // this server once per process; offline keeps the
            // persisted slot usable and retries on a later call.
            val persistedId = secure.getString("e2ee_phone_device_id_v1", null)
            val persistedPub = prefs.getString("e2ee_device_pub_v1", null)
            val currentPub = ownPub?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
            if (!force && prefs.getBoolean("e2ee_device_ready_v1", false) &&
                !persistedId.isNullOrBlank() && persistedPub != null && persistedPub == currentPub
            ) {
                ownDeviceIdCache = persistedId
                deviceReady = true
                if (deviceVerifiedThisProcess) {
                    ensureDevicePrekeys(force = false, full = !devicePrekeysVerifiedThisProcess)
                    return@withLock true
                }
                val token = tokenProvider() ?: return@withLock true
                val listed = runCatching { api.listDevices(token) }.getOrNull()
                    ?: return@withLock true
                val mine = listed.firstOrNull { it.deviceId == persistedId }
                if (mine != null && mine.approved && mine.publicKey == currentPub) {
                    deviceVerifiedThisProcess = true
                    ownDevicesCache = null
                    ensureDevicePrekeys(force = false, full = !devicePrekeysVerifiedThisProcess)
                    return@withLock true
                }
                // This server does not know the device (fresh
                // database / wiped testing DB): fall through to
                // registration, and force a full prekey upload —
                // the "already uploaded" flag described the old
                // server's directory, not this one.
                prefs.edit().putBoolean("e2ee_device_prekeys_uploaded_v1", false).apply()
                devicePrekeysVerifiedThisProcess = false
                bypassAttemptThrottle = true
            }
            val now = System.currentTimeMillis()
            if (!force && !bypassAttemptThrottle &&
                now - prefs.getLong("e2ee_device_attempt_at_v1", 0) < 10 * 60 * 1000L
            ) {
                return@withLock deviceReady
            }
            prefs.edit().putLong("e2ee_device_attempt_at_v1", now).apply()
            val token = tokenProvider() ?: return@withLock false
            val pub = ownPub ?: return@withLock false
            val pubB64 = Base64.encodeToString(pub, Base64.NO_WRAP)
            var deviceId = secure.getString("e2ee_phone_device_id_v1", null)
            if (deviceId.isNullOrBlank()) {
                deviceId = "phone-" + java.util.UUID.randomUUID().toString().replace("-", "").take(24)
                secure.edit().putString("e2ee_phone_device_id_v1", deviceId).commit()
            }
            ownDeviceIdCache = deviceId
            val listed = runCatching { api.listDevices(token) }.getOrElse { return@withLock false }
            var mine = listed.firstOrNull { it.deviceId == deviceId }
            if (mine != null && mine.publicKey != pubB64) {
                // The identity key changed under this device id
                // (reinstall with restored prefs): start the
                // device over with the current key.
                runCatching { api.deleteDevice(token, deviceId) }
                mine = null
            }
            if (mine == null) {
                val registered = runCatching {
                    api.registerDevice(token, deviceId, LinkedDevicesStore.currentLabel(), "android", pubB64)
                }
                if (registered.isFailure) {
                    // A 409 here means the id exists already
                    // (registered moments ago): re-list and use
                    // it when it is ours with our key.
                    val relisted = runCatching { api.listDevices(token) }.getOrNull().orEmpty()
                    mine = relisted.firstOrNull { it.deviceId == deviceId && it.publicKey == pubB64 }
                    if (mine == null) {
                        // The id belongs to another account on
                        // this server (account switch on the same
                        // phone, or a restored backup): it can
                        // never become ours, so mint a fresh
                        // device id for this account instead of
                        // failing every heal forever (v4.4.2).
                        deviceId = "phone-" + java.util.UUID.randomUUID().toString().replace("-", "").take(24)
                        secure.edit().putString("e2ee_phone_device_id_v1", deviceId).commit()
                        ownDeviceIdCache = deviceId
                        prefs.edit().putBoolean("e2ee_device_prekeys_uploaded_v1", false).apply()
                        devicePrekeysVerifiedThisProcess = false
                        val retried = runCatching {
                            api.registerDevice(token, deviceId, LinkedDevicesStore.currentLabel(), "android", pubB64)
                        }
                        if (retried.isFailure) return@withLock false
                    }
                }
                if (mine == null || !mine.approved) {
                    runCatching { api.approveDevice(token, deviceId) }.getOrElse { return@withLock false }
                }
            } else if (!mine.approved) {
                runCatching { api.approveDevice(token, deviceId) }.getOrElse { return@withLock false }
            }
            deviceReady = true
            deviceVerifiedThisProcess = true
            prefs.edit()
                .putBoolean("e2ee_device_ready_v1", true)
                .putString("e2ee_device_pub_v1", pubB64)
                .apply()
            ownDevicesCache = null
            // Full upload, not the throttled top-up: a device this
            // server just learned about has no prekey bundle here
            // yet, whatever the persisted flag says.
            ensureDevicePrekeys(force = true, full = true)
            true
        }
    }

    /** Uploads this phone-device's prekeys: the same signed
     * prekey as the legacy slot plus one-time prekeys from
     * the device id range. The server has no "my device OPK
     * count" endpoint (fetching a bundle would burn one), so
     * top-up is time-based: 20 fresh keys at most once a
     * day, plus a top-up after one is consumed.
     *
     * v4.4.2: every upload carries the signed prekey. The old
     * top-up sent one-time keys only, so a device whose bundle
     * was missing on this server (fresh database after a move)
     * stayed bundle-less forever — fetch answered 404 and no
     * fresh session could start. A full upload (50 keys) runs
     * once per process and whenever the device was (re)created
     * on this server; the private seeds of replaced one-time
     * keys stay in local storage, so a peer who already fetched
     * an older bundle can still be read. */
    private suspend fun ensureDevicePrekeys(force: Boolean, full: Boolean = false): Boolean {
        if (!deviceReady) return false
        return prekeyMutex.withLock {
            if (devicePrekeysVerifiedThisProcess && !force && !full) return@withLock true
            val token = tokenProvider() ?: return@withLock false
            val deviceId = ownDeviceId() ?: return@withLock false
            loadPrekeys()
            val spkSeedLocal = spkSeed
            if (spkId == 0 || spkSeedLocal == null) return@withLock false
            val now = System.currentTimeMillis()
            val uploaded = prefs.getBoolean("e2ee_device_prekeys_uploaded_v1", false)
            val count = when {
                full || !uploaded -> 50
                force -> 20
                now - prefs.getLong("e2ee_device_prekey_topup_at_v1", 0) >= 24 * 60 * 60 * 1000L -> 20
                else -> return@withLock devicePrekeysVerifiedThisProcess
            }
            val uploads = mutableListOf<JSONObject>()
            repeat(count) {
                val id = nextDeviceOpkId++
                val seed = randomBytes(32)
                opkSeeds[id] = seed
                uploads += JSONObject().put("id", id)
                    .put("public_key", Base64.encodeToString(publicFromPrivate(seed), Base64.NO_WRAP))
            }
            savePrekeys()
            val spk = JSONObject().put("id", spkId)
                .put("public_key", Base64.encodeToString(publicFromPrivate(spkSeedLocal), Base64.NO_WRAP))
            runCatching { api.uploadDevicePrekeys(token, deviceId, spk, uploads) }
                .onSuccess {
                    devicePrekeysVerifiedThisProcess = true
                    prefs.edit()
                        .putBoolean("e2ee_device_prekeys_uploaded_v1", true)
                        .putLong("e2ee_device_prekey_topup_at_v1", now)
                        .apply()
                }
                .isSuccess
        }
    }

    fun syncPayload(
        peerUsername: String,
        kindWire: String,
        text: String,
        syncOf: String,
        mediaId: String? = null,
        mediaKind: String? = null,
        material: String? = null,
    ): String {
        val j = JSONObject()
            .put("to", peerUsername.lowercase())
            .put("kind", kindWire)
            .put("text", text)
            .put("syncOf", syncOf)
            .put("ts", System.currentTimeMillis())
        mediaId?.let { j.put("media_id", it) }
        mediaKind?.let { j.put("media_kind", it) }
        material?.let { j.put("material", it) }
        return j.toString()
    }

    fun parseSyncPayload(plain: String): SyncPayload? = runCatching {
        val j = JSONObject(plain)
        val to = j.optString("to").takeIf { it.isNotBlank() } ?: return null
        SyncPayload(
            to = to.lowercase(),
            kind = j.optString("kind").ifBlank { "message" },
            text = j.optString("text").takeIf { it != "null" } ?: "",
            syncOf = j.optString("syncOf"),
            ts = j.optLong("ts", System.currentTimeMillis()),
            mediaId = j.optString("media_id").takeIf { it.isNotBlank() },
            mediaKind = j.optString("media_kind").takeIf { it.isNotBlank() },
            material = j.optString("material").takeIf { it.isNotBlank() },
        )
    }.getOrNull()

    private suspend fun loadPeerCache() {
        if (peerKeys.isNotEmpty()) return
        val raw = prefs.getString("flutter.e2ee_peer_keys_v1", null) ?: return
        runCatching {
            val j = JSONObject(raw)
            for (name in j.keys()) {
                val value = j.optJSONObject(name) ?: continue
                val key = value.optString("key")
                if (key.isNotBlank()) peerKeys[name.lowercase()] = PeerKey(key, value.optLong("at"))
            }
        }
    }

    private fun savePeerCache() {
        val j = JSONObject()
        peerKeys.forEach { (name, value) -> j.put(name, JSONObject().put("key", value.key).put("at", value.fetchedAt)) }
        prefs.edit().putString("flutter.e2ee_peer_keys_v1", j.toString()).apply()
    }

    suspend fun peerPublicKey(username: String, force: Boolean = false): String? {
        val peer = username.lowercase()
        if (peer.isBlank()) return null
        loadPeerCache()
        val cached = peerKeys[peer]
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAt < 24 * 60 * 60 * 1000L) return cached.key
        val lock = peerFetchLocks.computeIfAbsent(peer) { Mutex() }
        return lock.withLock {
            val token = tokenProvider() ?: return@withLock cached?.key
            val fresh = runCatching { api.fetchIdentityKey(token, peer) }.getOrNull()
            if (!fresh.isNullOrBlank()) {
                peerKeys[peer] = PeerKey(fresh, System.currentTimeMillis())
                savePeerCache()
                states.remove(peer)
                // The peer's identity key changed (reinstall or
                // new phone): the saved ratchet session was
                // built on the old key and can neither encrypt
                // for nor decrypt from the new one. Drop it so
                // the next message starts a fresh session
                // instead of failing forever.
                if (cached != null && cached.key != fresh) {
                    secure.edit().remove("e2ee_ratchet_v2_$peer").apply()
                }
                fresh
            } else cached?.key
        }
    }

    private suspend fun sharedKey(peer: String, peerKeyB64: String): ByteArray? {
        val priv = ownPriv ?: return null
        val remote = runCatching { Base64.decode(peerKeyB64, Base64.DEFAULT) }.getOrNull() ?: return null
        if (remote.size != 32) return null
        return runCatching {
            val shared = x25519(priv, remote)
            hkdf(shared, salt = null, info = "tabut-e2ee-v1".toByteArray(), length = 32)
        }.getOrNull()
    }

    suspend fun encryptFor(peerUsername: String, plaintext: String, replyTo: String? = null): EncryptedText? {
        if (plaintext.isEmpty()) return null
        val peer = peerUsername.lowercase()
        if (peer.isBlank() || !ensureOwnKey() || !ownUploaded) return null
        val peerKey = peerPublicKey(peer) ?: return null
        return encryptInternal(peer, null, peerKey, plaintext, replyTo)
    }

    /** Seals one message for ONE device of a peer (multi-device):
     * the same X3DH + ratchet machinery, keyed per
     * (peer username, device id) with that device's identity
     * key and prekey bundle. Null means "cannot encrypt for
     * this device" — callers must not fall back to plaintext. */
    suspend fun encryptForDevice(
        peerUsername: String,
        deviceId: String,
        devicePubB64: String,
        plaintext: String,
        replyTo: String? = null,
    ): EncryptedText? {
        if (plaintext.isEmpty() || deviceId.isBlank()) return null
        val peer = peerUsername.lowercase()
        if (peer.isBlank() || !ensureOwnKey() || !deviceReady) return null
        if (runCatching { Base64.decode(devicePubB64, Base64.DEFAULT) }.getOrNull()?.size != 32) return null
        return encryptInternal(peer, deviceId, devicePubB64, plaintext, replyTo)
    }

    /** Encrypts for one peer device, recovering once from a
     * stale device list or damaged ratchet state. */
    suspend fun encryptForDeviceWithRecovery(
        peerUsername: String,
        deviceId: String,
        plaintext: String,
        replyTo: String? = null,
    ): EncryptedText? {
        val peer = peerUsername.lowercase()
        val device = peerDevices(peer).firstOrNull { it.deviceId == deviceId } ?: return null
        encryptForDevice(peer, deviceId, device.publicKey, plaintext, replyTo)?.let { return it }
        val fresh = peerDevices(peer, force = true).firstOrNull { it.deviceId == deviceId } ?: return null
        encryptForDevice(peer, deviceId, fresh.publicKey, plaintext, replyTo)?.let { return it }
        resetPeerRatchet(peer, deviceId)
        return encryptForDevice(peer, deviceId, fresh.publicKey, plaintext, replyTo)
    }

    private suspend fun encryptInternal(
        peer: String,
        deviceId: String?,
        peerKeyB64: String,
        plaintext: String,
        replyTo: String?,
    ): EncryptedText? {
        val staticKey = sharedKey(peer, peerKeyB64) ?: return null
        val key = stateKey(peer, deviceId)
        return withPeerLock(key) {
            runCatching {
                val state = ratchetState(key, peer, staticKey, peerKeyB64, forSend = true, deviceId)
                val step = ratchetSendStep(state, Base64.decode(peerKeyB64, Base64.DEFAULT))
                val encrypted = aesGcmEncrypt(plaintext.toByteArray(Charsets.UTF_8), step.key)
                saveState(key, state)
                val wireReply = replyTo?.takeIf { it.isNotEmpty() }?.let {
                    runCatching { encryptStringLocked(peer, deviceId, peerKeyB64, it) }.getOrNull()
                }
                EncryptedText(pack(encrypted, state.myDhPub, step.counter, step.spkId, step.opkId), wireReply)
            }.getOrNull()
        }
    }

    /** Caller must hold the peer lock (used for reply quotes inside an existing ratchet operation). */
    private suspend fun encryptStringLocked(peer: String, deviceId: String?, peerKeyB64: String, plaintext: String): String? {
        val staticKey = sharedKey(peer, peerKeyB64) ?: return null
        val key = stateKey(peer, deviceId)
        val state = ratchetState(key, peer, staticKey, peerKeyB64, forSend = true, deviceId)
        val step = ratchetSendStep(state, Base64.decode(peerKeyB64, Base64.DEFAULT))
        val encrypted = aesGcmEncrypt(plaintext.toByteArray(Charsets.UTF_8), step.key)
        saveState(key, state)
        return pack(encrypted, state.myDhPub, step.counter, step.spkId, step.opkId)
    }

    suspend fun decryptText(sender: String, wire: String): String = withContext(Dispatchers.IO) {
        val peer = sender.lowercase()
        if (peer.isBlank()) throw IllegalArgumentException("e2ee: no sender")
        if (!ensureOwnKey()) throw IllegalArgumentException("e2ee: no own key")
        if (wire.startsWith("e2ee1.")) {
            // Static-key envelope: try the sender's legacy
            // identity first (old clients), then each of the
            // sender's device identities.
            var lastErr: Exception? = null
            val identities = mutableListOf<String>()
            peerPublicKey(peer)?.let { identities += it }
            peerDevices(peer).forEach { identities += it.publicKey }
            for (identity in identities.distinct()) {
                try {
                    return@withContext decryptV1WithKey(identity, wire)
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            peerPublicKey(peer, force = true)?.let { fresh ->
                try {
                    return@withContext decryptV1WithKey(fresh, wire)
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            throw lastErr ?: IllegalArgumentException("e2ee1: could not decrypt")
        }
        // Ratchet envelope. Delivered frames carry no sender
        // device id, so trial-decrypt across the sender's
        // identities (legacy + each approved device) and
        // commit only the attempt whose AES check passes —
        // each attempt works on a copy, exactly like the
        // single-session path always did.
        suspend fun trial(force: Boolean): String {
            var lastErr: Exception? = null
            for ((deviceId, identity) in decryptCandidates(peer, force)) {
                try {
                    val clear = decryptRatchet(peer, deviceId, identity, wire)
                    setLastDevice(peer, deviceId)
                    return clear
                } catch (e: Exception) {
                    lastErr = e
                }
            }
            throw lastErr ?: IllegalArgumentException("e2ee: could not decrypt")
        }
        try {
            trial(force = false)
        } catch (e: Exception) {
            trial(force = true)
        }
    }

    /** Sender identities to trial-decrypt against, best first:
     * the device that last decrypted for this sender, then
     * identities with an existing session, then the rest. */
    private suspend fun decryptCandidates(peer: String, force: Boolean): List<Pair<String?, String>> {
        val candidates = mutableListOf<Pair<String?, String>>()
        peerDevices(peer, force).forEach { candidates += it.deviceId to it.publicKey }
        peerPublicKey(peer, force)?.let { candidates += null to it }
        val last = getLastDevice(peer)
        return candidates.distinct().sortedWith(
            compareBy(
                { if (it.first == last) 0 else 1 },
                { if (stateFor(stateKey(peer, it.first)) != null) 0 else 1 },
            ),
        )
    }

    private fun getLastDevice(peer: String): String? {
        val raw = prefs.getString("e2ee_last_device_v1_" + peer, null) ?: return null
        return raw.takeIf { it.isNotEmpty() }
    }

    private fun setLastDevice(peer: String, deviceId: String?) {
        prefs.edit().putString("e2ee_last_device_v1_" + peer, deviceId.orEmpty()).apply()
    }

    private fun stateKey(peer: String, deviceId: String?): String =
        if (deviceId.isNullOrBlank()) peer else peer + ":" + deviceId

    private fun stateFor(key: String): RatchetState? =
        states[key] ?: secure.getString("e2ee_ratchet_v2_" + key, null)?.let { raw ->
            runCatching { RatchetState.fromJson(raw) }.getOrNull()
        }

    private suspend fun decryptV1WithKey(senderIdentityB64: String, wire: String): String {
        val parts = wire.removePrefix("e2ee1.").split('.')
        if (parts.size != 3) throw IllegalArgumentException("e2ee1: bad envelope")
        val key = sharedKey("", senderIdentityB64) ?: throw IllegalArgumentException("e2ee: no shared key")
        val nonce = b64urlDecode(parts[0]); val ct = b64urlDecode(parts[1]); val tag = b64urlDecode(parts[2])
        return String(aesGcmDecrypt(ct, nonce, tag, key), Charsets.UTF_8)
    }

    private suspend fun decryptRatchet(peer: String, deviceId: String?, senderIdentityB64: String, wire: String): String {
        val isV3 = wire.startsWith("e2ee3.")
        val prefix = if (isV3) "e2ee3." else "e2ee2."
        val parts = wire.removePrefix(prefix).split('.')
        if (parts.size != if (isV3) 7 else 5) throw IllegalArgumentException("e2ee: bad envelope")
        val spkId = if (isV3) parts[0].toIntOrNull() ?: throw IllegalArgumentException("bad spk") else 0
        val opkId = if (isV3) parts[1].toIntOrNull() ?: throw IllegalArgumentException("bad opk") else 0
        // Slot routing by one-time-prekey range: an init wire
        // sealed against my DEVICE bundle carries a device
        // OPK id (> DEVICE_OPK_BASE), one sealed against my
        // legacy bundle a legacy id. A phone's legacy and
        // device identity keys are the same key, so without
        // this guard a trial on the wrong slot can decrypt an
        // init wire and commit its session there — clobbering
        // that slot's real session and consuming the OPK, so
        // the correct slot then fails until a resend heals it.
        if (isV3 && opkId != 0) {
            val deviceRange = opkId > DEVICE_OPK_BASE
            if (deviceRange && deviceId == null) {
                throw IllegalArgumentException("e2ee: device-bundle init on legacy slot")
            }
            if (!deviceRange && deviceId != null) {
                throw IllegalArgumentException("e2ee: legacy-bundle init on device slot")
            }
        }
        val senderDh = b64urlDecode(parts[if (isV3) 2 else 0])
        val counter = parts[if (isV3) 3 else 1].toIntOrNull()?.takeIf { it >= 0 } ?: throw IllegalArgumentException("bad counter")
        val nonce = b64urlDecode(parts[if (isV3) 4 else 2])
        val ct = b64urlDecode(parts[if (isV3) 5 else 3])
        val tag = b64urlDecode(parts[if (isV3) 6 else 4])
        val peerKey = senderIdentityB64
        val staticKey = sharedKey(peer, peerKey) ?: throw IllegalArgumentException("e2ee: no shared key")
        val key = stateKey(peer, deviceId)
        var x3dhRoot: ByteArray? = null
        var x3dhDh3: ByteArray? = null
        if (isV3) {
            // A redelivered init frame (ack lost when the
            // phone was killed) names an already-consumed
            // one-time prekey. That must not throw before
            // the current/retired sessions get their trial:
            // the session that first read it can still read
            // its neighbours, and a readable stored copy
            // makes the duplicate a no-op upstream.
            runCatching {
                x3dhReceiverSecret(Base64.decode(peerKey, Base64.DEFAULT), senderDh, spkId, opkId)
            }.getOrNull()?.let { result ->
                x3dhRoot = hkdf(result.first, null, "tabut-ratchet-root-v2".toByteArray(), 32)
                x3dhDh3 = result.second
            }
        }
        return withPeerLock(key) {
            // Transactional decrypt: work on a copy and commit
            // only after the AES check passes. Mutating the live
            // state first meant one failed decrypt (stale key,
            // desync) advanced the chain and burned skipped
            // keys, so the retry — and later messages — failed
            // too, permanently.
            val committed = ratchetState(key, peer, staticKey, peerKey, forSend = false, deviceId)
            // Simultaneous X3DH initiation: both sides sent a
            // first message before receiving the other's, so
            // each built a session on a different root and
            // neither can read the other — forever. One side
            // must win: the lexicographically smaller
            // username is the initiator. The loser abandons
            // its own initiation and adopts the winner's
            // session (its earlier messages heal through the
            // resend flow); the winner refuses the loser's
            // initiation so it never adopts the wrong root.
            val ownInitUnacked = committed.sendChain != null &&
                committed.recvChain == null && committed.peerDhPub == null
            if (isV3 && ownInitUnacked) {
                val me = usernameProvider()?.lowercase().orEmpty()
                if (me.isNotEmpty()) {
                    if (me < peer) {
                        throw IllegalArgumentException("e2ee: simultaneous initiation — this side is the initiator, peer must resend")
                    }
                    val adopted = RatchetState(
                        root = hkdf(staticKey, null, "tabut-ratchet-root-v2".toByteArray(), 32),
                        myDhPriv = ownPriv!!,
                        myDhPub = ownPub!!,
                    )
                    val adoptedClear = attemptRatchetDecrypt(adopted, senderDh, counter, nonce, ct, tag, isV3, x3dhRoot, x3dhDh3)
                    archiveState(key, committed)
                    saveState(key, adopted)
                    if (opkId != 0) consumeOwnOneTimePrekey(opkId)
                    return@withPeerLock adoptedClear
                }
            }
            val working = committed.copy(
                skipped = committed.skipped.toMutableMap(),
                prevSkipped = committed.prevSkipped.toMutableMap(),
            )
            val clear = runCatching {
                attemptRatchetDecrypt(working, senderDh, counter, nonce, ct, tag, isV3, x3dhRoot, x3dhDh3)
            }.getOrElse { _ ->
                // A retired session may still read this frame:
                // it was queued before a reset / re-root, which
                // is exactly the burst a killed Go phone gets
                // on reconnect. Reading it must not disturb
                // the current session.
                for ((index, retired) in retiredStates(key).withIndex()) {
                    val trial = RatchetState.fromJson(retired.toJson().toString())
                    val retiredClear = runCatching {
                        attemptRatchetDecrypt(trial, senderDh, counter, nonce, ct, tag, isV3, x3dhRoot, x3dhDh3)
                    }.getOrNull()
                    if (retiredClear != null) {
                        saveRetiredState(key, index, trial)
                        if (isV3 && opkId != 0) consumeOwnOneTimePrekey(opkId)
                        return@withPeerLock retiredClear
                    }
                }
                // The saved session cannot read this message:
                // try a fresh session derived from the static
                // key (the sender restarted theirs, e.g. after
                // a reinstall or ratchet reset). Committed only
                // if it actually decrypts.
                val fresh = RatchetState(
                    root = hkdf(staticKey, null, "tabut-ratchet-root-v2".toByteArray(), 32),
                    myDhPriv = ownPriv!!,
                    myDhPub = ownPub!!,
                )
                val freshClear = attemptRatchetDecrypt(fresh, senderDh, counter, nonce, ct, tag, isV3, x3dhRoot, x3dhDh3)
                archiveState(key, committed)
                saveState(key, fresh)
                if (isV3 && opkId != 0) consumeOwnOneTimePrekey(opkId)
                return@withPeerLock freshClear
            }
            saveState(key, working)
            if (isV3 && opkId != 0) consumeOwnOneTimePrekey(opkId)
            clear
        }
    }

    /**
     * One decrypt attempt against [state], mutating it as the
     * ratchet advances. Throws without any commit when the
     * message cannot be read; the caller decides whether the
     * mutated state is saved.
     */
    private fun attemptRatchetDecrypt(
        state: RatchetState,
        senderDh: ByteArray,
        counter: Int,
        nonce: ByteArray,
        ct: ByteArray,
        tag: ByteArray,
        isV3: Boolean,
        x3dhRoot: ByteArray?,
        x3dhDh3: ByteArray?,
    ): String {
        var chain = state.recvChain
        var chainCounter = state.recvCounter
        var skipped = state.skipped
        var isPrev = false
        var canRetryPrev = false
        when {
            state.peerDhPub?.contentEquals(senderDh) == true -> Unit
            state.prevRecvDhPub?.contentEquals(senderDh) == true -> {
                chain = state.prevRecvChain; chainCounter = state.prevRecvCounter
                skipped = state.prevSkipped; isPrev = true
            }
            else -> {
                if (state.recvChain != null) {
                    state.prevRecvChain = state.recvChain
                    state.prevRecvCounter = state.recvCounter
                    state.prevRecvDhPub = state.peerDhPub
                    state.prevSkipped = state.skipped
                }
                val pair = if (isV3 && x3dhRoot != null && x3dhDh3 != null) {
                    kdfRoot(x3dhRoot, x3dhDh3)
                } else {
                    val private = if (state.sendChain == null) ownPriv!! else state.myDhPriv
                    val shared = x25519(private, senderDh)
                    kdfRoot(state.root, shared)
                }
                state.root = pair.first
                state.recvChain = pair.second
                state.recvCounter = 0
                state.skipped = mutableMapOf()
                state.peerDhPub = senderDh
                state.needsRatchet = true
                chain = state.recvChain; chainCounter = 0; skipped = state.skipped
                canRetryPrev = !(isV3 && x3dhRoot != null && x3dhDh3 != null) &&
                    state.prevRoot != null && state.prevMyDhPriv != null
            }
        }
        fun walkAndDecrypt(): String {
            val activeChain = chain ?: throw IllegalArgumentException("e2ee: no receiving chain")
            val messageKey: ByteArray
            if (counter < chainCounter) {
                messageKey = skipped.remove(counter) ?: throw IllegalArgumentException("e2ee: key already used")
            } else {
                var working = activeChain
                var workingCounter = chainCounter
                while (workingCounter < counter) {
                    if (skipped.size >= 100) throw IllegalArgumentException("e2ee: too many skipped messages")
                    val step = chainStep(working)
                    skipped[workingCounter] = step.first
                    working = step.second
                    workingCounter++
                }
                val step = chainStep(working)
                messageKey = step.first
                if (isPrev) {
                    state.prevRecvChain = step.second; state.prevRecvCounter = counter + 1
                } else {
                    state.recvChain = step.second; state.recvCounter = counter + 1
                }
            }
            val clear = aesGcmDecrypt(ct, nonce, tag, messageKey)
            return String(clear, Charsets.UTF_8)
        }
        return try {
            walkAndDecrypt()
        } catch (e: Exception) {
            if (!canRetryPrev) throw e
            // Simultaneous ratchet: the peer derived this
            // chain against my previous public key and the
            // root from before my last send step. Derive
            // from that pair instead — the chains then
            // match and the session stays rooted.
            val pair = kdfRoot(state.prevRoot!!, x25519(state.prevMyDhPriv!!, senderDh))
            state.root = pair.first
            state.recvChain = pair.second
            state.recvCounter = 0
            state.skipped = mutableMapOf()
            state.peerDhPub = senderDh
            state.needsRatchet = true
            chain = state.recvChain; chainCounter = 0; skipped = state.skipped
            walkAndDecrypt()
        }
    }

    /**
     * Drops a peer's ratchet state so the next encrypt starts a
     * fresh session. Used only as a recovery step when encrypting
     * for that peer fails — a stale or damaged state must not
     * block the chat forever.
     */
    /**
     * True when this peer's session has a receiving chain —
     * the peer's latest initiation was adopted and read
     * successfully, so encrypting on the current state
     * produces messages the peer can read. A resend on
     * such a session must not reset it: resetting would
     * start yet another initiation and ping-pong the two
     * sides between roots forever.
     */
    fun hasEstablishedSession(peerUsername: String, deviceId: String? = null): Boolean {
        val peer = peerUsername.lowercase()
        return stateFor(stateKey(peer, deviceId))?.recvChain != null
    }

    /** True when any session with this peer (legacy or one of
     * their devices) has a receiving chain. */
    fun hasAnyEstablishedSession(peerUsername: String): Boolean {
        val peer = peerUsername.lowercase()
        if (hasEstablishedSession(peer)) return true
        return cachedPeerDevices(peer).any { hasEstablishedSession(peer, it.deviceId) }
    }

    fun resetPeerRatchet(peerUsername: String, deviceId: String? = null) {
        val peer = peerUsername.lowercase()
        val key = stateKey(peer, deviceId)
        // Archive, never just delete: frames already queued
        // on this session (a burst after the phone was
        // killed/offline) must still decrypt, or one reset
        // turns into a screen of undecryptable bubbles.
        stateFor(key)?.let { archiveState(key, it) }
        states.remove(key)
        secure.edit().remove("e2ee_ratchet_v2_" + key).commit()
    }

    /** Retired sessions for one slot, newest first (max 3).
     * Trial-decrypted when the current session cannot read
     * a frame; a success updates that retired state in
     * place and leaves the current session untouched. */
    private fun retiredStates(key: String): List<RatchetState> {
        val raw = secure.getString("e2ee_retired_v2_" + key, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                runCatching { RatchetState.fromJson(array.getString(i)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun archiveState(key: String, state: RatchetState) {
        if (state.sendChain == null && state.recvChain == null && state.peerDhPub == null) return
        val json = state.toJson().toString()
        val kept = (listOf(json) + retiredStates(key).map { it.toJson().toString() })
            .distinct().take(3)
        val array = JSONArray()
        kept.forEach { array.put(it) }
        secure.edit().putString("e2ee_retired_v2_" + key, array.toString()).commit()
    }

    private fun saveRetiredState(key: String, index: Int, state: RatchetState) {
        val all = retiredStates(key).map { it.toJson().toString() }.toMutableList()
        if (index !in all.indices) return
        all[index] = state.toJson().toString()
        val array = JSONArray()
        all.forEach { array.put(it) }
        secure.edit().putString("e2ee_retired_v2_" + key, array.toString()).commit()
    }

    /** Drops every session with this peer — legacy and all
     * device sessions. Used when no session is established
     * and a resend must start clean on every slot. */
    fun resetAllPeerRatchets(peerUsername: String) {
        val peer = peerUsername.lowercase()
        resetPeerRatchet(peer)
        cachedPeerDevices(peer).forEach { resetPeerRatchet(peer, it.deviceId) }
        states.keys.filter { it.startsWith(peer + ":") }.forEach { key ->
            stateFor(key)?.let { archiveState(key, it) }
            states.remove(key)
            secure.edit().remove("e2ee_ratchet_v2_" + key).commit()
        }
    }

    /** Encrypts for one peer, recovering once from a stale key
     * or damaged ratchet state before giving up. */
    private suspend fun encryptForWithRecovery(peer: String, plaintext: String): String? {
        encryptFor(peer, plaintext)?.text?.let { return it }
        peerPublicKey(peer, force = true)
        encryptFor(peer, plaintext)?.text?.let { return it }
        resetPeerRatchet(peer)
        return encryptFor(peer, plaintext)?.text
    }

    /**
     * Group encryption that names the member who blocks the send
     * (second value) instead of failing silently, so the UI can
     * say exactly whose key is not ready. Still fail-closed:
     * one unencryptable member blocks the whole send.
     */
    suspend fun encryptGroupDetailed(members: List<String>, text: String, replyTo: String? = null, mediaKey: String? = null): Pair<String?, String?> {
        val entries = JSONObject()
        val expected = members.distinctBy { it.lowercase() }.map { it.lowercase() }.filter { it.isNotBlank() }
        if (expected.isEmpty()) return null to null
        ensureOwnKey()
        for (member in expected) {
            val entry = JSONObject()
            // Fail closed: if any member cannot be encrypted for,
            // the whole send fails instead of silently leaving
            // that member (or everyone) with plaintext.
            if (text.isNotEmpty()) {
                val cipher = encryptForWithRecovery(member, text) ?: return null to member
                entry.put("t", cipher)
            }
            if (!replyTo.isNullOrBlank()) encryptForWithRecovery(member, replyTo)?.let { entry.put("r", it) }
            if (!mediaKey.isNullOrBlank()) {
                val wrapped = encryptForWithRecovery(member, mediaKey) ?: return null to member
                entry.put("m", wrapped)
            }
            if (entry.length() > 0) entries.put(member, entry)
            // Per-device entries (v3.13.9): the same content
            // sealed for each of the member's linked devices
            // under "member#deviceId", so their web can read
            // group messages too. A device that cannot be
            // sealed for is skipped — the member's phone still
            // reads the legacy entry above. Old app versions
            // ignore the extra keys and keep working.
            for (device in peerDevices(member)) {
                val dEntry = JSONObject()
                if (text.isNotEmpty()) {
                    encryptForDeviceWithRecovery(member, device.deviceId, text)?.text?.let { dEntry.put("t", it) }
                }
                if (!replyTo.isNullOrBlank()) {
                    encryptForDeviceWithRecovery(member, device.deviceId, replyTo)?.text?.let { dEntry.put("r", it) }
                }
                if (!mediaKey.isNullOrBlank()) {
                    encryptForDeviceWithRecovery(member, device.deviceId, mediaKey)?.text?.let { dEntry.put("m", it) }
                }
                if (dEntry.length() > 0) entries.put(member + "#" + device.deviceId, dEntry)
            }
        }
        if (entries.length() == 0) return null to null
        return ("e2eeg1." + b64url(entries.toString().toByteArray())) to null
    }

    suspend fun encryptGroup(members: List<String>, text: String, replyTo: String? = null, mediaKey: String? = null): String? =
        encryptGroupDetailed(members, text, replyTo, mediaKey).first

    /**
     * Encrypts for myself only, with a key derived from my own
     * identity key. Used so my own copies of broadcast content
     * (my stories) stay readable on my phone without ever being
     * readable by the server.
     */
    suspend fun encryptForSelf(plaintext: String): String? = runCatching {
        ensureOwnKey()
        val priv = ownPriv ?: return null
        val key = hkdf(priv, null, "tabut-self-v1".toByteArray(), 32)
        val box = aesGcmEncrypt(plaintext.toByteArray(Charsets.UTF_8), key)
        "e2ees1." + b64url(box.nonce) + "." + b64url(box.ciphertext) + "." + b64url(box.tag)
    }.getOrNull()

    suspend fun decryptForSelf(wire: String): String? = runCatching {
        ensureOwnKey()
        val priv = ownPriv ?: return null
        val parts = wire.removePrefix("e2ees1.").split(".")
        if (parts.size != 3) return null
        val key = hkdf(priv, null, "tabut-self-v1".toByteArray(), 32)
        String(aesGcmDecrypt(b64urlDecode(parts[1]), b64urlDecode(parts[0]), b64urlDecode(parts[2]), key), Charsets.UTF_8)
    }.getOrNull()

    /**
     * Group-style envelope that also carries an entry for the
     * author, encrypted to the author's own key. Stories use
     * this: every viewer in the audience gets an entry, and the
     * author can still read their own story.
     */
    suspend fun encryptGroupWithSelf(members: List<String>, myUsername: String, text: String, mediaKey: String? = null, replyTo: String? = null): Pair<String?, String?> {
        val (cipher, blockedBy) = encryptGroupDetailed(members, text, replyTo, mediaKey)
        if (cipher == null && members.isNotEmpty()) return null to blockedBy
        val entries = if (cipher != null) {
            JSONObject(String(b64urlDecode(cipher.removePrefix("e2eeg1.")), Charsets.UTF_8))
        } else JSONObject()
        val selfEntry = JSONObject()
        if (text.isNotEmpty()) encryptForSelf(text)?.let { selfEntry.put("t", it) }
        if (!replyTo.isNullOrBlank()) encryptForSelf(replyTo)?.let { selfEntry.put("r", it) }
        if (!mediaKey.isNullOrBlank()) encryptForSelf(mediaKey)?.let { selfEntry.put("m", it) }
        if (selfEntry.length() > 0) entries.put(myUsername.lowercase(), selfEntry)
        // My own other devices (v3.13.9): sealed entries so my
        // web can read my own stories/group posts. This phone
        // reads the self entry above.
        val me = myUsername.lowercase()
        val myDevice = ownDeviceId()
        for (device in peerDevices(me)) {
            if (device.deviceId == myDevice) continue
            val dEntry = JSONObject()
            if (text.isNotEmpty()) {
                encryptForDeviceWithRecovery(me, device.deviceId, text)?.text?.let { dEntry.put("t", it) }
            }
            if (!replyTo.isNullOrBlank()) {
                encryptForDeviceWithRecovery(me, device.deviceId, replyTo)?.text?.let { dEntry.put("r", it) }
            }
            if (!mediaKey.isNullOrBlank()) {
                encryptForDeviceWithRecovery(me, device.deviceId, mediaKey)?.text?.let { dEntry.put("m", it) }
            }
            if (dEntry.length() > 0) entries.put(me + "#" + device.deviceId, dEntry)
        }
        if (entries.length() == 0) return null to null
        return ("e2eeg1." + b64url(entries.toString().toByteArray())) to null
    }

    suspend fun decryptGroup(myUsername: String, sender: String, wire: String): DecryptedGroupText {
        val map = JSONObject(String(b64urlDecode(wire.removePrefix("e2eeg1.")), Charsets.UTF_8))
        val me = myUsername.lowercase()
        // Candidate entries (v3.13.9): my device entry first,
        // then the legacy entry, then any other entry sealed
        // for one of my devices. The first that decrypts wins.
        val keys = mutableListOf<String>()
        ownDeviceId()?.let { keys += me + "#" + it }
        keys += me
        val allKeys = map.keys()
        while (allKeys.hasNext()) {
            val k = allKeys.next()
            if (k.startsWith(me + "#") && k !in keys) keys += k
        }
        var lastErr: Exception? = null
        for (key in keys) {
            val entry = map.optJSONObject(key) ?: continue
            try {
                return decryptGroupEntry(sender, me, entry)
            } catch (e: Exception) {
                lastErr = e
            }
        }
        throw lastErr ?: IllegalArgumentException("e2ee group: no entry")
    }

    private suspend fun decryptGroupEntry(sender: String, me: String, entry: JSONObject): DecryptedGroupText {
        val self = sender.equals(me, true)
        suspend fun open(wire: String): String? =
            if (self) {
                // My own entries arrive two ways: e2ees1 self
                // entries sealed on this phone, and ratchet
                // entries sealed by my web for this phone.
                decryptForSelf(wire) ?: runCatching { decryptText(sender, wire) }.getOrNull()
            } else {
                runCatching { decryptText(sender, wire) }.getOrNull()
            }
        val tWire = entry.optString("t").takeIf { it.isNotEmpty() }
        val mWire = entry.optString("m").takeIf { it.isNotEmpty() }
        val text = tWire?.let { open(it) }
        val media = mWire?.let { open(it) }
        if (tWire != null && text == null) throw IllegalArgumentException("e2ee group: entry did not decrypt")
        if (mWire != null && media == null) throw IllegalArgumentException("e2ee group: media entry did not decrypt")
        val reply = entry.optString("r").takeIf { it.isNotEmpty() }?.let { open(it) }
        return DecryptedGroupText(text.orEmpty(), reply, media)
    }

    /** Small secure key-value access for photo keys (avatar and
     * group photo materials live beside the ratchet state). */
    fun putSecure(key: String, value: String) { secure.edit().putString(key, value).apply() }
    fun getSecure(key: String): String? = secure.getString(key, null)
    fun removeSecure(key: String) { secure.edit().remove(key).apply() }

    private suspend fun ratchetState(key: String, peer: String, staticKey: ByteArray, peerKeyB64: String, forSend: Boolean, deviceId: String?): RatchetState {
        val existing = states[key] ?: secure.getString("e2ee_ratchet_v2_" + key, null)?.let { raw ->
            runCatching { RatchetState.fromJson(raw) }.getOrNull()?.also { states[key] = it }
        }
        if (existing != null) {
            // A state with neither chain established and no
            // peer DH yet is not a session — it is the
            // leftover of a decrypt attempt that never
            // succeeded. Sending on its static root makes
            // messages the peer can never read (their side
            // derives a different root), so a send replaces
            // it with a real X3DH initiation.
            val unestablished = existing.sendChain == null && existing.recvChain == null &&
                existing.peerDhPub == null && existing.x3dhSpkPub == null
            if (forSend && unestablished) {
                val x3dh = tryX3dhInit(peer, peerKeyB64, deviceId)
                if (x3dh != null) {
                    existing.root = x3dh.root
                    existing.myDhPriv = x3dh.priv
                    existing.myDhPub = x3dh.pub
                    existing.x3dhSpkPub = x3dh.spkPub
                    existing.x3dhSpkId = x3dh.spkId
                    existing.x3dhOpkId = x3dh.opkId
                }
            }
            return existing
        }
        var root: ByteArray
        var dhPriv: ByteArray
        var dhPub: ByteArray
        var x3dhSpkPub: ByteArray? = null
        var x3dhSpkId = 0
        var x3dhOpkId = 0
        val x3dh = if (forSend) tryX3dhInit(peer, peerKeyB64, deviceId) else null
        if (x3dh != null) {
            root = x3dh.root; dhPriv = x3dh.priv; dhPub = x3dh.pub
            x3dhSpkPub = x3dh.spkPub; x3dhSpkId = x3dh.spkId; x3dhOpkId = x3dh.opkId
        } else {
            root = hkdf(staticKey, null, "tabut-ratchet-root-v2".toByteArray(), 32)
            dhPriv = randomBytes(32); dhPub = publicFromPrivate(dhPriv)
        }
        val created = RatchetState(root, dhPriv, dhPub, x3dhSpkPub = x3dhSpkPub, x3dhSpkId = x3dhSpkId, x3dhOpkId = x3dhOpkId)
        // A receive-side state is only real once a decrypt
        // succeeds (decryptRatchet saves it then). Caching
        // or persisting it here would leave a poisoned
        // static-root state behind every failed first
        // decrypt, and the next send would build on it.
        if (forSend) {
            states[key] = created
            saveState(key, created)
        }
        return created
    }

    private suspend fun ratchetSendStep(state: RatchetState, peerStaticPub: ByteArray): RatchetStep {
        var spkId = 0; var opkId = 0
        if (state.needsRatchet || state.sendChain == null) {
            if (state.x3dhSpkPub != null) {
                val shared = x25519(state.myDhPriv, state.x3dhSpkPub!!)
                val pair = kdfRoot(state.root, shared)
                state.root = pair.first; state.sendChain = pair.second; state.sendCounter = 0; state.needsRatchet = false
                spkId = state.x3dhSpkId; opkId = state.x3dhOpkId
                state.x3dhSpkPub = null; state.x3dhSpkId = 0; state.x3dhOpkId = 0
            } else {
                val partner = state.peerDhPub ?: peerStaticPub
                val fresh = randomBytes(32)
                val shared = x25519(fresh, partner)
                val pair = kdfRoot(state.root, shared)
                // Keep the pre-step root + private: a peer
                // chain created against my previous public
                // key (simultaneous ratchet) can only be
                // derived from these.
                state.prevRoot = state.root
                state.prevMyDhPriv = state.myDhPriv
                state.root = pair.first; state.sendChain = pair.second; state.sendCounter = 0; state.needsRatchet = false
                state.myDhPriv = fresh; state.myDhPub = publicFromPrivate(fresh)
            }
        }
        val step = chainStep(state.sendChain!!)
        state.sendChain = step.second
        val counter = state.sendCounter++
        return RatchetStep(step.first, counter, spkId, opkId)
    }

    private data class RatchetStep(val key: ByteArray, val counter: Int, val spkId: Int, val opkId: Int)
    private data class X3dhInit(val root: ByteArray, val priv: ByteArray, val pub: ByteArray, val spkPub: ByteArray, val spkId: Int, val opkId: Int)

    private suspend fun tryX3dhInit(peer: String, peerKeyB64: String, deviceId: String?): X3dhInit? {
        val token = tokenProvider() ?: return null
        val bundle = runCatching {
            if (deviceId == null) api.fetchPrekeyBundle(token, peer)
            else api.fetchDevicePrekeyBundle(token, deviceId)
        }.getOrNull() ?: return null
        return runCatching {
            val spkPub = Base64.decode(bundle.signedPrekey, Base64.DEFAULT)
            val ekPriv = randomBytes(32); val ekPub = publicFromPrivate(ekPriv)
            val dh = mutableListOf<ByteArray>()
            dh += x25519(ownPriv!!, spkPub)
            dh += x25519(ekPriv, Base64.decode(peerKeyB64, Base64.DEFAULT))
            dh += x25519(ekPriv, spkPub)
            bundle.oneTimePrekey?.let { dh += x25519(ekPriv, Base64.decode(it, Base64.DEFAULT)) }
            val sk = hkdf(dh.fold(byteArrayOf()) { acc, bytes -> acc + bytes }, null, "tabut-x3dh-v1".toByteArray(), 32)
            val root = hkdf(sk, null, "tabut-ratchet-root-v2".toByteArray(), 32)
            X3dhInit(root, ekPriv, ekPub, spkPub, bundle.signedPrekeyId, bundle.oneTimePrekeyId ?: 0)
        }.getOrNull()
    }

    private suspend fun x3dhReceiverSecret(senderIdentity: ByteArray, senderDh: ByteArray, spkId: Int, opkId: Int): Pair<ByteArray, ByteArray> {
        loadPrekeys()
        val seed = spkSeed ?: throw IllegalArgumentException("x3dh: no signed prekey")
        if (this.spkId != spkId) throw IllegalArgumentException("x3dh: unknown signed prekey")
        val spkPriv = seed
        val dh1 = x25519(spkPriv, senderIdentity)
        val dh2 = x25519(ownPriv!!, senderDh)
        val dh3 = x25519(spkPriv, senderDh)
        val dh = mutableListOf(dh1, dh2, dh3)
        if (opkId != 0) {
            val opk = opkSeeds[opkId] ?: throw IllegalArgumentException("x3dh: one-time prekey already used")
            dh += x25519(opk, senderDh)
        }
        val sk = hkdf(dh.fold(byteArrayOf()) { acc, bytes -> acc + bytes }, null, "tabut-x3dh-v1".toByteArray(), 32)
        return sk to dh3
    }

    private suspend fun ensurePrekeys(force: Boolean = false): Boolean {
        return prekeyMutex.withLock {
            val token = tokenProvider() ?: return@withLock false
            loadPrekeys()
            val now = System.currentTimeMillis()
            val last = prefs.getLong("flutter.e2ee_prekey_check_at_v1", 0)
            val hasSpk = spkId != 0 && spkSeed != null
            // The hourly throttle only applies once this process
            // has verified the directory on THIS server (v4.4.2):
            // a recent check against the old server said nothing
            // about a fresh database.
            if (!force && prekeysVerifiedThisProcess && hasSpk &&
                now - last < 60 * 60 * 1000L
            ) return@withLock true
            prefs.edit().putLong("flutter.e2ee_prekey_check_at_v1", now).apply()
            if (!hasSpk) {
                spkId = 1; spkSeed = randomBytes(32); opkSeeds.clear(); nextOpkId = 1
                val uploads = JSONArray()
                repeat(50) {
                    val id = nextOpkId++; val seed = randomBytes(32); opkSeeds[id] = seed
                    uploads.put(JSONObject().put("id", id).put("public_key", Base64.encodeToString(publicFromPrivate(seed), Base64.NO_WRAP)))
                }
                savePrekeys()
                val spk = JSONObject().put("id", spkId).put("public_key", Base64.encodeToString(publicFromPrivate(spkSeed!!), Base64.NO_WRAP))
                val ok = runCatching {
                    api.uploadPrekeys(token, spk, (0 until uploads.length()).map { uploads.getJSONObject(it) })
                }.isSuccess
                if (ok) prekeysVerifiedThisProcess = true
                return@withLock ok
            }
            val mine = api.myPrekeys(token) ?: return@withLock false
            val spkPub = Base64.encodeToString(publicFromPrivate(spkSeed!!), Base64.NO_WRAP)
            val signedOk = mine.signedPrekeyId == spkId && mine.signedPrekey == spkPub
            if (signedOk && mine.onetimeCount >= 10) {
                prekeysVerifiedThisProcess = true
                return@withLock true
            }
            // Signed prekey missing/mismatched on this server, or
            // the one-time pool is low. Always upload the signed
            // prekey with the batch (v4.4.2): the old top-up sent
            // one-time keys only, so a fresh database that held
            // no signed prekey kept answering bundle fetches with
            // 404 no matter how often the top-up ran.
            val need = if (signedOk) (50 - mine.onetimeCount).coerceAtLeast(1) else 50
            val uploads = JSONArray()
            repeat(need) {
                val id = nextOpkId++; val seed = randomBytes(32); opkSeeds[id] = seed
                uploads.put(JSONObject().put("id", id).put("public_key", Base64.encodeToString(publicFromPrivate(seed), Base64.NO_WRAP)))
            }
            savePrekeys()
            val spk = JSONObject().put("id", spkId).put("public_key", spkPub)
            val ok = runCatching {
                api.uploadPrekeys(token, spk, (0 until uploads.length()).map { uploads.getJSONObject(it) })
            }.isSuccess
            if (ok) prekeysVerifiedThisProcess = true
            ok
        }
    }

    private fun loadPrekeys() {
        if (prekeysLoaded) return
        prekeysLoaded = true
        runCatching {
            val raw = secure.getString("e2ee_prekeys_v1", null) ?: return
            val j = JSONObject(raw)
            spkId = j.optInt("spkId", 0)
            spkSeed = j.optString("spkSeed").takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
            nextOpkId = j.optInt("nextOpkId", 1)
            nextDeviceOpkId = j.optInt("nextDeviceOpkId", DEVICE_OPK_BASE + 1)
            j.optJSONObject("opks")?.let { opks -> for (key in opks.keys()) opkSeeds[key.toInt()] = Base64.decode(opks.getString(key), Base64.DEFAULT) }
        }
    }

    private fun savePrekeys() {
        val opks = JSONObject()
        opkSeeds.forEach { (id, seed) -> opks.put(id.toString(), Base64.encodeToString(seed, Base64.NO_WRAP)) }
        val j = JSONObject().put("spkId", spkId).put("spkSeed", spkSeed?.let { Base64.encodeToString(it, Base64.NO_WRAP) })
            .put("nextOpkId", nextOpkId).put("nextDeviceOpkId", nextDeviceOpkId).put("opks", opks)
        secure.edit().putString("e2ee_prekeys_v1", j.toString()).commit()
    }

    private suspend fun consumeOwnOneTimePrekey(opkId: Int) {
        loadPrekeys()
        if (!opkSeeds.containsKey(opkId)) return
        opkSeeds.remove(opkId)
        savePrekeys()
        val now = System.currentTimeMillis()
        if (opkId >= DEVICE_OPK_BASE) {
            // A device one-time key was spent: top the device
            // pool up (throttled, like the legacy pool).
            if (now - prefs.getLong("e2ee_device_prekey_topup_at_v1", 0) >= 10 * 60 * 1000L) {
                prefs.edit().putLong("e2ee_device_prekey_topup_at_v1", now).apply()
                ensureDevicePrekeys(force = true)
            }
            return
        }
        if (now - prefs.getLong("flutter.e2ee_prekey_topup_at_v1", 0) >= 10 * 60 * 1000L) {
            prefs.edit().putLong("flutter.e2ee_prekey_topup_at_v1", now).apply()
            ensurePrekeys(force = true)
        }
    }

    private fun saveState(key: String, state: RatchetState) {
        states[key] = state
        secure.edit().putString("e2ee_ratchet_v2_" + key, state.toJson().toString()).commit()
    }

    private suspend fun <T> withPeerLock(key: String, block: suspend () -> T): T =
        peerLocks.computeIfAbsent(key) { Mutex() }.withLock { block() }

    private fun chainStep(chain: ByteArray): Pair<ByteArray, ByteArray> =
        hmac(chain, byteArrayOf(1)) to hmac(chain, byteArrayOf(2))

    private fun kdfRoot(oldRoot: ByteArray, dh: ByteArray): Pair<ByteArray, ByteArray> {
        val out = hkdf(dh, oldRoot, "tabut-ratchet-v2".toByteArray(), 64)
        return out.copyOfRange(0, 32) to out.copyOfRange(32, 64)
    }

    private fun x25519(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        val agreement = X25519Agreement()
        agreement.init(X25519PrivateKeyParameters(privateKey, 0))
        val secret = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(X25519PublicKeyParameters(publicKey, 0), secret, 0)
        return secret
    }

    private fun publicFromPrivate(privateKey: ByteArray): ByteArray =
        X25519PrivateKeyParameters(privateKey, 0).generatePublicKey().encoded

    private fun hkdf(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val effectiveSalt = if (salt == null || salt.isEmpty()) ByteArray(32) else salt
        mac.init(SecretKeySpec(effectiveSalt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        var previous = ByteArray(0)
        val output = ByteArrayOutputStream()
        var counter = 1
        while (output.size() < length) {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(previous); mac.update(info); mac.update(counter.toByte())
            previous = mac.doFinal()
            output.write(previous)
            counter++
        }
        return output.toByteArray().copyOf(length)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    private data class AesBox(val ciphertext: ByteArray, val nonce: ByteArray, val tag: ByteArray)

    private fun aesGcmEncrypt(plain: ByteArray, key: ByteArray, nonce: ByteArray = randomBytes(12)): AesBox {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        val out = cipher.doFinal(plain)
        return AesBox(out.copyOfRange(0, out.size - 16), nonce, out.copyOfRange(out.size - 16, out.size))
    }

    private fun aesGcmDecrypt(ciphertext: ByteArray, nonce: ByteArray, tag: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        return cipher.doFinal(ciphertext + tag)
    }

    private fun pack(box: AesBox, dhPub: ByteArray, counter: Int, spkId: Int, opkId: Int): String {
        val prefix = if (spkId != 0) "e2ee3.$spkId.$opkId." else "e2ee2."
        return prefix + b64url(dhPub) + ".$counter." + b64url(box.nonce) + "." + b64url(box.ciphertext) + "." + b64url(box.tag)
    }

    /**
     * The wrapped media material carries the file's name, voice
     * length and waveform inside the encrypted key envelope, so
     * none of that metadata travels readable either — the server
     * only ever sees ciphertext bytes and a media kind.
     */
    fun generateMediaKeyMaterial(fileName: String = "", durationSec: Int = 0, waveform: List<Double> = emptyList()): String {
        val key = Base64.encodeToString(randomBytes(32), Base64.NO_WRAP)
        val nonce = Base64.encodeToString(randomBytes(12), Base64.NO_WRAP)
        val json = JSONObject().put("k", key).put("n", nonce)
        if (fileName.isNotBlank()) json.put("f", fileName)
        if (durationSec > 0) json.put("d", durationSec)
        if (waveform.isNotEmpty()) json.put("w", waveform.joinToString("") { ((it.coerceIn(0.0, 1.0) * 9).toInt()).toString() })
        return b64url(json.toString().toByteArray())
    }

    data class MediaMaterialExtras(val fileName: String, val durationSec: Int, val waveform: List<Double>)

    /** File metadata recovered from a decrypted media material.
     * Older materials without the extra fields yield blanks. */
    fun mediaMaterialExtras(material: String): MediaMaterialExtras = runCatching {
        val j = JSONObject(String(b64urlDecode(material), Charsets.UTF_8))
        MediaMaterialExtras(
            fileName = j.optString("f"),
            durationSec = j.optInt("d", 0),
            waveform = j.optString("w").map { c -> (c.digitToIntOrNull() ?: 0) / 9.0 },
        )
    }.getOrDefault(MediaMaterialExtras("", 0, emptyList()))

    fun encryptMediaBytes(bytes: ByteArray, material: String): ByteArray {
        val parsed = parseMediaMaterial(material)
        val box = aesGcmEncrypt(bytes, parsed.first, parsed.second)
        return box.nonce + box.ciphertext + box.tag
    }

    fun decryptMediaBytes(bytes: ByteArray, material: String): ByteArray {
        if (bytes.size < 28) throw IllegalArgumentException("e2ee media: file too short")
        val parsed = parseMediaMaterial(material)
        return aesGcmDecrypt(
            bytes.copyOfRange(12, bytes.size - 16),
            bytes.copyOfRange(0, 12),
            bytes.copyOfRange(bytes.size - 16, bytes.size),
            parsed.first,
        )
    }

    private fun parseMediaMaterial(material: String): Pair<ByteArray, ByteArray> {
        val j = JSONObject(String(b64urlDecode(material), Charsets.UTF_8))
        val key = Base64.decode(j.getString("k"), Base64.DEFAULT)
        val nonce = Base64.decode(j.getString("n"), Base64.DEFAULT)
        if (key.size != 32 || nonce.size != 12) throw IllegalArgumentException("e2ee media: bad key")
        return key to nonce
    }

    private fun randomBytes(count: Int) = ByteArray(count).also { random.nextBytes(it) }
    private fun b64url(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    private fun b64urlDecode(value: String) = Base64.decode(value, Base64.URL_SAFE or Base64.NO_PADDING)
}

private fun b64(bytes: ByteArray?): String? = bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
private fun b64n(bytes: ByteArray?): String? = bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
private fun unb64(value: String?): ByteArray? = value?.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
private fun unb64n(value: String?): ByteArray? = value?.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
private fun skippedJson(map: Map<Int, ByteArray>): JSONObject = JSONObject().apply { map.forEach { (k, v) -> put(k.toString(), b64(v)) } }
