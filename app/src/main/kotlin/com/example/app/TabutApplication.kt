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

    private val _deepLink = MutableStateFlow<String?>(null)
    val deepLink: StateFlow<String?> get() = _deepLink

    override fun onCreate() {
        super.onCreate()
        database = Room.databaseBuilder(this, TabutDatabase::class.java, "tabut_kotlin.db")
            .fallbackToDestructiveMigration()
            .build()
        sessionStore = SessionStore(this)
        themeStore = ThemeStore(this)
        callPrefsStore = CallPrefsStore(this)
        appLockStore = AppLockStore(this)
        api = ApiClient()
        socket = TabutSocket()
        authRepository = AuthRepository(sessionStore, api, socket)
        e2eeService = E2eeService(this, api) { authRepository.session.value?.token }
        chatRepository = ChatRepository(this, database, api, socket, e2eeService)
        callManager = LiveKitCallManager(this, api, chatRepository, e2eeService) { authRepository.session.value }
        // Automatic updates: check GitHub Releases in the background
        // as soon as the app opens and download a newer version
        // without waiting for the user to ask.
        updateManager = UpdateManager(this)
        updateManager.start()

        applicationScope.launch {
            authRepository.session.collect { session ->
                chatRepository.bindSession(session)
                chatRepository.setActiveToken(session?.token)
                if (session != null) {
                    chatRepository.flushOutboxNow()
                    e2eeService.ensureOwnKey()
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
