package com.example.app.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
/**
 * How healthy the live connection is right now, shown as one
 * small dot in calls and shares: GOOD is HD-clear, SLOW is a
 * weak link (video quality steps down), BAD is very bad or
 * no network (reconnecting).
 */
enum class NetworkQuality { GOOD, SLOW, BAD }

enum class MessageKind(val wire: String) {
    TEXT("message"), IMAGE("image"), VIDEO("video"), VOICE("voice"),
    DRAWING("drawing"), DOCUMENT("document"), SYSTEM("system"), STICKER("sticker"), CONTACT("contact"), REQUEST("request"), GROUP("group"),
    EDIT("edit"), DELETE("delete"), REACT("react"), DISAPPEARING("disappearing"), ACCEPT("accept"), DECLINE("decline"),
    SCREEN_PROTECT("screen_protect");

    companion object {
        fun fromWire(value: String?): MessageKind = entries.firstOrNull {
            it.wire == value || it.name.equals(value, ignoreCase = true)
        } ?: TEXT
    }
}

@Serializable
enum class DeliveryStatus(val wire: String) {
    PENDING("pending"), SENT("sent"), DELIVERED("delivered"), READ("read");

    companion object {
        fun fromWire(value: String?): DeliveryStatus =
            entries.firstOrNull { it.wire == value } ?: SENT
    }
}

/** One STUN/TURN server for WebRTC calls (Cloudflare). */
data class IceServerConfig(
    val urls: List<String>,
    val username: String?,
    val credential: String?,
)

@Serializable
data class AuthResult(
    @SerialName("created") val created: Boolean = false,
    @SerialName("user_id") val userId: String,
    @SerialName("username") val username: String,
    @SerialName("token") val token: String,
    @SerialName("expires_at") val expiresAt: Long,
    @SerialName("recovery_pending") val recoveryPending: Boolean = false,
)

data class PrekeyBundle(
    val signedPrekeyId: Int,
    val signedPrekey: String,
    val oneTimePrekeyId: Int?,
    val oneTimePrekey: String?,
    val onetimeRemaining: Int,
)

/** One registered device of an account (server 1.5.0). The phone
 * registers itself as a device too, with its existing identity
 * key, so senders can seal one envelope per device. */
data class ServerDevice(
    val deviceId: String,
    val name: String?,
    val platform: String?,
    val publicKey: String,
    val approved: Boolean,
    val createdAt: Long = 0L,
    val lastSeenAt: Long? = null,
)

@Serializable
data class Session(
    val token: String,
    val userId: String,
    val username: String,
    val expiresAt: Long,
) {
    val isLoggedIn: Boolean
        get() = token.isNotBlank() && (expiresAt <= 0L || expiresAt > System.currentTimeMillis() / 1000)
}

@Serializable
@androidx.compose.runtime.Immutable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val chatId: String,
    val text: String,
    val mine: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val kind: MessageKind = MessageKind.TEXT,
    // An incoming message starts DELIVERED (unread), never READ:
    // READ is earned only when the chat is opened and the read
    // receipt goes out. Defaulting incoming to READ made the
    // mark-read path unreachable, so the chat-list unread badge
    // never cleared and the sender never saw "seen".
    val status: DeliveryStatus = if (mine) DeliveryStatus.PENDING else DeliveryStatus.DELIVERED,
    val mediaId: String? = null,
    val mediaKind: String? = null,
    val mediaPath: String? = null,
    val mediaKey: String? = null,
    val fileName: String? = null,
    val durationSec: Int = 0,
    val waveform: List<Double> = emptyList(),
    val replyTo: String? = null,
    val replySender: String? = null,
    val replyMine: Boolean = false,
    val replyKind: String? = null,
    val replyId: String? = null,
    val encrypted: Boolean = false,
    val decryptFailed: Boolean = false,
    // The original cipher, kept only while decryptFailed so the
    // message can be retried later (key refresh, chat reopen,
    // peer resend) instead of being lost forever. Cleared on
    // successful decrypt.
    val rawCipher: String? = null,
    // The wrapped media-key wire, kept only while the media key
    // could not be unwrapped, for the same retry.
    val rawMediaKeyWire: String? = null,
    val edited: Boolean = false,
    val deletedBy: String? = null,
    val viewOnce: Boolean = false,
    val viewOnceOpened: Boolean = false,
    val uploadProgress: Int = -1,
    val downloadProgress: Int = -1,
    val localOnly: Boolean = false,
    val mediaUnavailable: Boolean = false,
    val reactions: Map<String, String> = emptyMap(),
    val senderUsername: String? = null,
) {
    val preview: String
        get() = when {
            deletedBy != null -> text.ifBlank { "Message deleted" }
            kind == MessageKind.IMAGE && text.isBlank() -> "📷 Photo"
            kind == MessageKind.VIDEO && text.isBlank() -> "📥 Video"
            kind == MessageKind.VOICE && text.isBlank() -> "🎤 Voice message"
            kind == MessageKind.DOCUMENT && text.isBlank() -> "📄 Document"
            kind == MessageKind.DRAWING && text.isBlank() -> "✏️ Drawing"
            kind == MessageKind.STICKER -> "Sticker"
            kind == MessageKind.CONTACT -> "👤 ${contactCardName(text)}"
            else -> text
        }
}

/** A contact card rides inside the message text as JSON
 * ({"tabut_contact":true,"name":…,"phones":[…]}) so it is
 * encrypted exactly like a text message. These helpers read
 * it back; anything unreadable falls back to the raw text. */
fun contactCardName(text: String): String =
<<<<<<< HEAD
    runCatching { org.json.JSONObject(text).optString("name") }.getOrNull()?.takeIf { it.isNotBlank() && it != "null" } ?: "Contact"
=======
    runCatching { org.json.JSONObject(text).optString("name") }.getOrNull()?.ifBlank { null } ?: "Contact"
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450

fun parseContactCard(text: String): Pair<String, List<String>> {
    val json = runCatching { org.json.JSONObject(text) }.getOrNull()
        ?: return text.ifBlank { "Contact" } to emptyList()
<<<<<<< HEAD
    val name = json.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: "Contact"
=======
    val name = json.optString("name").ifBlank { "Contact" }
>>>>>>> 5edf988e15a63a0c6536e2de702dd485fd222450
    val phonesArray = json.optJSONArray("phones")
    val phones = if (phonesArray == null) emptyList()
    else (0 until phonesArray.length()).map { phonesArray.optString(it) }.filter { it.isNotBlank() }
    return name to phones
}

fun buildContactCard(name: String, phones: List<String>): String =
    org.json.JSONObject()
        .put("tabut_contact", true)
        .put("name", name)
        .put("phones", org.json.JSONArray(phones))
        .toString()

@Serializable
@androidx.compose.runtime.Immutable
data class Contact(
    val owner: String,
    val chatId: String,
    val username: String = "",
    val name: String = "",
    val kind: String = "chat", // chat | request | outgoing | group | note | stale (account gone on this server; history kept)
    val lastMessage: String = "",
    val lastTime: Long = 0L,
    val unread: Int = 0,
    val hidden: Boolean = false,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val members: List<String> = emptyList(),
)

/** Whether a password recovery is open on this account. */
data class RecoveryStatus(
    val pending: Boolean = false,
    val status: String = "none",
    val effectiveAt: Long = 0L,
)

/** Server-held group facts the contact row does not store. */
data class GroupDetails(
    val creator: String = "",
    val nicknames: Map<String, String> = emptyMap(),
    val hasPhoto: Boolean = false,
    val photoVersion: Long = 0L,
)

data class PublicProfile(
    val username: String,
    val displayName: String?,
    val hasAvatar: Boolean,
)

data class Presence(
    val username: String,
    val online: Boolean,
    val lastSeenAt: Long?,
    // False only from the batch lookup: no such account
    // on this server (gone, not merely offline).
    val exists: Boolean = true,
)

data class IncomingMessage(
    val id: String,
    val fromUserId: String,
    val fromUsername: String,
    val kind: MessageKind,
    val text: String,
    val mediaId: String?,
    val mediaKind: String?,
    val fileName: String?,
    val groupId: String?,
    val durationSec: Int,
    val replyTo: String?,
    val replySender: String?,
    val replyMine: Boolean,
    val replyKind: String?,
    val replyId: String?,
    val encrypted: Boolean,
    val decryptFailed: Boolean,
    val rawText: String,
    val mediaKeyWire: String? = null,
    val viewOnce: Boolean = false,
    val waveform: List<Double> = emptyList(),
    // Multi-device (server 1.5.0): [id] is the wire frame id,
    // unique per slot; [logicalId] is the sender's message id
    // carried inside the envelope ("mid"), shared by every
    // per-device copy of the same message so copies dedup to
    // one stored message. [sync] marks a copy of my own sent
    // message from another of my devices; [viaDevice] says the
    // frame arrived on this phone's device socket, so its ack
    // must go back on that same socket.
    val logicalId: String = "",
    val sync: Boolean = false,
    val viaDevice: Boolean = false,
) {
    val effectiveId: String get() = logicalId.ifBlank { id }
}

@Serializable
data class OutgoingMessage(
    val id: String,
    val to: String,
    val text: String,
    val kind: MessageKind = MessageKind.TEXT,
    val mediaId: String? = null,
    val mediaKind: String? = null,
    val fileName: String? = null,
    val durationSec: Int = 0,
    val replyTo: String? = null,
    val replySender: String? = null,
    val replyMine: Boolean = false,
    val replyKind: String? = null,
    val replyId: String? = null,
    val mediaKeyWire: String? = null,
    val viewOnce: Boolean = false,
    val waveform: List<Double> = emptyList(),
    // Multi-device (server 1.5.0): [id] is this frame's wire id
    // (unique per slot — the server dedups on it), [logicalId]
    // is the stored message's id shared by all its frames.
    // [toDevice] seals this frame for one device only; [sync]
    // marks a copy of my own sent message for my other device.
    val toDevice: String? = null,
    val sync: Boolean = false,
    val logicalId: String? = null,
)

fun usernameError(value: String): String? {
    val name = value.trim()
    return when {
        name.length !in 4..32 -> "Username must be 4-32 characters."
        !Regex("^[a-z][a-z0-9._]*$").matches(name) ->
            "Lowercase letters, digits, dot and underscore only. Must not start with a digit."
        else -> null
    }
}

fun passwordError(value: String): String? =
    if (value.length < 4) "Password must be at least 4 characters." else null

fun normalizeRecoveryWords(value: String): String =
    value.trim().lowercase().replace(Regex("\\s+"), " ")

fun recoveryWordsError(value: String): String? {
    val words = normalizeRecoveryWords(value)
    return when {
        words.isEmpty() -> "Enter 1 to 3 recovery words."
        words.split(' ').size > 3 -> "At most 3 recovery words."
        words.length < 3 -> "Recovery words must be at least 3 characters."
        words.length > 64 -> "Recovery words must be at most 64 characters."
        else -> null
    }
}
