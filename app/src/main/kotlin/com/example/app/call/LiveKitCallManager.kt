package com.example.app.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.PowerManager
<<<<<<< HEAD
import android.util.Log
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.notify.MessageNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import livekit.org.webrtc.AudioSource
import livekit.org.webrtc.AudioTrack
import livekit.org.webrtc.Camera2Enumerator
import livekit.org.webrtc.CameraVideoCapturer
import livekit.org.webrtc.DataChannel
import livekit.org.webrtc.DefaultVideoDecoderFactory
import livekit.org.webrtc.DefaultVideoEncoderFactory
import livekit.org.webrtc.EglBase
import livekit.org.webrtc.IceCandidate
import livekit.org.webrtc.MediaConstraints
import livekit.org.webrtc.MediaStream
import livekit.org.webrtc.PeerConnection
import livekit.org.webrtc.PeerConnectionFactory
import livekit.org.webrtc.RtpParameters
import livekit.org.webrtc.RtpReceiver
import livekit.org.webrtc.RtpTransceiver
import livekit.org.webrtc.SdpObserver
import livekit.org.webrtc.SessionDescription
import livekit.org.webrtc.SurfaceTextureHelper
import livekit.org.webrtc.SurfaceViewRenderer
import livekit.org.webrtc.VideoCapturer
import livekit.org.webrtc.VideoSource
import livekit.org.webrtc.VideoTrack
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.WeakHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class CallPhase { IDLE, DIALING, INCOMING, CONNECTING, CONNECTED, ENDED }

/** Where call audio actually goes. Bluetooth only when a
 * Bluetooth headset is connected, earpiece by default, speaker
 * only when chosen. */
enum class AudioRoute { EARPIECE, SPEAKER, BLUETOOTH, WIRED }

/** "05:32" under an hour, "1:05:32" after that. */
fun formatCallDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%02d:%02d".format(minutes, seconds)
}

@androidx.compose.runtime.Immutable
data class CallState(
    val phase: CallPhase = CallPhase.IDLE,
    val peer: String = "",
    val peerName: String = "",
    val video: Boolean = false,
    val muted: Boolean = false,
    val cameraOn: Boolean = false,
    val audioRoute: AudioRoute = AudioRoute.EARPIECE,
    val bluetoothAvailable: Boolean = false,
    val wiredAvailable: Boolean = false,
    val bluetoothName: String = "",
    val remoteVideo: VideoTrack? = null,
    /** Every remote camera in the call (group calls show them all). */
    val remoteVideos: List<VideoTrack> = emptyList(),
    /** Group call: the other members invited (usernames). Empty = 1:1 call. */
    val groupMembers: List<String> = emptyList(),
    /** Group call: total people in the group, for the header line. */
    val groupSize: Int = 0,
    val remoteAudio: AudioTrack? = null,
    val localVideo: VideoTrack? = null,
    val localAudio: AudioTrack? = null,
    val elapsedSeconds: Long = 0,
    val error: String = "",
    /** True when this call's media is end-to-end encrypted. */
    val e2ee: Boolean = false,
    /** Live link health for the quality dot: GOOD = HD-clear,
     * SLOW = weak link, BAD = very bad or no network. */
    val networkQuality: com.example.app.data.model.NetworkQuality = com.example.app.data.model.NetworkQuality.GOOD,
    /** True while the call is rejoining after a network drop.
     * The call itself stays up — only the End button, the
     * peer ending, or a fatal failure ends it. */
    val reconnecting: Boolean = false,
)

/**
 * Peer-to-peer WebRTC calls (no LiveKit, no SFU). Media flows
 * phone-to-phone with DTLS-SRTP; when NATs block a direct path,
 * Cloudflare TURN relays packets it cannot decrypt. Signaling
 * (SDP offer/answer, ICE candidates) is sealed with the existing
 * E2EE message ratchet before it touches the server, so the
 * server only relays ciphertext invites/answers/candidates.
 * Group calls are a mesh: one PeerConnection per member, each
 * with its own sealed offer. A group callee answers the caller
 * only (thin callee, as before) — members do not mesh with
 * each other yet.
 */
class LiveKitCallManager(
    context: Context,
    private val api: ApiClient,
    private val repository: ChatRepository,
    private val e2ee: com.example.app.data.remote.E2eeService,
    private val session: () -> Session?,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(CallState())
    val state: StateFlow<CallState> = _state.asStateFlow()

    /** One mesh leg: a PeerConnection to one other person. */
    private inner class PeerLeg(val username: String) {
        var pc: PeerConnection? = null
        var remoteVideo: VideoTrack? = null
        var remoteAudio: AudioTrack? = null
        var remoteDescriptionSet = false
        val pendingRemoteIce = mutableListOf<IceCandidate>()
        val pendingLocalIce = mutableListOf<IceCandidate>()
        var inviteSent = false
        var iceFlushJob: Job? = null
        var iceFlushInProgress = false
        var iceFlushFailures = 0
        var restartJob: Job? = null
        var restartAttempt = 0
        var connected = false
    }

    private val peers = LinkedHashMap<String, PeerLeg>()
    private var callId = ""
    /** Async begin/accept setup. Cancelled by endCall so a
     * hangup during TURN/key/SDP work cannot resurrect media
     * or signaling after teardown. The generation is a second
     * guard for awaits that complete despite cancellation
     * (and for a new call started before an old setup returns). */
    private var setupJob: Job? = null
    private var callGeneration = 0L
    /** Caller ICE that arrived before accept() created the
     * callee PeerLeg (during ringing, or while the invite was
     * still being unsealed), keyed by sender to call_id.
     * Drained into the leg in accept(). */
    private val earlyRemoteIce = LinkedHashMap<Pair<String, String>, MutableList<IceCandidate>>()
    /** Sealed SDP offer from the invite, held until accept. */
    private var pendingOfferSdp = ""
    /** True while an incoming call rings from the FCM push alone
     * and the real invite (with the sealed offer) is still on
     * its way over the socket. */
    private var awaitingOffer = false
    /** The user tapped Answer before the invite arrived. */
    private var acceptQueued = false
    private var outgoing = false
    private var recordChatId = ""
    private var recordPeerName = ""
    private var recordIsGroup = false
    private var inviteSent = false
    private var connectedAtMs = 0L
    private val recordedCallIds = mutableSetOf<String>()
    private var groupCall = false
    private var invitedMembers: MutableSet<String> = mutableSetOf()
    private var declinedMembers: MutableSet<String> = mutableSetOf()
    /** Cached phone-device id per peer for sealing signaling. */
    private val sealDeviceIds = mutableMapOf<String, String?>()
    private var elapsedJob: Job? = null
    private var ringJob: Job? = null
    private var connectTimeoutJob: Job? = null
    private var qualityJob: Job? = null
    @Volatile private var networkOffline = false
    private var cleanupJob: Job? = null
    private var ringbackJob: Job? = null
    private var ringbackTone: ToneGenerator? = null
    private var ringtonePlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var routePickedByUser = false

    /** Go-edition and other low-memory phones publish 360p
     * instead of 720p so audio always survives and video
     * stays smooth. */
    private val lowEndDevice: Boolean by lazy {
        com.example.app.util.DeviceProfile.isLowEnd(appContext)
    }
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    // ---- Shared WebRTC plumbing (process-lifetime) ----
<<<<<<< HEAD
    // Audio and video factories are separate on purpose: an
    // audio-only call must never create the EGL context or
    // the video codec factories. On some phones that native
    // video init is exactly what dies, and it used to take
    // plain voice calls down with it (v4.3.2). A later video
    // call still builds the video factory on first use.
    private val eglBase: EglBase by lazy { EglBase.create() }
    @Volatile private var peerConnectionFactoryInitialized = false
    private fun ensurePeerConnectionFactoryInitialized() {
        if (peerConnectionFactoryInitialized) return
        synchronized(this) {
            if (peerConnectionFactoryInitialized) return
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(appContext)
                    .setEnableInternalTracer(false)
                    .createInitializationOptions(),
            )
            peerConnectionFactoryInitialized = true
        }
    }
    private val audioFactory: PeerConnectionFactory by lazy {
        ensurePeerConnectionFactoryInitialized()
        PeerConnectionFactory.builder()
            .createPeerConnectionFactory()
    }
    private val videoFactory: PeerConnectionFactory by lazy {
        ensurePeerConnectionFactoryInitialized()
=======
    private val eglBase: EglBase by lazy { EglBase.create() }
    private val factory: PeerConnectionFactory by lazy {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions(),
        )
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(
                DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true),
            )
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
    }
<<<<<<< HEAD
    /** Factory for the current call: local tracks and every
     * PeerConnection of one call come from the same factory. */
    private var activeFactory: PeerConnectionFactory? = null
    private fun factoryFor(video: Boolean): PeerConnectionFactory =
        if (video) videoFactory else audioFactory
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    private val initializedRenderers: MutableSet<SurfaceViewRenderer> =
        java.util.Collections.newSetFromMap(WeakHashMap())

    // ---- Local media for the current call ----
    private var localAudioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var localVideoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var videoCapturer: VideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null
    private var cameraCapturing = false

    init {
        runCatching {
            val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            connectivity.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onLost(network: android.net.Network) {
                    networkOffline = true
                    if (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.CONNECTED)) {
                        _state.value = _state.value.copy(networkQuality = com.example.app.data.model.NetworkQuality.BAD)
                    }
                }

                override fun onAvailable(network: android.net.Network) {
                    networkOffline = false
                }
            })
        }
        runCatching {
            audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) = refreshAvailability()
                override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) = refreshAvailability()
            }, Handler(appContext.mainLooper))
        }
        scope.launch {
            repository.callEvents.collect { signal ->
                runCatching {
                    if (session() != null) handleSignal(signal.payload.optString("from").ifBlank { signal.from }, signal.payload)
                }
            }
        }
        scope.launch {
            repository.serverMissedCallEvents.collect { from ->
                if (awaitingOffer && from == _state.value.peer) {
                    if (callId.isNotBlank()) recordedCallIds.add(callId)
                    endCall(notifyPeer = false, reason = "Missed call")
                }
            }
        }
        scope.launch {
            repository.peerOfflineEvents.collect { peer ->
                val current = _state.value
                if (!outgoing || current.phase !in listOf(CallPhase.DIALING, CallPhase.CONNECTING)) return@collect
                if (groupCall) {
                    if (peer in invitedMembers) {
                        declinedMembers += peer
                        if (invitedMembers.isNotEmpty() && declinedMembers.containsAll(invitedMembers)) {
                            fail("No one is online")
                        }
                    }
                } else if (current.peer == peer) {
                    fail("User is offline")
                }
            }
        }
    }

    private fun refreshAvailability() {
        if (_state.value.phase == CallPhase.IDLE) return
        val availability = detectAvailability()
        _state.value = _state.value.copy(
            bluetoothAvailable = availability.first,
            wiredAvailable = availability.second,
            bluetoothName = availability.third,
        )
    }

    private fun checkCallGeneration(generation: Long) {
        if (generation != callGeneration) {
            throw CancellationException("Call setup superseded")
        }
    }

    private fun bufferEarlyRemoteIce(from: String, iceCallId: String, candidates: List<IceCandidate>) {
        if (from.isBlank() || iceCallId.isBlank() || candidates.isEmpty()) return
        // Bound the pre-leg buffer: a real call produces far
        // fewer candidates/keys than these caps.
        while (earlyRemoteIce.size >= 8 &&
            !earlyRemoteIce.containsKey(from to iceCallId)
        ) {
            earlyRemoteIce.remove(earlyRemoteIce.keys.first())
        }
        val buffered = earlyRemoteIce.getOrPut(from to iceCallId) { mutableListOf() }
        for (candidate in candidates) {
            if (buffered.size >= 100) break
            buffered += candidate
        }
    }

    private fun takeEarlyRemoteIce(from: String, iceCallId: String): List<IceCandidate> =
        earlyRemoteIce.remove(from to iceCallId).orEmpty()

    fun start(peer: String, displayName: String, video: Boolean) {
        if (peer.isBlank()) return
<<<<<<< HEAD
        // The click path itself is guarded: a synchronous
        // failure here must show an error, never close the app.
        try {
            beginCall(peer, displayName, video, listOf(peer), isGroup = false)
        } catch (e: Throwable) {
            onCallSetupFailure("Could not start the call", e, peer, displayName, video)
        }
=======
        beginCall(peer, displayName, video, listOf(peer), isGroup = false)
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    }

    /** Group call: mesh, one sealed offer per member. */
    fun startGroup(groupChatId: String, groupName: String, members: List<String>, video: Boolean) {
<<<<<<< HEAD
        try {
            startGroupInternal(groupChatId, groupName, members, video)
        } catch (e: Throwable) {
            onCallSetupFailure("Could not start the call", e, groupChatId, groupName, video)
        }
    }

    private fun startGroupInternal(groupChatId: String, groupName: String, members: List<String>, video: Boolean) {
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        val current = session() ?: return
        val invitees = members.map { it.trim() }
            .filter { it.isNotBlank() && !it.equals(current.username, true) }
            .distinctBy { it.lowercase() }
        if (invitees.isEmpty()) {
            showEndedError(
                groupChatId,
                groupName,
                video,
                "This group has no other members to call yet. Add someone to the group first.",
            )
            return
        }
        beginCall(groupChatId, groupName, video, invitees, isGroup = true)
    }

    private fun showEndedError(peerKey: String, displayName: String, video: Boolean, message: String) {
        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) return
        cleanupJob?.cancel()
        _state.value = CallState(
            phase = CallPhase.ENDED,
            peer = peerKey,
            peerName = displayName,
            video = video,
            error = message,
        )
        cleanupJob = scope.launch {
            delay(3500)
            if (_state.value.phase == CallPhase.ENDED) _state.value = CallState()
        }
    }

    fun dismissEnded() {
        if (_state.value.phase != CallPhase.ENDED) return
        cleanupJob?.cancel()
        _state.value = CallState()
    }

<<<<<<< HEAD
    /** One failure path for call setup. WebRTC native/factory
     * failures are [Error]s (UnsatisfiedLinkError,
     * NoClassDefFoundError, …), not Exceptions — catching only
     * Exception let them kill the whole app on the call
     * button (v4.3.2). Log the stack and show a plain message
     * with the error class so the cause is visible on screen. */
    private fun onCallSetupFailure(
        prefix: String,
        e: Throwable,
        peerKey: String = _state.value.peer,
        displayName: String = _state.value.peerName,
        video: Boolean = _state.value.video,
    ) {
        Log.e("TabutCall", "$prefix: ${e.javaClass.name}: ${e.message}", e)
        val detail = e.message?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""
        val message = "$prefix (${e.javaClass.simpleName}$detail)"
        if (_state.value.phase == CallPhase.IDLE || _state.value.phase == CallPhase.ENDED) {
            showEndedError(peerKey, displayName, video, message)
        } else {
            fail(message)
        }
    }

=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    private fun beginCall(peerKey: String, displayName: String, video: Boolean, invitees: List<String>, isGroup: Boolean) {
        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) return
        val current = session() ?: return
        cleanupJob?.cancel()
        outgoing = true
        groupCall = isGroup
        recordChatId = if (isGroup) peerKey else "live-$peerKey"
        recordPeerName = displayName.ifBlank { peerKey }
        recordIsGroup = isGroup
        inviteSent = false
        connectedAtMs = 0L
        invitedMembers = mutableSetOf()
        declinedMembers = mutableSetOf()
        sealDeviceIds.clear()
        routePickedByUser = false
        pendingOfferSdp = ""
        awaitingOffer = false
        acceptQueued = false
        callId = "tabut-${UUID.randomUUID()}"
        val generation = ++callGeneration
        setupJob?.cancel()
        earlyRemoteIce.clear()
        val availability = detectAvailability()
        _state.value = CallState(
            phase = CallPhase.DIALING,
            peer = peerKey,
            peerName = displayName.ifBlank { peerKey },
            video = video,
            cameraOn = video,
            groupMembers = if (isGroup) invitees else emptyList(),
            groupSize = if (isGroup) invitees.size + 1 else 0,
            audioRoute = preferredRoute(availability),
            bluetoothAvailable = availability.first,
            wiredAvailable = availability.second,
            bluetoothName = availability.third,
        )
        acquireWakeLock()
        ensureCallService()
        applyAudioRoute(_state.value.audioRoute)
        setupJob = scope.launch {
            try {
                e2ee.ensureOwnKey()
                checkCallGeneration(generation)
                val iceServers = api.turnIce(current.token)
                checkCallGeneration(generation)
                // Local media first so the self preview shows
                // while the peer is still ringing.
                createLocalMedia(video)
                // One PeerConnection + sealed offer per invitee.
                // A member whose signaling cannot be sealed is
                // skipped; if nobody can be sealed for, the
                // call does not start (fail closed).
                val sealedInvites = mutableListOf<Pair<String, String>>()
                for (member in invitees) {
                    checkCallGeneration(generation)
                    repository.warmPeerKey(member)
                    val leg = PeerLeg(member)
                    peers[member] = leg
                    leg.pc = createPeerConnection(leg, iceServers)
                    attachLocalTracks(leg)
                    val offer = createOffer(leg.pc!!)
                    checkCallGeneration(generation)
                    setLocalDescription(leg.pc!!, offer)
                    checkCallGeneration(generation)
                    val sealed = sealFor(member, JSONObject().put("sdp_offer", offer.description).toString())
                    checkCallGeneration(generation)
                    if (sealed == null) {
                        closeLeg(leg)
                        peers.remove(member)
                    } else {
                        sealedInvites += member to sealed
                    }
                }
                if (sealedInvites.isEmpty()) {
                    throw IllegalStateException(
                        "Could not set up an encrypted call. The other phone's encryption key is not ready yet — ask them to open Tabut once, then try again.",
                    )
                }
                checkCallGeneration(generation)
                invitedMembers = sealedInvites.map { it.first }.toMutableSet()
                inviteSent = true
                for ((member, sealed) in sealedInvites) {
                    peers[member]?.inviteSent = true
                    signal(member, JSONObject().put("kind", "call-invite").put("protocol", "tabut-webrtc-v1")
                        .put("room", callId).put("call_id", callId).put("isVideo", video).put("is_video", video)
                        .put("sealed", sealed)
                        .put("group", isGroup)
                        .put("group_id", if (isGroup) peerKey else "")
                        .put("group_name", if (isGroup) displayName else "")
                        .put("group_size", if (isGroup) invitees.size + 1 else 0)
                        .put("from", current.username).put("from_name", current.username))
                    peers[member]?.let { flushLocalIce(it) }
                }
                ringJob?.cancel()
                ringJob = scope.launch {
                    delay(45_000)
                    if (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING)) {
                        fail("No answer")
                    }
                }
                checkCallGeneration(generation)
                startRingback()
            } catch (e: CancellationException) {
                throw e
<<<<<<< HEAD
            } catch (e: Throwable) {
                if (generation == callGeneration) {
                    onCallSetupFailure("Could not start the call", e, peerKey, displayName, video)
=======
            } catch (e: Exception) {
                if (generation == callGeneration) {
                    fail(e.message ?: "Could not start the call.")
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                }
            }
        }
    }

    /**
     * The FCM `call` push landed: ring now, before the socket
     * has reconnected and delivered the held invite. Answering
     * early queues the accept until the sealed offer arrives.
     */
    fun onCallPush(fromUser: String, video: Boolean, room: String) {
        if (fromUser.isBlank()) return
        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) return
        if (session() == null) return
        callGeneration++
        setupJob?.cancel()
        setupJob = null
        earlyRemoteIce.keys.retainAll { it.first == fromUser && it.second == room }
        callId = room
        outgoing = false
        groupCall = false
        recordChatId = "live-$fromUser"
        recordPeerName = fromUser
        recordIsGroup = false
        inviteSent = true
        connectedAtMs = 0L
        invitedMembers = mutableSetOf()
        declinedMembers = mutableSetOf()
        sealDeviceIds.clear()
        routePickedByUser = false
        pendingOfferSdp = ""
        awaitingOffer = true
        acceptQueued = false
        ringJob?.cancel()
        val availability = detectAvailability()
        _state.value = CallState(
            phase = CallPhase.INCOMING,
            peer = fromUser,
            peerName = fromUser,
            video = video,
            audioRoute = when {
                availability.first -> AudioRoute.BLUETOOTH
                availability.second -> AudioRoute.WIRED
                else -> AudioRoute.SPEAKER
            },
            bluetoothAvailable = availability.first,
            wiredAvailable = availability.second,
            bluetoothName = availability.third,
        )
        acquireWakeLock()
        startIncomingRing()
        if (!ensureCallService()) {
            MessageNotifier.notifyIncomingCall(appContext, fromUser, video)
        }
        ringJob = scope.launch {
            delay(45_000)
            if (_state.value.phase == CallPhase.INCOMING) endCall(notifyPeer = true, reason = "No answer")
        }
    }

    fun accept() {
<<<<<<< HEAD
        // Guarded like the outgoing click path: answering must
        // never close the app either.
        try {
            acceptInternal()
        } catch (e: Throwable) {
            onCallSetupFailure("Could not answer the call", e)
        }
    }

    private fun acceptInternal() {
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        val snapshot = _state.value
        if (snapshot.phase != CallPhase.INCOMING) return
        val current = session() ?: return
        if (pendingOfferSdp.isBlank()) {
            if (awaitingOffer) {
                acceptQueued = true
                stopIncomingRing()
                _state.value = snapshot.copy(phase = CallPhase.CONNECTING, error = "", cameraOn = snapshot.video)
                ringJob?.cancel()
                ringJob = scope.launch {
                    delay(30_000)
                    if (awaitingOffer && acceptQueued) endCall(notifyPeer = false, reason = "No answer")
                }
                return
            }
            fail("Encrypted call offer missing")
            return
        }
        outgoing = false
        ringJob?.cancel()
        stopIncomingRing()
        MessageNotifier.cancelIncomingCall(appContext)
        val availability = detectAvailability()
        _state.value = snapshot.copy(
            phase = CallPhase.CONNECTING,
            error = "",
            cameraOn = snapshot.video,
            audioRoute = if (routePickedByUser) snapshot.audioRoute else preferredRoute(availability),
            bluetoothAvailable = availability.first,
            wiredAvailable = availability.second,
            bluetoothName = availability.third,
        )
        applyAudioRoute(_state.value.audioRoute)
        val generation = ++callGeneration
        setupJob?.cancel()
        setupJob = scope.launch {
            try {
                val iceServers = api.turnIce(current.token)
                checkCallGeneration(generation)
                createLocalMedia(snapshot.video)
                val leg = PeerLeg(snapshot.peer)
                peers[snapshot.peer] = leg
                leg.pc = createPeerConnection(leg, iceServers)
                attachLocalTracks(leg)
                leg.inviteSent = true
                setRemoteDescription(
                    leg.pc!!,
                    SessionDescription(SessionDescription.Type.OFFER, pendingOfferSdp),
                )
                checkCallGeneration(generation)
                leg.remoteDescriptionSet = true
                // Caller candidates that arrived while ringing,
                // before this leg existed.
                leg.pendingRemoteIce += takeEarlyRemoteIce(snapshot.peer, callId)
                drainPendingRemoteIce(leg)
                val answer = createAnswer(leg.pc!!)
                checkCallGeneration(generation)
                setLocalDescription(leg.pc!!, answer)
                checkCallGeneration(generation)
                val sealed = sealFor(
                    snapshot.peer,
                    JSONObject().put("sdp_answer", answer.description).toString(),
                ) ?: throw IllegalStateException("Could not set up an encrypted call")
                checkCallGeneration(generation)
                signal(snapshot.peer, JSONObject().put("kind", "call-answer")
                    .put("call_id", callId).put("sealed", sealed)
                    .put("from", current.username))
                flushLocalIce(leg)
                armConnectTimeout()
            } catch (e: CancellationException) {
                throw e
<<<<<<< HEAD
            } catch (e: Throwable) {
                if (generation == callGeneration) {
                    onCallSetupFailure(
                        "Could not answer the call", e,
                        snapshot.peer, snapshot.peerName, snapshot.video,
                    )
=======
            } catch (e: Exception) {
                if (generation == callGeneration) {
                    fail(e.message ?: "Could not answer the call.")
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                }
            }
        }
    }

    fun ensureCallService(): Boolean {
        val phase = _state.value.phase
        if (phase == CallPhase.IDLE || phase == CallPhase.ENDED) return false
        return CallForegroundService.start(appContext)
    }

    fun decline() = endCall(notifyPeer = true)
    fun hangUp() = endCall(notifyPeer = true)

    fun toggleMute() {
        val s = _state.value
        _state.value = s.copy(muted = !s.muted)
        localAudioTrack?.setEnabled(s.muted)
    }

    fun selectAudioRoute(route: AudioRoute) {
        routePickedByUser = true
        _state.value = _state.value.copy(audioRoute = route)
        if (_state.value.phase == CallPhase.INCOMING) applyRingRoute(route)
        else applyAudioRoute(route)
    }

    fun toggleCamera() {
        val s = _state.value
        if (!s.video) return
        val turnOn = !s.cameraOn
        _state.value = s.copy(cameraOn = turnOn)
        localVideoTrack?.setEnabled(turnOn)
        scope.launch {
            runCatching {
                if (turnOn) startCapture() else stopCapture()
            }
            refreshTracks()
        }
    }

    fun switchCamera() {
        (videoCapturer as? CameraVideoCapturer)?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(isFrontCamera: Boolean) = Unit
            override fun onCameraSwitchError(errorDescription: String?) = Unit
        })
    }

    /** Initialise a renderer with the shared EGL context the
     * camera frames are produced in. Guarded against the
     * double-init crash when Compose recreates the view. */
    fun initVideoRenderer(renderer: SurfaceViewRenderer): Boolean {
        if (initializedRenderers.contains(renderer)) return true
        return runCatching {
            renderer.init(eglBase.eglBaseContext, null)
            renderer.setEnableHardwareScaler(true)
            initializedRenderers.add(renderer)
            true
        }.getOrDefault(false)
    }

    // ------------------------------------------------------------------
    // Local media
    // ------------------------------------------------------------------

    private fun createLocalMedia(video: Boolean) {
<<<<<<< HEAD
        val factory = factoryFor(video)
        activeFactory = factory
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        if (localAudioTrack == null) {
            val source = factory.createAudioSource(MediaConstraints())
            localAudioSource = source
            localAudioTrack = factory.createAudioTrack("tabut-audio", source).also {
                it.setEnabled(!_state.value.muted)
            }
        }
        if (video && localVideoTrack == null) {
            val enumerator = Camera2Enumerator(appContext)
            val deviceNames = enumerator.deviceNames.toList()
            val chosen = deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                ?: deviceNames.firstOrNull()
            if (chosen != null) {
                val capturer = enumerator.createCapturer(chosen, object : CameraVideoCapturer.CameraEventsHandler {
                    override fun onCameraError(errorDescription: String?) = Unit
                    override fun onCameraDisconnected() = Unit
                    override fun onCameraFreezed(errorDescription: String?) = Unit
                    override fun onCameraOpening(cameraName: String?) = Unit
                    override fun onFirstFrameAvailable() = Unit
                    override fun onCameraClosed() = Unit
                })
                val helper = SurfaceTextureHelper.create("tabut-capture", eglBase.eglBaseContext)
                val source = factory.createVideoSource(capturer.isScreencast)
                capturer.initialize(helper, appContext, source.capturerObserver)
                videoCapturer = capturer
                surfaceTextureHelper = helper
                localVideoSource = source
                localVideoTrack = factory.createVideoTrack("tabut-video", source).also {
                    it.setEnabled(_state.value.cameraOn)
                }
                if (_state.value.cameraOn) startCapture()
            }
        }
        refreshTracks()
    }

    private fun startCapture() {
        val capturer = videoCapturer ?: return
        if (cameraCapturing) return
        if (lowEndDevice) capturer.startCapture(640, 360, 24)
        else capturer.startCapture(1280, 720, 30)
        cameraCapturing = true
    }

    private fun stopCapture() {
        if (!cameraCapturing) return
        runCatching { videoCapturer?.stopCapture() }
        cameraCapturing = false
    }

    private fun attachLocalTracks(leg: PeerLeg) {
        val pc = leg.pc ?: return
        val streamIds = listOf("tabut-stream")
        localAudioTrack?.let { pc.addTrack(it, streamIds) }
        localVideoTrack?.let { track ->
            val sender = pc.addTrack(track, streamIds)
            runCatching {
                val params = sender.parameters
                params.degradationPreference = RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE
                params.encodings.firstOrNull()?.let { encoding ->
                    encoding.maxBitrateBps = if (lowEndDevice) 600_000 else 1_700_000
                    encoding.maxFramerate = if (lowEndDevice) 24 else 30
                }
                sender.parameters = params
            }
        }
    }

    // ------------------------------------------------------------------
    // PeerConnection plumbing
    // ------------------------------------------------------------------

    private fun createPeerConnection(
        leg: PeerLeg,
        iceServers: List<com.example.app.data.model.IceServerConfig>,
    ): PeerConnection {
        val servers = iceServers.map { config ->
            val builder = PeerConnection.IceServer.builder(config.urls)
            if (!config.username.isNullOrBlank()) builder.setUsername(config.username)
            if (!config.credential.isNullOrBlank()) builder.setPassword(config.credential)
            builder.createIceServer()
        }
        val rtcConfig = PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
        }
<<<<<<< HEAD
        val pc = (activeFactory ?: factoryFor(_state.value.video).also { activeFactory = it })
            .createPeerConnection(rtcConfig, object : PeerConnection.Observer {
=======
        val pc = factory.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit
            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                scope.launch { onIceState(leg, newState) }
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit
            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate == null) return
                scope.launch {
                    leg.pendingLocalIce += candidate
                    scheduleIceFlush(leg)
                }
            }
            override fun onIceCandidatesRemoved(candidates: Array<IceCandidate>) = Unit
            override fun onAddStream(stream: MediaStream?) = Unit
            override fun onRemoveStream(stream: MediaStream?) = Unit
            override fun onDataChannel(channel: DataChannel?) = Unit
            override fun onRenegotiationNeeded() = Unit
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<MediaStream>) = Unit
            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track() ?: return
                scope.launch {
                    when (track) {
                        is VideoTrack -> leg.remoteVideo = track
                        is AudioTrack -> {
                            leg.remoteAudio = track
                            track.setEnabled(true)
                        }
                    }
                    refreshTracks()
                }
            }
        }) ?: throw IllegalStateException("Could not create the call connection")
        return pc
    }

    private fun onIceState(leg: PeerLeg, iceState: PeerConnection.IceConnectionState?) {
        if (_state.value.phase in listOf(CallPhase.IDLE, CallPhase.ENDED)) return
        when (iceState) {
            PeerConnection.IceConnectionState.CONNECTED,
            PeerConnection.IceConnectionState.COMPLETED -> {
                leg.connected = true
                leg.restartAttempt = 0
                leg.restartJob?.cancel()
                markConnected()
                refreshTracks()
            }
            PeerConnection.IceConnectionState.DISCONNECTED -> {
                leg.connected = false
                if (_state.value.phase == CallPhase.CONNECTED) {
                    _state.value = _state.value.copy(
                        reconnecting = true,
                        networkQuality = com.example.app.data.model.NetworkQuality.BAD,
                    )
                    scheduleIceRestart(leg, delayMs = 3_000)
                }
            }
            PeerConnection.IceConnectionState.FAILED -> {
                leg.connected = false
                if (_state.value.phase == CallPhase.CONNECTED) {
                    _state.value = _state.value.copy(
                        reconnecting = true,
                        networkQuality = com.example.app.data.model.NetworkQuality.BAD,
                    )
                    scheduleIceRestart(leg, delayMs = 1_000)
                }
            }
            PeerConnection.IceConnectionState.CLOSED -> leg.connected = false
            else -> Unit
        }
    }

    /**
     * ICE restart after a network drop: the original caller
     * re-offers with fresh ICE credentials over a sealed
     * `call-restart` (never `call-invite`, which would re-ring).
     * The callee side just answers the restart offer. Retries
     * with backoff while the call is up; a call that never
     * connected at all fails honestly via the connect timeout.
     */
    private fun scheduleIceRestart(leg: PeerLeg, delayMs: Long) {
        if (!outgoing) return // callee waits for the caller's restart offer
        leg.restartJob?.cancel()
        leg.restartJob = scope.launch {
            delay(delayMs)
            while (_state.value.phase == CallPhase.CONNECTED && !leg.connected) {
                val pc = leg.pc ?: return@launch
                runCatching {
                    val constraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
                    }
                    val offer = createOffer(pc, constraints)
                    setLocalDescription(pc, offer)
                    val sealed = sealFor(
                        leg.username,
                        JSONObject().put("sdp_offer", offer.description).toString(),
                    )
                    if (sealed != null) {
                        signal(leg.username, JSONObject().put("kind", "call-restart")
                            .put("call_id", callId).put("sealed", sealed)
                            .put("from", session()?.username ?: ""))
                        flushLocalIce(leg)
                    }
                }
                leg.restartAttempt++
                delay(minOf(15_000L, 2_000L shl minOf(leg.restartAttempt, 3)))
            }
        }
    }

    private fun armConnectTimeout() {
        connectTimeoutJob?.cancel()
        connectTimeoutJob = scope.launch {
            delay(60_000)
            if (connectedAtMs == 0L &&
                _state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING)
            ) {
                fail("Could not connect the call on this network. Try Wi-Fi, or turn mobile data off and on and try again.")
            }
        }
    }

    private fun markConnected() {
        if (_state.value.phase !in listOf(CallPhase.DIALING, CallPhase.CONNECTING)) {
            if (_state.value.phase == CallPhase.CONNECTED) {
                _state.value = _state.value.copy(reconnecting = false)
            }
            return
        }
        ringJob?.cancel()
        connectTimeoutJob?.cancel()
        stopRingback()
        connectedAtMs = System.currentTimeMillis()
        _state.value = _state.value.copy(
            phase = CallPhase.CONNECTED,
            elapsedSeconds = 0,
            e2ee = true,
            reconnecting = false,
        )
        startTimer()
        startQualityPolling()
    }

    private fun refreshTracks() {
        val remoteVideos = peers.values.mapNotNull { it.remoteVideo }
        _state.value = _state.value.copy(
            remoteVideo = remoteVideos.firstOrNull(),
            remoteVideos = remoteVideos,
            remoteAudio = peers.values.firstNotNullOfOrNull { it.remoteAudio },
            localVideo = localVideoTrack,
            localAudio = localAudioTrack,
        )
    }

    private fun startTimer() {
        elapsedJob?.cancel()
        elapsedJob = scope.launch {
            var seconds = 0L
            while (true) { delay(1000); seconds++; _state.value = _state.value.copy(elapsedSeconds = seconds) }
        }
    }

    /** Quality dot from the selected candidate pair's RTT. */
    private fun startQualityPolling() {
        qualityJob?.cancel()
        qualityJob = scope.launch {
            while (_state.value.phase == CallPhase.CONNECTED) {
                delay(3_000)
                if (networkOffline) {
                    _state.value = _state.value.copy(
                        networkQuality = com.example.app.data.model.NetworkQuality.BAD,
                    )
                    continue
                }
                val leg = peers.values.firstOrNull { it.connected } ?: peers.values.firstOrNull()
                val pc = leg?.pc ?: continue
                pc.getStats { report ->
                    var rttMs: Double? = null
                    for (stats in report.statsMap.values) {
                        if (stats.type == "candidate-pair") {
                            val nominated = stats.members["nominated"] as? Boolean
                            val state = stats.members["state"] as? String
                            if (nominated == true || state == "succeeded") {
                                (stats.members["currentRoundTripTime"] as? Number)?.let {
                                    rttMs = it.toDouble() * 1000.0
                                }
                            }
                        }
                    }
                    val rtt = rttMs ?: return@getStats
                    val quality = when {
                        rtt < 150 -> com.example.app.data.model.NetworkQuality.GOOD
                        rtt < 400 -> com.example.app.data.model.NetworkQuality.SLOW
                        else -> com.example.app.data.model.NetworkQuality.BAD
                    }
                    scope.launch {
                        if (_state.value.phase == CallPhase.CONNECTED && !networkOffline) {
                            _state.value = _state.value.copy(networkQuality = quality)
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Sealed signaling
    // ------------------------------------------------------------------

    /**
     * Seal one signaling payload for a peer on the session they
     * actually read with: their phone's device session when
     * they have devices, the legacy session otherwise. Null
     * means "cannot seal" — callers must fail closed.
     */
    private suspend fun sealFor(member: String, plaintext: String): String? {
        val deviceId = if (sealDeviceIds.containsKey(member)) {
            sealDeviceIds[member]
        } else {
            val found = runCatching { e2ee.peerDevices(member) }.getOrDefault(emptyList())
                .firstOrNull { it.platform == "android" }?.deviceId
            sealDeviceIds[member] = found
            found
        }
        val wire = (deviceId?.let {
            e2ee.encryptForDeviceWithRecovery(member, it, plaintext)?.text
        }) ?: e2ee.encryptFor(member, plaintext)?.text
            ?: run {
                repository.warmPeerKey(member)
                e2ee.encryptFor(member, plaintext)?.text
            }
        return wire
    }

    private suspend fun unseal(from: String, sealed: String): JSONObject? {
        if (sealed.isBlank()) return null
        val text = runCatching { e2ee.decryptText(from, sealed) }.getOrNull() ?: return null
        return runCatching { JSONObject(text) }.getOrNull()
    }

    private fun scheduleIceFlush(leg: PeerLeg) {
        if (!leg.inviteSent) return
        if (leg.iceFlushJob?.isActive == true) return
        leg.iceFlushJob = scope.launch {
            delay(250)
            flushLocalIce(leg)
        }
    }

    /** Send buffered local ICE candidates as one sealed batch.
     * The batch stays in pendingLocalIce until sealing AND
     * signaling succeed; a seal failure retries with backoff
     * instead of silently dropping the candidates. */
    private fun flushLocalIce(leg: PeerLeg) {
        if (!leg.inviteSent || leg.pendingLocalIce.isEmpty() || leg.iceFlushInProgress) return
        val batch = leg.pendingLocalIce.toList()
        val flushCallId = callId
        leg.iceFlushInProgress = true
        scope.launch {
            try {
                val candidates = JSONArray()
                batch.forEach { candidate ->
                    candidates.put(JSONObject()
                        .put("candidate", candidate.sdp)
                        .put("sdpMid", candidate.sdpMid ?: "")
                        .put("sdpMLineIndex", candidate.sdpMLineIndex))
                }
                val sealed = runCatching {
                    sealFor(leg.username, JSONObject().put("candidates", candidates).toString())
                }.getOrNull()
                // Call ended / leg replaced while sealing: do
                // not signal for a dead call.
                if (peers[leg.username] !== leg || callId != flushCallId ||
                    _state.value.phase in listOf(CallPhase.IDLE, CallPhase.ENDED)
                ) {
                    return@launch
                }
                if (sealed == null) {
                    leg.iceFlushFailures++
                    if (leg.iceFlushFailures <= 10) {
                        leg.iceFlushJob?.cancel()
                        val backoffMs = minOf(1_000L shl minOf(leg.iceFlushFailures - 1, 4), 15_000L)
                        leg.iceFlushJob = scope.launch {
                            delay(backoffMs)
                            flushLocalIce(leg)
                        }
                    }
                    return@launch
                }
                signal(leg.username, JSONObject().put("kind", "call-ice")
                    .put("call_id", flushCallId).put("sealed", sealed)
                    .put("from", session()?.username ?: ""))
                // Only now is the batch delivered: drop exactly
                // these candidates, keeping any that arrived
                // while sealing.
                leg.pendingLocalIce.removeAll(batch.toSet())
                leg.iceFlushFailures = 0
            } finally {
                leg.iceFlushInProgress = false
            }
            if (leg.pendingLocalIce.isNotEmpty() && leg.iceFlushFailures == 0) {
                scheduleIceFlush(leg)
            }
        }
    }

    private fun drainPendingRemoteIce(leg: PeerLeg) {
        val pc = leg.pc ?: return
        leg.pendingRemoteIce.forEach { runCatching { pc.addIceCandidate(it) } }
        leg.pendingRemoteIce.clear()
    }

    private fun handleSignal(from: String, payload: JSONObject) {
        if (from.isBlank()) return
        when (payload.optString("kind")) {
            "call-invite" -> handleInvite(from, payload)
            "call-answer" -> {
                if (payload.optString("call_id") !in listOf("", callId)) return
                val leg = peers[from] ?: return
                scope.launch {
                    val body = unseal(from, payload.optString("sealed")) ?: return@launch
                    val sdp = body.optString("sdp_answer")
                    if (sdp.isBlank()) return@launch
                    runCatching {
                        ringJob?.cancel()
                        stopRingback()
                        if (_state.value.phase == CallPhase.DIALING) {
                            _state.value = _state.value.copy(phase = CallPhase.CONNECTING)
                        }
                        setRemoteDescription(
                            leg.pc!!,
                            SessionDescription(SessionDescription.Type.ANSWER, sdp),
                        )
                        leg.remoteDescriptionSet = true
                        drainPendingRemoteIce(leg)
                        armConnectTimeout()
                    }
                }
            }
            "call-ice" -> {
                val iceCallId = payload.optString("call_id").ifBlank { callId }
                // With a leg, candidates must belong to the live
                // call. Without one (callee still ringing, invite
                // still unsealing, push ring awaiting its invite)
                // buffer by sender+call_id for accept() to drain
                // instead of dropping the caller's early ICE.
                if (peers[from] != null && iceCallId != callId) return
                scope.launch {
                    val body = unseal(from, payload.optString("sealed")) ?: return@launch
                    val list = mutableListOf<JSONObject>()
                    body.optJSONArray("candidates")?.let { array ->
                        for (i in 0 until array.length()) array.optJSONObject(i)?.let { list += it }
                    }
                    if (list.isEmpty() && body.has("candidate")) list += body
                    val candidates = list.map { item ->
                        IceCandidate(
                            item.optString("sdpMid").ifBlank { null },
                            item.optInt("sdpMLineIndex", 0),
                            item.optString("candidate"),
                        )
                    }
                    // Re-check for a leg: accept() may have
                    // created it while this batch was unsealing.
                    val leg = peers[from]
                    if (leg != null && iceCallId == callId) {
                        candidates.forEach { candidate ->
                            if (leg.remoteDescriptionSet && leg.pc != null) {
                                runCatching { leg.pc!!.addIceCandidate(candidate) }
                            } else {
                                leg.pendingRemoteIce += candidate
                            }
                        }
                    } else if (_state.value.phase in listOf(
                            CallPhase.IDLE, CallPhase.INCOMING, CallPhase.CONNECTING,
                        ) && !(iceCallId == callId && _state.value.phase == CallPhase.CONNECTING && outgoing)
                    ) {
                        bufferEarlyRemoteIce(from, iceCallId, candidates)
                    }
                }
            }
            "call-restart" -> {
                // ICE-restart re-offer, only inside a live call.
                if (payload.optString("call_id") !in listOf("", callId)) return
                if (_state.value.phase != CallPhase.CONNECTED) return
                val leg = peers[from] ?: return
                scope.launch {
                    val body = unseal(from, payload.optString("sealed")) ?: return@launch
                    val sdp = body.optString("sdp_offer")
                    if (sdp.isBlank()) return@launch
                    runCatching {
                        setRemoteDescription(
                            leg.pc!!,
                            SessionDescription(SessionDescription.Type.OFFER, sdp),
                        )
                        leg.remoteDescriptionSet = true
                        drainPendingRemoteIce(leg)
                        val answer = createAnswer(leg.pc!!)
                        setLocalDescription(leg.pc!!, answer)
                        val sealed = sealFor(
                            from,
                            JSONObject().put("sdp_answer", answer.description).toString(),
                        ) ?: return@runCatching
                        signal(from, JSONObject().put("kind", "call-answer")
                            .put("call_id", callId).put("sealed", sealed)
                            .put("from", session()?.username ?: ""))
                        flushLocalIce(leg)
                    }
                }
            }
            "call-decline", "call-busy", "call-hangup", "call-cancel", "call-ended" -> {
                if (payload.optString("call_id") !in listOf("", callId)) return
                val reason = when (payload.optString("kind")) {
                    "call-decline" -> "Call declined"
                    "call-busy" -> "User is on another call"
                    "call-cancel" -> "Missed call"
                    else -> "Call ended"
                }
                if (groupCall) {
                    when {
                        !outgoing && _state.value.peer == from ->
                            endCall(notifyPeer = false, reason = reason)
                        outgoing -> {
                            declinedMembers += from
                            peers[from]?.let { closeLeg(it) }
                            peers.remove(from)
                            refreshTracks()
                            if (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING) &&
                                invitedMembers.isNotEmpty() &&
                                declinedMembers.containsAll(invitedMembers)
                            ) {
                                endCall(notifyPeer = false, reason = reason)
                            }
                        }
                        else -> Unit
                    }
                } else if (_state.value.peer == from) {
                    endCall(notifyPeer = false, reason = reason)
                }
            }
        }
    }

    private fun handleInvite(from: String, payload: JSONObject) {
        // The invite behind a push-started ring: same call, not
        // a busy conflict. Unseal the offer, finish the ring's
        // bookkeeping, complete a queued accept if there is one.
        if (awaitingOffer && from == _state.value.peer) {
            scope.launch {
                val body = unseal(from, payload.optString("sealed"))
                val offer = body?.optString("sdp_offer").orEmpty()
                if (offer.isBlank()) {
                    endCall(notifyPeer = true, reason = "Could not set up an encrypted call")
                    return@launch
                }
                pendingOfferSdp = offer
                awaitingOffer = false
                val room = payload.optString("room").ifBlank { payload.optString("call_id") }
                if (room.isNotBlank()) callId = room
                groupCall = payload.optBoolean("group", false)
                recordIsGroup = groupCall
                if (groupCall) {
                    recordChatId = payload.optString("group_id").ifBlank { "live-$from" }
<<<<<<< HEAD
                    val groupName = payload.optString("group_name").takeIf { it.isNotBlank() && it != "null" } ?: from
=======
                    val groupName = payload.optString("group_name").ifBlank { from }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                    recordPeerName = groupName
                    _state.value = _state.value.copy(
                        peerName = groupName,
                        groupMembers = listOf(from),
                        groupSize = payload.optInt("group_size", 0),
                    )
                }
                if (acceptQueued) {
                    acceptQueued = false
                    _state.value = _state.value.copy(phase = CallPhase.INCOMING)
                    accept()
                }
            }
            return
        }
        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) {
            earlyRemoteIce.remove(from to payload.optString("call_id"))
            signal(from, JSONObject().put("kind", "call-busy")
                .put("call_id", payload.optString("call_id"))
                .put("from", session()?.username ?: ""))
            recordMissedFromInvite(from, payload)
            return
        }
        // Fail closed: an invite whose sealed offer cannot be
        // opened is declined without ringing, but still lands
        // in this inbox as a missed call.
        scope.launch {
            val body = unseal(from, payload.optString("sealed"))
            val offer = body?.optString("sdp_offer").orEmpty()
            if (offer.isBlank()) {
                earlyRemoteIce.remove(from to payload.optString("call_id"))
                recordMissedFromInvite(from, payload)
                signal(from, JSONObject().put("kind", "call-decline")
                    .put("call_id", payload.optString("call_id"))
                    .put("from", session()?.username ?: ""))
                return@launch
            }
            pendingOfferSdp = offer
            showIncoming(from, payload)
        }
    }

    private fun recordMissedFromInvite(from: String, payload: JSONObject) {
        val missedCallId = payload.optString("call_id")
        if (missedCallId.isBlank() || !recordedCallIds.add(missedCallId)) return
        val missedGroup = payload.optBoolean("group", false)
        val missedChatId = if (missedGroup) {
            payload.optString("group_id").ifBlank { "live-$from" }
        } else {
            "live-$from"
        }
        val missedVideo = payload.optBoolean("isVideo", true)
        val base = when {
            missedGroup && missedVideo -> "group video call"
            missedGroup -> "group audio call"
            missedVideo -> "video call"
            else -> "audio call"
        }
        scope.launch {
            repository.addCallRecord(
                chatId = missedChatId,
                text = "${if (missedVideo) "📹" else "📞"} Missed $base",
                mine = false,
                missed = true,
                peerUsername = from,
                peerName = if (missedGroup) {
<<<<<<< HEAD
                    payload.optString("group_name").takeIf { it.isNotBlank() && it != "null" } ?: from
                } else {
                    payload.optString("from_name").takeIf { it.isNotBlank() && it != "null" } ?: from
=======
                    payload.optString("group_name").ifBlank { from }
                } else {
                    payload.optString("from_name").ifBlank { from }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
                },
                isGroup = missedGroup,
            )
        }
    }

    private fun showIncoming(from: String, payload: JSONObject) {
        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) return
        callGeneration++
        setupJob?.cancel()
        setupJob = null
        callId = payload.optString("room").ifBlank { payload.optString("call_id") }.ifBlank { return }
        earlyRemoteIce.keys.retainAll { it.first == from && it.second == callId }
        outgoing = false
        groupCall = payload.optBoolean("group", false)
        recordChatId = if (groupCall) payload.optString("group_id").ifBlank { "live-$from" } else "live-$from"
        recordIsGroup = groupCall
        inviteSent = true
        connectedAtMs = 0L
        invitedMembers = mutableSetOf()
        declinedMembers = mutableSetOf()
        sealDeviceIds.clear()
        routePickedByUser = false
        ringJob?.cancel()
        val availability = detectAvailability()
        val video = payload.optBoolean("isVideo", true)
        val peerName = if (groupCall) {
<<<<<<< HEAD
            payload.optString("group_name").takeIf { it.isNotBlank() && it != "null" } ?: payload.optString("from_name").takeIf { it.isNotBlank() && it != "null" } ?: from
        } else {
            payload.optString("from_name").takeIf { it.isNotBlank() && it != "null" } ?: from
=======
            payload.optString("group_name").ifBlank { payload.optString("from_name").ifBlank { from } }
        } else {
            payload.optString("from_name").ifBlank { from }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        }
        recordPeerName = peerName
        _state.value = CallState(
            phase = CallPhase.INCOMING,
            peer = from,
            peerName = peerName,
            video = video,
            groupMembers = if (groupCall) listOf(from) else emptyList(),
            groupSize = if (groupCall) payload.optInt("group_size", 0) else 0,
            audioRoute = when {
                availability.first -> AudioRoute.BLUETOOTH
                availability.second -> AudioRoute.WIRED
                else -> AudioRoute.SPEAKER
            },
            bluetoothAvailable = availability.first,
            wiredAvailable = availability.second,
            bluetoothName = availability.third,
        )
        acquireWakeLock()
        startIncomingRing()
        if (!ensureCallService()) {
            MessageNotifier.notifyIncomingCall(appContext, peerName, video)
        }
        ringJob = scope.launch {
            delay(45_000)
            if (_state.value.phase == CallPhase.INCOMING) endCall(notifyPeer = true, reason = "No answer")
        }
    }

    // ------------------------------------------------------------------
    // SDP helpers (callback API -> coroutines)
    // ------------------------------------------------------------------

    private fun mediaConstraints(): MediaConstraints = MediaConstraints().apply {
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
    }

    private suspend fun createOffer(pc: PeerConnection, constraints: MediaConstraints = mediaConstraints()): SessionDescription =
        suspendCancellableCoroutine { cont ->
            pc.createOffer(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) {
                    if (description != null && cont.isActive) cont.resume(description)
                    else if (cont.isActive) cont.resumeWithException(IllegalStateException("Could not create the call offer"))
                }
                override fun onCreateFailure(error: String?) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Could not create the call offer"))
                }
                override fun onSetSuccess() = Unit
                override fun onSetFailure(error: String?) = Unit
            }, constraints)
        }

    private suspend fun createAnswer(pc: PeerConnection): SessionDescription =
        suspendCancellableCoroutine { cont ->
            pc.createAnswer(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) {
                    if (description != null && cont.isActive) cont.resume(description)
                    else if (cont.isActive) cont.resumeWithException(IllegalStateException("Could not answer the call"))
                }
                override fun onCreateFailure(error: String?) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Could not answer the call"))
                }
                override fun onSetSuccess() = Unit
                override fun onSetFailure(error: String?) = Unit
            }, mediaConstraints())
        }

    private suspend fun setLocalDescription(pc: PeerConnection, description: SessionDescription) =
        suspendCancellableCoroutine<Unit> { cont ->
            pc.setLocalDescription(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) = Unit
                override fun onCreateFailure(error: String?) = Unit
                override fun onSetSuccess() { if (cont.isActive) cont.resume(Unit) }
                override fun onSetFailure(error: String?) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Call setup failed"))
                }
            }, description)
        }

    private suspend fun setRemoteDescription(pc: PeerConnection, description: SessionDescription) =
        suspendCancellableCoroutine<Unit> { cont ->
            pc.setRemoteDescription(object : SdpObserver {
                override fun onCreateSuccess(description: SessionDescription?) = Unit
                override fun onCreateFailure(error: String?) = Unit
                override fun onSetSuccess() { if (cont.isActive) cont.resume(Unit) }
                override fun onSetFailure(error: String?) {
                    if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "Call setup failed"))
                }
            }, description)
        }

    // ------------------------------------------------------------------
    // Ending / history
    // ------------------------------------------------------------------

    private fun recordCallHistory(s: CallState, notifyPeer: Boolean, reason: String) {
        if (!inviteSent || recordChatId.isBlank()) return
        if (callId.isNotBlank() && !recordedCallIds.add(callId)) return
        val wasConnected = s.phase == CallPhase.CONNECTED || connectedAtMs > 0L
        val durationSec = if (connectedAtMs > 0L) {
            ((System.currentTimeMillis() - connectedAtMs) / 1000).coerceAtLeast(0L)
        } else {
            s.elapsedSeconds
        }
        val base = when {
            recordIsGroup && s.video -> "Group video call"
            recordIsGroup -> "Group audio call"
            s.video -> "Video call"
            else -> "Audio call"
        }
        val icon = if (s.video) "📹" else "📞"
        val declinedByMe = !outgoing && s.phase == CallPhase.INCOMING && notifyPeer && reason == "Call ended"
        val text = when {
            wasConnected -> "$icon $base · ${formatCallDuration(durationSec)}"
            declinedByMe -> "$icon Declined ${base.lowercase()}"
            !outgoing -> "$icon Missed ${base.lowercase()}"
            reason == "Call declined" -> "$icon $base · Declined"
            reason == "User is on another call" -> "$icon $base · Busy"
            reason == "User is offline" -> "$icon $base · Offline"
            reason == "No one is online" -> "$icon $base · No one online"
            reason == "No answer" -> "$icon $base · No answer"
            notifyPeer -> "$icon $base · Cancelled"
            else -> "$icon $base · No answer"
        }
        val missed = !outgoing && !wasConnected && !declinedByMe
        val chatId = recordChatId
        val peerName = recordPeerName
        val isGroup = recordIsGroup
        val mine = outgoing
        val peer = s.peer
        scope.launch {
            repository.addCallRecord(
                chatId = chatId,
                text = text,
                mine = mine,
                missed = missed,
                peerUsername = peer,
                peerName = peerName,
                isGroup = isGroup,
            )
        }
    }

    private fun endCall(notifyPeer: Boolean, reason: String = "Call ended") {
        val s = _state.value
        if (s.phase == CallPhase.IDLE || s.phase == CallPhase.ENDED) return
        // Invalidate + cancel any in-flight begin/accept setup
        // first, so it cannot recreate media or signal after
        // teardown below.
        callGeneration++
        setupJob?.cancel()
        setupJob = null
        earlyRemoteIce.clear()
        _state.value = s.copy(
            phase = CallPhase.ENDED, error = reason,
            remoteVideo = null, remoteVideos = emptyList(), remoteAudio = null,
            localVideo = null, localAudio = null, elapsedSeconds = 0, reconnecting = false,
        )
        recordCallHistory(s, notifyPeer, reason)
        elapsedJob?.cancel()
        ringJob?.cancel()
        connectTimeoutJob?.cancel()
        qualityJob?.cancel()
        stopRingback()
        stopIncomingRing()
        releaseWakeLock()
        pendingOfferSdp = ""
        awaitingOffer = false
        acceptQueued = false
        MessageNotifier.cancelIncomingCall(appContext)
        CallForegroundService.stop(appContext)
        if (notifyPeer) {
            val kind = when {
                s.phase == CallPhase.INCOMING -> "call-decline"
                outgoing && s.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING) -> "call-cancel"
                else -> "call-hangup"
            }
            if (groupCall && outgoing) {
                invitedMembers.forEach { member ->
                    signal(member, JSONObject().put("kind", kind)
                        .put("call_id", callId).put("from", session()?.username ?: ""))
                }
            } else if (s.peer.isNotBlank()) {
                signal(s.peer, JSONObject().put("kind", kind)
                    .put("call_id", callId).put("from", session()?.username ?: ""))
            }
        }
        groupCall = false
        invitedMembers = mutableSetOf()
        declinedMembers = mutableSetOf()
        teardownMedia()
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice()
            @Suppress("DEPRECATION")
            audio.isBluetoothScoOn = false
            @Suppress("DEPRECATION")
            audio.stopBluetoothSco()
            audio.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            audio.isSpeakerphoneOn = false
        }
        cleanupJob = scope.launch { delay(2500); if (_state.value.phase == CallPhase.ENDED) _state.value = CallState() }
    }

    private fun fail(message: String) = endCall(notifyPeer = outgoing, reason = message)

    private fun closeLeg(leg: PeerLeg) {
        leg.iceFlushJob?.cancel()
        leg.restartJob?.cancel()
        runCatching { leg.pc?.close() }
        runCatching { leg.pc?.dispose() }
        leg.pc = null
        leg.remoteVideo = null
        leg.remoteAudio = null
        leg.connected = false
    }

    private fun teardownMedia() {
        peers.values.toList().forEach { closeLeg(it) }
        peers.clear()
        stopCapture()
        runCatching { videoCapturer?.dispose() }
        videoCapturer = null
        runCatching { localVideoTrack?.dispose() }
        localVideoTrack = null
        runCatching { localVideoSource?.dispose() }
        localVideoSource = null
        runCatching { surfaceTextureHelper?.dispose() }
        surfaceTextureHelper = null
        runCatching { localAudioTrack?.dispose() }
        localAudioTrack = null
        runCatching { localAudioSource?.dispose() }
        localAudioSource = null
<<<<<<< HEAD
        activeFactory = null
=======
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    }

    private fun acquireWakeLock() {
        runCatching {
            val power = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            val lock = wakeLock ?: power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tabut:call").also {
                it.setReferenceCounted(false)
                wakeLock = it
            }
            if (!lock.isHeld) lock.acquire()
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    }

    private fun signal(peer: String, payload: JSONObject) = repository.sendCallSignal(peer, payload)

    // ------------------------------------------------------------------
    // Audio devices / routing (AudioManager, no Twilio)
    // ------------------------------------------------------------------

    private fun preferredRoute(availability: Triple<Boolean, Boolean, String>): AudioRoute = when {
        availability.first -> AudioRoute.BLUETOOTH
        availability.second -> AudioRoute.WIRED
        else -> AudioRoute.EARPIECE
    }

    private fun detectAvailability(): Triple<Boolean, Boolean, String> {
        var bluetooth = false
        var wired = false
        var bluetoothName = ""
        runCatching {
            audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).forEach { device ->
                when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO, 26 /* TYPE_BLE_HEADSET */ -> {
                        bluetooth = true
                        if (bluetoothName.isBlank()) {
                            bluetoothName = runCatching { device.productName?.toString().orEmpty() }.getOrDefault("")
                        }
                    }
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> wired = true
                }
            }
        }
        return Triple(bluetooth, wired, bluetoothName)
    }

    /** API 31+ only: the device must come from
     * getAvailableCommunicationDevices() — a device picked
     * from getDevices() is not guaranteed to be a valid
     * communication device and setCommunicationDevice()
     * silently rejects it. */
    private fun communicationDeviceFor(route: AudioRoute): AudioDeviceInfo? {
        if (Build.VERSION.SDK_INT < 31) return null
        val devices = runCatching { audio.availableCommunicationDevices }
            .getOrDefault(emptyList())
        return when (route) {
            AudioRoute.BLUETOOTH -> devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == 26 /* TYPE_BLE_HEADSET */
            }
            AudioRoute.WIRED -> devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            AudioRoute.SPEAKER -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            AudioRoute.EARPIECE -> devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        }
    }

    @Suppress("DEPRECATION")
    private fun applyLegacyAudioRoute(route: AudioRoute) {
        when (route) {
            AudioRoute.BLUETOOTH -> {
                audio.startBluetoothSco()
                audio.isBluetoothScoOn = true
                audio.isSpeakerphoneOn = false
            }
            AudioRoute.SPEAKER -> {
                audio.isBluetoothScoOn = false
                audio.stopBluetoothSco()
                audio.isSpeakerphoneOn = true
            }
            else -> {
                audio.isBluetoothScoOn = false
                audio.stopBluetoothSco()
                audio.isSpeakerphoneOn = false
            }
        }
    }

    /** Apply the call audio route. API 31+ picks the exact
     * communication device and checks the result, falling
     * back to the legacy speakerphone / Bluetooth SCO
     * switches when the platform refuses; older Android uses
     * the legacy switches directly. */
    private fun applyAudioRoute(route: AudioRoute) {
        runCatching {
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                val device = communicationDeviceFor(route)
                val applied = device != null &&
                    audio.setCommunicationDevice(device) &&
                    audio.communicationDevice?.id == device.id
                if (!applied) {
                    // No valid communication device for this
                    // route, or the platform refused it: clear
                    // any stale selection and fall back.
                    audio.clearCommunicationDevice()
                    applyLegacyAudioRoute(route)
                }
            } else {
                applyLegacyAudioRoute(route)
            }
        }
    }

    /** Route the incoming ringtone: Bluetooth only when a
     * headset is connected, otherwise the speaker. */
    private fun applyRingRoute(route: AudioRoute) = applyAudioRoute(route)

    // ------------------------------------------------------------------
    // Ringback (outgoing) and ringtone (incoming)
    // ------------------------------------------------------------------

    private fun startRingback() {
        stopRingback()
        ringbackJob = scope.launch {
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 100) }.getOrNull() ?: return@launch
            ringbackTone = tone
            try {
                while (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.INCOMING)) {
                    runCatching { tone.startTone(ToneGenerator.TONE_SUP_RINGTONE, 2000) }
                    delay(4000)
                }
            } finally {
                runCatching { tone.stopTone() }
                runCatching { tone.release() }
                if (ringbackTone === tone) ringbackTone = null
            }
        }
    }

    private fun stopRingback() {
        ringbackJob?.cancel()
        ringbackJob = null
        runCatching { ringbackTone?.stopTone() }
        runCatching { ringbackTone?.release() }
        ringbackTone = null
    }

    private fun startIncomingRing() {
        stopIncomingRing()
        applyRingRoute(_state.value.audioRoute)
        val ringerMode = audio.ringerMode
        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            runCatching { vibrator()?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0)) }
        }
        if (ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        if (uri == null) {
            startRingback()
            return
        }
        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                setDataSource(appContext, uri)
                isLooping = true
                prepare()
                start()
            }
            ringtonePlayer = player
        }.onFailure { startRingback() }
    }

    private fun stopIncomingRing() {
        stopRingback()
        runCatching { ringtonePlayer?.stop() }
        runCatching { ringtonePlayer?.release() }
        ringtonePlayer = null
        runCatching { vibrator()?.cancel() }
        runCatching {
            if (Build.VERSION.SDK_INT < 31) {
                @Suppress("DEPRECATION")
                audio.stopBluetoothSco()
            }
        }
    }

    private fun vibrator(): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) {
            (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }.getOrNull()
}
