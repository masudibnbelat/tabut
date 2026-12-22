package com.example.app

import android.app.Application
import androidx.room.Room
import com.example.app.call.LiveKitCallManager
import com.example.app.data.local.SessionStore
import com.example.app.data.local.TabutDatabase
import com.example.app.data.local.AppLockStore
import com.example.app.data.local.CallPrefsStore
import com.example.app.data.local.ThemeStore
import com.example.app.data.remote.ApiClient
import com.example.app.data.remote.E2eeService
import com.example.app.data.remote.TabutSocket
import com.example.app.data.repository.AuthRepository
import com.example.app.data.repository.ChatRepository
import com.example.app.update.UpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class TabutApplication : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: TabutDatabase
        private set
    lateinit var appLockStore: AppLockStore
        private set
    lateinit var sessionStore: SessionStore
        private set
    lateinit var themeStore: ThemeStore
        private set
    lateinit var callPrefsStore: CallPrefsStore
        private set
    lateinit var api: ApiClient
        private set
    lateinit var socket: TabutSocket
        private set
    lateinit var deviceSocket: TabutSocket
        private set
    lateinit var e2eeService: E2eeService
        private set
    lateinit var authRepository: AuthRepository
        private set
    lateinit var chatRepository: ChatRepository
        private set

    lateinit var callManager: LiveKitCallManager
        private set

    lateinit var updateManager: UpdateManager
        private set

    /**
     * The live share engine, owned by the app — not by the
     * Share screen. Leaving the Share screen with Back keeps
     * the broadcast running (the eye button, dotted red while
     * live, brings it back); only the Stop button ends it.
     */
    private var shareEngineRef: com.example.app.share.ShareEngine? = null
    private var shareEngineToken: String = ""

    fun shareEngine(session: com.example.app.data.model.Session): com.example.app.share.ShareEngine {
        val existing = shareEngineRef
        if (existing != null && shareEngineToken == session.token) return existing
        existing?.stop()
        val created = com.example.app.share.ShareEngine(this, session.token, api, session.username) { peer, payload ->
            chatRepository.sendShareInvite(peer, payload)
        }
        shareEngineRef = created
        shareEngineToken = session.token
        return created
    }

    fun currentShareEngine(): com.example.app.share.ShareEngine? = shareEngineRef

    fun stopShare() {
        shareEngineRef?.stop()
    }

    private val _deepLink = MutableStateFlow<String?>(null)
    val deepLink: StateFlow<String?> get() = _deepLink

    override fun onCreate() {
        super.onCreate()
        // Removed colour icons (v4.1.2): if this phone was
        // using one, no launcher icon is enabled any more;
        // bring the default Tabut icon back before anything
        // else. No-op when a remaining icon is in use.
        com.example.app.ui.screens.ensureLauncherIconExists(this)
        // Animated images (GIF, animated WebP) must actually
        // animate in chat bubbles, the viewer and pickers.
        // Coil's default loader decodes only the first frame,
        // so register the platform animated decoder (API 28+,
        // GIF + animated WebP) with the GIF decoder as the
        // fallback for older phones.
        coil.Coil.setImageLoader(
            coil.ImageLoader.Builder(this)
                // Bounded caches (v4.3.0): image cache must
                // not grow without limit on a small phone.
                .memoryCache {
                    coil.memory.MemoryCache.Builder(this).maxSizePercent(0.2).build()
                }
                .diskCache {
                    coil.disk.DiskCache.Builder()
                        .directory(java.io.File(cacheDir, "image_cache"))
                        .maxSizeBytes(64L * 1024L * 1024L)
                        .build()
                }
                .components {
                    if (android.os.Build.VERSION.SDK_INT >= 28) {
                        add(coil.decode.ImageDecoderDecoder.Factory())
                    } else {
                        add(coil.decode.GifDecoder.Factory())
                    }
                }
                .build(),
        )
        database = Room.databaseBuilder(this, TabutDatabase::class.java, "tabut_kotlin.db")
            .addMigrations(TabutDatabase.MIGRATION_1_2)
            .fallbackToDestructiveMigration()
            .build()
        sessionStore = SessionStore(this)
        themeStore = ThemeStore(this)
        callPrefsStore = CallPrefsStore(this)
        appLockStore = AppLockStore(this)
        api = ApiClient()
        socket = TabutSocket()
        deviceSocket = TabutSocket()
        authRepository = AuthRepository(sessionStore, api, socket)
        e2eeService = E2eeService(this, api, { authRepository.session.value?.token }, { authRepository.session.value?.username })
        chatRepository = ChatRepository(this, database, api, socket, deviceSocket, e2eeService)
        // A 401 anywhere means the saved session is dead on
        // this server: clear it and land on login/register.
        chatRepository.onSessionRejected = {
            applicationScope.launch { authRepository.clearExpiredSession() }
        }
        // Same verdict from the socket: a 401/403 on the
        // upgrade means the saved account is not on this
        // server, even if every HTTP check was swallowed by
        // a network failure. Guard on the token so a refusal
        // for an already-replaced session clears nothing.
        socket.onAuthRefused = { refusedToken ->
            if (authRepository.session.value?.token == refusedToken) {
                applicationScope.launch { authRepository.clearExpiredSession() }
            }
        }
        // Foreground tracking for notifications: a chat left
        // open while the app is minimized must not swallow
        // new-message notifications (or their vibration).
        // Coming back to the foreground marks that chat read
        // again, clearing whatever arrived meanwhile.
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : androidx.lifecycle.DefaultLifecycleObserver {
                override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                    com.example.app.data.repository.ChatRepository.appInForeground = true
                    chatRepository.onAppForeground()
                }

                override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                    com.example.app.data.repository.ChatRepository.appInForeground = false
                }
            },
        )
        callManager = LiveKitCallManager(this, api, chatRepository, e2eeService) { authRepository.session.value }
        // Automatic updates: check GitHub Releases in the background
        // as soon as the app opens and download a newer version
        // without waiting for the user to ask.
        updateManager = UpdateManager(this) {
            callManager.state.value.phase != com.example.app.call.CallPhase.IDLE
        }
        // First check a moment after the first frame
        // (v4.2.8) instead of competing with app open;
        // the every-minute recheck is unchanged.
        applicationScope.launch {
            kotlinx.coroutines.delay(2_500)
            updateManager.start()
        }

        // The old persistent "connected" foreground service is
        // gone (FCM wakes the app instead). Clean up after it
        // on upgraded installs: stop it if it is somehow still
        // running, drop its notification and its channel.
        // Off the main thread (v4.2.8): this cleanup is
        // binder IPC and nothing on screen waits for it.
        applicationScope.launch {
            runCatching {
                stopService(
                    android.content.Intent().setComponent(
                        android.content.ComponentName(packageName, "com.example.app.notify.ConnectionService"),
                    ),
                )
                val notifications = getSystemService(android.app.NotificationManager::class.java)
                notifications.cancel(7002)
                notifications.deleteNotificationChannel("tabut_connection")
            }
        }

        applicationScope.launch {
            authRepository.session.collect { session ->
                runCatching {
                    chatRepository.bindSession(session)
                    chatRepository.setActiveToken(session?.token)
                    if (session != null) {
                        // No persistent foreground service and no
                        // "connected" notification: like WhatsApp,
                        // the socket lives while the process does,
                        // and FCM push wakes the app when Android
                        // has put it to sleep.
                        socket.connect(session.token, session.username)
                        socket.reconnectNow()
                        com.example.app.notify.PushRegistrar.register(this@TabutApplication, session.token)
                        chatRepository.flushOutboxNow()
                        e2eeService.ensureOwnKey()
                        // This phone's device slot: register +
                        // approve the phone device (inside
                        // ensureOwnKey), then connect its
                        // socket so per-device envelopes and
                        // sync copies reach this phone live.
                        // The legacy socket above keeps calls,
                        // FCM wake-ups and old clients working.
                        // Connect whenever a device id exists
                        // (v3.14.4): gating on ownDeviceReady()
                        // left the device socket down after a
                        // process restart inside the registration
                        // throttle window, so web sync copies
                        // never arrived. If the server no longer
                        // knows this device it refuses the
                        // socket, and the DeviceRefused handler
                        // re-registers and reconnects.
                        val phoneDeviceId = e2eeService.ownDeviceId()
                        if (phoneDeviceId != null) {
                            deviceSocket.connect(session.token, session.username, phoneDeviceId)
                            deviceSocket.reconnectNow()
                        }
                    } else {
                        deviceSocket.stop()
                        stopShare()
                    }
                }
            }
        }
    }

    fun handleDeepLink(uri: String?) {
        if (uri != null) _deepLink.value = uri
    }

    fun consumeDeepLink() {
        _deepLink.value = null
    }
}
