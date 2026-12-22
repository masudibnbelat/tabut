package com.example.app.share

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.Image
import android.media.ImageReader
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.util.Size
import android.view.Surface
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

/// Raw-frame sink for RelayCaptureService. MainActivity implements
/// this and forwards everything to Dart over the
/// "tabut/relay_frames" EventChannel. The service itself never
/// touches Flutter classes, WebSockets or encryption — Dart owns
/// the relay socket and the E2E encryption; Kotlin only captures
/// (screen/camera JPEG, mic PCM) and reports.
///
/// onVideoStarted / onVideoStartFailed exist so MainActivity can
/// complete the pending "tabut/relay" startScreen/startCamera
/// MethodChannel result only when capture ACTUALLY starts (or
/// fails), never optimistically at intent-send time.
interface RelayFrameListener {
    fun onVideo(jpeg: ByteArray, width: Int, height: Int)
    fun onAudio(pcm: ByteArray)
    fun onMicLevel(level: Double)
    fun onError(message: String)
    fun onVideoStarted(kind: String)
    fun onVideoStartFailed(kind: String, message: String)
}

/// CalNyx-style relay capture for Tabut share (replaces the old
/// LiveKit capture path; MediaProjectionService stays untouched
/// for legacy native integrations).
///
/// Screen: MediaProjection (consent result passed from
/// MainActivity) -> ImageReader RGBA_8888 -> VirtualDisplay
/// AUTO_MIRROR -> JPEG. Qualities: "480" q45/250ms, "720"
/// q60/166ms, "960" q75/125ms. Latest-frame drop: frames that
/// arrive before the interval elapsed are discarded, never
/// queued, so latency cannot pile up.
///
/// Camera: Camera2 -> ImageReader YUV_420_888 -> NV21 (strides
/// honoured) -> JPEG, rotated with the CalNyx formula (front:
/// sensor + device, back: sensor - device). Qualities: "480"
/// q55/200ms, "720" q65/166ms. switchCamera reopens the other
/// lens without stopping the service. A partial wake lock keeps
/// camera mode alive with the screen off (MediaProjection
/// cannot survive screen-off, camera can).
///
/// Mic: independent of the video mode (a viewer can publish mic
/// with no camera). AudioRecord VOICE_COMMUNICATION, PCM16LE
/// 16000 Hz mono, 1280-byte (40 ms) chunks, echo canceller /
/// noise suppressor / gain control when the device offers them.
/// micLevel is RMS (sqrt-scaled) emitted ~10x/second.
///
/// Foreground types: screen = mediaProjection|microphone
/// (API >= 30, else mediaProjection), camera =
/// camera|microphone, mic-only = microphone. The microphone
/// type is combined in for video modes so toggling the mic on
/// mid-share never needs a service restart; if startForeground
/// refuses the combined type (RECORD_AUDIO not granted yet on
/// Android 14+), it falls back to the video-only type and the
/// mic reports its own error when enabled.
///
/// Stop paths never call startForegroundService just to stop
/// (that crashed CalNyx with ForegroundServiceDidNotStartInTime-
/// Exception): companion stop methods talk to the running
/// instance directly and are no-ops when nothing runs.
class RelayCaptureService : Service() {

    companion object {
        private const val TAG = "RelayCapture"
        private const val NOTIFICATION_ID = 2005
        private const val CHANNEL_ID = "tabut_relay_capture"

        const val ACTION_START_SCREEN = "com.example.app.RELAY_START_SCREEN"
        const val ACTION_START_CAMERA = "com.example.app.RELAY_START_CAMERA"
        const val ACTION_SET_MIC = "com.example.app.RELAY_SET_MIC"
        const val ACTION_STOP_ALL = "com.example.app.RELAY_STOP_ALL"

        private const val MODE_NONE = 0
        private const val MODE_SCREEN = 1
        private const val MODE_CAMERA = 2

        const val SAMPLE_RATE = 16000
        private const val AUDIO_CHUNK_BYTES = 1280 // 40 ms of PCM16LE mono

        @Volatile
        var listener: RelayFrameListener? = null

        @Volatile
        var isScreenRunning: Boolean = false
            private set

        @Volatile
        var isCameraRunning: Boolean = false
            private set

        @Volatile
        var isMicRunning: Boolean = false
            private set

        @Volatile
        var currentFacing: String = "front"
            private set

        @Volatile
        private var instance: RelayCaptureService? = null

        /// Starts screen capture. The MediaProjection consent
        /// result (resultCode + data from MainActivity's
        /// startActivityForResult) rides the intent; the service
        /// goes foreground BEFORE getMediaProjection (Android 14
        /// rule). Returns false only when the foreground-service
        /// start itself throws — capture success/failure arrives
        /// through the listener.
        fun startScreen(
            context: Context,
            resultCode: Int,
            data: Intent,
            quality: String,
        ): Boolean {
            return try {
                val intent = Intent(context, RelayCaptureService::class.java).apply {
                    action = ACTION_START_SCREEN
                    putExtra("resultCode", resultCode)
                    putExtra("resultData", data)
                    putExtra("quality", quality)
                }
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                Log.e(TAG, "startScreen failed: ${e.message}")
                false
            }
        }

        fun startCamera(context: Context, facing: String, quality: String): Boolean {
            return try {
                val intent = Intent(context, RelayCaptureService::class.java).apply {
                    action = ACTION_START_CAMERA
                    putExtra("facing", facing)
                    putExtra("quality", quality)
                }
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                Log.e(TAG, "startCamera failed: ${e.message}")
                false
            }
        }

        /// Idempotent: true when the screen is not capturing
        /// after the call (including "was never running").
        fun stopScreen(): Boolean {
            val svc = instance ?: return true
            svc.stopScreenInternal()
            return true
        }

        fun stopCamera(): Boolean {
            val svc = instance ?: return true
            svc.stopCameraInternal()
            return true
        }

        /// False when camera mode is not active — there is no
        /// lens to switch.
        fun switchCamera(): Boolean {
            val svc = instance ?: return false
            return svc.switchCameraInternal()
        }

        /// Enabling with no service running starts a mic-only
        /// foreground service (optimistic true; an init failure
        /// then arrives as an error event). Enabling while the
        /// service runs answers the real AudioRecord result.
        /// Disabling is always true (idempotent).
        fun setMicEnabled(context: Context, enabled: Boolean): Boolean {
            val svc = instance
            if (svc != null) return svc.setMicInternal(enabled)
            if (!enabled) return true
            return try {
                val intent = Intent(context, RelayCaptureService::class.java).apply {
                    action = ACTION_SET_MIC
                    putExtra("enabled", true)
                }
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                Log.e(TAG, "setMicEnabled start failed: ${e.message}")
                false
            }
        }

        fun stopAll(): Boolean {
            val svc = instance ?: return true
            svc.stopAllInternal()
            return true
        }

        /// Last tier ShareEngine asked for. Kept here because
        /// setQualityTier can arrive before the service (and
        /// its handler) exists — the start intents re-apply
        /// it after their own defaults, so the first frames
        /// already run at the right tier instead of the
        /// intent's slower defaults.
        @Volatile
<<<<<<< HEAD
        var pendingQualityTier: Int = 0
=======
        var pendingQualityTier: Int = 1
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            private set

        /// Live quality tier from ShareEngine's backpressure
        /// control: 0 = slow link, 1 = normal, 2 = fast link.
        fun setQualityTier(tier: Int) {
            pendingQualityTier = tier
            val svc = instance ?: return
            svc.captureHandler?.post { svc.applyQualityTier(tier) }
        }
    }

    private class JpegFrame(val bytes: ByteArray, val width: Int, val height: Int)

    @Volatile
    private var videoMode: Int = MODE_NONE

    @Volatile
    private var micEnabled: Boolean = false

    @Volatile
    private var isStopping: Boolean = false

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    // Screen state.
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var screenReader: ImageReader? = null
<<<<<<< HEAD
    private var screenJpegQuality: Int = 40
    private var screenTargetWidth: Int = 540
    private var screenFrameIntervalMs: Long = 200L
    private var screenLastSentAt: Long = 0L
    private var screenEncodeScale: Float = 0.67f
=======
    private var screenJpegQuality: Int = 48
    private var screenTargetWidth: Int = 720
    private var screenFrameIntervalMs: Long = 120L
    private var screenLastSentAt: Long = 0L
    private var screenEncodeScale: Float = 0.78f
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    private var lastScreenHash: Int = 0
    private var hasScreenHash: Boolean = false

    /// Tier 0 = slow link, 1 = normal, 2 = fast link. Lower
    /// tiers shrink the encoded picture and slow the frame
    /// rate so a weak uplink carries motion instead of a
    /// growing queue of stale frames.
    private fun applyQualityTier(tier: Int) {
        when (tier) {
<<<<<<< HEAD
            // v4.3.2: full JPEG frames at the old sizes were
            // several Mbps — far above a mobile uplink — so
            // the viewer watched a frozen backlog. Screen
            // capture is capped at 540 wide and camera at
            // 480 wide, tiers encode ~360/450/540 (screen)
            // and ~320/400/480 (camera) at q40/44/50, and
            // ShareEngine additionally paces sends by byte
            // budget. A smaller picture that moves beats a
            // sharp slideshow.
            0 -> {
                screenJpegQuality = 40; screenFrameIntervalMs = 200L; screenEncodeScale = 0.67f
                cameraJpegQuality = 40; cameraFrameIntervalMs = 200L; cameraEncodeScale = 0.67f
            }
            2 -> {
                screenJpegQuality = 50; screenFrameIntervalMs = 120L; screenEncodeScale = 1.0f
                cameraJpegQuality = 50; cameraFrameIntervalMs = 120L; cameraEncodeScale = 1.0f
            }
            else -> {
                screenJpegQuality = 44; screenFrameIntervalMs = 150L; screenEncodeScale = 0.83f
                cameraJpegQuality = 44; cameraFrameIntervalMs = 150L; cameraEncodeScale = 0.83f
=======
            // Smoothness round: intervals faster (tier1
            // 140->120 ms, tier2 110->90 ms), JPEG quality a
            // little lower to pay for the extra frames, and
            // the camera picture smaller (capture capped at
            // 640 wide, tier scales below that). Motion the
            // eye can follow beats a sharper slideshow; the
            // backpressure windows still step tiers down the
            // moment the link cannot carry the rate.
            0 -> {
                screenJpegQuality = 42; screenFrameIntervalMs = 260L; screenEncodeScale = 0.62f
                cameraJpegQuality = 42; cameraFrameIntervalMs = 260L; cameraEncodeScale = 0.55f
            }
            2 -> {
                screenJpegQuality = 58; screenFrameIntervalMs = 90L; screenEncodeScale = 1.0f
                cameraJpegQuality = 55; cameraFrameIntervalMs = 90L; cameraEncodeScale = 0.92f
            }
            else -> {
                screenJpegQuality = 48; screenFrameIntervalMs = 120L; screenEncodeScale = 0.78f
                cameraJpegQuality = 48; cameraFrameIntervalMs = 120L; cameraEncodeScale = 0.72f
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
            }
        }
    }

    // Camera state.
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var cameraReader: ImageReader? = null
<<<<<<< HEAD
    private var cameraJpegQuality: Int = 40
    private var cameraTargetWidth: Int = 480
    private var cameraFrameIntervalMs: Long = 200L
    private var cameraEncodeScale: Float = 0.67f
=======
    private var cameraJpegQuality: Int = 48
    private var cameraTargetWidth: Int = 480
    private var cameraFrameIntervalMs: Long = 120L
    private var cameraEncodeScale: Float = 0.72f
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    private var cameraLastSentAt: Long = 0L
    private var cameraRotationDegrees: Int = 0
    private var cameraSensorOrientation: Int = 0
    private var cameraIsFront: Boolean = true
    private var cameraRotationLogged: Boolean = false
    private var cameraStarting: Boolean = false
    private var wakeLock: PowerManager.WakeLock? = null

    // Mic state.
    private var audioRecord: AudioRecord? = null
    private var micThread: Thread? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var gainControl: AutomaticGainControl? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            // Screen turned off / locked, or the system ended
            // the capture — the screen share cannot continue.
            Log.w(TAG, "MediaProjection stopped by system")
            listener?.onError("Screen capture stopped.")
            stopScreenInternal()
        }
    }

    private val cameraCallback = object : CameraDevice.StateCallback() {
        override fun onOpened(camera: CameraDevice) {
            cameraDevice = camera
            createCaptureSession()
        }

        override fun onDisconnected(camera: CameraDevice) {
            try {
                camera.close()
            } catch (_: Exception) {
            }
            cameraDevice = null
            failCamera("Camera was disconnected.")
        }

        override fun onError(camera: CameraDevice, error: Int) {
            try {
                camera.close()
            } catch (_: Exception) {
            }
            cameraDevice = null
            failCamera("Camera error ($error).")
        }
    }

    private val sessionCallback = object : CameraCaptureSession.StateCallback() {
        override fun onConfigured(session: CameraCaptureSession) {
            captureSession = session
            try {
                val device = cameraDevice ?: return
                val reader = cameraReader ?: return
                val request = device.createCaptureRequest(
                    CameraDevice.TEMPLATE_PREVIEW,
                ).apply {
                    addTarget(reader.surface)
                }.build()
                session.setRepeatingRequest(request, null, captureHandler)
                cameraStarting = false
                isCameraRunning = true
                Log.i(TAG, "camera session running facing=$currentFacing")
                listener?.onVideoStarted("camera")
                updateNotification()
            } catch (e: Exception) {
                failCamera("Could not start the camera preview.")
            }
        }

        override fun onConfigureFailed(session: CameraCaptureSession) {
            failCamera("Could not start the camera preview.")
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Low-end phones capture at the lightest tier from
        // the first frame; ShareEngine steps it up only
        // while send windows stay clean.
        if (com.example.app.util.DeviceProfile.isLowEnd(this)) applyQualityTier(0)
        val thread = HandlerThread("RelayCapture").apply { start() }
        captureThread = thread
        captureHandler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_SCREEN -> startScreenFromIntent(intent)
            ACTION_START_CAMERA -> startCameraFromIntent(intent)
            ACTION_SET_MIC -> {
                // Mic-only start: go foreground first (the
                // startForegroundService contract), then init.
                if (videoMode == MODE_NONE && !micEnabled) {
                    micEnabled = true
                    startForegroundNow()
                    if (!startMicCapture()) {
                        micEnabled = false
                        stopSelf()
                    }
                } else {
                    setMicInternal(intent.getBooleanExtra("enabled", false))
                }
            }
            ACTION_STOP_ALL -> stopAllInternal()
        }
        // NOT_STICKY: a MediaProjection token cannot be
        // recreated after process death, so a sticky restart
        // could only resurrect a broken share. The foreground
        // service itself keeps the process alive across a
        // Recents swipe.
        return START_NOT_STICKY
    }

    // Swiping the app from Recents must not end the share —
    // Dart stops it on a real Stop, or the notification's Stop
    // action does. Same rule as MediaProjectionService.
    override fun onTaskRemoved(rootIntent: Intent?) {
        // Deliberately no stopSelf() here.
    }

    override fun onDestroy() {
        isStopping = true
        stopMicCapture()
        cleanupScreen()
        closeCameraOnly()
        releaseWakeLock()
        try {
            captureThread?.quitSafely()
        } catch (_: Exception) {
        }
        captureThread = null
        captureHandler = null
        videoMode = MODE_NONE
        isScreenRunning = false
        isCameraRunning = false
        isMicRunning = false
        if (instance === this) instance = null
        super.onDestroy()
    }

    // -- Foreground handling -------------------------------------

    private fun foregroundType(): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var type = 0
        when (videoMode) {
            MODE_SCREEN -> type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            MODE_CAMERA -> type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Combined in for video modes too (spec): toggling
            // the mic mid-share must not need a restart. The
            // fallback in startForegroundNow covers the
            // Android 14 case where the combined type is
            // refused before RECORD_AUDIO is granted.
            if (micEnabled || videoMode != MODE_NONE) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        }
        return type
    }

    private fun startForegroundNow() {
        val notification = buildNotification()
        try {
            val type = foregroundType()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && type != 0) {
                startForeground(NOTIFICATION_ID, notification, type)
            } else {
                @Suppress("DEPRECATION")
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            // Combined type refused (e.g. microphone type
            // without the RECORD_AUDIO grant on Android 14+):
            // fall back to the video-only type so the share
            // itself still starts; the mic reports its own
            // error if enabled without the grant.
            Log.w(TAG, "startForeground with combined type failed: ${e.message}")
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    videoMode != MODE_NONE
                ) {
                    val videoOnly = when (videoMode) {
                        MODE_SCREEN -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                        else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                    }
                    startForeground(NOTIFICATION_ID, notification, videoOnly)
                } else {
                    @Suppress("DEPRECATION")
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (e2: Exception) {
                Log.e(TAG, "startForeground fallback failed: ${e2.message}")
                listener?.onError("Could not start the share service.")
            }
        }
    }

    private fun updateNotification() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Share",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Shown while your screen, camera or microphone is being shared"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(channel)
            }
        }
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, RelayCaptureService::class.java).apply {
                action = ACTION_STOP_ALL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, com.example.app.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val (title, text) = when (videoMode) {
            MODE_SCREEN -> "Sharing your screen" to "Tabut is sharing your screen — tap Stop to end"
            MODE_CAMERA -> "Sharing your camera" to "Tabut is sharing your camera — tap Stop to end"
            else -> "Microphone on" to "Tabut is sharing your microphone — tap Stop to end"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(com.example.app.R.drawable.ic_stat_tabut)
            .setColor(ContextCompat.getColor(this, com.example.app.R.color.notification_icon_tint))
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopIntent)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    /// After a video mode ends: keep the service alive (mic
    /// type) while the mic is on, otherwise stop completely.
    private fun afterVideoStopped() {
        if (micEnabled) {
            startForegroundNow()
        } else {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    // -- Screen ---------------------------------------------------

    private fun startScreenFromIntent(intent: Intent) {
        if (isScreenRunning) {
            listener?.onVideoStarted("screen")
            return
        }
        // Mutual exclusion: one video mode at a time.
        if (videoMode == MODE_CAMERA) {
            closeCameraOnly()
            releaseWakeLock()
            isCameraRunning = false
        }
<<<<<<< HEAD
        // Screen capture is capped at 540 wide whatever the
        // caller asked for (old callers pass "720"/"960"):
        // the extra pixels cost uplink bytes on every frame
        // and read as lag, not sharpness. The tier below
        // sets quality/interval/scale.
        screenTargetWidth = 540
        screenJpegQuality = 40
        screenFrameIntervalMs = 200L
        screenEncodeScale = 0.67f
=======
        when (intent.getStringExtra("quality") ?: "720") {
            "480" -> {
                screenTargetWidth = 480
                screenJpegQuality = 45
                screenFrameIntervalMs = 250L
            }
            "960" -> {
                screenTargetWidth = 960
                screenJpegQuality = 62
                screenFrameIntervalMs = 120L
                screenEncodeScale = 1.0f
            }
            else -> {
                screenTargetWidth = 720
                screenJpegQuality = 48
                screenFrameIntervalMs = 120L
                screenEncodeScale = 0.78f
            }
        }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        // The engine's tier (low-end starts at 0) wins over
        // the intent defaults above.
        applyQualityTier(pendingQualityTier)
        val resultCode = intent.getIntExtra("resultCode", Activity.RESULT_CANCELED)
        val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra("resultData", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra("resultData")
        }
        if (resultCode != Activity.RESULT_OK || data == null) {
            listener?.onVideoStartFailed("screen", "Screen capture was not allowed.")
            if (!micEnabled) stopSelf()
            return
        }
        videoMode = MODE_SCREEN
        isStopping = false
        // Foreground FIRST (Android 14: the mediaProjection
        // type must be active before getMediaProjection).
        startForegroundNow()
        captureHandler?.post { startScreenInternal(resultCode, data) }
    }

    private fun startScreenInternal(resultCode: Int, data: Intent) {
        try {
            val manager =
                getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = manager.getMediaProjection(resultCode, data)
            if (projection == null) {
                failScreenStart("Screen capture was not allowed.")
                return
            }
            mediaProjection = projection
            try {
                projection.registerCallback(
                    projectionCallback,
                    Handler(Looper.getMainLooper()),
                )
            } catch (_: Exception) {
            }
            val metrics = resources.displayMetrics
            val size = chooseStreamSize(screenTargetWidth)
            val reader = ImageReader.newInstance(
                size.width, size.height, PixelFormat.RGBA_8888, 2,
            )
            screenReader = reader
            reader.setOnImageAvailableListener(
                { r -> onScreenFrameAvailable(r) },
                captureHandler,
            )
            virtualDisplay = projection.createVirtualDisplay(
                "TabutRelayScreen",
                size.width,
                size.height,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                captureHandler,
            )
            if (virtualDisplay == null) {
                failScreenStart("Could not start screen capture.")
                return
            }
            screenLastSentAt = 0L
            isScreenRunning = true
            Log.i(TAG, "screen capture running ${size.width}x${size.height}")
            listener?.onVideoStarted("screen")
            updateNotification()
        } catch (e: Exception) {
            Log.e(TAG, "startScreenInternal failed: ${e.message}")
            failScreenStart("Could not start screen capture.")
        }
    }

    private fun failScreenStart(message: String) {
        cleanupScreen()
        if (videoMode == MODE_SCREEN) videoMode = MODE_NONE
        isScreenRunning = false
        listener?.onVideoStartFailed("screen", message)
        afterVideoStopped()
    }

    /// Screen aspect preserved, scaled so the width fits the
    /// quality target. Even dimensions, like video.
    private fun chooseStreamSize(targetW: Int): Size {
        val metrics = resources.displayMetrics
        val screenW = metrics.widthPixels
        val screenH = metrics.heightPixels
        val scale = if (screenW > targetW) targetW.toFloat() / screenW.toFloat() else 1f
        var outW = (screenW * scale).toInt()
        var outH = (screenH * scale).toInt()
        if (outW % 2 == 1) outW--
        if (outH % 2 == 1) outH--
        return Size(maxOf(outW, 2), maxOf(outH, 2))
    }

    private fun onScreenFrameAvailable(reader: ImageReader) {
        if (!isScreenRunning || isStopping) {
            try {
                reader.acquireLatestImage()?.close()
            } catch (_: Exception) {
            }
            return
        }
        val now = System.currentTimeMillis()
        if (now - screenLastSentAt < screenFrameIntervalMs) {
            // Latest-frame drop: never queue stale frames.
            try {
                reader.acquireLatestImage()?.close()
            } catch (_: Exception) {
            }
            return
        }
        val image: Image = try {
            reader.acquireLatestImage() ?: return
        } catch (_: Exception) {
            return
        }
        // Static-screen skip: an unchanged picture sends nothing
        // (1 s heartbeat aside), keeping the link free so real
        // motion goes out immediately instead of queueing
        // behind identical frames.
        val hash = screenHash(image)
        if (hasScreenHash && hash == lastScreenHash && now - screenLastSentAt < 900L) {
            try {
                image.close()
            } catch (_: Exception) {
            }
            return
        }
        screenLastSentAt = now
        try {
            val frame = screenImageToJpeg(image) ?: return
            lastScreenHash = hash
            hasScreenHash = true
            listener?.onVideo(frame.bytes, frame.width, frame.height)
        } finally {
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    /// Cheap change hash: sample the RGBA buffer every N bytes.
    /// Absolute reads only — the buffer position is untouched.
    private fun screenHash(image: Image): Int {
        return try {
            val buffer = image.planes[0].buffer
            val capacity = buffer.capacity()
            if (capacity <= 0) return 0
            val step = maxOf(1, capacity / 512)
            var hash = 0
            var i = 0
            while (i < capacity) {
                hash = hash * 31 + buffer.get(i).toInt()
                i += step
            }
            hash
        } catch (_: Exception) {
            0
        }
    }

    /// RGBA plane -> JPEG. The plane's row stride can be wider
    /// than the image (padding), so the bitmap is built at the
    /// row width and cropped to the real width.
    private fun screenImageToJpeg(image: Image): JpegFrame? {
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowWidth = if (pixelStride > 0) rowStride / pixelStride else image.width
            val bitmap = Bitmap.createBitmap(rowWidth, image.height, Bitmap.Config.ARGB_8888)
            bitmap.copyPixelsFromBuffer(buffer)
            val cropped = if (rowWidth != image.width) {
                Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
            } else {
                bitmap
            }
            // Lower tiers encode a smaller picture: fewer bytes
            // per frame keeps motion flowing on a slow uplink.
            val scaled = if (screenEncodeScale < 0.99f) {
                Bitmap.createScaledBitmap(
                    cropped,
                    maxOf(2, (cropped.width * screenEncodeScale).toInt()),
                    maxOf(2, (cropped.height * screenEncodeScale).toInt()),
                    true,
                )
            } else {
                cropped
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, screenJpegQuality, out)
            val frame = JpegFrame(out.toByteArray(), scaled.width, scaled.height)
            if (scaled !== cropped) scaled.recycle()
            if (cropped !== bitmap) cropped.recycle()
            bitmap.recycle()
            frame
        } catch (_: Exception) {
            null
        }
    }

    private fun cleanupScreen() {
        try {
            screenReader?.close()
        } catch (_: Exception) {
        }
        screenReader = null
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
        } catch (_: Exception) {
        }
        try {
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
    }

    private fun stopScreenInternal() {
        if (videoMode != MODE_SCREEN && !isScreenRunning) return
        isScreenRunning = false
        if (videoMode == MODE_SCREEN) videoMode = MODE_NONE
        val handler = captureHandler
        if (handler != null) {
            handler.post {
                cleanupScreen()
                afterVideoStopped()
            }
        } else {
            cleanupScreen()
            afterVideoStopped()
        }
    }

    // -- Camera ---------------------------------------------------

    private fun startCameraFromIntent(intent: Intent) {
        if (isCameraRunning) {
            listener?.onVideoStarted("camera")
            return
        }
        if (videoMode == MODE_SCREEN) {
            isScreenRunning = false
            cleanupScreen()
        }
        currentFacing = intent.getStringExtra("facing") ?: "front"
<<<<<<< HEAD
        // Camera capture capped at 480 wide whatever the
        // caller asked for (old callers pass "720"): the
        // extra pixels cost encode time and uplink bytes on
        // every frame and read as lag, not sharpness, at
        // share preview size. The tier below sets
        // quality/interval/scale.
        cameraTargetWidth = 480
        cameraJpegQuality = 40
        cameraFrameIntervalMs = 200L
        cameraEncodeScale = 0.67f
=======
        // Capture capped at 640 wide even for "720": the
        // extra pixels cost encode time and uplink bytes on
        // every frame and read as lag, not sharpness, at
        // share preview size.
        when (intent.getStringExtra("quality") ?: "480") {
            "720" -> {
                cameraTargetWidth = 640
                cameraJpegQuality = 48
                cameraFrameIntervalMs = 120L
                cameraEncodeScale = 0.72f
            }
            else -> {
                cameraTargetWidth = 480
                cameraJpegQuality = 48
                cameraFrameIntervalMs = 120L
                cameraEncodeScale = 0.72f
            }
        }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
        applyQualityTier(pendingQualityTier)
        videoMode = MODE_CAMERA
        isStopping = false
        cameraStarting = true
        startForegroundNow()
        acquireWakeLock()
        captureHandler?.post { openCamera(currentFacing) }
    }

    /// No timeout on purpose (CalNyx rule): camera mode runs
    /// until Stop. Released when camera mode ends; the system
    /// releases it anyway if the process dies.
    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Tabut:RelayCamera",
            ).apply { acquire() }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
    }

    private fun facingConstant(facing: String): Int =
        if (facing == "back") {
            CameraCharacteristics.LENS_FACING_BACK
        } else {
            CameraCharacteristics.LENS_FACING_FRONT
        }

    private fun chooseCameraId(manager: CameraManager, facing: String): String? {
        val wanted = facingConstant(facing)
        for (id in manager.cameraIdList) {
            val chars = manager.getCameraCharacteristics(id)
            if (chars.get(CameraCharacteristics.LENS_FACING) == wanted) return id
        }
        return manager.cameraIdList.firstOrNull()
    }

    private fun chooseCaptureSize(chars: CameraCharacteristics): Size {
        val map = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val sizes = map?.getOutputSizes(ImageFormat.YUV_420_888)
        if (sizes.isNullOrEmpty()) return Size(cameraTargetWidth, cameraTargetWidth * 3 / 4)
        val fitting = sizes.filter { it.width <= cameraTargetWidth }
        return fitting.maxByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height }
            ?: Size(cameraTargetWidth, cameraTargetWidth * 3 / 4)
    }

    private fun openCamera(facing: String) {
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                failCamera("Camera permission is needed to share your camera.")
                return
            }
            val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = chooseCameraId(manager, facing)
            if (cameraId == null) {
                failCamera("No camera found on this phone.")
                return
            }
            val chars = manager.getCameraCharacteristics(cameraId)
            val size = chooseCaptureSize(chars)
            // Actual lens facing of the opened camera (the
            // requested facing can fall back to another lens).
            cameraSensorOrientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
            cameraIsFront = chars.get(CameraCharacteristics.LENS_FACING) ==
                CameraCharacteristics.LENS_FACING_FRONT
            // One rotation log per camera open (switchCamera
            // reopens through here, so the guard resets too).
            cameraRotationLogged = false
            cameraRotationDegrees = currentCameraRotationDegrees()
            val reader = ImageReader.newInstance(
                size.width, size.height, ImageFormat.YUV_420_888, 2,
            )
            cameraReader = reader
            reader.setOnImageAvailableListener(
                { r -> onCameraFrameAvailable(r) },
                captureHandler,
            )
            try {
                manager.openCamera(cameraId, cameraCallback, captureHandler)
            } catch (e: CameraAccessException) {
                failCamera("Could not open the camera.")
            } catch (e: SecurityException) {
                failCamera("Camera permission was denied.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "openCamera failed: ${e.message}")
            failCamera("Could not open the camera.")
        }
    }

    private fun createCaptureSession() {
        val device = cameraDevice ?: return
        val reader = cameraReader ?: return
        try {
            @Suppress("DEPRECATION")
            device.createCaptureSession(listOf(reader.surface), sessionCallback, captureHandler)
        } catch (_: Exception) {
            failCamera("Could not start the camera preview.")
        }
    }

    private fun failCamera(message: String) {
        val wasStarting = cameraStarting
        cameraStarting = false
        val wasRunning = isCameraRunning
        isCameraRunning = false
        closeCameraOnly()
        if (videoMode == MODE_CAMERA) videoMode = MODE_NONE
        releaseWakeLock()
        if (wasStarting) {
            listener?.onVideoStartFailed("camera", message)
        } else if (wasRunning) {
            listener?.onError(message)
        }
        afterVideoStopped()
    }

    private fun closeCameraOnly() {
        try {
            captureSession?.close()
        } catch (_: Exception) {
        }
        captureSession = null
        try {
            cameraDevice?.close()
        } catch (_: Exception) {
        }
        cameraDevice = null
        try {
            cameraReader?.close()
        } catch (_: Exception) {
        }
        cameraReader = null
    }

    private fun stopCameraInternal() {
        if (videoMode != MODE_CAMERA && !isCameraRunning && !cameraStarting) return
        cameraStarting = false
        isCameraRunning = false
        if (videoMode == MODE_CAMERA) videoMode = MODE_NONE
        val handler = captureHandler
        if (handler != null) {
            handler.post {
                closeCameraOnly()
                releaseWakeLock()
                afterVideoStopped()
            }
        } else {
            closeCameraOnly()
            releaseWakeLock()
            afterVideoStopped()
        }
    }

    private fun switchCameraInternal(): Boolean {
        if (videoMode != MODE_CAMERA) return false
        currentFacing = if (currentFacing == "front") "back" else "front"
        // Reopen on the other lens; the service, socket (Dart)
        // and mic stay exactly as they are — viewers see a
        // short freeze, not a reconnect.
        captureHandler?.post {
            closeCameraOnly()
            openCamera(currentFacing)
        }
        return true
    }

    private fun onCameraFrameAvailable(reader: ImageReader) {
        if (!isCameraRunning || isStopping) {
            try {
                reader.acquireLatestImage()?.close()
            } catch (_: Exception) {
            }
            return
        }
        val now = System.currentTimeMillis()
        if (now - cameraLastSentAt < cameraFrameIntervalMs) {
            try {
                reader.acquireLatestImage()?.close()
            } catch (_: Exception) {
            }
            return
        }
        val image: Image = try {
            reader.acquireLatestImage() ?: return
        } catch (_: Exception) {
            return
        }
        cameraLastSentAt = now
        try {
            val frame = cameraImageToJpeg(image) ?: return
            listener?.onVideo(frame.bytes, frame.width, frame.height)
        } finally {
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Clockwise degrees Matrix.postRotate must turn the raw
     * sensor buffer for an upright picture.
     *
     * Documented formula — front: (360 - sensor - device),
     * back: (sensor - device) — was verified WRONG by
     * exactly 180 on the user's Realme phones (v3.16.10,
     * portrait, BOTH front and back upside down): their
     * HAL/sensor reporting sits 180 from the documented
     * assumption. Empirical fix: +180 on both facings,
     * deviceDegrees kept so landscape still tracks.
     * Read per frame so turning the phone to landscape
     * mid-share stays upright too.
     */
    private fun currentCameraRotationDegrees(): Int {
        @Suppress("DEPRECATION")
        val rotation = (getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .defaultDisplay.rotation
        val deviceDegrees = when (rotation) {
            Surface.ROTATION_90 -> 90
            Surface.ROTATION_180 -> 180
            Surface.ROTATION_270 -> 270
            else -> 0
        }
        val documented = if (cameraIsFront) {
            (360 - cameraSensorOrientation - deviceDegrees + 360) % 360
        } else {
            (cameraSensorOrientation - deviceDegrees + 360) % 360
        }
        val rotationDegrees = (documented + 180) % 360
        if (!cameraRotationLogged) {
            cameraRotationLogged = true
            Log.i(
                TAG,
                "camera rotation facing=${if (cameraIsFront) "front" else "back"} " +
                    "sensor=$cameraSensorOrientation device=$deviceDegrees " +
                    "final=$rotationDegrees",
            )
        }
        return rotationDegrees
    }

    /**
     * Camera frame -> JPEG with ONE encode. The old path
     * encoded YUV->JPEG, decoded that JPEG to a Bitmap,
     * rotated the Bitmap and encoded JPEG again — two
     * encodes and a full-size decode per frame, a real
     * slice of the lag on a Go phone. Now the NV21 bytes
     * themselves are rotated / mirrored / scaled in one
     * pass and compressed once.
     *
     * Mirror: the front camera picture came out mirrored
     * (raise your right hand, it shows on the left) for
     * BOTH the self preview and the opposite side, since
     * they share this frame. Flipping horizontally in
     * display space — i.e. AFTER rotation — puts right
     * back on the right without turning the picture
     * upside down. Back camera is not mirrored.
     */
    private fun cameraImageToJpeg(image: Image): JpegFrame? {
        return try {
            val nv21 = yuv420ToNv21(image) ?: return null
            cameraRotationDegrees = currentCameraRotationDegrees()
            val mirror = cameraIsFront
            val transformed = transformNv21(
                nv21, image.width, image.height,
                cameraRotationDegrees, mirror, cameraEncodeScale,
            )
            if (transformed != null) {
                val (bytes, outW, outH) = transformed
                val out = ByteArrayOutputStream()
                YuvImage(bytes, ImageFormat.NV21, outW, outH, null)
                    .compressToJpeg(Rect(0, 0, outW, outH), cameraJpegQuality, out)
                JpegFrame(out.toByteArray(), outW, outH)
            } else {
                // Transform refused (odd dimensions): the old
                // bitmap path, mirror included, still ships
                // a correct frame.
                val out = ByteArrayOutputStream()
                YuvImage(nv21, ImageFormat.NV21, image.width, image.height, null)
                    .compressToJpeg(
                        Rect(0, 0, image.width, image.height),
                        cameraJpegQuality,
                        out,
                    )
                rotateJpeg(out.toByteArray(), mirror)
                    ?: JpegFrame(out.toByteArray(), image.width, image.height)
            }
        } catch (_: Exception) {
            null
        }
    }

    private class TransformedNv21(val bytes: ByteArray, val width: Int, val height: Int) {
        operator fun component1() = bytes
        operator fun component2() = width
        operator fun component3() = height
    }

    /**
     * Rotate (clockwise, 0/90/180/270), optionally mirror
     * horizontally AFTER rotation, and scale an NV21 frame
     * in one nearest-neighbour pass. Returns null for odd
     * dimensions (NV21 chroma is half-resolution; camera
     * sizes are even in practice).
     *
     * Mapping is inverse: each output pixel finds its
     * rotated-space coordinate (undo scale, undo mirror),
     * then the source coordinate (undo rotation):
     *   0 CW:   (rx, ry) -> (rx, ry)
     *   90 CW:  (rx, ry) -> (ry, h-1-rx)
     *   180 CW: (rx, ry) -> (w-1-rx, h-1-ry)
     *   270 CW: (rx, ry) -> (w-1-ry, rx)
     * Chroma (interleaved VU pairs) maps the same way at
     * half resolution.
     */
    private fun transformNv21(
        nv21: ByteArray,
        width: Int,
        height: Int,
        rotationDegrees: Int,
        mirror: Boolean,
        scale: Float,
    ): TransformedNv21? {
        if (width % 2 != 0 || height % 2 != 0) return null
        val rotation = ((rotationDegrees % 360) + 360) % 360
        if (rotation % 90 != 0) return null
        val rotatedW = if (rotation == 90 || rotation == 270) height else width
        val rotatedH = if (rotation == 90 || rotation == 270) width else height
        val safeScale = scale.coerceIn(0.1f, 1.0f)
        var outW = (rotatedW * safeScale).toInt()
        var outH = (rotatedH * safeScale).toInt()
        if (outW % 2 == 1) outW--
        if (outH % 2 == 1) outH--
        if (outW < 2 || outH < 2) return null
        if (rotation == 0 && !mirror && outW == width && outH == height) {
            return TransformedNv21(nv21, width, height)
        }
        val out = ByteArray(outW * outH + outW * outH / 2)
        // Rotated-space coordinate for every output column /
        // row, mirror folded into the column map.
        val colMap = IntArray(outW) { ox ->
            var rx = (ox * rotatedW) / outW
            if (mirror) rx = rotatedW - 1 - rx
            rx
        }
        val rowMap = IntArray(outH) { oy -> (oy * rotatedH) / outH }
        // Luma.
        for (oy in 0 until outH) {
            val ry = rowMap[oy]
            val outRow = oy * outW
            for (ox in 0 until outW) {
                val rx = colMap[ox]
                val src = when (rotation) {
                    90 -> (height - 1 - rx) * width + ry
                    180 -> (height - 1 - ry) * width + (width - 1 - rx)
                    270 -> rx * width + (width - 1 - ry)
                    else -> ry * width + rx
                }
                out[outRow + ox] = nv21[src]
            }
        }
        // Chroma: VU pairs at half resolution, same mapping
        // in chroma coordinates.
        val srcChromaW = width / 2
        val srcChromaH = height / 2
        val rotChromaW = rotatedW / 2
        val rotChromaH = rotatedH / 2
        val outChromaW = outW / 2
        val outChromaH = outH / 2
        val srcChromaBase = width * height
        val outChromaBase = outW * outH
        val chromaColMap = IntArray(outChromaW) { ox ->
            var rx = (ox * rotChromaW) / outChromaW
            if (mirror) rx = rotChromaW - 1 - rx
            rx
        }
        val chromaRowMap = IntArray(outChromaH) { oy -> (oy * rotChromaH) / outChromaH }
        for (oy in 0 until outChromaH) {
            val ry = chromaRowMap[oy]
            val outRow = outChromaBase + oy * outChromaW * 2
            for (ox in 0 until outChromaW) {
                val rx = chromaColMap[ox]
                val srcPair = when (rotation) {
                    90 -> (srcChromaH - 1 - rx) * srcChromaW + ry
                    180 -> (srcChromaH - 1 - ry) * srcChromaW + (srcChromaW - 1 - rx)
                    270 -> rx * srcChromaW + (srcChromaW - 1 - ry)
                    else -> ry * srcChromaW + rx
                }
                val src = srcChromaBase + srcPair * 2
                val dst = outRow + ox * 2
                out[dst] = nv21[src]
                out[dst + 1] = nv21[src + 1]
            }
        }
        return TransformedNv21(out, outW, outH)
    }

    /// YUV_420_888 planes -> one NV21 byte array. U/V planes
    /// can have pixelStride 1 (planar) or 2 (interleaved) and
    /// rowStride wider than the width (padding) — both are
    /// honoured instead of assuming a packed layout.
    private fun yuv420ToNv21(image: Image): ByteArray? {
        return try {
            val width = image.width
            val height = image.height
            val ySize = width * height
            val nv21 = ByteArray(ySize + ySize / 2)
            val yPlane = image.planes[0]
            val uPlane = image.planes[1]
            val vPlane = image.planes[2]
            val yBuffer = yPlane.buffer
            var dstPos = 0
            for (row in 0 until height) {
                yBuffer.position(row * yPlane.rowStride)
                yBuffer.get(nv21, dstPos, width)
                dstPos += width
            }
            val uvHeight = height / 2
            val uvWidth = width / 2
            for (row in 0 until uvHeight) {
                for (col in 0 until uvWidth) {
                    val uIndex = row * uPlane.rowStride + col * uPlane.pixelStride
                    val vIndex = row * vPlane.rowStride + col * vPlane.pixelStride
                    nv21[dstPos++] = vPlane.buffer.get(vIndex)
                    nv21[dstPos++] = uPlane.buffer.get(uIndex)
                }
            }
            nv21
        } catch (_: Exception) {
            null
        }
    }

    private fun rotateJpeg(jpeg: ByteArray, mirror: Boolean): JpegFrame? {
        return try {
            val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
            // post* concatenates on the left: postRotate then
            // postScale(-1, 1) applies rotation FIRST and the
            // horizontal flip second (display space), which
            // un-mirrors the front camera without flipping
            // the picture upside down.
            val matrix = Matrix().apply {
                postRotate(cameraRotationDegrees.toFloat())
                if (mirror) postScale(-1f, 1f)
            }
            val rotated = Bitmap.createBitmap(
                bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true,
            )
            // Lower tiers encode a smaller picture so motion
            // survives a slow uplink.
            val scaled = if (cameraEncodeScale < 0.99f) {
                Bitmap.createScaledBitmap(
                    rotated,
                    maxOf(2, (rotated.width * cameraEncodeScale).toInt()),
                    maxOf(2, (rotated.height * cameraEncodeScale).toInt()),
                    true,
                )
            } else {
                rotated
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, cameraJpegQuality, out)
            val frame = JpegFrame(out.toByteArray(), scaled.width, scaled.height)
            if (scaled !== rotated) scaled.recycle()
            if (rotated !== bitmap) rotated.recycle()
            bitmap.recycle()
            frame
        } catch (_: Exception) {
            null
        }
    }

    // -- Mic ------------------------------------------------------

    private fun setMicInternal(enabled: Boolean): Boolean {
        if (enabled == micEnabled && (!enabled || isMicRunning)) return true
        micEnabled = enabled
        return if (enabled) {
            // Refresh the foreground type so the microphone
            // type is active before recording starts.
            startForegroundNow()
            val ok = startMicCapture()
            if (!ok) {
                micEnabled = false
                if (videoMode == MODE_NONE) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            ok
        } else {
            stopMicCapture()
            listener?.onMicLevel(0.0)
            if (videoMode == MODE_NONE) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else {
                startForegroundNow()
            }
            true
        }
    }

    private fun startMicCapture(): Boolean {
        if (isMicRunning) return true
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            listener?.onError("Microphone permission is needed.")
            return false
        }
        return try {
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val bufferSize = maxOf(minBuffer, AUDIO_CHUNK_BYTES * 4)
            val record = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(bufferSize)
                .build()
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                try {
                    record.release()
                } catch (_: Exception) {
                }
                listener?.onError("Could not start the microphone.")
                return false
            }
            audioRecord = record
            enableAudioEffects(record.audioSessionId)
            record.startRecording()
            isMicRunning = true
            micThread = Thread({ micLoop(record) }, "RelayMic").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "mic capture running")
            true
        } catch (e: Exception) {
            Log.e(TAG, "startMicCapture failed: ${e.message}")
            listener?.onError("Could not start the microphone.")
            stopMicCapture()
            false
        }
    }

    private fun enableAudioEffects(sessionId: Int) {
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(sessionId)?.apply {
                    setEnabled(true)
                }
            }
        } catch (_: Exception) {
        }
        try {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(sessionId)?.apply {
                    setEnabled(true)
                }
            }
        } catch (_: Exception) {
        }
        try {
            if (AutomaticGainControl.isAvailable()) {
                gainControl = AutomaticGainControl.create(sessionId)?.apply {
                    setEnabled(true)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun micLoop(record: AudioRecord) {
        val chunk = ByteArray(AUDIO_CHUNK_BYTES)
        var filled = 0
        var lastLevelAt = 0L
        while (isMicRunning && !isStopping) {
            val read = try {
                record.read(chunk, filled, chunk.size - filled)
            } catch (_: Exception) {
                break
            }
            if (read > 0) {
                filled += read
                if (filled == chunk.size) {
                    listener?.onAudio(chunk.copyOf())
                    val now = System.currentTimeMillis()
                    if (now - lastLevelAt >= 100L) {
                        lastLevelAt = now
                        listener?.onMicLevel(micLevelOf(chunk))
                    }
                    filled = 0
                }
            } else if (read < 0) {
                break
            }
        }
        Log.i(TAG, "mic loop ended")
    }

    /// RMS of one PCM16LE chunk, sqrt-scaled to 0..1 so normal
    /// speech moves the meter visibly (plain RMS sits near
    /// 0.05-0.2 for speech and looks dead).
    private fun micLevelOf(chunk: ByteArray): Double {
        val samples = chunk.size / 2
        if (samples == 0) return 0.0
        var sumSquares = 0.0
        var i = 0
        while (i + 1 < chunk.size) {
            var sample = ((chunk[i + 1].toInt() shl 8) or (chunk[i].toInt() and 0xFF))
            if (sample >= 32768) sample -= 65536
            sumSquares += (sample * sample).toDouble()
            i += 2
        }
        val rms = sqrt(sumSquares / samples) / 32768.0
        return sqrt(rms).coerceIn(0.0, 1.0)
    }

    private fun stopMicCapture() {
        isMicRunning = false
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            micThread?.join(300)
        } catch (_: Exception) {
        }
        micThread = null
        try {
            echoCanceler?.release()
        } catch (_: Exception) {
        }
        echoCanceler = null
        try {
            noiseSuppressor?.release()
        } catch (_: Exception) {
        }
        noiseSuppressor = null
        try {
            gainControl?.release()
        } catch (_: Exception) {
        }
        gainControl = null
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
    }

    // -- Stop all ---------------------------------------------------

    private fun stopAllInternal() {
        if (isStopping) return
        isStopping = true
        listener?.onError("Sharing stopped.")
        micEnabled = false
        stopMicCapture()
        listener?.onMicLevel(0.0)
        isScreenRunning = false
        isCameraRunning = false
        cameraStarting = false
        videoMode = MODE_NONE
        captureHandler?.post {
            cleanupScreen()
            closeCameraOnly()
            releaseWakeLock()
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        stopSelf()
    }
}
