package com.example.app.data.remote

import android.util.Base64
import com.example.app.data.model.DeliveryStatus
import com.example.app.data.model.IncomingMessage
import com.example.app.data.model.MessageKind
import com.example.app.data.model.OutgoingMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlin.math.roundToInt
import java.util.concurrent.TimeUnit

sealed interface SocketEvent {
    data class Incoming(val message: IncomingMessage) : SocketEvent
    data class Ack(val id: String) : SocketEvent
    data class Receipt(val id: String, val status: DeliveryStatus) : SocketEvent
    data class Typing(val from: String) : SocketEvent
    data class Presence(val username: String, val online: Boolean, val lastSeenAt: Long?) : SocketEvent
    data class Signal(val from: String, val payload: JSONObject) : SocketEvent
    data class PeerOffline(val to: String) : SocketEvent
    data class PeerRinging(val to: String) : SocketEvent
    data class Warning(val message: String) : SocketEvent
    /** The server refused this device socket (4401 unknown /
     * 4403 unapproved or deleted device): re-register the
     * phone device, then reconnect. */
    data class DeviceRefused(val deviceId: String) : SocketEvent
    data object Connected : SocketEvent
    data object Disconnected : SocketEvent
}

class TabutSocket(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _events = MutableSharedFlow<SocketEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<SocketEvent> = _events.asSharedFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val outbound = Channel<String>(Channel.UNLIMITED)
    private var webSocket: WebSocket? = null
    private var connectionJob: Job? = null
    private var sendJob: Job? = null
    private var heartbeatJob: Job? = null
    @Volatile private var lastFrameAt = 0L
    private var token: String? = null
    private var username: String = ""
    private var deviceId: String? = null
    @Volatile private var stopped = true
    @Volatile private var connecting = false
    @Volatile private var reconnectDelayMs = 1_000L

    // The server sends the recovery warning on every connect;
    // reconnects are frequent, so show it at most once per
    // 6 hours per app run instead of on every reconnect.
    @Volatile private var lastRecoveryWarningAt = 0L

    fun connect(newToken: String, newUsername: String, newDeviceId: String? = null) {
        if (!stopped && this.token == newToken && this.deviceId == newDeviceId && webSocket != null) return
        stop()
        deviceId = newDeviceId
        token = newToken
        username = newUsername
        stopped = false
        sendJob = scope.launch { drainOutbound() }
        heartbeatJob = scope.launch { heartbeat() }
        openConnection()
    }

    /**
     * Text heartbeat every 25s (v3.15.0). OkHttp's protocol
     * ping alone was NOT enough: the server only counts text
     * frames as proof of life, so 60s after connecting (or
     * after the last message) it treated this socket as dead,
     * stored incoming messages instead of delivering them
     * live, and they only surfaced on the next reconnect —
     * "message ashe na, ashleo derite ashe". The web client
     * always sent this text ping, which is why web was fine.
     * The server answers each ping with a pong; if nothing at
     * all arrives for 70s the socket is silently dead (mobile
     * NAT), so force a reconnect instead of trusting it.
     */
    private suspend fun heartbeat() {
        while (!stopped) {
            delay(25_000)
            if (stopped || !_connected.value) continue
            val silenceMs = System.currentTimeMillis() - lastFrameAt
            if (lastFrameAt > 0 && silenceMs > 70_000) {
                webSocket?.cancel()
            } else {
                webSocket?.send("{\"type\":\"ping\"}")
            }
        }
    }

    private fun openConnection() {
        val currentToken = token ?: return
        if (stopped || connecting || _connected.value) return
        connecting = true
        val request = Request.Builder().url(ApiConfig.websocketUrl(currentToken, deviceId)).get().build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                connecting = false
                if (stopped) {
                    webSocket.cancel()
                    return
                }
                reconnectDelayMs = 1_000L
                lastFrameAt = System.currentTimeMillis()
                _connected.value = true
                scope.launch { _events.emit(SocketEvent.Connected) }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastFrameAt = System.currentTimeMillis()
                handleFrame(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                connecting = false
                if (this@TabutSocket.webSocket === webSocket) this@TabutSocket.webSocket = null
                _connected.value = false
                scope.launch { _events.emit(SocketEvent.Disconnected) }
                scheduleReconnect()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                connecting = false
                if (this@TabutSocket.webSocket === webSocket) this@TabutSocket.webSocket = null
                _connected.value = false
                scope.launch { _events.emit(SocketEvent.Disconnected) }
                val refusedDevice = deviceId
                if (refusedDevice != null && (code == 4401 || code == 4403)) {
                    // This device is unknown or unapproved on the
                    // server (unlinked, or the server was reset).
                    // Reconnecting would loop on the same refusal;
                    // stop and let the app re-register the device.
                    stopped = true
                    scope.launch { _events.emit(SocketEvent.DeviceRefused(refusedDevice)) }
                    return
                }
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (stopped) return
        connectionJob?.cancel()
        val wait = reconnectDelayMs
        reconnectDelayMs = (reconnectDelayMs * 2).coerceAtMost(30_000L)
        connectionJob = scope.launch {
            delay(wait)
            if (!stopped && !_connected.value) openConnection()
        }
    }

    /** Reconnect right away (app returned to foreground, network
     * came back, or a push woke us) instead of waiting out the
     * backoff. Safe to call when already connected. */
    fun reconnectNow() {
        if (stopped || _connected.value) return
        reconnectDelayMs = 1_000L
        connectionJob?.cancel()
        openConnection()
    }

    private suspend fun drainOutbound() {
        for (frame in outbound) {
            while (!stopped && !_connected.value) delay(150)
            if (stopped) break
            val socket = webSocket
            if (socket == null) {
                // Keep the frame at the front by re-queueing after a short wait.
                delay(200)
                outbound.send(frame)
                continue
            }
            val sent = socket.send(frame)
            if (!sent) {
                delay(200)
                outbound.send(frame)
            }
        }
    }

    fun send(message: OutgoingMessage): Boolean {
        val envelope = JSONObject()
            .put("from", username)
            .put("kind", message.kind.wire)
            .put("text", message.text)
            // The logical message id rides inside the envelope so
            // every per-device copy of one message dedups to a
            // single stored message on the receiving phone.
            .put("mid", message.logicalId ?: message.id)
        message.mediaId?.let { envelope.put("media_id", it) }
        message.mediaKind?.let { envelope.put("media_kind", it) }
        message.fileName?.let { envelope.put("file_name", it) }
        message.mediaKeyWire?.let { envelope.put("media_key", it) }
        message.replyTo?.let { envelope.put("reply_to", it) }
        message.replySender?.let { envelope.put("reply_sender", it) }
        if (message.replyMine) envelope.put("reply_mine", true)
        message.replyKind?.let { envelope.put("reply_kind", it) }
        message.replyId?.let { envelope.put("reply_id", it) }
        if (message.durationSec > 0) envelope.put("duration_sec", message.durationSec)
        if (message.viewOnce) envelope.put("view_once", true)
        if (message.waveform.isNotEmpty()) {
            envelope.put("waveform", message.waveform.joinToString("") { ((it.coerceIn(0.0, 1.0) * 9).roundToInt()).toString() })
        }

        val encoded = Base64.encodeToString(envelope.toString().toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        val frameJson = JSONObject()
            .put("type", "send")
            .put("to", message.to)
            .put("envelope", encoded)
            .put("id", message.id)
            .put("client_msg_id", message.id)
        // Multi-device: seal this frame for one device only, or
        // mark it as a sync copy for my own other device.
        message.toDevice?.takeIf { it.isNotBlank() }?.let { frameJson.put("to_device", it) }
        if (message.sync) frameJson.put("sync", true)
        return outbound.trySend(frameJson.toString()).isSuccess
    }

    fun sendAck(id: String) {
        if (id.isBlank()) return
        outbound.trySend(JSONObject().put("type", "ack").put("id", id).toString())
    }

    fun sendReceipt(id: String, kind: String, to: String) {
        if (id.isBlank() || to.isBlank()) return
        outbound.trySend(JSONObject().put("type", kind).put("id", id).put("to", to).toString())
    }

    fun sendTyping(to: String, toDevice: String? = null) {
        if (to.isBlank()) return
        val frame = JSONObject().put("type", "typing").put("to", to)
        toDevice?.takeIf { it.isNotBlank() }?.let { frame.put("to_device", it) }
        outbound.trySend(frame.toString())
    }

    fun sendSignal(to: String, payload: JSONObject) {
        outbound.trySend(JSONObject().put("type", "signal").put("to", to).put("payload", payload).toString())
    }

    private fun handleFrame(raw: String) {
        val data = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (val type = data.optString("type")) {
            "pong", "error" -> Unit
            "message" -> {
                val id = data.optString("id")
                val envelope = data.optString("envelope")
                val message = decodeEnvelope(id, data.optString("from"), envelope, data.optBoolean("sync", false))
                scope.launch { _events.emit(SocketEvent.Incoming(message)) }
            }
            "sent", "queued" -> data.optString("id").takeIf { it.isNotBlank() }?.let {
                scope.launch { _events.emit(SocketEvent.Ack(it)) }
            }
            "delivered", "read" -> data.optString("id").takeIf { it.isNotBlank() }?.let {
                val status = if (type == "read") DeliveryStatus.READ else DeliveryStatus.DELIVERED
                scope.launch { _events.emit(SocketEvent.Receipt(it, status)) }
            }
            "typing" -> data.optString("from").takeIf { it.isNotBlank() }?.let {
                scope.launch { _events.emit(SocketEvent.Typing(it)) }
            }
            "presence" -> scope.launch {
                _events.emit(
                    SocketEvent.Presence(
                        data.optString("username"),
                        data.optBoolean("online", false),
                        if (data.isNull("last_seen_at")) null else data.optLong("last_seen_at"),
                    )
                )
            }
            "signal" -> data.optJSONObject("payload")?.let { payload ->
                scope.launch { _events.emit(SocketEvent.Signal(data.optString("from"), payload)) }
            }
            "signal_offline" -> data.optString("to").takeIf { it.isNotBlank() }?.let {
                scope.launch { _events.emit(SocketEvent.PeerOffline(it)) }
            }
            "signal_ringing" -> data.optString("to").takeIf { it.isNotBlank() }?.let {
                scope.launch { _events.emit(SocketEvent.PeerRinging(it)) }
            }
            "recovery_warning" -> data.optString("message").takeIf { it.isNotBlank() }?.let { message ->
                val now = System.currentTimeMillis()
                if (now - lastRecoveryWarningAt > 6 * 60 * 60 * 1000L) {
                    lastRecoveryWarningAt = now
                    scope.launch { _events.emit(SocketEvent.Warning(message)) }
                }
            }
        }
    }

    private fun decodeEnvelope(id: String, fromUserId: String, encoded: String, sync: Boolean = false): IncomingMessage {
        val raw = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull()
            ?.let { String(it, StandardCharsets.UTF_8) } ?: encoded
        val data = runCatching { JSONObject(raw) }.getOrElse {
            return IncomingMessage(
                id = id.ifBlank { UUID.randomUUID().toString() },
                fromUserId = fromUserId,
                fromUsername = "",
                kind = MessageKind.TEXT,
                text = raw,
                mediaId = null, mediaKind = null, fileName = null, groupId = null,
                durationSec = 0, replyTo = null, replySender = null, replyMine = false,
                replyKind = null, replyId = null, encrypted = false, decryptFailed = false, rawText = raw,
                sync = sync, viaDevice = deviceId != null,
            )
        }
        val wireText = data.optString("text")
        val wireMediaKey = data.optString("media_key").takeIf { it.isNotBlank() }
        val encrypted = wireText.startsWith("e2ee1.") || wireText.startsWith("e2ee2.") || wireText.startsWith("e2ee3.") || wireText.startsWith("e2eeg1.") ||
            wireMediaKey?.startsWith("e2ee1.") == true || wireMediaKey?.startsWith("e2ee2.") == true || wireMediaKey?.startsWith("e2ee3.") == true
        // The server stores a missed-call envelope for a call
        // that never reached this phone (app closed/offline).
        // Map it to a SYSTEM call record so it renders as the
        // red missed-call pill, not a plain text bubble.
        val missedCall = data.optString("kind") == "missed-call"
        val missedText = if (data.optBoolean("is_video", false)) "📹 Missed video call" else "📞 Missed voice call"
        return IncomingMessage(
            id = id.ifBlank { UUID.randomUUID().toString() },
            fromUserId = fromUserId,
            fromUsername = data.optString("from"),
            kind = if (missedCall) MessageKind.SYSTEM else MessageKind.fromWire(data.optString("kind")),
            text = when {
                missedCall -> missedText
                encrypted -> "This message couldn’t be decrypted yet."
                else -> wireText
            },
            mediaId = data.optString("media_id").takeIf { it.isNotBlank() },
            mediaKind = data.optString("media_kind").takeIf { it.isNotBlank() },
            fileName = data.optString("file_name").takeIf { it.isNotBlank() },
            groupId = data.optString("group_id").takeIf { it.isNotBlank() },
            durationSec = data.optInt("duration_sec", 0),
            replyTo = data.optString("reply_to").takeIf { it.isNotBlank() && !it.startsWith("e2ee") },
            replySender = data.optString("reply_sender").takeIf { it.isNotBlank() },
            replyMine = data.optBoolean("reply_mine", false),
            replyKind = data.optString("reply_kind").takeIf { it.isNotBlank() },
            replyId = data.optString("reply_id").takeIf { it.isNotBlank() },
            encrypted = encrypted,
            decryptFailed = encrypted,
            rawText = wireText,
            mediaKeyWire = wireMediaKey,
            viewOnce = data.optBoolean("view_once", false),
            waveform = data.optString("waveform").map { c -> (c.digitToIntOrNull() ?: 0) / 9.0 },
            logicalId = data.optString("mid").takeIf { it.isNotBlank() } ?: id.substringBefore('~'),
            sync = sync,
            viaDevice = deviceId != null,
        )
    }

    fun stop() {
        stopped = true
        connecting = false
        connectionJob?.cancel()
        connectionJob = null
        sendJob?.cancel()
        sendJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        _connected.value = false
        webSocket?.cancel()
        webSocket = null
        while (outbound.tryReceive().isSuccess) { /* drain stale frames */ }
    }
}
