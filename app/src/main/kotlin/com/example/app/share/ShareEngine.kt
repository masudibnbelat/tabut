package com.example.app.share

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.app.data.remote.ApiClient
import com.example.app.data.remote.ApiConfig
import okio.ByteString
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.*
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Drop a video frame when more than this many bytes are still queued on the socket. */
private const val MAX_QUEUED_VIDEO_BYTES = 96L * 1024L

/** Encrypted JPEG/PCM relay transport; the server never receives a media key. */
class ShareEngine(private val context: Context, private val token: String, private val api: ApiClient, private val username: String, private val onInvite: (String, JSONObject) -> Unit) : RelayFrameListener {
    enum class State { IDLE, STARTING, LIVE, ENDED, ERROR }
    data class Session(val roomId: String, val password: String, val expiresAt: Long, val kind: String, val host: Boolean) {
        // Password rides in the URL fragment: browsers never send it
        // to the server, so it cannot land in server logs.
        val link get() = "${ApiConfig.BASE_URL}/share/$roomId#$password"
    }
    private data class CaptureStart(val kind: String, val result: java.util.concurrent.CompletableFuture<Unit>)
    private val _state = MutableStateFlow(State.IDLE)
    val state = _state.asStateFlow()
    private val _session = MutableStateFlow<Session?>(null)
    val session = _session.asStateFlow()
    private val _remoteFrame = MutableStateFlow<android.graphics.Bitmap?>(null)
    val remoteFrame = _remoteFrame.asStateFlow()
    private val _localFrame = MutableStateFlow<android.graphics.Bitmap?>(null)
    /** This phone's own outgoing picture, so the host sees a preview. */
    val localFrame = _localFrame.asStateFlow()
    private val _viewerFrame = MutableStateFlow<android.graphics.Bitmap?>(null)
    val viewerFrame = _viewerFrame.asStateFlow()
    private val _elapsed = MutableStateFlow(0L)
    val elapsed = _elapsed.asStateFlow()
    private val _videoOn = MutableStateFlow(true)
    val videoOn = _videoOn.asStateFlow()
    private val _micOn = MutableStateFlow(false)
    val micOn = _micOn.asStateFlow()
    private val _viewerVideoOn = MutableStateFlow(false)
    val viewerVideoOn = _viewerVideoOn.asStateFlow()
    private val _viewerMicOn = MutableStateFlow(false)
    val viewerMicOn = _viewerMicOn.asStateFlow()
    private val _viewerName = MutableStateFlow("")
    val viewerName = _viewerName.asStateFlow()
    private val _viewerCount = MutableStateFlow(0)
    val viewerCount = _viewerCount.asStateFlow()
    private val _webViewerCount = MutableStateFlow(0)
    val webViewerCount = _webViewerCount.asStateFlow()
    private val _appViewerCount = MutableStateFlow(0)
    val appViewerCount = _appViewerCount.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    @Volatile private var socket: WebSocket? = null
    @Volatile private var key: ByteArray? = null
    @Volatile private var room = ""
    @Volatile private var host = false
    @Volatile private var videoSeq = 0
    @Volatile private var audioSeq = 0
    @Volatile private var stopping = false
    @Volatile private var captureStart: CaptureStart? = null
    // Adaptive send control: drop video frames while the socket
    // queue is backed up, and step capture quality down/up to
    // match the link. Without this a slow uplink queues stale
    // frames and the viewer watches a frozen past.
    @Volatile private var qualityTier = 1
    @Volatile private var sentVideoWindow = 0
    @Volatile private var droppedVideoWindow = 0
    @Volatile private var goodWindows = 0
    @Volatile private var windowStartedAt = 0L
    @Volatile private var pendingRemoteVideo: ByteArray? = null
    @Volatile private var remoteDecodeScheduled = false
    private var ready = java.util.concurrent.CompletableFuture<Unit>()
    private val sendExecutor = Executors.newSingleThreadExecutor()
    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build()
    private var startedAt = 0L
    private val ticker = Thread {
        while (!Thread.currentThread().isInterrupted) {
            if (_state.value == State.LIVE) _elapsed.value = (System.currentTimeMillis() - startedAt) / 1000
            Thread.sleep(500)
        }
    }.apply { isDaemon = true; start() }

    suspend fun start(peer: String, displayName: String, kindName: String) {
        stop()
        qualityTier = 1; sentVideoWindow = 0; droppedVideoWindow = 0; goodWindows = 0; windowStartedAt = 0L
        stopping = false; _error.value = null; _state.value = State.STARTING
        host = true
        try {
            // End-to-end: the password is generated on this phone and
            // only its SHA-256 token goes to the server. The media key
            // (HKDF over the password) exists only on the two ends.
            val password = generatePassword()
            val created = api.createShare(token, peer, kindName, authToken(password))
            room = created.getString("room_id"); key = derive(room, password)
            _session.value = Session(room, password, created.optLong("expires_at"), kindName, true)
            connect(true)
            sendMediaState()
            captureStart = CaptureStart(kindName, java.util.concurrent.CompletableFuture())
            RelayCaptureService.listener = this
            if (kindName == "screen") {
                val projection = com.example.app.share.ScreenShareActivity.pendingConsent ?: error("Screen capture was not allowed.")
                if (projection.first != android.app.Activity.RESULT_OK || !RelayCaptureService.startScreen(context, projection.first, projection.second, "720")) error("Could not start screen capture.")
            } else if (!RelayCaptureService.startCamera(context, "front", "720")) error("Could not start the camera.")
            ScreenShareActivity.pendingConsent = null
            // The capture service starts on the main looper, so this wait
            // must not block it — get() on Main deadlocked share start.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                captureStart?.result?.get(20, TimeUnit.SECONDS)
            }
            RelayCaptureService.setMicEnabled(context, false)
            if (peer.isNotBlank()) onInvite(peer, JSONObject().put("kind", "share-invite").put("room_id", room).put("share_kind", kindName).put("from", username))
            startedAt = System.currentTimeMillis(); _state.value = State.LIVE
        } catch (e: Throwable) {
            _error.value = e.message ?: "Could not start the share."
            _state.value = State.ERROR
            _session.value?.let { runCatching { api.revokeShare(token, it.roomId) } }
            releaseCapture()
        }
    }

    suspend fun join(link: String) {
        stop()
        stopping = false; _error.value = null; _state.value = State.STARTING; host = false
        try {
            val uri = android.net.Uri.parse(link.trim())
            val roomId = uri.lastPathSegment ?: throw IllegalArgumentException("Paste a complete share link.")
            val password = uri.fragment?.takeIf { it.isNotBlank() }
                ?: uri.getQueryParameter("p")
                ?: throw IllegalArgumentException("The share link is missing its password.")
            val info = api.joinShare(token, roomId, authToken(password))
            room = roomId; key = derive(room, password)
            _session.value = Session(roomId, password, info.optLong("expires_at"), info.optString("kind", "screen"), false)
            _viewerName.value = info.optString("host_username")
            connect(false)
            sendMediaState()
            startedAt = System.currentTimeMillis(); _state.value = State.LIVE
        } catch (e: Throwable) {
            _error.value = e.message ?: "Could not join the share."
            _state.value = State.ERROR
            socket?.close(1000, null); socket = null
        }
    }

    private suspend fun connect(isHost: Boolean) {
        socket?.cancel()
        ready = java.util.concurrent.CompletableFuture()
        val url = ApiConfig.WS_URL.replace("/ws", "/relay/share") + "?token=" + android.net.Uri.encode(token)
        socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("type", if (isHost) "host" else "join").put("room_id", room).put("password_hash", authToken(_session.value?.password ?: "")).toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) = onText(text)
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onBinary(bytes.toByteArray())
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ready.completeExceptionally(IllegalStateException("Could not connect to the share."))
                if (!stopping && _state.value == State.LIVE) { _error.value = "Share connection lost."; _state.value = State.ERROR }
            }
        })
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ready.get(75, TimeUnit.SECONDS) }
    }

    private fun onText(text: String) {
        val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (msg.optString("type")) {
            "ready" -> {
                if (!ready.isDone) ready.complete(null)
                if (host) _session.value = _session.value?.copy(kind = msg.optString("kind", _session.value?.kind ?: "screen"))
                else _viewerName.value = msg.optString("host_username")
            }
            "error" -> { val message = msg.optString("message", "Share server error."); if (!ready.isDone) ready.completeExceptionally(IllegalStateException(message)) else { _error.value = message; _state.value = State.ERROR } }
            "viewers" -> {
                _viewerCount.value = msg.optInt("count")
                _webViewerCount.value = msg.optInt("web_count")
                _appViewerCount.value = msg.optInt("app_count")
                if (msg.optInt("count") == 0) { _viewerName.value = ""; _viewerFrame.value = null; _viewerVideoOn.value = false; _viewerMicOn.value = false }
                if (msg.optInt("app_count") == 0) { _viewerFrame.value = null; _viewerVideoOn.value = false; _viewerMicOn.value = false }
            }
            "peer-joined" -> if (host) _viewerName.value = msg.optString("username")
            "peer-left" -> if (host) { _viewerName.value = ""; _viewerFrame.value = null; _viewerVideoOn.value = false; _viewerMicOn.value = false }
            "peer-media" -> if (host) { _viewerVideoOn.value = msg.optBoolean("video"); _viewerMicOn.value = msg.optBoolean("mic"); if (!_viewerVideoOn.value) _viewerFrame.value = null }
            "ended" -> if (!stopping) { _state.value = State.ENDED; releaseCapture() }
        }
    }

    private fun onBinary(data: ByteArray) {
        if (data.isEmpty()) return
        val expectedRole: Byte = if (host) 1 else 0
        if (data[0] != expectedRole) return
        // Video: keep only the newest frame waiting to decode,
        // so a slow decode never builds a stale backlog.
        if (data.size > 1 && data[1].toInt() == 1) {
            pendingRemoteVideo = data
            if (!remoteDecodeScheduled) {
                remoteDecodeScheduled = true
                sendExecutor.execute {
                    while (true) {
                        val frame = pendingRemoteVideo ?: break
                        pendingRemoteVideo = null
                        runCatching {
                            val clear = decrypt(frame.copyOfRange(1, frame.size)) ?: return@runCatching
                            if (clear[0].toInt() == 1) {
                                val bmp = BitmapFactory.decodeByteArray(clear, 1, clear.size - 1) ?: return@runCatching
                                if (host) { _viewerFrame.value = bmp; _viewerVideoOn.value = true } else _remoteFrame.value = bmp
                            }
                        }
                    }
                    remoteDecodeScheduled = false
                }
            }
            return
        }
        sendExecutor.execute {
            runCatching {
                val clear = decrypt(data.copyOfRange(1, data.size)) ?: return@execute
                if (clear[0].toInt() == 2) RelayAudioPlayer.play(clear.copyOfRange(1, clear.size))
            }
        }
    }

    override fun onVideo(jpeg: ByteArray, width: Int, height: Int) {
        sendExecutor.execute {
            runCatching { android.graphics.BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.let { _localFrame.value = it } }
        }
        sendFrame(1, jpeg)
    }
    override fun onAudio(pcm: ByteArray) { if (_micOn.value) sendFrame(2, pcm) }
    override fun onMicLevel(level: Double) = Unit
    override fun onError(message: String) { _error.value = message; _state.value = State.ERROR; releaseCapture() }
    override fun onVideoStarted(kind: String) { val pending = captureStart ?: return; if (pending.kind == kind && !pending.result.isDone) pending.result.complete(null) }
    override fun onVideoStartFailed(kind: String, message: String) { val pending = captureStart ?: return; if (pending.kind == kind && !pending.result.isDone) pending.result.completeExceptionally(IllegalStateException(message)) }

    private fun sendFrame(kind: Int, payload: ByteArray) {
        if (_state.value != State.LIVE && _state.value != State.STARTING) return
        sendExecutor.execute {
            val secret = key ?: return@execute
            // Backpressure: if the socket still holds unsent
            // bytes, this video frame is already stale — drop
            // it so the next one goes out near-live.
            if (kind == 1 && (socket?.queueSize() ?: 0L) > MAX_QUEUED_VIDEO_BYTES) {
                droppedVideoWindow++
                adjustQualityIfNeeded()
                return@execute
            }
            try {
                val seq = if (kind == 1) videoSeq++ else audioSeq++
                val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(secret, "AES"), GCMParameterSpec(128, nonce))
                cipher.updateAAD(aad(kind, seq))
                val encrypted = cipher.doFinal(payload)
                val out = ByteBuffer.allocate(5 + 12 + encrypted.size).order(ByteOrder.BIG_ENDIAN).put(kind.toByte()).putInt(seq).put(nonce).put(encrypted).array()
                socket?.send(ByteString.of(*out))
                if (kind == 1) {
                    sentVideoWindow++
                    adjustQualityIfNeeded()
                }
            } catch (_: Exception) { }
        }
    }

    /// Every ~15 video frames (or 3 s) compare sent vs dropped:
    /// heavy dropping steps quality down, a clean run steps it
    /// back up. Runs on the send executor.
    private fun adjustQualityIfNeeded() {
        val now = System.currentTimeMillis()
        if (windowStartedAt == 0L) {
            windowStartedAt = now
            return
        }
        val total = sentVideoWindow + droppedVideoWindow
        if (total < 15 && now - windowStartedAt < 3000L) return
        if (total > 0) {
            val dropRatio = droppedVideoWindow.toFloat() / total
            when {
                dropRatio > 0.25f && qualityTier > 0 -> {
                    qualityTier--
                    RelayCaptureService.setQualityTier(qualityTier)
                    goodWindows = 0
                }
                droppedVideoWindow == 0 -> {
                    goodWindows++
                    if (goodWindows >= 3 && qualityTier < 2) {
                        qualityTier++
                        RelayCaptureService.setQualityTier(qualityTier)
                        goodWindows = 0
                    }
                }
                else -> goodWindows = 0
            }
        }
        sentVideoWindow = 0
        droppedVideoWindow = 0
        windowStartedAt = now
    }

    private fun decrypt(frame: ByteArray): ByteArray? {
        if (frame.size < 29) return null
        return try {
            val kind = frame[0].toInt(); if (kind != 1 && kind != 2) return null
            val buffer = ByteBuffer.wrap(frame).order(ByteOrder.BIG_ENDIAN)
            buffer.get(); val seq = buffer.int
            val nonce = ByteArray(12); buffer.get(nonce)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad(kind, seq))
            cipher.doFinal(frame, 17, frame.size - 17)
        } catch (_: Exception) { null }
    }

    private fun aad(kind: Int, seq: Int) = "$room|$kind|$seq".toByteArray()
    /** 192-bit random share password, base64url (link-safe). */
    private fun generatePassword(): String {
        val bytes = ByteArray(24)
        java.security.SecureRandom().nextBytes(bytes)
        return android.util.Base64.encodeToString(bytes, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
    }

    /** SHA-256 hex of the password — the only credential the server sees. */
    private fun authToken(password: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(password.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun derive(roomId: String, password: String): ByteArray {
        // HKDF-Extract: PRK = HMAC(salt = roomId, IKM = password) —
        // the same derivation the browser viewer and the Flutter app
        // use. (This was swapped, so browsers could not decrypt.)
        var prk = hmac(roomId.toByteArray(), password.toByteArray())
        var previous = ByteArray(0); var output = ByteArray(0); var counter = 1
        while (output.size < 32) { val mac = hmac(prk, previous + "tabut-relay-v1".toByteArray() + byteArrayOf(counter.toByte())); output += mac; previous = mac; counter++ }
        return output.copyOf(32)
    }
    private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    fun sendMediaState() {
        val video = if (host) _session.value?.kind == "screen" || _videoOn.value else _videoOn.value
        socket?.send(JSONObject().put("type", "media-state").put("video", video).put("mic", _micOn.value).toString())
    }
    fun setVideo(enabled: Boolean) {
        _videoOn.value = enabled
        sendMediaState()
        // Viewers publish their camera too — the host's viewer frame
        // stays black otherwise.
        if (enabled) {
            RelayCaptureService.listener = this
            RelayCaptureService.startCamera(context, "front", "720")
        } else {
            RelayCaptureService.stopCamera()
            _localFrame.value = null
        }
    }
    fun setMic(enabled: Boolean) { _micOn.value = enabled; RelayCaptureService.setMicEnabled(context, enabled); sendMediaState() }
    fun switchCamera() { RelayCaptureService.switchCamera() }
    fun toggleSpeaker() { RelayAudioPlayer.useSpeaker = !RelayAudioPlayer.useSpeaker }

    fun stop() {
        qualityTier = 1; sentVideoWindow = 0; droppedVideoWindow = 0; goodWindows = 0; windowStartedAt = 0L
        pendingRemoteVideo = null
        stopping = true
        if (_state.value == State.LIVE || _state.value == State.STARTING) _state.value = State.ENDED
        releaseCapture()
        socket?.close(1000, null); socket = null
        RelayAudioPlayer.stop()
        _remoteFrame.value = null; _viewerFrame.value = null
        _viewerCount.value = 0; _webViewerCount.value = 0; _appViewerCount.value = 0; _viewerName.value = ""
        _localFrame.value = null
        _session.value?.takeIf { it.host }?.let { session -> Thread { kotlinx.coroutines.runBlocking { runCatching { api.revokeShare(token, session.roomId) } } }.start() }
    }

    private fun releaseCapture() { RelayCaptureService.listener = null; RelayCaptureService.stopAll() }
}
