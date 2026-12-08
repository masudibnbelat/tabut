package com.example.app.data.local

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Local-only device link records, matching the original app's honest scope. */
class LinkedDevicesStore(context: Context) {
    private val prefs = context.getSharedPreferences("tabut_linked_devices", Context.MODE_PRIVATE)

    data class Device(val id: String, val name: String, val linkedAtMs: Long)

    fun load(): List<Device> {
        val raw = prefs.getString("devices_v1", null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val item = array.getJSONObject(i)
                val id = item.optString("id")
                if (id.isBlank()) null else Device(id, item.optString("name", "Unknown device"), item.optLong("linkedAtMs"))
            }.getOrNull()
        }
    }

    fun add(code: String, name: String?): Boolean {
        val devices = load().toMutableList()
        if (devices.any { it.id == code }) return false
        devices += Device(code, name?.takeIf { it.isNotBlank() } ?: "Unknown device", System.currentTimeMillis())
        save(devices)
        return true
    }

    fun remove(id: String) = save(load().filterNot { it.id == id })

    private fun save(devices: List<Device>) {
        prefs.edit().putString("devices_v1", JSONArray(devices.map {
            JSONObject().put("id", it.id).put("name", it.name).put("linkedAtMs", it.linkedAtMs)
        }).toString()).apply()
    }

    companion object {
        fun parse(raw: String): Pair<String, String?>? {
            val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
            if (uri.scheme != "tabut" || uri.host != "link-device") return null
            val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            if (segments.size != 1 || !Regex("[A-Za-z0-9_-]{4,64}").matches(segments[0])) return null
            return segments[0] to uri.query.orEmpty().split('&').firstOrNull { it.startsWith("name=") }
                ?.substringAfter('=')?.let { java.net.URLDecoder.decode(it, "UTF-8") }
        }

        fun currentLabel(): String = "${Build.BRAND} ${Build.MODEL}".trim().ifBlank { "This device" }
    }
}
