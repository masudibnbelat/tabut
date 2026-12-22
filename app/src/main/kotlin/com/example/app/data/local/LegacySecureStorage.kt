package com.example.app.data.local

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import java.security.spec.MGF1ParameterSpec

/**
 * Reads flutter_secure_storage 11.x's default Android format and copies its values
 * into the native encrypted store. The Flutter files are never modified.
 */
internal object LegacySecureStorage {
    private const val DATA_PREFS = "FlutterSecureStorage"
    private const val KEY_PREFS = "FlutterSecureKeyStorage"
    private const val KEY_PREFIX = "VGhpcyBpcyB0aGUgcHJlZml4IGZvciBhIHNlY3VyZSBzdG9yYWdlCg"
    private const val WRAPPED_AES_KEY = "AESVGhpcyBpcyB0aGUga2V5IGZvciBhIHNlY3VyZSBzdG9yYWdlIEFFUyBLZXkK"
    private const val MIGRATED = "legacy_secure_storage_migrated_v1"

    fun migrate(context: Context, target: SharedPreferences): Boolean {
        if (target.getBoolean(MIGRATED, false)) return true
        val data = context.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE)
        val legacyEntries = data.all.filterKeys { it.startsWith("${KEY_PREFIX}_") }
        if (legacyEntries.isEmpty()) {
            target.edit().putBoolean(MIGRATED, true).commit()
            return true
        }
        return try {
            val keyData = context.getSharedPreferences(KEY_PREFS, Context.MODE_PRIVATE)
            val wrapped = keyData.getString(WRAPPED_AES_KEY, null)
                ?: throw IllegalStateException("Flutter secure-storage wrapping key is missing")
            val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val alias = "${context.packageName}.FlutterSecureStoragePluginKeyOAEP"
            val privateKey = keyStore.getKey(alias, null) as? java.security.PrivateKey
                ?: throw IllegalStateException("Flutter secure-storage private key is missing")
            val oaep = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)
            val unwrap = runCatching {
                Cipher.getInstance("RSA/ECB/OAEPPadding", "AndroidKeyStoreBCWorkaround")
            }.getOrElse { Cipher.getInstance("RSA/ECB/OAEPPadding") }
            unwrap.init(Cipher.UNWRAP_MODE, privateKey, oaep)
            val aesKey = unwrap.unwrap(Base64.decode(wrapped, Base64.DEFAULT), "AES", Cipher.SECRET_KEY)
            val editor = target.edit()
            for ((prefKey, raw) in legacyEntries) {
                if (raw !is String) continue
                val originalKey = prefKey.removePrefix("${KEY_PREFIX}_")
                val combined = Base64.decode(raw, Base64.DEFAULT)
                if (combined.size < 12 + 16) continue
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, aesKey, GCMParameterSpec(128, combined.copyOfRange(0, 12)))
                val clear = cipher.doFinal(combined, 12, combined.size - 12)
                editor.putString(originalKey, String(clear, Charsets.UTF_8))
            }
            editor.putBoolean(MIGRATED, true).commit()
            true
        } catch (_: Exception) {
            false
        }
    }
}
