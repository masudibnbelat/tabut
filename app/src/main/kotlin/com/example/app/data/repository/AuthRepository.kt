package com.example.app.data.repository

import com.example.app.data.local.SessionStore
import com.example.app.data.model.AuthResult
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.remote.TabutSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    init {
        scope.launch {
            sessionStore.migrateLegacySession()
            sessionStore.session.collect { saved ->
                val valid = saved?.takeIf { it.isLoggedIn }
                if (saved != null && valid == null) {
                    sessionStore.clearDeadSession(saved.username)
                }
                _session.value = valid
                if (valid != null) socket.connect(valid.token, valid.username) else socket.stop()
                _initialized.value = true
                // Relaunch with a saved session (e.g. app killed
                // right after account creation): if recovery
                // words were never set, ask now. A failed check
                // (offline) never locks the user out — it is
                // retried on the next launch/login.
                if (valid != null && recoveryCheckedToken != valid.token) {
                    recoveryCheckedToken = valid.token
                    scope.launch {
                        val wordsSet = runCatching {
                            api.recoveryWordsStatus(valid.token)
                        }.getOrNull()
                        if (wordsSet == false && _session.value?.token == valid.token) {
                            _pendingRecovery.value = true
                        }
                    }
                }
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
        _session.value = null
    }

    suspend fun clearExpiredSession() {
        val current = _session.value ?: return
        socket.stop()
        sessionStore.clearDeadSession(current.username)
        _pendingRecovery.value = false
        recoveryCheckedToken = null
        _session.value = null
    }

    private suspend fun save(result: AuthResult) {
        val session = Session(result.token, result.userId, result.username, result.expiresAt)
        sessionStore.save(session)
        _session.value = session
        socket.connect(session.token, session.username)
    }
}
