package com.example.app.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.PowerManager
import android.os.VibratorManager
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.repository.ChatRepository
import com.example.app.notify.MessageNotifier
import com.twilio.audioswitch.AudioDevice
import com.twilio.audioswitch.AudioDeviceChangeListener
import io.livekit.android.AudioOptions
import io.livekit.android.ConnectOptions
import io.livekit.android.LiveKit
import io.livekit.android.LiveKitOverrides
import io.livekit.android.RoomOptions
import io.livekit.android.e2ee.E2EEOptions
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.events.DisconnectReason
import io.livekit.android.events.RoomEvent
import io.livekit.android.renderer.SurfaceViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.participant.ConnectionQuality
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.RemoteTrackPublication
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoCaptureParameter
import io.livekit.android.room.track.VideoEncoding
import io.livekit.android.room.track.VideoQuality
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

enum class CallPhase { IDLE, DIALING, INCOMING, CONNECTING, CONNECTED, ENDED }

/** Where call audio actually goes. The sheet shows this, and the
 * selection is applied through LiveKit's AudioSwitchHandler so the
 * sound really moves — Bluetooth only when a Bluetooth headset is
 * connected, earpiece by default, speaker only when chosen. */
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
    /** Every remote camera in the room (group calls show them all). */
    val remoteVideos: List<VideoTrack> = emptyList(),
    /** Group call: the other members invited (usernames). Empty = 1:1 call. */
    val groupMembers: List<String> = emptyList(),
    /** Group call: total people in the group, for the header line. */
    val groupSize: Int = 0,
    val remoteAudio: Track? = null,
    val localVideo: VideoTrack? = null,
    val localAudio: Track? = null,
    val elapsedSeconds: Long = 0,
    val error: String = "",
    /** True when this call's media is end-to-end encrypted. */
    val e2ee: Boolean = false,
    /** Live link health for the quality dot: GOOD = HD-clear,
     * SLOW = weak link (video steps down), BAD = very bad or
     * no network. */
    val networkQuality: com.example.app.data.model.NetworkQuality = com.example.app.data.model.NetworkQuality.GOOD,
    /** True while the call is rejoining after a network drop.
     * The call itself stays up — only the End button, the
     * peer ending, or a fatal server refusal ends it. */
    val reconnecting: Boolean = false,
)

/** LiveKit carries call media only. Tabut's WebSocket carries invites and hangup.
 * Relay screen/camera sharing deliberately does not use this manager. */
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
    private var room: Room? = null
    private var callId = ""
    /** Per-call media key. Generated by the caller and sent to
     * the callee inside the end-to-end encrypted message
     * channel, so the LiveKit server only relays frames it
     * cannot decrypt. */
    private var pendingCallKey = ""
    /** True while an incoming call is ringing from the FCM
     * push alone and the real invite (with the encrypted
     * call key) is still on its way over the socket. The
     * ring starts the moment the push lands — on a slow
     * mobile network the socket reconnect can take most of
     * the ring window, and the phone must ring anyway. */
    private var awaitingOffer = false
    /** The user tapped Answer before the invite arrived;
     * the accept proceeds the moment the key lands. */
    private var acceptQueued = false
    private var outgoing = false
    /** Call-history bookkeeping: which chat this call belongs to
     * and whether its entry was already written, so every call
     * leaves exactly one record (missed / duration / declined)
     * in that chat, like a message. */
    private var recordChatId = ""
    private var recordPeerName = ""
    private var recordIsGroup = false
    private var inviteSent = false
    private var connectedAtMs = 0L
    private val recordedCallIds = mutableSetOf<String>()
    /** Group call bookkeeping: who was invited, who already said no. */
    private var groupCall = false
    private var invitedMembers: MutableSet<String> = mutableSetOf()
    private var declinedMembers: MutableSet<String> = mutableSetOf()
    private var elapsedJob: Job? = null
    private var ringJob: Job? = null
    // Network resilience: a dropped LiveKit connection rejoins
    // with backoff until the call is ended by a person — a
    // weak network degrades the video, it never ends the call.
    private var reconnectJob: Job? = null
    private var reconnectAttempt = 0
    private var reconnectStartedAt = 0L
    private var qualityUpgradeJob: Job? = null
    private var lastReceiveQuality: VideoQuality? = null
    @Volatile private var networkOffline = false
    private var cleanupJob: Job? = null
    private var ringbackJob: Job? = null
    private var ringbackTone: ToneGenerator? = null
    private var ringtonePlayer: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var routePickedByUser = false

    /** Go-edition and other low-memory phones cannot encode
     * three simulcast layers at 720p30 while also running
     * E2EE frame encryption — calls stutter, freeze, or die.
     * They publish one 360p layer instead and cap what they
     * receive, so audio always survives and video stays
     * smooth. */
    private val lowEndDevice: Boolean by lazy {
        com.example.app.util.DeviceProfile.isLowEnd(appContext)
    }
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    // LiveKit's own audio-device manager. It detects Bluetooth /
    // wired / speaker / earpiece, applies the route to the call
    // audio, and reports changes back so the UI can show the truth.
    private val audioHandler = AudioSwitchHandler(appContext)

    init {
        LiveKit.init(appContext)
        // The phone itself knows when the network vanishes;
        // that flips the quality dot red at once instead of
        // waiting for LiveKit's slower quality reports.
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
                    refreshNetworkQuality()
                }
            })
        }
        audioHandler.audioDeviceChangeListener = object : AudioDeviceChangeListener {
            override fun invoke(audioDevices: List<AudioDevice>, selectedAudioDevice: AudioDevice?) {
                val route = selectedAudioDevice?.toRoute()
                val availability = detectAvailability()
                _state.value = _state.value.copy(
                    audioRoute = route ?: _state.value.audioRoute,
                    bluetoothAvailable = availability.first,
                    wiredAvailable = availability.second,
                    bluetoothName = availability.third,
                )
            }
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
                // The server turned this call into a missed-call
                // record (caller cancelled while our socket was
                // still reconnecting): stop the push ring and
                // let the server record be the one record.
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
                    // One offline member does not kill a group call;
                    // it only ends when nobody invited can be reached.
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

    fun start(peer: String, displayName: String, video: Boolean) {
        if (peer.isBlank()) return
        beginCall(peer, displayName, video, listOf(peer), isGroup = false)
    }

    /**
     * Group call: everyone in the group is invited to one LiveKit
     * room. The call key is encrypted separately for each member
     * through their own encrypted channel, so the media stays
     * end-to-end encrypted for the whole group.
     */
    fun startGroup(groupChatId: String, groupName: String, members: List<String>, video: Boolean) {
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

    /** Shows a call error screen that clears itself after a few seconds. */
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

    /** Dismisses the ended/error call screen right away. */
    fun dismissEnded() {
        if (_state.value.phase != CallPhase.ENDED) return
        cleanupJob?.cancel()
        _state.value = CallState()
    }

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
        routePickedByUser = false
        reconnectJob?.cancel()
        reconnectAttempt = 0
        reconnectStartedAt = 0L
        lastReceiveQuality = null
        callId = "tabut-${UUID.randomUUID()}"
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
        // Default route for every call: Bluetooth when a headset is
        // connected, then wired, then the earpiece. Speaker only
        // when the user picks it in the audio sheet.
        audioHandler.preferredDeviceList = defaultPreferredList()
        runCatching { audioHandler.selectDevice(null) }
        acquireWakeLock()
        ensureCallService()
        scope.launch {
            runCatching {
                // Fresh media key for this call, exchanged through
                // the encrypted message channel. If it cannot be
                // encrypted the call does not start — calls are
                // never placed without end-to-end encryption.
                // Each invitee gets the key encrypted for them
                // personally; a member whose key is not ready yet
                // is skipped instead of blocking everyone else.
                e2ee.ensureOwnKey()
                val keyBytes = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
                val callKey = android.util.Base64.encodeToString(keyBytes, android.util.Base64.NO_WRAP)
                val wires = mutableMapOf<String, String>()
                for (member in invitees) {
                    repository.warmPeerKey(member)
                    // Seal the call key on the session the
                    // callee actually reads with: their phone's
                    // device session when they have devices
                    // (the live messaging session), the legacy
                    // session otherwise. Sealing only on the
                    // legacy session left the key riding a
                    // session that multi-device messaging no
                    // longer keeps in step, so invites were
                    // auto-declined as undecryptable.
                    val phoneDevice = runCatching { e2ee.peerDevices(member) }.getOrDefault(emptyList())
                        .firstOrNull { it.platform == "android" }
                    val wire = (phoneDevice?.let {
                        e2ee.encryptForDeviceWithRecovery(member, it.deviceId, "tabut-call-key-v1:$callKey")?.text
                    }) ?: e2ee.encryptFor(member, "tabut-call-key-v1:$callKey")?.text
                        ?: run {
                            repository.warmPeerKey(member)
                            e2ee.encryptFor(member, "tabut-call-key-v1:$callKey")?.text
                        }
                    if (wire != null) wires[member] = wire
                }
                if (wires.isEmpty()) {
                    throw IllegalStateException(
                        "Could not set up an encrypted call. The other phone's encryption key is not ready yet — ask them to open Tabut once, then try again.",
                    )
                }
                invitedMembers = wires.keys.toMutableSet()
                inviteSent = true
                pendingCallKey = callKey
                val credentials = api.liveKitToken(current.token, callId, video)
                for ((member, wire) in wires) {
                    signal(member, JSONObject().put("kind", "livekit-invite").put("protocol", "tabut-livekit-v1")
                        .put("room", callId).put("call_id", callId).put("isVideo", video).put("is_video", video)
                        .put("e2ee_key", wire)
                        .put("group", isGroup)
                        .put("group_id", if (isGroup) peerKey else "")
                        .put("group_name", if (isGroup) displayName else "")
                        .put("group_size", if (isGroup) invitees.size + 1 else 0)
                        .put("from", current.username).put("from_name", current.username))
                }
                // Stay in DIALING while joining the room: the peer is
                // ringing, so the UI must say "Ringing...", not
                // "Connecting...", until they actually join.
                // Outgoing ring timeout: never sit in a silent call forever.
                ringJob?.cancel()
                ringJob = scope.launch {
                    // 45s: a callee on a slow mobile network
                    // needs time for the push to land and the
                    // socket to reconnect before the ring ends.
                    delay(45_000)
                    if (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING)) {
                        fail("No answer")
                    }
                }
                connect(credentials.url, credentials.token, video)
                // Ringback so the caller hears that the call is
                // actually ringing at the other end.
                startRingback()
            }.onFailure { fail(it.message ?: "Could not start the call.") }
        }
    }

    /**
     * The FCM `call` push landed: ring now, before the
     * socket has reconnected and delivered the held invite.
     * The invite (with the encrypted call key) follows over
     * the socket and completes the ring; answering early
     * queues the accept until the key arrives.
     */
    fun onCallPush(fromUser: String, video: Boolean, room: String) {
        if (fromUser.isBlank()) return
        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) return
        if (session() == null) return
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
        routePickedByUser = false
        pendingCallKey = ""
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
        val snapshot = _state.value
        if (snapshot.phase != CallPhase.INCOMING) return
        val current = session() ?: return
        if (pendingCallKey.isBlank()) {
            if (awaitingOffer) {
                // Answered from the push ring before the
                // invite landed: hold the accept and finish
                // it when the key arrives.
                acceptQueued = true
                stopIncomingRing()
                _state.value = snapshot.copy(phase = CallPhase.CONNECTING, error = "", cameraOn = snapshot.video)
                // If the invite never lands (caller cancelled
                // while the socket was still reconnecting), do
                // not sit on "Connecting" forever.
                ringJob?.cancel()
                ringJob = scope.launch {
                    delay(30_000)
                    if (awaitingOffer && acceptQueued) endCall(notifyPeer = false, reason = "No answer")
                }
                return
            }
            fail("Encrypted call key missing")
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
            // An answered video call starts with the camera
            // on, like an outgoing one, so the self preview
            // shows as soon as the room joins.
            cameraOn = snapshot.video,
            // Keep a route the user picked while ringing; otherwise
            // the answered call starts on earpiece (or Bluetooth /
            // wired when a headset is connected).
            audioRoute = if (routePickedByUser) snapshot.audioRoute else preferredRoute(availability),
            bluetoothAvailable = availability.first,
            wiredAvailable = availability.second,
            bluetoothName = availability.third,
        )
        audioHandler.preferredDeviceList =
            if (routePickedByUser) preferredListWithHead(snapshot.audioRoute) else defaultPreferredList()
        if (!routePickedByUser) runCatching { audioHandler.selectDevice(null) }
        scope.launch {
            runCatching {
                val credentials = api.liveKitToken(current.token, callId, snapshot.video)
                signal(snapshot.peer, JSONObject().put("kind", "livekit-accept").put("call_id", callId).put("from", current.username))
                connect(credentials.url, credentials.token, snapshot.video)
            }.onFailure { fail(it.message ?: "Could not answer the call.") }
        }
    }

    /** Start the service that keeps this call alive in the
     * background. Safe to call repeatedly; the UI calls it again
     * when it becomes visible in case the first start was refused
     * by background restrictions. */
    fun ensureCallService(): Boolean {
        val phase = _state.value.phase
        if (phase == CallPhase.IDLE || phase == CallPhase.ENDED) return false
        return CallForegroundService.start(appContext)
    }

    fun decline() = endCall(notifyPeer = true)
    fun hangUp() = endCall(notifyPeer = true)

    fun toggleMute() {
        val s = _state.value
        scope.launch { room?.localParticipant?.setMicrophoneEnabled(s.muted) }
        _state.value = s.copy(muted = !s.muted)
    }

    /** Apply a route the user picked in the audio sheet. When the
     * LiveKit room is running, AudioSwitch moves the real call
     * audio; before that (incoming ringing) the route is applied
     * to the ringtone and remembered as the preferred device. */
    fun selectAudioRoute(route: AudioRoute) {
        routePickedByUser = true
        _state.value = _state.value.copy(audioRoute = route)
        val device = audioHandler.availableAudioDevices.firstOrNull { it.toRoute() == route }
        if (device != null) {
            audioHandler.selectDevice(device)
        } else {
            audioHandler.preferredDeviceList = preferredListWithHead(route)
            if (_state.value.phase == CallPhase.INCOMING) applyRingRoute(route)
        }
    }

    fun toggleCamera() {
        val s = _state.value
        if (!s.video) return
        _state.value = s.copy(cameraOn = !s.cameraOn)
        scope.launch {
            room?.localParticipant?.setCameraEnabled(!s.cameraOn)
            refreshTracks()
            if (!s.cameraOn) {
                // Turning the camera back on republishes
                // asynchronously; poll until the preview
                // track is back instead of trusting one
                // immediate refresh.
                repeat(20) {
                    if (!_state.value.cameraOn || _state.value.localVideo != null) return@launch
                    kotlinx.coroutines.delay(400)
                    refreshTracks()
                }
            }
        }
    }

    fun switchCamera() {
        (room?.localParticipant?.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack)?.switchCamera()
    }

    /** Initialise a renderer with the room's own EGL context.
     * Camera frames are produced in that context; a renderer with
     * its own EglBase shows black even though the camera is on. */
    fun initVideoRenderer(renderer: SurfaceViewRenderer): Boolean {
        val current = room ?: return false
        current.initVideoRenderer(renderer)
        return true
    }

    private fun connect(url: String, token: String, video: Boolean) {
        disconnectRoom()
        val key = pendingCallKey
        if (key.isBlank()) {
            fail("Encrypted call key missing")
            return
        }
        val e2eeOptions = E2EEOptions()
        e2eeOptions.keyProvider.setSharedKey(key)
        val newRoom = LiveKit.create(
            appContext,
            // adaptiveStream stays OFF: while a track is
            // auto-managed, the SDK ignores setVideoQuality,
            // so our network-driven receive caps (HD on a
            // clear link, low layer on a slow one) would
            // silently do nothing. Manual caps own receive
            // quality; dynacast still pauses layers nobody
            // is watching.
            RoomOptions(adaptiveStream = false, dynacast = true, e2eeOptions = e2eeOptions),
            LiveKitOverrides(audioOptions = AudioOptions(audioHandler = audioHandler)),
        ).also { room = it }
        // Publish three simulcast layers (720p + 360p + 180p)
        // with dynacast: the relay forwards whichever layer
        // each receiver's link can carry, so video quality
        // follows the network instead of freezing. Under
        // bandwidth pressure the encoder keeps the frame rate
        // and sheds resolution first — motion survives a weak
        // uplink, and audio (far cheaper) always gets through.
        runCatching {
            val local = newRoom.localParticipant
            if (lowEndDevice) {
                local.videoTrackPublishDefaults = local.videoTrackPublishDefaults.copy(
                    simulcast = false,
                    videoEncoding = VideoEncoding(600_000, 24),
                    degradationPreference = livekit.org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE,
                )
                local.videoTrackCaptureDefaults = local.videoTrackCaptureDefaults.copy(
                    captureParams = VideoCaptureParameter(640, 360, 24),
                )
            } else {
                local.videoTrackPublishDefaults = local.videoTrackPublishDefaults.copy(
                    simulcast = true,
                    videoEncoding = VideoEncoding(1_700_000, 30),
                    degradationPreference = livekit.org.webrtc.RtpParameters.DegradationPreference.MAINTAIN_FRAMERATE,
                )
                local.videoTrackCaptureDefaults = local.videoTrackCaptureDefaults.copy(
                    captureParams = VideoCaptureParameter(1280, 720, 30),
                )
            }
        }
        scope.launch {
            newRoom.events.events.collect { event ->
              runCatching {
                // Events from a room we already replaced (a
                // reconnect built a fresh one) must not act.
                if (room !== newRoom) return@runCatching
                when (event) {
                    is RoomEvent.Connected, is RoomEvent.ParticipantConnected,
                    is RoomEvent.ParticipantDisconnected, is RoomEvent.TrackSubscribed, is RoomEvent.TrackUnsubscribed,
                    is RoomEvent.TrackPublished, is RoomEvent.TrackUnpublished,
                    is RoomEvent.TrackMuted, is RoomEvent.TrackUnmuted -> refreshTracks()
                    is RoomEvent.Reconnected -> {
                        reconnectAttempt = 0
                        _state.value = _state.value.copy(reconnecting = false)
                        refreshNetworkQuality()
                        refreshTracks()
                    }
                    is RoomEvent.Reconnecting -> {
                        _state.value = _state.value.copy(
                            reconnecting = true,
                            networkQuality = com.example.app.data.model.NetworkQuality.BAD,
                        )
                    }
                    is RoomEvent.ConnectionQualityChanged -> {
                        if (event.participant === newRoom.localParticipant) {
                            onConnectionQuality(event.quality)
                        }
                    }
                    is RoomEvent.Disconnected -> {
                        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) {
                            when (event.reason) {
                                // The server removed us or deleted
                                // the room: the call is truly over.
                                DisconnectReason.PARTICIPANT_REMOVED,
                                DisconnectReason.ROOM_DELETED -> fail("Call ended")
                                // Our own disconnect lands here too,
                                // but endCall flips the phase first,
                                // so an active call reaching this
                                // point lost its network — rejoin.
                                else -> scheduleReconnect()
                            }
                        }
                    }
                    is RoomEvent.FailedToConnect -> scheduleReconnect()
                    else -> Unit
                }
              }
            }
        }
        scope.launch {
            // Our own camera/mic publish asynchronously after
            // setCameraEnabled/setMicrophoneEnabled, and the
            // room events above do not cover local publishes in
            // this SDK version. Any local-participant event
            // (publish, unpublish, mute) refreshes the track
            // state, so the self-view mini preview appears as
            // soon as the camera track lands.
            runCatching {
                newRoom.localParticipant.events.events.collect { if (room === newRoom) refreshTracks() }
            }
        }
        // Start the local camera before the room join
        // finishes: a video call must show your own preview
        // from the first moment, even while the network is
        // still connecting (or struggling). The track is
        // created now and published when the room connects.
        if (video && _state.value.cameraOn) {
            scope.launch {
                runCatching { newRoom.localParticipant.setCameraEnabled(true) }
                // The camera publication can land without any
                // event reaching us (pre-connect enables, slow
                // joins, an events collector that died on an
                // exception), leaving the preview black while
                // the call rings. So do not trust events
                // alone: keep polling for the publication for
                // as long as this call wants the camera, and
                // re-assert the enable every few seconds
                // until the track is really there. Stops the
                // moment the preview appears, the user turns
                // the camera off, or the call ends.
                var ticks = 0
                while (room === newRoom && _state.value.cameraOn &&
                    _state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)
                ) {
                    refreshTracks()
                    if (_state.value.localVideo != null) break
                    ticks++
                    if (ticks % 10 == 0) {
                        runCatching { newRoom.localParticipant.setCameraEnabled(true) }
                    }
                    kotlinx.coroutines.delay(500)
                }
            }
        }
        scope.launch {
            try {
                newRoom.connect(url, token, ConnectOptions())
                if (room !== newRoom) return@launch
                // Respect toggles the user already made while ringing.
                newRoom.localParticipant.setMicrophoneEnabled(!_state.value.muted)
                if (video) newRoom.localParticipant.setCameraEnabled(_state.value.cameraOn)
                // Audio routing is owned by AudioSwitchHandler now:
                // it applies the preferred / selected device (BT >
                // wired > earpiece > speaker) to the call audio.
                // A reconnect keeps the running timer; only the
                // first join zeroes it.
                reconnectAttempt = 0
                reconnectStartedAt = 0L
                _state.value = _state.value.copy(
                    reconnecting = false,
                    elapsedSeconds = if (connectedAtMs == 0L) 0 else _state.value.elapsedSeconds,
                )
                refreshNetworkQuality()
                refreshTracks()
                markConnectedIfPeerPresent()
            } catch (e: Exception) {
                if (room === newRoom) scheduleReconnect()
            }
        }
    }

    /**
     * Rejoin the call room after a network drop, retrying
     * with backoff (1s → 15s) for as long as the call is up.
     * A fresh LiveKit token is fetched per attempt, the same
     * per-call E2EE key is reused, and the mic/camera toggles
     * are reapplied — the peer sees a brief freeze, not a
     * dropped call. Only a call that never connected at all
     * gives up (after one minute), so a dead first join
     * still fails honestly instead of spinning forever.
     */
    private fun scheduleReconnect() {
        val phase = _state.value.phase
        if (phase !in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.CONNECTED)) return
        if (reconnectStartedAt == 0L) reconnectStartedAt = System.currentTimeMillis()
        _state.value = _state.value.copy(
            reconnecting = true,
            networkQuality = com.example.app.data.model.NetworkQuality.BAD,
        )
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            while (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.CONNECTED)) {
                if (connectedAtMs == 0L && System.currentTimeMillis() - reconnectStartedAt > 60_000L) {
                    fail("Could not connect the call on this network. Try Wi-Fi, or turn mobile data off and on and try again.")
                    return@launch
                }
                val backoffMs = minOf(15_000L, 1_000L shl minOf(reconnectAttempt, 4))
                delay(backoffMs)
                if (_state.value.phase !in listOf(CallPhase.DIALING, CallPhase.CONNECTING, CallPhase.CONNECTED)) return@launch
                reconnectAttempt++
                val current = session() ?: return@launch
                val credentials = runCatching {
                    api.liveKitToken(current.token, callId, _state.value.video)
                }.getOrNull() ?: continue
                connect(credentials.url, credentials.token, _state.value.video)
                return@launch
            }
        }
    }

    /** Map LiveKit's link report onto the dot + video caps. */
    private fun onConnectionQuality(quality: ConnectionQuality) {
        val mapped = when (quality) {
            ConnectionQuality.EXCELLENT, ConnectionQuality.GOOD -> com.example.app.data.model.NetworkQuality.GOOD
            ConnectionQuality.POOR -> com.example.app.data.model.NetworkQuality.SLOW
            ConnectionQuality.LOST -> com.example.app.data.model.NetworkQuality.BAD
            ConnectionQuality.UNKNOWN -> return
        }
        if (!networkOffline) {
            _state.value = _state.value.copy(networkQuality = mapped)
        }
        applyReceiveQuality(mapped)
    }

    private fun refreshNetworkQuality() {
        val current = room ?: return
        if (networkOffline) {
            _state.value = _state.value.copy(networkQuality = com.example.app.data.model.NetworkQuality.BAD)
            return
        }
        onConnectionQuality(current.localParticipant.connectionQuality)
    }

    /**
     * Cap what the relay sends us to what our link can carry:
     * HD on a clear link, the low layer on a slow one. Drops
     * apply at once; upgrades wait for a few stable seconds
     * so the picture does not flap between layers.
     */
    private fun applyReceiveQuality(quality: com.example.app.data.model.NetworkQuality) {
        // Low-end phones decode the medium layer at best:
        // the 720p layer costs more than their decoder and
        // renderer can spare alongside everything else.
        val best = if (lowEndDevice) VideoQuality.MEDIUM else VideoQuality.HIGH
        val target = when (quality) {
            com.example.app.data.model.NetworkQuality.GOOD -> best
            com.example.app.data.model.NetworkQuality.SLOW -> VideoQuality.LOW
            com.example.app.data.model.NetworkQuality.BAD -> VideoQuality.LOW
        }
        if (target == lastReceiveQuality) return
        val downgrade = lastReceiveQuality == best && target == VideoQuality.LOW
        qualityUpgradeJob?.cancel()
        if (downgrade || lastReceiveQuality == null) {
            setReceiveQuality(target)
        } else {
            qualityUpgradeJob = scope.launch {
                delay(4_000)
                if (_state.value.networkQuality == com.example.app.data.model.NetworkQuality.GOOD) {
                    setReceiveQuality(best)
                }
            }
        }
    }

    private fun setReceiveQuality(target: VideoQuality) {
        lastReceiveQuality = target
        val current = room ?: return
        runCatching {
            current.remoteParticipants.values.forEach { participant ->
                participant.trackPublications.values.forEach { publication ->
                    (publication as? RemoteTrackPublication)?.let {
                        if (it.kind == Track.Kind.VIDEO) it.setVideoQuality(target)
                    }
                }
            }
        }
    }

    /** CONNECTED only once the peer is actually in the room — joining
     * an empty room is still ringing, not a connected call. */
    private fun markConnectedIfPeerPresent() {
        val current = room ?: return
        if (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING) && current.remoteParticipants.isNotEmpty()) {
            ringJob?.cancel()
            stopRingback()
            connectedAtMs = System.currentTimeMillis()
            _state.value = _state.value.copy(phase = CallPhase.CONNECTED, elapsedSeconds = 0, e2ee = pendingCallKey.isNotBlank())
            startTimer()
        }
    }

    private fun refreshTracks() {
        val current = room ?: return
        markConnectedIfPeerPresent()
        val remote = current.remoteParticipants.values.firstOrNull()
        val publications = remote?.trackPublications.orEmpty()
        val local = current.localParticipant
        val remoteVideos = current.remoteParticipants.values.flatMap { participant ->
            participant.trackPublications.values.mapNotNull { it.track as? VideoTrack }
        }
        _state.value = _state.value.copy(
            remoteVideo = remoteVideos.firstOrNull(),
            remoteVideos = remoteVideos,
            remoteAudio = publications.values.firstOrNull { it.kind == Track.Kind.AUDIO }?.track,
            // getTrackPublication can miss a just-created
            // publication; fall back to scanning the
            // publications map for the camera source.
            localVideo = (local.getTrackPublication(Track.Source.CAMERA)?.track
                ?: local.trackPublications.values.firstOrNull { it.source == Track.Source.CAMERA }?.track) as? VideoTrack,
            localAudio = local.getTrackPublication(Track.Source.MICROPHONE)?.track,
            // Before CONNECTED the SDK may not have created
            // the camera publication yet; keep the intended
            // camera state instead of flipping it off.
            cameraOn = if (_state.value.phase == CallPhase.CONNECTED) local.isCameraEnabled() else _state.value.cameraOn,
            // Same for the mic: before the microphone
            // publication exists isMicrophoneEnabled() reads
            // false, which flipped the call to "muted" (and
            // kept the mic off after connect) even though
            // the user never muted.
            muted = if (local.getTrackPublication(Track.Source.MICROPHONE) != null) {
                !local.isMicrophoneEnabled()
            } else {
                _state.value.muted
            },
        )
        // A camera that subscribed after the last quality
        // change still gets the current receive cap.
        lastReceiveQuality?.let { setReceiveQuality(it) }
    }

    private fun startTimer() {
        elapsedJob?.cancel()
        elapsedJob = scope.launch {
            var seconds = 0L
            while (true) { delay(1000); seconds++; _state.value = _state.value.copy(elapsedSeconds = seconds) }
        }
    }

    private fun handleSignal(from: String, payload: JSONObject) {
        if (from.isBlank()) return
        when (payload.optString("kind")) {
            "livekit-invite" -> {
                // The invite behind a push-started ring: this
                // is the same call, not a busy conflict. Take
                // the key, finish the ring's bookkeeping, and
                // complete a queued accept if there is one.
                if (awaitingOffer && from == _state.value.peer) {
                    val keyWire = payload.optString("e2ee_key")
                    scope.launch {
                        val callKey = if (keyWire.isNotBlank()) {
                            runCatching { e2ee.decryptText(from, keyWire) }.getOrNull()
                                ?.takeIf { it.startsWith("tabut-call-key-v1:") }
                                ?.removePrefix("tabut-call-key-v1:")
                                ?.takeIf { it.isNotBlank() }
                        } else null
                        if (callKey == null) {
                            endCall(notifyPeer = true, reason = "Could not set up an encrypted call")
                            return@launch
                        }
                        pendingCallKey = callKey
                        awaitingOffer = false
                        val room = payload.optString("room").ifBlank { payload.optString("call_id") }
                        if (room.isNotBlank()) callId = room
                        groupCall = payload.optBoolean("group", false)
                        recordIsGroup = groupCall
                        if (groupCall) {
                            recordChatId = payload.optString("group_id").ifBlank { "live-$from" }
                            val groupName = payload.optString("group_name").ifBlank { from }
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
                    signal(from, JSONObject().put("kind", "livekit-busy").put("call_id", payload.optString("call_id")).put("from", session()?.username ?: ""))
                    // Busy on another call still counts as missed.
                    val busyCallId = payload.optString("call_id")
                    if (busyCallId.isNotBlank() && recordedCallIds.add(busyCallId)) {
                        val busyGroup = payload.optBoolean("group", false)
                        val busyChatId = if (busyGroup) payload.optString("group_id").ifBlank { "live-$from" } else "live-$from"
                        val busyVideo = payload.optBoolean("isVideo", true)
                        val busyBase = when {
                            busyGroup && busyVideo -> "group video call"
                            busyGroup -> "group audio call"
                            busyVideo -> "video call"
                            else -> "audio call"
                        }
                        scope.launch {
                            repository.addCallRecord(
                                chatId = busyChatId,
                                text = "${if (busyVideo) "📹" else "📞"} Missed $busyBase",
                                mine = false,
                                missed = true,
                                peerUsername = from,
                                peerName = if (busyGroup) payload.optString("group_name").ifBlank { from } else payload.optString("from_name").ifBlank { from },
                                isGroup = busyGroup,
                            )
                        }
                    }
                    return
                }
                // Calls are end-to-end encrypted. Without a call
                // key we can decrypt, the invite is declined
                // instead of ringing for an unencrypted call.
                val keyWire = payload.optString("e2ee_key")
                scope.launch {
                    val callKey = if (keyWire.isNotBlank()) {
                        runCatching { e2ee.decryptText(from, keyWire) }.getOrNull()
                            ?.takeIf { it.startsWith("tabut-call-key-v1:") }
                            ?.removePrefix("tabut-call-key-v1:")
                            ?.takeIf { it.isNotBlank() }
                    } else null
                    if (callKey == null) {
                        // The call never rang here, but it must
                        // still land in this inbox as a missed
                        // call — the other side sees their
                        // cancelled/declined record, and this
                        // side must not be left knowing nothing.
                        val failedCallId = payload.optString("call_id")
                        if (failedCallId.isNotBlank() && recordedCallIds.add(failedCallId)) {
                            val failedGroup = payload.optBoolean("group", false)
                            val failedChatId = if (failedGroup) payload.optString("group_id").ifBlank { "live-$from" } else "live-$from"
                            val failedVideo = payload.optBoolean("isVideo", true)
                            val failedBase = when {
                                failedGroup && failedVideo -> "group video call"
                                failedGroup -> "group audio call"
                                failedVideo -> "video call"
                                else -> "audio call"
                            }
                            repository.addCallRecord(
                                chatId = failedChatId,
                                text = "${if (failedVideo) "📹" else "📞"} Missed $failedBase",
                                mine = false,
                                missed = true,
                                peerUsername = from,
                                peerName = if (failedGroup) payload.optString("group_name").ifBlank { from } else payload.optString("from_name").ifBlank { from },
                                isGroup = failedGroup,
                            )
                        }
                        signal(from, JSONObject().put("kind", "livekit-decline").put("call_id", payload.optString("call_id")).put("from", session()?.username ?: ""))
                        return@launch
                    }
                    pendingCallKey = callKey
                    showIncoming(from, payload)
                }
            }
            "livekit-accept" -> if (payload.optString("call_id") in listOf("", callId)) ringJob?.cancel()
            "livekit-decline", "livekit-ended", "livekit-busy" -> {
                if (payload.optString("call_id") in listOf("", callId)) {
                    val reason = when (payload.optString("kind")) {
                        "livekit-decline" -> "Call declined"
                        "livekit-busy" -> "User is on another call"
                        else -> "Call ended"
                    }
                    if (groupCall) {
                        when {
                            // The caller ended the whole group call.
                            !outgoing && _state.value.peer == from -> endCall(notifyPeer = false, reason = reason)
                            outgoing -> {
                                // One member saying no does not end
                                // the call for everyone; it ends
                                // only when every invited member has
                                // declined (or left while ringing).
                                declinedMembers += from
                                if (_state.value.phase in listOf(CallPhase.DIALING, CallPhase.CONNECTING) &&
                                    invitedMembers.isNotEmpty() &&
                                    declinedMembers.containsAll(invitedMembers)
                                ) {
                                    endCall(notifyPeer = false, reason = reason)
                                }
                            }
                            else -> Unit // Another member left; LiveKit updates the media.
                        }
                    } else if (_state.value.peer == from) {
                        endCall(notifyPeer = false, reason = reason)
                    }
                }
            }
        }
    }

    private fun showIncoming(from: String, payload: JSONObject) {
        if (_state.value.phase !in listOf(CallPhase.IDLE, CallPhase.ENDED)) return
        run {
                callId = payload.optString("room").ifBlank { payload.optString("call_id") }.ifBlank { return }
                outgoing = false
                groupCall = payload.optBoolean("group", false)
                recordChatId = if (groupCall) payload.optString("group_id").ifBlank { "live-$from" } else "live-$from"
                recordIsGroup = groupCall
                inviteSent = true
                connectedAtMs = 0L
                invitedMembers = mutableSetOf()
                declinedMembers = mutableSetOf()
                routePickedByUser = false
                ringJob?.cancel()
                val availability = detectAvailability()
                val video = payload.optBoolean("isVideo", true)
                val peerName = if (groupCall) {
                    payload.optString("group_name").ifBlank { payload.optString("from_name").ifBlank { from } }
                } else {
                    payload.optString("from_name").ifBlank { from }
                }
                recordPeerName = peerName
                _state.value = CallState(
                    phase = CallPhase.INCOMING,
                    peer = from,
                    peerName = peerName,
                    video = video,
                    groupMembers = if (groupCall) listOf(from) else emptyList(),
                    groupSize = if (groupCall) payload.optInt("group_size", 0) else 0,
                    // While ringing, sound goes to Bluetooth when a
                    // headset is connected, otherwise the phone
                    // speaker so the ringtone is actually heard.
                    // After answering, the default call route
                    // (earpiece) takes over.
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
                // The foreground service notification carries the
                // full-screen intent; only fall back to a plain
                // notification when Android refuses the start.
                if (!ensureCallService()) {
                    MessageNotifier.notifyIncomingCall(appContext, peerName, video)
                }
                ringJob = scope.launch {
                    delay(45_000)
                    if (_state.value.phase == CallPhase.INCOMING) endCall(notifyPeer = true, reason = "No answer")
                }
        }
    }

    /**
     * Writes this call into its chat history, like a message:
     * connected calls keep their duration, unanswered incoming
     * calls become missed calls, and declined / no-answer /
     * cancelled calls say so. Runs once per call, and only for
     * calls that actually rang (a setup failure before the
     * invite went out leaves no entry).
     */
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
        // Show ENDED immediately so the End button feels instant;
        // signaling and room teardown follow right after.
        _state.value = s.copy(phase = CallPhase.ENDED, error = reason, remoteVideo = null, remoteVideos = emptyList(), remoteAudio = null, localVideo = null, localAudio = null, elapsedSeconds = 0, reconnecting = false)
        recordCallHistory(s, notifyPeer, reason)
        elapsedJob?.cancel()
        ringJob?.cancel()
        reconnectJob?.cancel()
        qualityUpgradeJob?.cancel()
        reconnectAttempt = 0
        reconnectStartedAt = 0L
        lastReceiveQuality = null
        stopRingback()
        stopIncomingRing()
        releaseWakeLock()
        pendingCallKey = ""
        awaitingOffer = false
        acceptQueued = false
        MessageNotifier.cancelIncomingCall(appContext)
        CallForegroundService.stop(appContext)
        if (notifyPeer) {
            val kind = if (s.phase == CallPhase.INCOMING) "livekit-decline" else "livekit-ended"
            if (groupCall && outgoing) {
                // The caller ending a group call tells every member.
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
        val endingRoom = room
        room = null
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            disconnectRoomInstance(endingRoom)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice()
            audio.mode = AudioManager.MODE_NORMAL
            @Suppress("DEPRECATION")
            audio.isSpeakerphoneOn = false
        }
        cleanupJob = scope.launch { delay(2500); if (_state.value.phase == CallPhase.ENDED) _state.value = CallState() }
    }

    private fun fail(message: String) = endCall(notifyPeer = outgoing, reason = message)

    /** Keeps the CPU awake while a call runs so audio (and the
     * camera feed to the peer) continues with the screen off.
     * Released as soon as the call ends. */
    private fun acquireWakeLock() {
        runCatching {
            val power = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            val lock = wakeLock ?: power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tabut:call").also {
                it.setReferenceCounted(false)
                wakeLock = it
            }
            // No timeout: a call runs until a person ends it,
            // and releaseWakeLock runs on every end path.
            if (!lock.isHeld) lock.acquire()
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    }

    private fun disconnectRoom() {
        val current = room ?: return
        room = null
        disconnectRoomInstance(current)
    }

    private fun disconnectRoomInstance(current: Room?) {
        if (current == null) return
        runCatching { current.remoteParticipants.values.flatMap { it.trackPublications.values }.forEach { it.track?.dispose() } }
        runCatching { current.disconnect() }
        runCatching { current.release() }
    }

    private fun signal(peer: String, payload: JSONObject) = repository.sendCallSignal(peer, payload)

    // ------------------------------------------------------------------
    // Audio devices
    // ------------------------------------------------------------------

    private fun AudioDevice.toRoute(): AudioRoute = when (this) {
        is AudioDevice.BluetoothHeadset -> AudioRoute.BLUETOOTH
        is AudioDevice.WiredHeadset -> AudioRoute.WIRED
        is AudioDevice.Speakerphone -> AudioRoute.SPEAKER
        else -> AudioRoute.EARPIECE
    }

    private fun routeClass(route: AudioRoute): Class<out AudioDevice> = when (route) {
        AudioRoute.BLUETOOTH -> AudioDevice.BluetoothHeadset::class.java
        AudioRoute.WIRED -> AudioDevice.WiredHeadset::class.java
        AudioRoute.SPEAKER -> AudioDevice.Speakerphone::class.java
        AudioRoute.EARPIECE -> AudioDevice.Earpiece::class.java
    }

    private fun defaultPreferredList(): List<Class<out AudioDevice>> = listOf(
        AudioDevice.BluetoothHeadset::class.java,
        AudioDevice.WiredHeadset::class.java,
        AudioDevice.Earpiece::class.java,
        AudioDevice.Speakerphone::class.java,
    )

    private fun preferredListWithHead(route: AudioRoute): List<Class<out AudioDevice>> =
        listOf(routeClass(route)) + defaultPreferredList().filter { it != routeClass(route) }

    private fun preferredRoute(availability: Triple<Boolean, Boolean, String>): AudioRoute = when {
        availability.first -> AudioRoute.BLUETOOTH
        availability.second -> AudioRoute.WIRED
        else -> AudioRoute.EARPIECE
    }

    /** Bluetooth / wired detection straight from the system, used
     * before the LiveKit room (and its AudioSwitch) has started. */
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
        // AudioSwitch may know about a headset the raw list missed.
        if (!bluetooth) bluetooth = audioHandler.availableAudioDevices.any { it is AudioDevice.BluetoothHeadset }
        if (!wired) wired = audioHandler.availableAudioDevices.any { it is AudioDevice.WiredHeadset }
        return Triple(bluetooth, wired, bluetoothName)
    }

    private fun outputDeviceFor(route: AudioRoute): AudioDeviceInfo? {
        val outputs = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }.getOrDefault(emptyList())
        return when (route) {
            AudioRoute.BLUETOOTH -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == 26 /* TYPE_BLE_HEADSET */
            }
            AudioRoute.WIRED -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            AudioRoute.SPEAKER -> outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            AudioRoute.EARPIECE -> outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
        }
    }

    /** Route the incoming ringtone: Bluetooth only when a headset
     * is connected, otherwise the speaker. */
    private fun applyRingRoute(route: AudioRoute) {
        runCatching {
            audio.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                val device = outputDeviceFor(route)
                if (device != null) audio.setCommunicationDevice(device)
            } else {
                @Suppress("DEPRECATION")
                when (route) {
                    AudioRoute.BLUETOOTH -> {
                        audio.startBluetoothSco()
                        audio.isBluetoothScoOn = true
                        audio.isSpeakerphoneOn = false
                    }
                    AudioRoute.SPEAKER -> {
                        audio.isBluetoothScoOn = false
                        audio.isSpeakerphoneOn = true
                    }
                    else -> {
                        audio.isBluetoothScoOn = false
                        audio.isSpeakerphoneOn = false
                    }
                }
            }
        }
    }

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
        val route = _state.value.audioRoute
        applyRingRoute(route)
        // Respect the phone's ringer mode: silent = no sound,
        // vibrate = vibration only, normal = ringtone + vibration.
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
