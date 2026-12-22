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
private const val MAX_QUEUED_VIDEO_BYTES = 64L * 1024L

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
    /** Whether the other side's voice is heard on this
     * phone. On by default and reset for every share, so
     * muting one share never silences the next. */
    private val _speakerOn = MutableStateFlow(true)
    val speakerOn = _speakerOn.asStateFlow()
    /** Call-style audio output (earpiece / speaker /
     * Bluetooth / wired) with live headset detection.
     * Separate from the speaker mute toggle above: that
     * one silences the other side, this one chooses where
     * their voice plays. */
    val audioRoute = ShareAudioRouter.state
    fun selectAudioRoute(route: com.example.app.call.AudioRoute) =
        ShareAudioRouter.select(route)
    private val _viewerVideoOn = MutableStateFlow(false)
    val viewerVideoOn = _viewerVideoOn.asStateFlow()
    private val _viewerMicOn = MutableStateFlow(false)
    val viewerMicOn = _viewerMicOn.asStateFlow()
    /** The opposite side's camera is sending right now
     * (peer media-state and/or frames arriving). Camera
     * share shows the opposite person big while this is
     * true, and your own picture while it is not. */
    private val _remoteVideoOn = MutableStateFlow(false)
    val remoteVideoOn = _remoteVideoOn.asStateFlow()
    @Volatile private var lastRemoteVideoAt = 0L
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
    /** Link health for the quality dot: GOOD = HD-clear,
     * SLOW = weak link (capture quality steps down), BAD =
     * very bad or no network. */
    private val _networkQuality = MutableStateFlow(com.example.app.data.model.NetworkQuality.GOOD)
    val networkQuality = _networkQuality.asStateFlow()
    /** True while the relay socket is being re-established
     * (or, for a viewer, while the host is). The share stays
     * LIVE and capture keeps running through it. */
    private val _reconnecting = MutableStateFlow(false)
    val reconnecting = _reconnecting.asStateFlow()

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
<<<<<<< HEAD
    @Volatile private var qualityTier = 0
    // Byte-budget pacing: earliest time the next video frame
    // may go out, from the last frame's size and the tier's
    // target bitrate. JPEG full frames at capture rate are
    // several Mbps — far above a mobile uplink — so frames
    // arriving before this time are dropped, not queued.
    @Volatile private var nextVideoSendAtMs = 0L
    // Receiver feedback (rx-stats): video frames/bytes seen
    // since the last report, sent to the other side ~2 s so
    // its sender can step down when this side is starving.
    @Volatile private var rxVideoFramesWindow = 0
    @Volatile private var rxVideoBytesWindow = 0L
    @Volatile private var lastRxStatsSentAt = 0L
    @Volatile private var lastTierDowngradeAt = 0L
=======
    @Volatile private var qualityTier = 1
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    @Volatile private var sentVideoWindow = 0
    @Volatile private var droppedVideoWindow = 0
    @Volatile private var goodWindows = 0
    @Volatile private var windowStartedAt = 0L
    @Volatile private var pendingRemoteVideo: ByteArray? = null
    @Volatile private var remoteDecodeScheduled = false
    // Outgoing video is latest-wins too: if encrypt/send
    // falls behind capture, stale frames waiting on the
    // send executor are replaced, never queued — the
    // viewer must not watch a growing backlog of past.
    @Volatile private var pendingOutgoingVideo: ByteArray? = null
    private val outgoingVideoScheduled = java.util.concurrent.atomic.AtomicBoolean(false)
    // Reconnect loop: a lost relay socket is rebuilt with
    // backoff for as long as the share is LIVE. The
    // generation counter retires stale loops (stop() and
    // every fresh loop bump it).
    @Volatile private var reconnectGeneration = 0
    @Volatile private var lastFrameAt = 0L
    private var ready = java.util.concurrent.CompletableFuture<Unit>()
    private val sendExecutor = Executors.newSingleThreadExecutor()
    // Frame decoding (remote picture + local preview) runs
    // here, off the send executor: a slow JPEG decode used
    // to stall encrypt/send and audio behind it, which
    // read as a laggy share. Send order/seq stay on
    // sendExecutor; decoding is stateless (newest remote
    // frame only, preview drops while busy).
    private val decodeExecutor = Executors.newSingleThreadExecutor()
    // Voice crypto gets its own lane: audio encrypt/decrypt
    // used to queue behind big video frames on sendExecutor,
    // which made speech arrive late and stutter. One thread
    // keeps audio order (and its seq counter) intact.
    private val audioExecutor = Executors.newSingleThreadExecutor()
    @Volatile private var previewFrameCount = 0
    @Volatile private var previewDecodeBusy = false
    private val client = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build()
    private var startedAt = 0L
    private val ticker = Thread {
        while (!Thread.currentThread().isInterrupted) {
            if (_state.value == State.LIVE) {
                _elapsed.value = (System.currentTimeMillis() - startedAt) / 1000
                updateViewerQuality()
<<<<<<< HEAD
                sendRxStatsIfDue()
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                // Camera share: opposite frames stopped for
                // ~3 s (camera off, left, link died) — fall
                // back to your own picture instead of a
                // frozen opposite face. Screen share keeps
                // its last frame, as before.
                if (_remoteVideoOn.value && _session.value?.kind == "camera" &&
                    lastRemoteVideoAt != 0L && System.currentTimeMillis() - lastRemoteVideoAt > 3_000L
                ) {
                    _remoteVideoOn.value = false
                    if (host) { _viewerFrame.value = null; _viewerVideoOn.value = false } else _remoteFrame.value = null
                }
            }
            Thread.sleep(500)
        }
    }.apply { isDaemon = true; start() }

    /**
     * Viewer-side link health from frame arrival: even a
     * static screen re-sends a frame about once a second, so
     * a growing gap means the link (or the host) is failing.
     * Host quality comes from the send windows instead.
     */
    private fun updateViewerQuality() {
        if (host) {
            if (_reconnecting.value) _networkQuality.value = com.example.app.data.model.NetworkQuality.BAD
            return
        }
        if (_reconnecting.value) {
            _networkQuality.value = com.example.app.data.model.NetworkQuality.BAD
            return
        }
        val age = System.currentTimeMillis() - lastFrameAt
        _networkQuality.value = when {
            lastFrameAt == 0L -> com.example.app.data.model.NetworkQuality.SLOW
            age < 2_500L -> com.example.app.data.model.NetworkQuality.GOOD
            age < 6_000L -> com.example.app.data.model.NetworkQuality.SLOW
            else -> com.example.app.data.model.NetworkQuality.BAD
        }
    }

    suspend fun start(peer: String, displayName: String, kindName: String) {
        stop()
<<<<<<< HEAD
        // Every share starts at the lightest tier and steps
        // up only while send windows stay clean: starting
        // mid-tier floods a mobile uplink from the first
        // second and the viewer watches a frozen backlog.
        qualityTier = 0
        nextVideoSendAtMs = 0L
        rxVideoFramesWindow = 0; rxVideoBytesWindow = 0L; lastRxStatsSentAt = 0L; lastTierDowngradeAt = 0L
=======
        // Low-end phones start capture at the lightest tier
        // and step up only while send windows stay clean:
        // starting mid-tier makes their encoder fall behind
        // from the first second.
        qualityTier = if (com.example.app.util.DeviceProfile.isLowEnd(context)) 0 else 1
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        sentVideoWindow = 0; droppedVideoWindow = 0; goodWindows = 0; windowStartedAt = 0L
        stopping = false; _error.value = null; _state.value = State.STARTING
        _speakerOn.value = true
        ShareAudioRouter.start(context)
        _videoOn.value = kindName == "camera"
        _micOn.value = false
        _remoteVideoOn.value = false; lastRemoteVideoAt = 0L
        _reconnecting.value = false; _networkQuality.value = com.example.app.data.model.NetworkQuality.SLOW
        lastFrameAt = 0L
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
<<<<<<< HEAD
            // Tier 0 from the first frame, not whatever tier a
            // previous share ended on.
            RelayCaptureService.setQualityTier(qualityTier)
            if (kindName == "screen") {
                val projection = com.example.app.share.ScreenShareActivity.pendingConsent ?: error("Screen capture was not allowed.")
                if (projection.first != android.app.Activity.RESULT_OK || !RelayCaptureService.startScreen(context, projection.first, projection.second, "540")) error("Could not start screen capture.")
            } else if (!RelayCaptureService.startCamera(context, "front", "480")) error("Could not start the camera.")
=======
            if (kindName == "screen") {
                val projection = com.example.app.share.ScreenShareActivity.pendingConsent ?: error("Screen capture was not allowed.")
                if (projection.first != android.app.Activity.RESULT_OK || !RelayCaptureService.startScreen(context, projection.first, projection.second, "720")) error("Could not start screen capture.")
            } else if (!RelayCaptureService.startCamera(context, "front", "720")) error("Could not start the camera.")
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            RelayCaptureService.setQualityTier(qualityTier)
            ScreenShareActivity.pendingConsent = null
            // The capture service starts on the main looper, so this wait
            // must not block it — get() on Main deadlocked share start.
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                captureStart?.result?.get(20, TimeUnit.SECONDS)
            }
            RelayCaptureService.setMicEnabled(context, false)
            if (peer.isNotBlank()) onInvite(peer, JSONObject().put("kind", "share-invite").put("room_id", room).put("share_kind", kindName).put("from", username))
            startedAt = System.currentTimeMillis(); lastFrameAt = startedAt; _state.value = State.LIVE
        } catch (e: Throwable) {
            _error.value = e.message ?: "Could not start the share."
            _state.value = State.ERROR
            _session.value?.let { runCatching { api.revokeShare(token, it.roomId) } }
            releaseCapture()
        }
    }

    suspend fun join(link: String) {
        stop()
<<<<<<< HEAD
        qualityTier = 0
        nextVideoSendAtMs = 0L
        rxVideoFramesWindow = 0; rxVideoBytesWindow = 0L; lastRxStatsSentAt = 0L; lastTierDowngradeAt = 0L
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        stopping = false; _error.value = null; _state.value = State.STARTING; host = false
        _speakerOn.value = true
        ShareAudioRouter.start(context)
        // Viewer camera starts OFF (truthful button): the
        // old default said on while nothing was publishing,
        // so the host never saw the viewer until an
        // off->on toggle. Tapping Camera on publishes.
        _videoOn.value = false
        _micOn.value = false
        _remoteVideoOn.value = false; lastRemoteVideoAt = 0L
        _reconnecting.value = false; _networkQuality.value = com.example.app.data.model.NetworkQuality.SLOW
        lastFrameAt = 0L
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
            startedAt = System.currentTimeMillis(); lastFrameAt = startedAt; _state.value = State.LIVE
        } catch (e: Throwable) {
            _error.value = e.message ?: "Could not join the share."
            _state.value = State.ERROR
            socket?.close(1000, null); socket = null
            ShareAudioRouter.stop()
        }
    }

    private suspend fun connect(isHost: Boolean) {
        openSocket(isHost)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ready.get(75, TimeUnit.SECONDS) }
    }

    private fun openSocket(isHost: Boolean) {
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
                if (webSocket === socket) onSocketLost()
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket === socket) onSocketLost()
            }
        })
    }

    /**
     * The relay socket dropped. Before the share ever went
     * LIVE that fails the start/join honestly; once LIVE it
     * starts the reconnect loop instead — capture keeps
     * running, the session stays open on the server (host
     * grace), and the share resumes by itself when the
     * network returns, however long that takes.
     */
    private fun onSocketLost() {
        if (!ready.isDone) {
            ready.completeExceptionally(IllegalStateException("Could not connect to the share."))
        }
        if (stopping) return
        if (_state.value == State.LIVE) {
            _reconnecting.value = true
            _networkQuality.value = com.example.app.data.model.NetworkQuality.BAD
            startReconnectLoop()
        }
    }

    private fun startReconnectLoop() {
        val generation = ++reconnectGeneration
        Thread {
            var attempt = 0
            while (!stopping && generation == reconnectGeneration && _state.value == State.LIVE) {
                val backoffMs = minOf(15_000L, 1_000L shl minOf(attempt, 4))
                try {
                    Thread.sleep(backoffMs)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (stopping || generation != reconnectGeneration || _state.value != State.LIVE) return@Thread
                attempt++
                val failure = runCatching {
                    openSocket(host)
                    ready.get(20, TimeUnit.SECONDS)
                }.exceptionOrNull()
                if (failure != null && isFatalRelayError(failure.message ?: "")) {
                    // The session is gone (host grace ran
                    // out, link revoked): retrying cannot
                    // resurrect it, so the share ends here.
                    if (generation == reconnectGeneration && !stopping) {
                        _reconnecting.value = false
                        _error.value = failure.message
                        _state.value = State.ERROR
                        releaseCapture()
                    }
                    return@Thread
                }
                val joined = failure == null
                if (joined && generation == reconnectGeneration && !stopping) {
                    // Back on the relay: restart quality from
                    // the bottom tier and let the send windows
                    // ramp it back up as the link proves out.
                    _reconnecting.value = false
                    qualityTier = 0
                    RelayCaptureService.setQualityTier(0)
                    sentVideoWindow = 0; droppedVideoWindow = 0; goodWindows = 0; windowStartedAt = 0L
                    lastFrameAt = System.currentTimeMillis()
                    sendMediaState()
                    return@Thread
                }
            }
        }.apply { isDaemon = true; start() }
    }

    /** Server refusals that retrying cannot fix: the session
     * is gone, the password is wrong, or we are logged out. */
    private fun isFatalRelayError(message: String): Boolean {
        val text = message.lowercase()
        return "invalid or expired" in text || "wrong share password" in text || "login required" in text
    }

    private fun onText(text: String) {
        val msg = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (msg.optString("type")) {
            "ready" -> {
                if (!ready.isDone) ready.complete(null)
                if (host) _session.value = _session.value?.copy(kind = msg.optString("kind", _session.value?.kind ?: "screen"))
                else _viewerName.value = msg.optString("host_username")
            }
            "error" -> {
                val message = msg.optString("message", "Share server error.")
                when {
                    !ready.isDone -> ready.completeExceptionally(IllegalStateException(message))
                    // A refusal retrying cannot fix ends the
                    // share; anything else (a stale host slot
                    // being reaped, rate limits) just keeps
                    // the reconnect loop trying.
                    isFatalRelayError(message) -> {
                        reconnectGeneration++
                        _reconnecting.value = false
                        _error.value = message
                        _state.value = State.ERROR
                        releaseCapture()
                    }
                    else -> onSocketLost()
                }
            }
            "host-reconnecting" -> if (!host) {
                _reconnecting.value = true
                _networkQuality.value = com.example.app.data.model.NetworkQuality.BAD
            }
            "host-back" -> if (!host) {
                _reconnecting.value = false
                lastFrameAt = System.currentTimeMillis()
            }
            "viewers" -> {
                _viewerCount.value = msg.optInt("count")
                _webViewerCount.value = msg.optInt("web_count")
                _appViewerCount.value = msg.optInt("app_count")
                // Clear only when NO viewer of any kind remains;
                // a publishing link (web) viewer counts too.
                if (msg.optInt("count") == 0) { _viewerName.value = ""; _viewerFrame.value = null; _viewerVideoOn.value = false; _viewerMicOn.value = false; if (host) _remoteVideoOn.value = false }
            }
            "peer-joined" -> if (host) _viewerName.value = msg.optString("username")
            "peer-left" -> if (host) { _viewerName.value = ""; _viewerFrame.value = null; _viewerVideoOn.value = false; _viewerMicOn.value = false; _remoteVideoOn.value = false }
            "peer-media" -> {
                // Media-state carries the opposite camera
                // on/off both ways; frame arrival (onBinary)
                // backs it up where the server only relays
                // it to the host.
                _remoteVideoOn.value = msg.optBoolean("video")
                if (msg.optBoolean("video")) lastRemoteVideoAt = System.currentTimeMillis()
                if (host) {
                    _viewerVideoOn.value = msg.optBoolean("video"); _viewerMicOn.value = msg.optBoolean("mic")
                    if (!_viewerVideoOn.value) _viewerFrame.value = null
                } else if (!msg.optBoolean("video") && _session.value?.kind == "camera") {
                    _remoteFrame.value = null
                }
            }
<<<<<<< HEAD
            "rx-stats" -> {
                // The other side is starving (its received-video
                // gap is over ~2 s): step our capture tier down
                // so the picture it gets is near-live again.
                // Rate-limited so a burst of reports (several
                // viewers) cannot slam the tier repeatedly.
                val gapMs = msg.optLong("gap_ms")
                if (gapMs > 2_000L) {
                    goodWindows = 0
                    val now = System.currentTimeMillis()
                    if (qualityTier > 0 && now - lastTierDowngradeAt >= 3_000L) {
                        qualityTier--
                        RelayCaptureService.setQualityTier(qualityTier)
                        lastTierDowngradeAt = now
                    }
                }
            }
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            "ended" -> if (!stopping) {
                reconnectGeneration++
                _reconnecting.value = false
                _state.value = State.ENDED
                releaseCapture()
            }
        }
    }

    private fun onBinary(data: ByteArray) {
        if (data.isEmpty()) return
        val expectedRole: Byte = if (host) 1 else 0
        if (data[0] != expectedRole) return
        lastFrameAt = System.currentTimeMillis()
        // Speaker off: the other side's voice is dropped
        // before decrypt, so it costs nothing and is never
        // heard — host and viewer alike.
        if (data.size > 1 && data[1].toInt() == 2 && !_speakerOn.value) return
        // Video: keep only the newest frame waiting to decode,
        // so a slow decode never builds a stale backlog.
        if (data.size > 1 && data[1].toInt() == 1) {
<<<<<<< HEAD
            rxVideoFramesWindow++
            rxVideoBytesWindow += data.size.toLong()
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            lastRemoteVideoAt = System.currentTimeMillis()
            _remoteVideoOn.value = true
            pendingRemoteVideo = data
            if (!remoteDecodeScheduled) {
                remoteDecodeScheduled = true
                decodeExecutor.execute {
                    while (true) {
                        val frame = pendingRemoteVideo ?: break
                        pendingRemoteVideo = null
<<<<<<< HEAD
=======
        pendingOutgoingVideo = null
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                        runCatching {
                            // Plaintext is the raw JPEG — the kind
                            // byte lives in the frame header
                            // (data[1]), not inside the ciphertext.
                            // Checking clear[0] == 1 here meant no
                            // frame ever displayed (v3.15.7).
                            val clear = decrypt(frame.copyOfRange(1, frame.size)) ?: return@runCatching
                            // Decode at display size, not
                            // source size: a 1280-wide web
                            // frame decoded full-size every
                            // ~100 ms is pure lag on a Go
                            // phone. Bounds first, then a
                            // power-of-two sample that keeps
                            // the long side <= ~960 px.
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(clear, 0, clear.size, bounds)
                            var sample = 1
                            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 960) sample *= 2
                            val bmp = BitmapFactory.decodeByteArray(
                                clear, 0, clear.size,
                                BitmapFactory.Options().apply { inSampleSize = sample },
                            ) ?: return@runCatching
                            if (host) { _viewerFrame.value = bmp; _viewerVideoOn.value = true } else _remoteFrame.value = bmp
                        }
                    }
                    remoteDecodeScheduled = false
                }
            }
            return
        }
        if (data.size > 1 && data[1].toInt() == 2) {
            audioExecutor.execute {
                runCatching {
                    // Raw PCM16LE, same as video: no kind byte
                    // inside the plaintext (v3.15.7).
                    val clear = decrypt(data.copyOfRange(1, data.size)) ?: return@execute
                    RelayAudioPlayer.play(clear)
                }
            }
        }
    }

    override fun onVideo(jpeg: ByteArray, width: Int, height: Int) {
        // Local preview only: every third frame, decoded
        // at half size on the decode executor. The full
        // frame still goes out untouched — this just stops
        // the preview stealing CPU from capture/encode.
        if (++previewFrameCount % 3 == 0 && !previewDecodeBusy) {
            previewDecodeBusy = true
            decodeExecutor.execute {
                runCatching {
                    val options = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)?.let { _localFrame.value = it }
                }
                previewDecodeBusy = false
            }
        }
        sendFrame(1, jpeg)
    }
    override fun onAudio(pcm: ByteArray) {
        if (!_micOn.value) return
        // Share mic was very quiet on the other side:
        // ~x1.8 software gain with soft clipping, here on
        // the share-only path (voice notes never pass
        // through this engine). AEC/NS/AGC stay as they are.
        var i = 0
        while (i + 1 < pcm.size) {
            var sample = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF))
            if (sample >= 32768) sample -= 65536
            var boosted = (sample * 1.8f).toInt()
            if (boosted > 28000) boosted = 28000 + ((boosted - 28000) * 0.2f).toInt()
            if (boosted < -28000) boosted = -28000 + ((boosted + 28000) * 0.2f).toInt()
            boosted = boosted.coerceIn(-32768, 32767)
            pcm[i] = (boosted and 0xFF).toByte()
            pcm[i + 1] = ((boosted shr 8) and 0xFF).toByte()
            i += 2
        }
        sendFrame(2, pcm)
    }
    override fun onMicLevel(level: Double) = Unit
    override fun onError(message: String) { _error.value = message; _state.value = State.ERROR; releaseCapture() }
    override fun onVideoStarted(kind: String) { val pending = captureStart ?: return; if (pending.kind == kind && !pending.result.isDone) pending.result.complete(null) }
    override fun onVideoStartFailed(kind: String, message: String) { val pending = captureStart ?: return; if (pending.kind == kind && !pending.result.isDone) pending.result.completeExceptionally(IllegalStateException(message)) }

    private fun sendFrame(kind: Int, payload: ByteArray) {
        if (_state.value != State.LIVE && _state.value != State.STARTING) return
        // While the socket is being rebuilt every frame is
        // stale on arrival — drop it here instead of queueing
        // a burst the viewer would have to skip through.
        if (_reconnecting.value) return
        if (kind == 1) {
            // Latest frame only (see pendingOutgoingVideo).
            pendingOutgoingVideo = payload
            if (outgoingVideoScheduled.compareAndSet(false, true)) {
                sendExecutor.execute {
                    try {
                        while (true) {
                            val frame = pendingOutgoingVideo ?: break
                            pendingOutgoingVideo = null
                            encryptAndSend(1, frame)
                        }
                    } finally {
                        outgoingVideoScheduled.set(false)
                        // A frame that landed between the last
                        // check and clearing the flag still
                        // needs its send scheduled.
                        val leftover = pendingOutgoingVideo
                        if (leftover != null &&
                            outgoingVideoScheduled.compareAndSet(false, true)
                        ) {
                            pendingOutgoingVideo = null
                            sendExecutor.execute {
                                try {
                                    encryptAndSend(1, leftover)
                                } finally {
                                    outgoingVideoScheduled.set(false)
                                }
                            }
                        }
                    }
                }
            }
            return
        }
        // Voice never queues behind video encrypt again.
        audioExecutor.execute { encryptAndSend(kind, payload) }
    }

    /** Encrypt one frame and put it on the socket. Video
     * runs on sendExecutor (latest-wins, see sendFrame),
     * voice on audioExecutor; seq counters stay per kind. */
    // Reused per frame (v4.3.0): creating a Cipher, key
    // spec and SecureRandom for every video frame cost
    // real time at share frame rates. Cipher is not
    // thread-safe and encrypt runs on two executors, so
    // each thread keeps its own.
    private val frameCipher = ThreadLocal.withInitial { Cipher.getInstance("AES/GCM/NoPadding") }
    private val frameRandom = SecureRandom()
    @Volatile private var frameKeySpec: SecretKeySpec? = null
    @Volatile private var frameKeyBytes: ByteArray? = null

<<<<<<< HEAD
    /** Target video bitrate for the current tier. A screen
     * host gets more than a camera sender (text needs the
     * bytes); a viewer publishing its camera inside a screen
     * share uses the camera targets. */
    private fun targetVideoBitrateBps(): Long {
        val screenHost = host && _session.value?.kind == "screen"
        return if (screenHost) {
            when (qualityTier) { 0 -> 600_000L; 2 -> 1_800_000L; else -> 1_100_000L }
        } else {
            when (qualityTier) { 0 -> 350_000L; 2 -> 1_100_000L; else -> 700_000L }
        }
    }

    /** Report received-video health to the other side every
     * ~2 s while LIVE. Metadata only (gap/frames/bytes) —
     * the media itself stays end-to-end encrypted. Old
     * servers/apps ignore the unknown text type. */
    private fun sendRxStatsIfDue() {
        val now = System.currentTimeMillis()
        if (now - lastRxStatsSentAt < 2_000L) return
        val ws = socket ?: return
        lastRxStatsSentAt = now
        val gapMs = if (lastRemoteVideoAt == 0L) 0L else now - lastRemoteVideoAt
        val frames = rxVideoFramesWindow
        val bytes = rxVideoBytesWindow
        rxVideoFramesWindow = 0
        rxVideoBytesWindow = 0L
        runCatching {
            ws.send(
                JSONObject().put("type", "rx-stats")
                    .put("gap_ms", gapMs)
                    .put("frames", frames)
                    .put("bytes", bytes)
                    .toString(),
            )
        }
    }

    private fun encryptAndSend(kind: Int, payload: ByteArray) {
        val secret = key ?: return
        // Byte-budget pacing: a frame that arrives before the
        // last frame's byte budget has elapsed is dropped
        // (and counted), so the send rate follows the tier's
        // target bitrate instead of the capture rate.
        if (kind == 1 && System.currentTimeMillis() < nextVideoSendAtMs) {
            droppedVideoWindow++
            adjustQualityIfNeeded()
            return
        }
=======
    private fun encryptAndSend(kind: Int, payload: ByteArray) {
        val secret = key ?: return
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        // Backpressure: if the socket still holds unsent
        // bytes, this video frame is already stale — drop
        // it so the next one goes out near-live.
        if (kind == 1 && (socket?.queueSize() ?: 0L) > MAX_QUEUED_VIDEO_BYTES) {
            droppedVideoWindow++
            adjustQualityIfNeeded()
            return
        }
        try {
            val seq = if (kind == 1) videoSeq++ else audioSeq++
            val nonce = ByteArray(12).also { frameRandom.nextBytes(it) }
            val spec = frameKeySpec?.takeIf { frameKeyBytes === secret }
                ?: SecretKeySpec(secret, "AES").also {
                    frameKeySpec = it
                    frameKeyBytes = secret
                }
            val cipher = frameCipher.get()
            cipher.init(Cipher.ENCRYPT_MODE, spec, GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad(kind, seq))
            val encrypted = cipher.doFinal(payload)
            val out = ByteBuffer.allocate(5 + 12 + encrypted.size).order(ByteOrder.BIG_ENDIAN).put(kind.toByte()).putInt(seq).put(nonce).put(encrypted).array()
<<<<<<< HEAD
            val accepted = socket?.send(ByteString.of(*out)) ?: false
            if (kind == 1) {
                if (accepted) {
                    // Pace the next frame by this frame's size:
                    // bytes*8 / target bitrate, capped so one
                    // huge frame cannot freeze the picture.
                    val budgetMs = (out.size.toLong() * 8L * 1_000L) / targetVideoBitrateBps()
                    nextVideoSendAtMs = System.currentTimeMillis() + minOf(budgetMs, 1_000L)
                    sentVideoWindow++
                } else {
                    droppedVideoWindow++
                }
=======
            socket?.send(ByteString.of(*out))
            if (kind == 1) {
                sentVideoWindow++
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                adjustQualityIfNeeded()
            }
        } catch (_: Exception) { }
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
<<<<<<< HEAD
                dropRatio > 0.6f && qualityTier > 0 -> {
                    // Severe dropping: straight to the bottom
                    // tier instead of one step per window.
                    qualityTier = 0
                    RelayCaptureService.setQualityTier(qualityTier)
                    goodWindows = 0
                }
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                dropRatio > 0.25f && qualityTier > 0 -> {
                    qualityTier--
                    RelayCaptureService.setQualityTier(qualityTier)
                    goodWindows = 0
                }
                droppedVideoWindow == 0 -> {
                    goodWindows++
<<<<<<< HEAD
                    if (goodWindows >= 4 && qualityTier < 2) {
=======
                    if (goodWindows >= 2 && qualityTier < 2) {
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                        qualityTier++
                        RelayCaptureService.setQualityTier(qualityTier)
                        goodWindows = 0
                    }
                }
                else -> goodWindows = 0
            }
            // The host's dot follows the same windows:
            // HD-clear only at the top tier with a clean
            // window, red when most frames are dying in the
            // queue, yellow in between. A viewer's dot comes
            // from frame arrival (the ticker) — what they
            // actually see — while these windows still drive
            // their own camera's capture tier.
            if (host) {
                _networkQuality.value = when {
                    _reconnecting.value || dropRatio >= 0.6f -> com.example.app.data.model.NetworkQuality.BAD
                    qualityTier == 2 && dropRatio < 0.1f -> com.example.app.data.model.NetworkQuality.GOOD
                    else -> com.example.app.data.model.NetworkQuality.SLOW
                }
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
<<<<<<< HEAD
            RelayCaptureService.setQualityTier(qualityTier)
            RelayCaptureService.startCamera(context, "front", "480")
=======
            RelayCaptureService.startCamera(context, "front", "720")
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        } else {
            RelayCaptureService.stopCamera()
            _localFrame.value = null
        }
    }
    fun setMic(enabled: Boolean) { _micOn.value = enabled; RelayCaptureService.setMicEnabled(context, enabled); sendMediaState() }
    fun switchCamera() { RelayCaptureService.switchCamera() }
    /** Speaker on/off for the other side's voice on this
     * phone. Off also drops already-queued audio so the
     * voice stops now, not after the backlog plays out. */
    fun setSpeaker(on: Boolean) {
        _speakerOn.value = on
        if (!on) RelayAudioPlayer.clearQueue()
    }

    fun stop() {
        _speakerOn.value = true
        _videoOn.value = false
        _micOn.value = false
        _remoteVideoOn.value = false; lastRemoteVideoAt = 0L
<<<<<<< HEAD
        qualityTier = 0; nextVideoSendAtMs = 0L
        rxVideoFramesWindow = 0; rxVideoBytesWindow = 0L; lastRxStatsSentAt = 0L; lastTierDowngradeAt = 0L
        sentVideoWindow = 0; droppedVideoWindow = 0; goodWindows = 0; windowStartedAt = 0L
=======
        qualityTier = 1; sentVideoWindow = 0; droppedVideoWindow = 0; goodWindows = 0; windowStartedAt = 0L
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        pendingRemoteVideo = null
        pendingOutgoingVideo = null
        reconnectGeneration++
        _reconnecting.value = false
        stopping = true
        if (_state.value == State.LIVE || _state.value == State.STARTING) _state.value = State.ENDED
        releaseCapture()
        socket?.close(1000, null); socket = null
        RelayAudioPlayer.stop()
        ShareAudioRouter.stop()
        _remoteFrame.value = null; _viewerFrame.value = null
        _viewerCount.value = 0; _webViewerCount.value = 0; _appViewerCount.value = 0; _viewerName.value = ""
        _localFrame.value = null
        _session.value?.takeIf { it.host }?.let { session -> Thread { kotlinx.coroutines.runBlocking { runCatching { api.revokeShare(token, session.roomId) } } }.start() }
    }

    private fun releaseCapture() {
        RelayCaptureService.listener = null
        RelayCaptureService.stopAll()
        // Error / host-ended paths land here without stop():
        // the borrowed audio route must still be given back.
        // (stop() calls this too; the router stop is a no-op
        // the second time.)
        if (_state.value != State.LIVE && _state.value != State.STARTING) {
            ShareAudioRouter.stop()
        }
    }
}
