package com.example.app.data.local

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom

/** Separate salted PIN gate for the local hidden-chat vault. */
class BlackHoleStore(context: Context) {
    private val prefs = context.getSharedPreferences("tabut_black_hole", Context.MODE_PRIVATE)
    val isPinSet: Boolean get() = !prefs.getString("hash", null).isNullOrBlank() && !prefs.getString("salt", null).isNullOrBlank()
    val failsLeft: Int get() = 5 - prefs.getInt("fails", 0)
    val lockoutLeftSeconds: Int get() = (((prefs.getLong("locked_until", 0) - System.currentTimeMillis()) / 1000) + 1).toInt().coerceAtLeast(0)

    private fun hash(salt: String, pin: String): String = MessageDigest.getInstance("SHA-256")
        .digest("$salt:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

    fun setPin(pin: String): Boolean {
        if (!Regex("[0-9]{4}").matches(pin)) return false
        val salt = Base64.encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) }, Base64.NO_WRAP)
        prefs.edit().putString("salt", salt).putString("hash", hash(salt, pin)).putInt("fails", 0).putLong("locked_until", 0).apply()
        return true
    }

    fun verify(pin: String): Boolean {
        if (!isPinSet || lockoutLeftSeconds > 0) return false
        val salt = prefs.getString("salt", "")!!
        if (hash(salt, pin) == prefs.getString("hash", "")) {
            prefs.edit().putInt("fails", 0).putLong("locked_until", 0).apply(); return true
        }
        val fails = prefs.getInt("fails", 0) + 1
        prefs.edit().putInt("fails", fails).putLong("locked_until", if (fails >= 5) System.currentTimeMillis() + 30_000 else 0).apply()
        if (fails >= 5) prefs.edit().putInt("fails", 0).apply()
        return false
    }

    fun changePin(oldPin: String, newPin: String): Boolean {
        if (!verify(oldPin) || !Regex("[0-9]{4}").matches(newPin)) return false
        return setPin(newPin)
    }

    fun clear() = prefs.edit().clear().apply()
}
