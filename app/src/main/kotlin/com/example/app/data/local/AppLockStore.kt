package com.example.app.data.local

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom

data class AppLockState(
    val enabled: Boolean = false,
    val delaySeconds: Int = 0,
    val pinLength: Int = 4,
    val fails: Int = 0,
    val lockedUntilMs: Long = 0L,
)

class AppLockStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("tabut_app_lock", Context.MODE_PRIVATE)
    private val random = SecureRandom()
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppLockState> = _state.asStateFlow()

    private fun load(): AppLockState {
        val legacy = appContext.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        fun legacyString(key: String): String? =
            legacy.all.entries.firstOrNull { it.key == "flutter.$key" || it.key == key }?.value?.toString()
        fun legacyInt(key: String, default: Int): Int =
            (legacy.all.entries.firstOrNull { it.key == "flutter.$key" || it.key == key }?.value as? Number)?.toInt() ?: default
        val enabled = prefs.getBoolean("enabled", legacy.getBoolean("flutter.app_lock_enabled", false))
        var hash = prefs.getString("hash", null)
        var salt = prefs.getString("salt", null)
        if (hash == null) {
            hash = legacyString("app_lock_hash")
            if (hash != null) prefs.edit().putString("hash", hash).commit()
        }
        if (salt == null) {
            salt = legacyString("app_lock_salt")
            if (salt != null) prefs.edit().putString("salt", salt).commit()
        }
        val valid = enabled && !hash.isNullOrBlank() && !salt.isNullOrBlank()
        val delay = prefs.getInt("delay_seconds", legacyInt("app_lock_delay_secs", 0)).takeIf { it in DELAYS } ?: 0
        val pinLength = prefs.getInt("pin_length", legacyInt("app_lock_pin_len", 4)).coerceIn(4, 8)
        return AppLockState(
            enabled = valid,
            delaySeconds = delay,
            pinLength = pinLength,
            fails = prefs.getInt("fails", legacyInt("app_lock_fails", 0)),
            lockedUntilMs = prefs.getLong("locked_until_ms", legacyInt("app_lock_until_ms", 0).toLong()),
        )
    }

    val enabled: Boolean get() = _state.value.enabled
    val delaySeconds: Int get() = _state.value.delaySeconds
    val pinLength: Int get() = _state.value.pinLength

    fun setDelay(seconds: Int) {
        val value = seconds.takeIf { it in DELAYS } ?: 0
        prefs.edit().putInt("delay_seconds", value).commit()
        _state.value = _state.value.copy(delaySeconds = value)
    }

    fun setPin(pin: String): Boolean {
        if (pin.length != 4 || !pin.all { it.isDigit() }) return false
        val salt = Base64.encodeToString(ByteArray(16).also(random::nextBytes), Base64.NO_WRAP)
        val hash = hash(salt, pin)
        prefs.edit()
            .putBoolean("enabled", true)
            .putString("salt", salt)
            .putString("hash", hash)
            .putInt("pin_length", 4)
            .putInt("fails", 0)
            .putLong("locked_until_ms", 0L)
            .commit()
        _state.value = AppLockState(true, _state.value.delaySeconds, 4, 0, 0L)
        return true
    }

    fun verify(pin: String): Boolean {
        val state = _state.value
        if (!state.enabled) return true
        if (System.currentTimeMillis() < state.lockedUntilMs) return false
        val salt = prefs.getString("salt", null) ?: return false
        val expected = prefs.getString("hash", null) ?: return false
        if (hash(salt, pin) == expected) {
            prefs.edit().putInt("fails", 0).putLong("locked_until_ms", 0L).commit()
            _state.value = state.copy(fails = 0, lockedUntilMs = 0L)
            return true
        }
        val fails = state.fails + 1
        val until = if (fails >= MAX_FAILS) System.currentTimeMillis() + LOCKOUT_MS else 0L
        val nextFails = if (until > 0) 0 else fails
        prefs.edit().putInt("fails", nextFails).putLong("locked_until_ms", until).commit()
        _state.value = state.copy(fails = nextFails, lockedUntilMs = until)
        return false
    }

    fun disable() {
        prefs.edit()
            .putBoolean("enabled", false)
            .remove("hash")
            .remove("salt")
            .putInt("pin_length", 0)
            .putInt("fails", 0)
            .putLong("locked_until_ms", 0L)
            .commit()
        _state.value = _state.value.copy(enabled = false, pinLength = 4, fails = 0, lockedUntilMs = 0L)
    }

    private fun hash(salt: String, pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        val DELAYS = listOf(0, 30, 60, 300)
        const val MAX_FAILS = 5
        const val LOCKOUT_MS = 30_000L
        fun delayLabel(seconds: Int): String = when (seconds) {
            0 -> "Immediately"
            30 -> "30 seconds"
            60 -> "1 minute"
            300 -> "5 minutes"
            else -> "Immediately"
        }
    }
}
