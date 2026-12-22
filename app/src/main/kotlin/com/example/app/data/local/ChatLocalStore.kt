package com.example.app.data.local

import android.content.Context
import com.example.app.data.model.ChatMessage
import org.json.JSONArray

/** Local nickname and pinned-message snapshots, matching the original chat-local behavior. */
class ChatLocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("tabut_chat_local", Context.MODE_PRIVATE)

    fun nickname(chatId: String): String? = prefs.getString("nickname_$chatId", null)?.takeIf { it.isNotBlank() }
    fun setNickname(chatId: String, name: String) {
        prefs.edit().putString("nickname_$chatId", name.trim()).apply()
    }
    fun clearNickname(chatId: String) = prefs.edit().remove("nickname_$chatId").apply()

    fun pinned(chatId: String): List<ChatMessage> {
        val raw = prefs.getString("pins_$chatId", null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i -> runCatching { MessageCodec.decode(array.getString(i)) }.getOrNull() }
    }

    fun isPinned(chatId: String, messageId: String) = pinned(chatId).any { it.id == messageId }
    fun togglePin(chatId: String, message: ChatMessage): Boolean {
        val pins = pinned(chatId).toMutableList()
        val existing = pins.indexOfFirst { it.id == message.id }
        val added = existing < 0
        if (added) pins.add(0, message) else pins.removeAt(existing)
        prefs.edit().putString("pins_$chatId", JSONArray(pins.map { MessageCodec.encode(it) }).toString()).apply()
        return added
    }
}
