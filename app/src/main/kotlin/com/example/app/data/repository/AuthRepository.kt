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
import kotlinx.coroutines.delay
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
                    valid.token == validatedToken -> publish(valid)
                    storedServer == ApiConfig.BASE_URL -> {
                        // Stamped for this server, but the stamp
                        // alone is not proof the account still
                        // exists here (v4.0.9 stayed logged in
                        // with a dead account): show the local
                        // cache, then keep asking the server
                        // until it gives a definite answer.
                        publish(valid)
                        ensureValidation(valid, holdSplash = false)
                    }
                    else -> {
                        // No server stamp: a session saved by an
                        // older build. Hold on the splash and ask
                        // this server before showing Home — a 401
                        // means the account is not on this server.
                        ensureValidation(valid, holdSplash = true)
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

    /**
     * Ask this server whether the saved session is still a
     * real account here, and keep asking until it answers
     * definitely. The old one-shot check swallowed a network
     * failure and never ran again while the process lived, so
     * an update opened on a flaky connection stayed logged in
     * to an account this server does not have. Now: a 401/404
     * clears the dead session at once; offline/server errors
     * show the local cache and retry every 15s, so the moment
     * the network is back a dead account is logged out.
     * Also settles the recovery-words gate on success.
     */
    private fun ensureValidation(valid: Session, holdSplash: Boolean) {
        if (validatingToken == valid.token || validatedToken == valid.token) return
        validatingToken = valid.token
        scope.launch {
            try {
                var firstAttempt = true
                while (sessionStore.current()?.token == valid.token) {
                    try {
                        // Profile 404s when the account is not
                        // on this server and 401s on a foreign
                        // token; words/status alone would answer
                        // 200 for a deleted account.
                        api.profile(valid.token, valid.username)
                        val wordsSet = api.recoveryWordsStatus(valid.token)
                        if (sessionStore.current()?.token != valid.token) return@launch
                        validatedToken = valid.token
                        sessionStore.stampServer(ApiConfig.BASE_URL)
                        if (_session.value?.token != valid.token) publish(valid)
                        if (_session.value?.token == valid.token) {
                            _pendingRecovery.value = !wordsSet
                        }
                        return@launch
                    } catch (e: ApiException) {
                        if (e.statusCode == 401 || e.statusCode == 404) {
                            if (sessionStore.current()?.token != valid.token) return@launch
                            socket.stop()
                            _session.value = null
                            _pendingRecovery.value = false
                            sessionStore.clearDeadSession(valid.username)
                            _initialized.value = true
                            return@launch
                        }
                        // Offline or server error: not a verdict
                        // on the session. Paint the local cache
                        // (releasing the splash) and retry.
                        if (firstAttempt && holdSplash &&
                            sessionStore.current()?.token == valid.token
                        ) {
                            publish(valid)
                        }
                    } catch (_: Exception) {
                        if (firstAttempt && holdSplash &&
                            sessionStore.current()?.token == valid.token
                        ) {
                            publish(valid)
                        }
                    }
                    firstAttempt = false
                    delay(15_000)
                }
            } finally {
                if (validatingToken == valid.token) validatingToken = null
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
        validatedToken = null
        validatingToken = null
        _session.value = null
    }

    suspend fun clearExpiredSession() {
        val current = _session.value ?: return
        socket.stop()
        sessionStore.clearDeadSession(current.username)
        _pendingRecovery.value = false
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
