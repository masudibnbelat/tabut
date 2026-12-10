package com.example.app.data.remote

import android.util.Base64
import com.example.app.data.model.AuthResult
import com.example.app.data.model.Presence
import com.example.app.data.model.PrekeyBundle
import com.example.app.data.model.PublicProfile
import com.example.app.data.model.ServerDevice
import com.example.app.data.model.LiveKitToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

class ApiException(message: String, val statusCode: Int = 0) : Exception(message)

object ApiConfig {
    // Set at build time from gradle (-PSERVER_BASE_URL=..., see
    // app/build.gradle.kts) instead of editing this file — defaults
    // to the previous hardcoded values if nothing is passed.
    val BASE_URL: String = com.example.app.BuildConfig.SERVER_BASE_URL
    val WS_URL: String = com.example.app.BuildConfig.SERVER_WS_URL
    const val LONG_TIMEOUT_SECONDS = 60L
    const val SHORT_TIMEOUT_SECONDS = 20L

    fun websocketUrl(token: String, deviceId: String? = null): String =
        if (deviceId.isNullOrBlank()) "$WS_URL?token=$token"
        else "$WS_URL?token=$token&device_id=${android.net.Uri.encode(deviceId)}"
}

class ApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun placeholderPublicKey(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    suspend fun health(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url("${ApiConfig.BASE_URL}/health").get().build()
            client.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun userForm(username: String, password: String): AuthResult = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("username", username.trim())
            .put("password", password)
            .put("public_key", placeholderPublicKey())
        val data = post("/auth/user-form", body, token = null)
        AuthResult(
            created = data.optBoolean("created", false),
            userId = data.getString("user_id"),
            username = data.getString("username"),
            token = data.getString("token"),
            expiresAt = data.optLong("expires_at", 0L),
            recoveryPending = data.optBoolean("recovery_pending", false),
        )
    }

    suspend fun login(username: String, password: String): AuthResult = withContext(Dispatchers.IO) {
        val body = JSONObject().put("username", username.trim()).put("password", password)
        val data = post("/login", body, token = null)
        AuthResult(
            userId = data.getString("user_id"),
            username = data.getString("username"),
            token = data.getString("token"),
            expiresAt = data.optLong("expires_at", 0L),
            recoveryPending = data.optBoolean("recovery_pending", false),
        )
    }

    suspend fun userExists(username: String): Boolean = withContext(Dispatchers.IO) {
        get("/users/${android.net.Uri.encode(username)}/exists").optBoolean("exists", false)
    }

    suspend fun profile(username: String): PublicProfile = withContext(Dispatchers.IO) {
        val data = get("/users/${android.net.Uri.encode(username)}/profile")
        PublicProfile(
            username = data.optString("username", username),
            displayName = data.optString("display_name").takeIf { it.isNotBlank() && it != "null" },
            hasAvatar = data.optBoolean("has_avatar", false),
        )
    }

    suspend fun presence(username: String): Presence = withContext(Dispatchers.IO) {
        val data = get("/users/${android.net.Uri.encode(username)}/presence")
        Presence(
            username = data.optString("username", username),
            online = data.optBoolean("online", false),
            lastSeenAt = if (data.isNull("last_seen_at")) null else data.optLong("last_seen_at"),
        )
    }

    suspend fun setRecoveryWords(token: String, words: String, password: String): Unit = withContext(Dispatchers.IO) {
        post(
            "/recovery/secret/set",
            JSONObject().put("recovery_words", words).put("password", password),
            token,
        )
        Unit
    }

    suspend fun recoverWithWords(username: String, words: String, newPassword: String): JSONObject =
        withContext(Dispatchers.IO) {
            post(
                "/recovery/secret/confirm",
                JSONObject()
                    .put("username", username)
                    .put("recovery_words", words)
                    .put("new_password", newPassword),
                token = null,
            )
        }

    suspend fun uploadIdentityKey(token: String, publicKey: String): Unit = withContext(Dispatchers.IO) {
        post("/keys", JSONObject().put("public_key", publicKey), token)
        Unit
    }

    suspend fun fetchIdentityKey(token: String, username: String): String? = withContext(Dispatchers.IO) {
        try {
            val data = get("/keys/${android.net.Uri.encode(username.lowercase())}", token)
            data.optString("public_key").takeIf { it.isNotBlank() }
        } catch (e: ApiException) {
            if (e.statusCode == 404) null else throw e
        }
    }

    suspend fun uploadPrekeys(
        token: String,
        signedPrekey: JSONObject?,
        oneTimePrekeys: List<JSONObject>,
    ): Int = withContext(Dispatchers.IO) {
        val body = JSONObject().put("one_time_prekeys", JSONArray(oneTimePrekeys))
        if (signedPrekey != null) body.put("signed_prekey", signedPrekey)
        post("/prekeys", body, token).optInt("onetime_count", 0)
    }

    suspend fun myPrekeys(token: String): Int? = withContext(Dispatchers.IO) {
        try {
            get("/prekeys/me", token).optInt("onetime_count", 0)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchPrekeyBundle(token: String, username: String): PrekeyBundle? = withContext(Dispatchers.IO) {
        try {
            val data = get("/prekeys/${android.net.Uri.encode(username.lowercase())}", token)
            val spk = data.optJSONObject("signed_prekey") ?: return@withContext null
            val spkKey = spk.optString("public_key").takeIf { it.isNotBlank() } ?: return@withContext null
            val opk = data.optJSONObject("one_time_prekey")
            PrekeyBundle(
                signedPrekeyId = spk.optInt("id", 0),
                signedPrekey = spkKey,
                oneTimePrekeyId = opk?.optInt("id"),
                oneTimePrekey = opk?.optString("public_key")?.takeIf { it.isNotBlank() },
                onetimeRemaining = data.optInt("onetime_remaining", 0),
            )
        } catch (e: ApiException) {
            if (e.statusCode == 404) null else throw e
        }
    }

    // ---- Multi-device (server 1.5.0) -------------------------------------
    // The phone registers itself as a device (same identity key
    // as the legacy slot) and approves the web's device after
    // the QR scan. Senders seal one envelope per device.

    suspend fun registerDevice(
        token: String,
        deviceId: String,
        name: String,
        platform: String,
        publicKey: String,
    ): JSONObject = withContext(Dispatchers.IO) {
        post(
            "/devices/register",
            JSONObject()
                .put("device_id", deviceId)
                .put("name", name)
                .put("platform", platform)
                .put("public_key", publicKey),
            token,
        )
    }

    suspend fun listDevices(token: String): List<ServerDevice> = withContext(Dispatchers.IO) {
        parseDevices(get("/devices", token).optJSONArray("devices"))
    }

    suspend fun approveDevice(token: String, deviceId: String): Unit = withContext(Dispatchers.IO) {
        post("/devices/" + android.net.Uri.encode(deviceId) + "/approve", JSONObject(), token)
        Unit
    }

    /** QR-first link approval (server 1.5.4): the web landing QR
     * was drawn before login, so the one-time [code] from the QR
     * is what authorises creating + approving the device. */
    suspend fun approveLink(token: String, code: String, deviceId: String): Unit = withContext(Dispatchers.IO) {
        post(
            "/link/approve",
            JSONObject().put("code", code).put("device_id", deviceId),
            token,
        )
        Unit
    }

    suspend fun deleteDevice(token: String, deviceId: String): Unit = withContext(Dispatchers.IO) {
        delete("/devices/" + android.net.Uri.encode(deviceId), token)
        Unit
    }

    suspend fun uploadDevicePrekeys(
        token: String,
        deviceId: String,
        signedPrekey: JSONObject?,
        oneTimePrekeys: List<JSONObject>,
    ): Int = withContext(Dispatchers.IO) {
        val body = JSONObject().put("one_time_prekeys", JSONArray(oneTimePrekeys))
        if (signedPrekey != null) body.put("signed_prekey", signedPrekey)
        post("/devices/" + android.net.Uri.encode(deviceId) + "/prekeys", body, token).optInt("onetime_count", 0)
    }

    suspend fun fetchDevicePrekeyBundle(token: String, deviceId: String): PrekeyBundle? = withContext(Dispatchers.IO) {
        try {
            val data = get("/devices/" + android.net.Uri.encode(deviceId) + "/prekeys", token)
            val spk = data.optJSONObject("signed_prekey") ?: return@withContext null
            val spkKey = spk.optString("public_key").takeIf { it.isNotBlank() } ?: return@withContext null
            val opk = data.optJSONObject("one_time_prekey")
            PrekeyBundle(
                signedPrekeyId = spk.optInt("id", 0),
                signedPrekey = spkKey,
                oneTimePrekeyId = opk?.optInt("id"),
                oneTimePrekey = opk?.optString("public_key")?.takeIf { it.isNotBlank() },
                onetimeRemaining = data.optInt("onetime_remaining", 0),
            )
        } catch (e: ApiException) {
            if (e.statusCode == 404) null else throw e
        }
    }

    /** Approved devices of any user — public, like the legacy
     * public-key endpoint. This is what a sender seals for. */
    suspend fun listUserDevices(username: String): List<ServerDevice> = withContext(Dispatchers.IO) {
        try {
            parseDevices(get("/users/" + android.net.Uri.encode(username.lowercase()) + "/devices").optJSONArray("devices"))
        } catch (e: ApiException) {
            if (e.statusCode == 404) emptyList() else throw e
        }
    }

    private fun parseDevices(array: JSONArray?): List<ServerDevice> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("device_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            ServerDevice(
                deviceId = id,
                name = item.optString("name").takeIf { it.isNotBlank() && it != "null" },
                platform = item.optString("platform").takeIf { it.isNotBlank() && it != "null" },
                publicKey = item.optString("public_key"),
                approved = item.optBoolean("approved", false),
                createdAt = item.optLong("created_at", 0L),
                lastSeenAt = if (item.isNull("last_seen_at")) null else item.optLong("last_seen_at"),
            )
        }
    }

    /**
     * Server-issued LiveKit credentials. The room is created per call; the server
     * must authorize the authenticated Tabut user and grant publish/subscribe.
     * LIVEKIT_TOKEN_PATH is configurable at build time for deployments that use
     * /livekit/token instead of /calls/token.
     */
    suspend fun liveKitToken(token: String, room: String, video: Boolean): LiveKitToken = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("room", room)
            .put("room_name", room)
            .put("participant", authUsername(token))
            .put("identity", authUsername(token))
            .put("display_name", authUsername(token))
            .put("username", authUsername(token))
            .put("is_video", video)
            .put("kind", if (video) "video" else "audio")
            .put("video", video)
        val configured = com.example.app.BuildConfig.LIVEKIT_TOKEN_PATH.trim('/')
        val paths = listOf(configured) + listOf("livekit/token", "calls/livekit/token", "rtc/token").distinct()
        var lastError: Exception = ApiException("LiveKit token endpoint is unavailable.", 404)
        for (path in paths) {
            try {
                val data = post("/$path", body, token)
                val accessToken = data.optString("token").ifBlank { data.optString("access_token") }
                val url = data.optString("url").ifBlank { data.optString("livekit_url") }.ifBlank { data.optString("ws_url") }
                if (accessToken.isBlank()) throw ApiException("LiveKit server returned no token.")
                val configuredUrl = com.example.app.BuildConfig.LIVEKIT_URL.trim()
                val finalUrl = url.ifBlank { configuredUrl }
                if (finalUrl.isBlank()) throw ApiException("LiveKit server returned no URL. Set LIVEKIT_URL for token-only responses.")
                return@withContext LiveKitToken(finalUrl, accessToken)
            } catch (e: ApiException) {
                if (e.statusCode != 404) throw e
                lastError = e
            }
        }
        throw lastError
    }

    private fun authUsername(token: String): String {
        val part = token.split('.').getOrNull(1) ?: return "tabut-user"
        return runCatching {
            val bytes = android.util.Base64.decode(part, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
            val json = JSONObject(bytes.toString(Charsets.UTF_8))
            listOf("username", "sub", "user_id").firstNotNullOfOrNull { key -> json.optString(key).takeIf { it.isNotBlank() && it != "null" } }
        }.getOrNull() ?: "tabut-user"
    }

    suspend fun uploadMedia(
        token: String,
        kind: String,
        bytes: ByteArray,
        onProgress: (sent: Int, total: Int) -> Unit = { _, _ -> },
    ): String = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty()) { "Cannot upload an empty file." }
        val serverKind = if (kind == "image") "image" else "video"
        val chunkSize = 4 * 1024 * 1024
        val totalChunks = (bytes.size + chunkSize - 1) / chunkSize
        val uploadId = "u${System.currentTimeMillis()}${bytes.size}"
        var last: JSONObject = JSONObject()
        for (index in 0 until totalChunks) {
            val start = index * chunkSize
            val end = minOf(start + chunkSize, bytes.size)
            val chunk = bytes.copyOfRange(start, end)
            val request = Request.Builder()
                .url("${ApiConfig.BASE_URL}/media/upload?kind=$serverKind")
                .header("Authorization", "Bearer $token")
                .header("X-Upload-Id", uploadId)
                .header("X-Chunk-Index", index.toString())
                .header("X-Total-Chunks", totalChunks.toString())
                .post(chunk.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            last = execute(request)
            onProgress(end, bytes.size)
        }
        last.getString("media_id")
    }

    suspend fun downloadMedia(
        token: String,
        mediaId: String,
        onProgress: (received: Int, total: Int) -> Unit = { _, _ -> },
    ): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${ApiConfig.BASE_URL}/media/$mediaId?token=${android.net.Uri.encode(token)}")
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ApiException("Could not download media (${response.code}).", response.code)
            val body = response.body ?: throw ApiException("Empty media response.")
            val total = body.contentLength().toInt()
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            var received = 0
            body.byteStream().use { input ->
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    received += count
                    onProgress(received, total)
                }
            }
            output.toByteArray()
        }
    }

    suspend fun setDisplayName(token: String, name: String): Unit = withContext(Dispatchers.IO) {
        post("/users/me/display-name", JSONObject().put("display_name", name), token)
        Unit
    }

    suspend fun createGroup(token: String, name: String, members: List<String>): JSONObject = withContext(Dispatchers.IO) {
        post("/groups", JSONObject().put("name", name).put("members", JSONArray(members)), token)
    }

    suspend fun myGroups(token: String): JSONObject = withContext(Dispatchers.IO) {
        get("/groups/mine", token)
    }

    suspend fun getGroup(token: String, groupId: String): JSONObject = withContext(Dispatchers.IO) {
        get("/groups/$groupId", token)
    }

    suspend fun renameGroup(token: String, groupId: String, name: String): JSONObject = withContext(Dispatchers.IO) {
        post("/groups/$groupId/rename", JSONObject().put("name", name), token)
    }

    suspend fun addGroupMember(token: String, groupId: String, username: String): JSONObject = withContext(Dispatchers.IO) {
        post("/groups/$groupId/members", JSONObject().put("username", username), token)
    }

    suspend fun removeGroupMember(token: String, groupId: String, username: String): JSONObject = withContext(Dispatchers.IO) {
        post("/groups/$groupId/members/remove", JSONObject().put("username", username), token)
    }

    suspend fun leaveGroup(token: String, groupId: String): JSONObject = withContext(Dispatchers.IO) {
        post("/groups/$groupId/leave", JSONObject(), token)
    }

    suspend fun createGroupInvite(token: String, groupId: String): JSONObject = withContext(Dispatchers.IO) {
        post("/groups/$groupId/invite", JSONObject(), token)
    }

    suspend fun joinGroupViaInvite(token: String, code: String): JSONObject = withContext(Dispatchers.IO) {
        post("/group-invite/$code/join", JSONObject(), token)
    }

    suspend fun sendGroupMessage(
        token: String,
        groupId: String,
        text: String,
        replyTo: String? = null,
        replySender: String? = null,
        replyMine: Boolean = false,
        replyKind: String? = null,
        replyId: String? = null,
        mediaKind: String? = null,
        mediaId: String? = null,
        fileName: String? = null,
        durationSec: Int = 0,
        waveform: String = "",
        mid: String? = null,
    ): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("text", text)
        // Logical id (v3.13.9): my other devices file the
        // server echo under this id instead of duplicating.
        mid?.let { body.put("mid", it) }
        replyTo?.let { body.put("reply_to", it) }
        replySender?.let { body.put("reply_sender", it) }
        if (replyMine) body.put("reply_mine", true)
        replyKind?.let { body.put("reply_kind", it) }
        replyId?.let { body.put("reply_id", it) }
        mediaKind?.let { body.put("media_kind", it) }
        mediaId?.let { body.put("media_id", it) }
        fileName?.let { body.put("file_name", it) }
        if (durationSec > 0) body.put("duration_sec", durationSec)
        if (waveform.isNotBlank()) body.put("waveform", waveform)
        post("/groups/$groupId/messages", body, token)
    }

    suspend fun verifyRecoveryWords(username: String, words: String): Unit = withContext(Dispatchers.IO) {
        post("/recovery/verify-phrase", JSONObject().put("username", username).put("recovery_words", words), null); Unit
    }

    suspend fun recoveryWordsStatus(token: String): Boolean = withContext(Dispatchers.IO) {
        get("/recovery/words/status", token).optBoolean("set", false)
    }

    suspend fun recoveryStatus(token: String): com.example.app.data.model.RecoveryStatus = withContext(Dispatchers.IO) {
        val data = get("/recovery/status", token)
        com.example.app.data.model.RecoveryStatus(
            pending = data.optBoolean("pending", false),
            status = data.optString("status", "none"),
            effectiveAt = data.optLong("effective_at", 0L),
        )
    }

    suspend fun cancelRecovery(token: String): Unit = withContext(Dispatchers.IO) {
        post("/recovery/cancel", JSONObject(), token)
        Unit
    }

    suspend fun deleteAccount(username: String, words: String): Unit = withContext(Dispatchers.IO) {
        post("/account/delete", JSONObject().put("username", username).put("recovery_words", words), null)
        Unit
    }

    suspend fun setUsername(token: String, username: String): String = withContext(Dispatchers.IO) {
        post("/users/me/username", JSONObject().put("username", username), token).optString("username", username)
    }

    suspend fun uploadAvatar(token: String, bytes: ByteArray, contentType: String): Unit = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url("${ApiConfig.BASE_URL}/users/me/avatar")
            .post(bytes.toRequestBody(contentType.toMediaType()))
            .header("Authorization", "Bearer $token")
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw ApiException("Could not upload photo (${response.code}).", response.code)
        }
        Unit
    }

    suspend fun deleteAvatar(token: String): Unit = withContext(Dispatchers.IO) {
        Request.Builder().url("${ApiConfig.BASE_URL}/users/me/avatar").delete()
            .header("Authorization", "Bearer $token").build().let { request ->
                client.newCall(request).execute().use { if (!it.isSuccessful) throw ApiException("Could not remove photo (${it.code}).", it.code) }
            }
        Unit
    }

    fun avatarUrl(username: String): String =
        "${ApiConfig.BASE_URL}/users/${android.net.Uri.encode(username)}/avatar?v=${System.currentTimeMillis() / 900000}"

    fun groupPhotoUrl(groupId: String, version: Long = 0L): String =
        "${ApiConfig.BASE_URL}/groups/${android.net.Uri.encode(groupId)}/photo?v=${if (version > 0L) version else System.currentTimeMillis() / 900000}"

    suspend fun uploadGroupPhoto(token: String, groupId: String, bytes: ByteArray, contentType: String): JSONObject = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url("${ApiConfig.BASE_URL}/groups/$groupId/photo")
            .post(bytes.toRequestBody(contentType.toMediaType()))
            .header("Authorization", "Bearer $token")
        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw ApiException("Could not upload group photo (${response.code}).", response.code)
            if (text.isBlank()) JSONObject() else JSONObject(text)
        }
    }

    suspend fun deleteGroupPhoto(token: String, groupId: String): JSONObject = withContext(Dispatchers.IO) {
        Request.Builder().url("${ApiConfig.BASE_URL}/groups/$groupId/photo").delete()
            .header("Authorization", "Bearer $token").build().let { request ->
                client.newCall(request).execute().use { response ->
                    val text = response.body?.string().orEmpty()
                    if (!response.isSuccessful) throw ApiException("Could not remove group photo (${response.code}).", response.code)
                    if (text.isBlank()) JSONObject() else JSONObject(text)
                }
            }
    }

    suspend fun setGroupNickname(token: String, groupId: String, username: String, nickname: String): JSONObject = withContext(Dispatchers.IO) {
        post(
            "/groups/$groupId/nickname",
            JSONObject().put("username", username).put("nickname", nickname),
            token,
        )
    }

    /** [passwordHash] is SHA-256(password) hex — the password itself
     * never leaves the phone, so the server cannot derive the E2E key. */
    suspend fun createShare(token: String, viewer: String, kind: String, passwordHash: String): JSONObject = withContext(Dispatchers.IO) {
        post("/share/create", JSONObject().put("viewer_username", viewer).put("kind", kind).put("password_hash", passwordHash), token)
    }

    suspend fun joinShare(token: String, roomId: String, passwordHash: String): JSONObject = withContext(Dispatchers.IO) {
        post("/share/join", JSONObject().put("room_id", roomId).put("password_hash", passwordHash), token)
    }

    suspend fun revokeShare(token: String, roomId: String): Unit = withContext(Dispatchers.IO) {
        post("/share/revoke", JSONObject().put("room_id", roomId), token); Unit
    }

    suspend fun storyFeed(token: String): JSONArray = withContext(Dispatchers.IO) {
        get("/stories/feed", token).optJSONArray("stories") ?: JSONArray()
    }

    suspend fun createStory(token: String, kind: String, text: String, visibility: String, visibleTo: List<String>, mediaId: String? = null, keyEnvelope: String? = null): JSONObject = withContext(Dispatchers.IO) {
        val body = JSONObject().put("kind", kind).put("text", text).put("visibility", visibility)
            .put("visible_to", JSONArray(visibleTo))
        mediaId?.let { body.put("media_id", it) }
        // End-to-end encryption envelope (server 1.3.7): opaque
        // per-viewer wrapped keys; the server stores it as-is.
        keyEnvelope?.takeIf { it.isNotBlank() }?.let { body.put("key_envelope", it) }
        val data = post("/stories", body, token)
        data.optJSONObject("story") ?: data
    }

    suspend fun viewStory(token: String, id: String): Unit = withContext(Dispatchers.IO) {
        post("/stories/$id/view", JSONObject(), token); Unit
    }

    suspend fun storyViewers(token: String, id: String): JSONArray = withContext(Dispatchers.IO) {
        get("/stories/$id/viewers", token).optJSONArray("viewers") ?: JSONArray()
    }

    suspend fun deleteStory(token: String, id: String): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${ApiConfig.BASE_URL}/stories/$id").delete()
            .header("Authorization", "Bearer $token").build()
        client.newCall(request).execute().use { if (!it.isSuccessful) throw ApiException("Could not delete story (${it.code}).", it.code) }
        Unit
    }

    suspend fun authenticatedBytes(token: String, path: String): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${ApiConfig.BASE_URL}$path").header("Authorization", "Bearer $token").build()
        client.newCall(request).execute().use {
            if (!it.isSuccessful) throw ApiException("Could not load story media (${it.code}).", it.code)
            it.body?.bytes() ?: error("Empty media")
        }
    }

    /** Store this phone's FCM token so the server can wake a
     * closed app for messages and calls. */
    suspend fun registerFcmToken(token: String, fcmToken: String): JSONObject =
        post("/users/me/fcm-token", JSONObject().put("fcm_token", fcmToken), token)

    private suspend fun get(path: String, token: String? = null): JSONObject {
        val builder = Request.Builder().url("${ApiConfig.BASE_URL}$path").get()
        token?.let { builder.header("Authorization", "Bearer $it") }
        return execute(builder.build())
    }

    private suspend fun delete(path: String, token: String?): JSONObject {
        val builder = Request.Builder().url(ApiConfig.BASE_URL + path).delete()
        token?.let { builder.header("Authorization", "Bearer " + it) }
        return execute(builder.build())
    }

    private suspend fun post(path: String, body: JSONObject, token: String?): JSONObject {
        val builder = Request.Builder()
            .url("${ApiConfig.BASE_URL}$path")
            .post(body.toString().toRequestBody(jsonMediaType))
        token?.let { builder.header("Authorization", "Bearer $it") }
        return execute(builder.build())
    }

    private fun execute(request: Request): JSONObject {
        try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val data = runCatching { JSONObject(raw) }.getOrElse { JSONObject() }
                if (!response.isSuccessful) {
                    val message = data.optString("error").takeIf { it.isNotBlank() }
                        ?: data.optString("message").takeIf { it.isNotBlank() }
                        ?: "Server error (${response.code})."
                    throw ApiException(message, response.code)
                }
                return data
            }
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            throw ApiException("Could not reach the server. Try again.")
        }
    }
}
