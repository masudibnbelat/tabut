package com.example.app.ui.components

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.example.app.data.remote.ApiConfig

object QrCodes {
    fun inviteLink(username: String): String = "${ApiConfig.BASE_URL}/invite/$username"

    fun encode(text: String, size: Int = 512): Bitmap? = runCatching {
        val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            val pixels = IntArray(size * size)
            for (y in 0 until size) {
                for (x in 0 until size) {
                    pixels[y * size + x] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                }
            }
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    }.getOrNull()

    fun parseGroupInvite(text: String): String? {
        val value = text.trim()
        for (scheme in listOf("tabut://group-invite/")) {
            if (value.startsWith(scheme)) return value.removePrefix(scheme).substringBefore('/').substringBefore('?').trim().takeIf { it.isNotEmpty() }
        }
        return Regex("/invite-group/([A-Za-z0-9._-]+)/?(?:[?#].*)?$").find(value)?.groupValues?.get(1)
    }

    fun parseShareLink(text: String): String? {
        val value = text.trim()
        val match = Regex("/share/([A-Za-z0-9_-]+)(?:\\?p=|#)([A-Za-z0-9_%=-]+)").find(value) ?: return null
        return value
    }

    fun parseUser(text: String): String? {
        val value = text.trim()
        for (scheme in listOf("tabut://user/")) {
            if (value.startsWith(scheme)) return value.removePrefix(scheme).substringBefore('/').trim().lowercase().takeIf { it.isNotEmpty() }
        }
        val match = Regex("/invite/([A-Za-z0-9._-]+)/?$").find(value) ?: return null
        return match.groupValues[1].lowercase()
    }
}
