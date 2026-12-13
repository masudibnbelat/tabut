package com.example.app.share

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.app.call.AudioRoute
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Call-style audio output routing for share voice.
 *
 * Before this, share playback was a plain USAGE_MEDIA track:
 * a connected Bluetooth headset was invisible in the UI and
 * there was no way to move sound between earpiece, speaker,
 * Bluetooth and a wired headset like in a call.
 *
 * Detection mirrors LiveKitCallManager.detectAvailability
 * (TYPE_BLUETOOTH_SCO / TYPE_BLE_HEADSET, wired types,
 * productName), plus TYPE_BLUETOOTH_A2DP / TYPE_BLE_SPEAKER
 * so music-only headsets also count as Bluetooth here —
 * share voice is media, not a phone call. An
 * AudioDeviceCallback keeps availability, the headset name
 * and the route live while a share session runs: a headset
 * connecting mid-share takes over (unless the user already
 * picked a route by hand), and the current device vanishing
 * falls back instead of leaving sound routed nowhere.
 *
 * Routing itself is applied honestly, two ways at once:
 *  - RelayAudioPlayer's track gets setPreferredDevice for
 *    the chosen output (works for the media-usage track).
 *  - For earpiece/Bluetooth the AudioManager also goes to
 *    MODE_IN_COMMUNICATION with setCommunicationDevice
 *    (API 31+) / startBluetoothSco + isSpeakerphoneOn
 *    (older), so the Bluetooth mic path opens too.
 * Everything borrowed (mode, speakerphone, SCO, communication
 * device) is restored when the session stops.
 */
object ShareAudioRouter {

    private const val TAG = "ShareAudioRouter"

    data class RouteState(
        val route: AudioRoute = AudioRoute.SPEAKER,
        val bluetoothAvailable: Boolean = false,
        val bluetoothName: String = "",
        val wiredAvailable: Boolean = false,
    )

    private val _state = MutableStateFlow(RouteState())
    val state = _state.asStateFlow()

    private var audio: AudioManager? = null
    private var callback: AudioDeviceCallback? = null
    private var active = false
    private var routePickedByUser = false

    // Borrowed system state, restored on stop().
    private var previousMode: Int = AudioManager.MODE_NORMAL
    private var previousSpeakerphone: Boolean = false
    private var scoStartedByUs = false

    /** Begin routing for a share session. Idempotent while
     * already active (start/join call stop() first anyway). */
    @Synchronized
    fun start(context: Context) {
        if (active) return
        val manager = context.applicationContext
            .getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audio = manager
        active = true
        routePickedByUser = false
        previousMode = manager.mode
        @Suppress("DEPRECATION")
        previousSpeakerphone = manager.isSpeakerphoneOn
        scoStartedByUs = false
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                refresh(fromCallback = true)
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                refresh(fromCallback = true)
            }
        }
        callback = cb
        runCatching {
            manager.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        }
        refresh(fromCallback = false)
    }

    /** End routing: unregister, un-route the player and give
     * the system audio state back exactly as found. */
    @Synchronized
    fun stop() {
        if (!active) return
        active = false
        val manager = audio
        callback?.let { cb -> runCatching { manager?.unregisterAudioDeviceCallback(cb) } }
        callback = null
        RelayAudioPlayer.setPreferredDevice(null)
        if (manager != null) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 31) manager.clearCommunicationDevice()
                if (scoStartedByUs) {
                    @Suppress("DEPRECATION")
                    manager.stopBluetoothSco()
                    @Suppress("DEPRECATION")
                    manager.isBluetoothScoOn = false
                }
                @Suppress("DEPRECATION")
                manager.isSpeakerphoneOn = previousSpeakerphone
                manager.mode = previousMode
            }
        }
        scoStartedByUs = false
        audio = null
        _state.value = RouteState()
    }

    /** Route the user picked in the audio sheet. */
    @Synchronized
    fun select(route: AudioRoute) {
        if (!active) return
        val current = _state.value
        if (route == AudioRoute.BLUETOOTH && !current.bluetoothAvailable) return
        if (route == AudioRoute.WIRED && !current.wiredAvailable) return
        routePickedByUser = true
        _state.value = current.copy(route = route)
        apply(route)
    }

    /** Re-detect devices; auto-route when the user has not
     * picked by hand, and fall back when the routed device
     * disappears. */
    @Synchronized
    private fun refresh(fromCallback: Boolean) {
        if (!active) return
        val manager = audio ?: return
        var bluetooth = false
        var bluetoothName = ""
        var wired = false
        runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).forEach { device ->
                when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    26, // TYPE_BLE_HEADSET
                    27, // TYPE_BLE_SPEAKER
                    -> {
                        bluetooth = true
                        if (bluetoothName.isBlank()) {
                            bluetoothName = runCatching {
                                device.productName?.toString().orEmpty()
                            }.getOrDefault("")
                        }
                    }
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    -> wired = true
                }
            }
        }
        val current = _state.value
        val route = when {
            // Routed device vanished: fall back, hand-picked
            // or not — sound must land somewhere real.
            current.route == AudioRoute.BLUETOOTH && !bluetooth ->
                if (wired) AudioRoute.WIRED else AudioRoute.SPEAKER
            current.route == AudioRoute.WIRED && !wired ->
                if (bluetooth) AudioRoute.BLUETOOTH else AudioRoute.SPEAKER
            routePickedByUser -> current.route
            // Default, like a call: Bluetooth when a headset
            // is connected, then wired, then the loudspeaker
            // (share default before this was speaker/media).
            bluetooth -> AudioRoute.BLUETOOTH
            wired -> AudioRoute.WIRED
            else -> AudioRoute.SPEAKER
        }
        _state.value = RouteState(
            route = route,
            bluetoothAvailable = bluetooth,
            bluetoothName = bluetoothName,
            wiredAvailable = wired,
        )
        // Apply on first detection and whenever the effective
        // route changes; a callback that changes nothing
        // (e.g. an unrelated device) must not restart SCO.
        if (!fromCallback || route != current.route) apply(route)
    }

    private fun outputDeviceFor(route: AudioRoute): AudioDeviceInfo? {
        val manager = audio ?: return null
        val outputs = runCatching {
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        }.getOrDefault(emptyList())
        return when (route) {
            // SCO first: it is the two-way headset path, so
            // the headset mic works with the playback. A2DP /
            // BLE are the fallback for music-only headsets.
            AudioRoute.BLUETOOTH -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            } ?: outputs.firstOrNull {
                it.type == 26 || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == 27
            }
            AudioRoute.WIRED -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            AudioRoute.SPEAKER -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }
            AudioRoute.EARPIECE -> outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            }
        }
    }

    private fun apply(route: AudioRoute) {
        val manager = audio ?: return
        val device = outputDeviceFor(route)
        // The media track itself follows the chosen output.
        RelayAudioPlayer.setPreferredDevice(device)
        runCatching {
            when (route) {
                AudioRoute.EARPIECE, AudioRoute.BLUETOOTH -> {
                    // Communication routing opens the earpiece
                    // / Bluetooth SCO path (mic included).
                    manager.mode = AudioManager.MODE_IN_COMMUNICATION
                    if (Build.VERSION.SDK_INT >= 31) {
                        if (device != null) manager.setCommunicationDevice(device)
                    } else {
                        @Suppress("DEPRECATION")
                        if (route == AudioRoute.BLUETOOTH) {
                            manager.startBluetoothSco()
                            manager.isBluetoothScoOn = true
                            scoStartedByUs = true
                            manager.isSpeakerphoneOn = false
                        } else {
                            if (scoStartedByUs) {
                                manager.stopBluetoothSco()
                                manager.isBluetoothScoOn = false
                                scoStartedByUs = false
                            }
                            manager.isSpeakerphoneOn = false
                        }
                    }
                }
                AudioRoute.SPEAKER, AudioRoute.WIRED -> {
                    // Plain media routing again: no SCO, no
                    // communication device holding the route.
                    if (Build.VERSION.SDK_INT >= 31) manager.clearCommunicationDevice()
                    if (scoStartedByUs) {
                        @Suppress("DEPRECATION")
                        manager.stopBluetoothSco()
                        @Suppress("DEPRECATION")
                        manager.isBluetoothScoOn = false
                        scoStartedByUs = false
                    }
                    manager.mode = previousMode
                    @Suppress("DEPRECATION")
                    manager.isSpeakerphoneOn = route == AudioRoute.SPEAKER
                }
            }
        }
        Log.i(TAG, "share audio route -> $route (${device?.productName ?: "system default"})")
    }
}
