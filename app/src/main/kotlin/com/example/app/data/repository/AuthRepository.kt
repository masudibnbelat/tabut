package com.example.app.data.repository

import com.example.app.data.local.SessionStore
import com.example.app.data.model.AuthResult
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.remote.ApiConfig
import com.example.app.data.remote.ApiException
import com.example.app.data.remote.TabutSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AuthRepository(
    private val sessionStore: SessionStore,
    private val api: ApiClient,
    private val socket: TabutSocket,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _initialized = MutableStateFlow(false)
    val initialized: StateFlow<Boolean> = _initialized.asStateFlow()

    /**
     * True while the signed-in account has no recovery words.
     * TabutRoot holds the user on the Set-recovery-words step
     * while this is set — without it, save() publishing the
     * session swapped the route to Home before AuthScreen
     * could ever show that step, so new accounts were never
     * asked. Set BEFORE the session is published.
     */
    private val _pendingRecovery = MutableStateFlow(false)
    val pendingRecovery: StateFlow<Boolean> = _pendingRecovery.asStateFlow()
    private var recoveryCheckedToken: String? = null

    /** Last username used on this phone, for prefill. */
    val lastUsername: Flow<String?> get() = sessionStore.lastUsername

    private var validatedToken: String? = null
    private var validatingToken: String? = null

    init {
        scope.launch {
            sessionStore.migrateLegacySession()
            sessionStore.session.collect { saved ->
                val valid = saved?.takeIf { it.isLoggedIn }
                if (saved != null && valid == null) {
                    sessionStore.clearDeadSession(saved.username)
                }
                if (valid == null) {
                    validatedToken = null
                    _session.value = null
                    socket.stop()
                    _initialized.value = true
                    return@collect
                }
                val storedServer = sessionStore.storedServerBaseUrl()
                when {
                    // Session created against a different server
                    // (e.g. the old Render address before the
                    // Cloudflare move): its token and account do
                    // not exist here. Never show Home with that
                    // stale data — clear only the session and
                    // land on login/register. Local chats and
                    // Black Hole data stay on the phone.
                    storedServer != null && storedServer != ApiConfig.BASE_URL -> {
                        socket.stop()
                        _session.value = null
                        _pendingRecovery.value = false
                        sessionStore.clearDeadSession(valid.username)
                        _initialized.value = true
                    }
                    storedServer == ApiConfig.BASE_URL || valid.token == validatedToken -> {
                        publish(valid)
                        checkRecoveryWords(valid)
                    }
                    validatingToken == valid.token -> Unit
                    else -> {
                        // No server stamp: a session saved by an
                        // older build. Hold on the splash and ask
                        // this server before showing Home — a 401
                        // means the account is not on this server.
                        validatingToken = valid.token
                        scope.launch { validateUnstampedSession(valid) }
                    }
                }
            }
        }
    }

    private fun publish(valid: Session) {
        _session.value = valid
        socket.connect(valid.token, valid.username)
        _initialized.value = true
    }

    private suspend fun validateUnstampedSession(valid: Session) {
        try {
            // Profile 404s when the account is not on this
            // server and 401s on a foreign token; words/status
            // alone would answer 200 for a deleted account.
            api.profile(valid.token, valid.username)
            val wordsSet = api.recoveryWordsStatus(valid.token)
            if (sessionStore.current()?.token != valid.token) return
            validatedToken = valid.token
            sessionStore.stampServer(ApiConfig.BASE_URL)
            publish(valid)
            if (!wordsSet && _session.value?.token == valid.token) {
                _pendingRecovery.value = true
            }
        } catch (e: ApiException) {
            if (e.statusCode == 401 || e.statusCode == 404) {
                if (sessionStore.current()?.token != valid.token) return
                socket.stop()
                _session.value = null
                _pendingRecovery.value = false
                sessionStore.clearDeadSession(valid.username)
                _initialized.value = true
            } else {
                // Server error, not a rejected session: show
                // the local data and retry next launch.
                if (sessionStore.current()?.token == valid.token) publish(valid)
            }
        } catch (_: Exception) {
            // Offline: local cache paints as before; the
            // check runs again on the next launch.
            if (sessionStore.current()?.token == valid.token) publish(valid)
        } finally {
            if (validatingToken == valid.token) validatingToken = null
        }
    }

    // Relaunch with a saved session (e.g. app killed right
    // after account creation): if recovery words were never
    // set, ask now. A failed check (offline) never locks the
    // user out — it is retried on the next launch/login. A
    // 401 means the account is gone on this server, so the
    // dead session is cleared instead of showing stale Home.
    private fun checkRecoveryWords(valid: Session) {
        if (recoveryCheckedToken == valid.token) return
        recoveryCheckedToken = valid.token
        scope.launch {
            try {
                api.profile(valid.token, valid.username)
                val wordsSet = api.recoveryWordsStatus(valid.token)
                if (!wordsSet && _session.value?.token == valid.token) {
                    _pendingRecovery.value = true
                }
            } catch (e: ApiException) {
                if ((e.statusCode == 401 || e.statusCode == 404) &&
                    _session.value?.token == valid.token
                ) {
                    clearExpiredSession()
                }
            } catch (_: Exception) {
                // Offline — retry next launch.
            }
        }
    }

    suspend fun authenticate(username: String, password: String): AuthResult {
        _busy.value = true
        return try {
            val result = api.userForm(username, password)
            // New account: words are certainly unset. Existing
            // login: ask the server; if that check fails, let
            // the user in and retry on the next login instead
            // of trapping them on a network error.
            val needsWords = result.created || runCatching {
                !api.recoveryWordsStatus(result.token)
            }.getOrDefault(false)
            recoveryCheckedToken = result.token
            _pendingRecovery.value = needsWords
            save(result)
            result
        } finally {
            _busy.value = false
        }
    }

    suspend fun changeUsername(username: String): String {
        val current = _session.value ?: error("Log in first.")
        return api.setUsername(current.token, username).also {
            sessionStore.updateUsername(it)
            val updated = current.copy(username = it)
            _session.value = updated
            socket.connect(current.token, it)
        }
    }

    suspend fun setRecoveryWords(words: String, password: String) {
        val current = _session.value ?: error("Log in first.")
        api.setRecoveryWords(current.token, words, password)
        _pendingRecovery.value = false
    }

    suspend fun logout() {
        val username = _session.value?.username
        socket.stop()
        sessionStore.logout(username)
        _pendingRecovery.value = false
        recoveryCheckedToken = null
        validatedToken = null
        validatingToken = null
        _session.value = null
    }

    suspend fun clearExpiredSession() {
        val current = _session.value ?: return
        socket.stop()
        sessionStore.clearDeadSession(current.username)
        _pendingRecovery.value = false
        recoveryCheckedToken = null
        validatedToken = null
        validatingToken = null
        _session.value = null
    }

    private suspend fun save(result: AuthResult) {
        val session = Session(result.token, result.userId, result.username, result.expiresAt)
        validatedToken = session.token
        sessionStore.save(session, ApiConfig.BASE_URL)
        _session.value = session
        socket.connect(session.token, session.username)
    }
}
