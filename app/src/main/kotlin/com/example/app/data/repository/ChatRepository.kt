package com.example.app.data.repository

import com.example.app.data.local.ContactEntity
import com.example.app.data.local.MessageCodec
import com.example.app.data.local.MessageEntity
import com.example.app.data.local.OutboxEntity
import com.example.app.data.local.TabutDatabase
import com.example.app.data.model.ChatMessage
import com.example.app.data.model.Contact
import com.example.app.data.model.DeliveryStatus
import com.example.app.data.model.GroupDetails
import com.example.app.data.model.IncomingMessage
import com.example.app.data.model.MessageKind
import com.example.app.data.model.OutgoingMessage
import com.example.app.data.model.Session
import com.example.app.data.remote.ApiClient
import com.example.app.data.remote.E2eeService
import com.example.app.data.remote.SocketEvent
import com.example.app.data.remote.TabutSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ChatRepository(
    private val appContext: android.content.Context,
    private val database: TabutDatabase,
    private val api: ApiClient,
    private val socket: TabutSocket,
    private val e2ee: E2eeService,
) {
    private val dao = database.chatDao()
    private val localStore = com.example.app.data.local.ChatLocalStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _owner = MutableStateFlow("")
    val owner: StateFlow<String> = _owner.asStateFlow()

    private val _typingFrom = MutableStateFlow<Set<String>>(emptySet())
    val typingFrom: StateFlow<Set<String>> = _typingFrom.asStateFlow()

    private val _presence = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val presence: StateFlow<Map<String, Boolean>> = _presence.asStateFlow()

    private val callFlow = MutableSharedFlowExtra<SocketEvent.Signal>()
    val callEvents = callFlow.flow
    private val peerOfflineFlow = MutableSharedFlowExtra<String>()
    /** Usernames the server reported unreachable for a call signal. */
    val peerOfflineEvents = peerOfflineFlow.flow

    private val _warnings = MutableSharedFlowExtra<String>()
    val warnings get() = _warnings.flow
    private val settingsPrefs = appContext.getSharedPreferences("tabut_chat_settings", android.content.Context.MODE_PRIVATE)
    private val _disappearing = MutableStateFlow(loadDisappearingTimers())
    val disappearing: StateFlow<Map<String, Int>> = _disappearing.asStateFlow()

    init {
        scope.launch {
            socket.events.collect { event ->
                when (event) {
                    SocketEvent.Connected -> flushOutbox()
                    is SocketEvent.Incoming -> receive(event.message)
                    is SocketEvent.Ack -> {
                        dao.removeOutbox(event.id)
                        updateMessage(event.id, DeliveryStatus.SENT)
                    }
                    is SocketEvent.Receipt -> updateMessage(event.id, event.status)
                    is SocketEvent.Typing -> {
                        _typingFrom.value = _typingFrom.value + event.from
                        scope.launch {
                            kotlinx.coroutines.delay(3_000)
                            _typingFrom.value = _typingFrom.value - event.from
                        }
                    }
                    is SocketEvent.Presence -> {
                        _presence.value = _presence.value + (event.username to event.online)
                    }
                    is SocketEvent.Signal -> {
                        callFlow.tryEmit(event)
                        if (event.payload.optString("kind") == "share-invite") {
                        val from = event.from.ifBlank { event.payload.optString("from") }
                        _warnings.tryEmit("${event.payload.optString("share_kind").replaceFirstChar { it.uppercase() }} share invite from $from. Ask them for the share link, then paste it in Share.")
                        }
                    }
                    is SocketEvent.Warning -> _warnings.tryEmit(event.message)
                    is SocketEvent.PeerOffline -> peerOfflineFlow.tryEmit(event.to)
                    else -> Unit
                }
            }
        }
    }

    fun bindSession(session: Session?) {
        _owner.value = session?.username.orEmpty()
    }

    fun pinned(chatId: String): List<ChatMessage> = localStore.pinned(chatId)
    fun togglePin(chatId: String, message: ChatMessage): Boolean = localStore.togglePin(chatId, message)
    suspend fun allMessages(): List<ChatMessage> = dao.observeContacts(_owner.value).first().flatMap { contact -> dao.observeMessages(_owner.value, contact.chatId).first().map { MessageCodec.decode(it.json) } }

    fun contacts(): Flow<List<Contact>> {
        val current = _owner.value
        return dao.observeContacts(current).map { rows -> rows.map { it.toContact() } }
    }

    fun messages(chatId: String): Flow<List<ChatMessage>> {
        val current = _owner.value
        return dao.observeMessages(current, chatId).map { rows -> rows.map { MessageCodec.decode(it.json) } }
    }

    suspend fun contact(chatId: String): Contact? =
        dao.contact(_owner.value, chatId)?.toContact()

    suspend fun sendText(to: String, text: String, chatId: String = "live-$to", reply: ChatMessage? = null): ChatMessage =
        sendTextInternal(to, text, chatId, reply, false)

    suspend fun sendSticker(to: String, chatId: String, reference: String, reply: ChatMessage? = null): ChatMessage =
        sendTextInternal(to, reference, chatId, reply, true)

    /** Encrypt, refreshing the peer's key once on failure. Null
     * means "cannot encrypt" — callers must not send plaintext. */
    private suspend fun encryptTextWithRetry(to: String, text: String, replyTo: String? = null): com.example.app.data.remote.EncryptedText? {
        e2ee.encryptFor(to, text, replyTo)?.let { return it }
        e2ee.warmPeerKey(to)
        return e2ee.encryptFor(to, text, replyTo)
    }

    private suspend fun sendTextInternal(to: String, text: String, chatId: String, reply: ChatMessage?, sticker: Boolean): ChatMessage {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "Message cannot be empty." }
        val existing = dao.contact(_owner.value, chatId)?.toContact()
        val localOnly = chatId == "note-self"
        val isRequest = !localOnly && (existing == null || existing.kind == "outgoing")
        if (chatId.startsWith("group-")) {
            return sendGroupText(chatId.removePrefix("group-"), existing, clean, reply, sticker)
        }
        val kind = if (isRequest) MessageKind.REQUEST else if (sticker) MessageKind.STICKER else MessageKind.TEXT
        // Every message that leaves this phone is encrypted —
        // including the first request to a new contact. If
        // encryption is not possible the message is kept on this
        // phone only instead of going out readable.
        val cipher = if (!localOnly) encryptTextWithRetry(to, clean, reply?.text) else null
        if (!localOnly && cipher == null) {
            val blocked = ChatMessage(
                id = UUID.randomUUID().toString(),
                chatId = chatId,
                text = clean,
                mine = true,
                kind = if (sticker) MessageKind.STICKER else MessageKind.TEXT,
                status = DeliveryStatus.PENDING,
                replyTo = reply?.text,
                replySender = if (reply == null) null else if (reply.mine) _owner.value else to,
                replyMine = reply?.mine ?: false,
                replyKind = reply?.kind?.wire,
                replyId = reply?.id,
                encrypted = false,
                localOnly = true,
            )
            putMessage(blocked)
            val contact = existing?.copy(
                kind = if (isRequest) "outgoing" else existing.kind,
                lastMessage = clean,
                lastTime = blocked.timestamp,
            ) ?: Contact(
                owner = _owner.value,
                chatId = chatId,
                username = to,
                name = to,
                kind = "outgoing",
                lastMessage = clean,
                lastTime = blocked.timestamp,
            )
            putContact(contact)
            _warnings.tryEmit("This message could not be encrypted, so it was not sent. Check your connection and try again.")
            return blocked
        }
        val outgoing = OutgoingMessage(
            id = UUID.randomUUID().toString(),
            to = to,
            text = cipher?.text ?: clean,
            kind = kind,
            replyTo = cipher?.replyTo,
            replySender = if (reply == null) null else if (reply.mine) _owner.value else to,
            replyMine = reply?.mine ?: false,
            replyKind = reply?.kind?.wire,
            replyId = reply?.id,
        )
        val local = ChatMessage(
            id = outgoing.id,
            chatId = chatId,
            text = clean,
            mine = true,
            kind = if (sticker) MessageKind.STICKER else MessageKind.TEXT,
            status = DeliveryStatus.PENDING,
            replyTo = reply?.text,
            replySender = outgoing.replySender,
            replyMine = outgoing.replyMine,
            replyKind = outgoing.replyKind,
            replyId = outgoing.replyId,
            encrypted = cipher != null,
        )
        if (localOnly) {
            putMessage(local.copy(status = DeliveryStatus.READ, localOnly = true))
            return local.copy(status = DeliveryStatus.READ, localOnly = true)
        }
        putMessage(local)
        dao.enqueue(OutboxEntity(outgoing.id, _owner.value, MessageCodec.encodeOutgoing(outgoing), System.currentTimeMillis()))
        val contact = existing?.copy(
            kind = if (isRequest) "outgoing" else existing.kind,
            lastMessage = clean,
            lastTime = local.timestamp,
        ) ?: Contact(
            owner = _owner.value,
            chatId = chatId,
            username = to,
            name = to,
            kind = "outgoing",
            lastMessage = clean,
            lastTime = local.timestamp,
        )
        putContact(contact)
        if (socket.send(outgoing)) {
            if (socket.connected.value) flushOutbox()
        }
        return local
    }

    suspend fun sendMedia(
        to: String,
        chatId: String,
        bytes: ByteArray,
        mime: String,
        fileName: String,
        kind: MessageKind,
        durationSec: Int = 0,
        waveform: List<Double> = emptyList(),
        onProgress: (Int) -> Unit,
    ): ChatMessage {
        val token = currentTokenOrThrow()
        val id = UUID.randomUUID().toString()
        val material = e2ee.generateMediaKeyMaterial()
        val groupContact = if (chatId.startsWith("group-")) dao.contact(_owner.value, chatId)?.toContact() else null
        if (groupContact != null) {
            groupContact.members.forEach { e2ee.warmPeerKey(it) }
        } else {
            e2ee.warmPeerKey(to)
        }
        val wrappedKey = if (groupContact != null) null else encryptTextWithRetry(to, material)
        val groupCipher = groupContact?.let {
            e2ee.encryptGroup(it.members.filter { member -> !member.equals(_owner.value, true) }, "", null, material)
        }
        val encrypted = wrappedKey != null || groupCipher != null
        if (!encrypted) {
            // Fail closed: media is never uploaded readable.
            val dir = java.io.File(appContext.cacheDir, "media").apply { mkdirs() }
            val extension = fileName.substringAfterLast('.', "bin").take(8)
            val localFile = java.io.File(dir, "$id.$extension")
            localFile.writeBytes(bytes)
            val blocked = ChatMessage(
                id = id,
                chatId = chatId,
                text = "",
                mine = true,
                kind = kind,
                status = DeliveryStatus.PENDING,
                mediaKind = kind.wire,
                fileName = fileName,
                mediaPath = localFile.absolutePath,
                encrypted = false,
                localOnly = true,
                durationSec = durationSec,
                waveform = waveform,
            )
            putMessage(blocked)
            if (groupContact != null) {
                putContact(groupContact.copy(lastMessage = blocked.preview, lastTime = blocked.timestamp))
            } else {
                touchContact(to, chatId, blocked.preview)
            }
            _warnings.tryEmit("This file could not be encrypted, so it was not sent. Check your connection and try again.")
            return blocked
        }
        // The key is wrapped for the peer, so the uploaded bytes
        // are always ciphertext.
        val uploadBytes = e2ee.encryptMediaBytes(bytes, material)
        // The server currently accepts only image|video; the true kind travels in the envelope.
        val uploadKind = if (kind == MessageKind.IMAGE) "image" else "video"
        val mediaId = api.uploadMedia(token, uploadKind, uploadBytes) { sent, total ->
            onProgress(if (total <= 0) 0 else sent * 100 / total)
        }
        val dir = java.io.File(appContext.cacheDir, "media").apply { mkdirs() }
        val extension = fileName.substringAfterLast('.', "bin").take(8)
        val localFile = java.io.File(dir, "$id.$extension")
        localFile.writeBytes(bytes)
        if (groupContact != null) {
            val local = ChatMessage(
                id = id,
                chatId = chatId,
                text = "",
                mine = true,
                kind = kind,
                status = DeliveryStatus.SENT,
                mediaId = mediaId,
                mediaKind = kind.wire,
                fileName = fileName,
                mediaPath = localFile.absolutePath,
                mediaKey = material.takeIf { groupCipher != null },
                encrypted = groupCipher != null,
                durationSec = durationSec,
                waveform = waveform,
            )
            putMessage(local)
            val sent = runCatching {
                api.sendGroupMessage(
                    token = token,
                    groupId = chatId.removePrefix("group-"),
                    text = groupCipher ?: "",
                    mediaKind = kind.wire,
                    mediaId = mediaId,
                    fileName = fileName,
                    durationSec = durationSec,
                    waveform = waveform.joinToString("") { ((it.coerceIn(0.0, 1.0) * 9).toInt()).toString() },
                )
            }.isSuccess
            val displayed = if (sent) local else local.copy(localOnly = true)
            if (!sent) {
                putMessage(displayed)
                _warnings.tryEmit("Could not send — saved on this phone only.")
            }
            putContact(groupContact.copy(lastMessage = displayed.preview, lastTime = displayed.timestamp))
            return displayed
        }
        val outgoing = OutgoingMessage(
            id = id,
            to = to,
            text = "",
            kind = kind,
            mediaId = mediaId,
            mediaKind = kind.wire,
            fileName = fileName,
            mediaKeyWire = wrappedKey?.text,
            durationSec = durationSec,
            waveform = waveform,
        )
        val local = ChatMessage(
            id = outgoing.id,
            chatId = chatId,
            text = "",
            mine = true,
            kind = kind,
            mediaId = mediaId,
            mediaKind = kind.wire,
            fileName = fileName,
            mediaPath = localFile.absolutePath,
            mediaKey = material.takeIf { wrappedKey != null },
            encrypted = wrappedKey != null,
            durationSec = durationSec,
            waveform = waveform,
        )
        putMessage(local)
        dao.enqueue(OutboxEntity(outgoing.id, _owner.value, MessageCodec.encodeOutgoing(outgoing), System.currentTimeMillis()))
        touchContact(to, chatId, local.preview)
        socket.send(outgoing)
        if (socket.connected.value) flushOutbox()
        return local
    }

    suspend fun refreshGroups() {
        val token = activeToken ?: return
        val owner = _owner.value
        if (owner.isBlank()) return
        val data = runCatching { api.myGroups(token) }.getOrNull() ?: return
        val groups = data.optJSONArray("groups") ?: return
        for (i in 0 until groups.length()) {
            val json = groups.optJSONObject(i) ?: continue
            val groupId = json.optString("group_id").takeIf { it.isNotBlank() } ?: continue
            upsertGroup(owner, groupId, json)
        }
    }

    suspend fun refreshGroup(groupId: String) {
        val token = activeToken ?: return
        val data = runCatching { api.getGroup(token, groupId) }.getOrNull() ?: return
        upsertGroup(_owner.value, groupId, data)
    }

    suspend fun createGroup(name: String, members: List<String>): Contact {
        val token = currentTokenOrThrow()
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Group name cannot be empty." }
        val cleanMembers = members.map { it.trim().lowercase() }.filter { it.isNotEmpty() && it != _owner.value }.distinct()
        val data = api.createGroup(token, cleanName, cleanMembers)
        val groupId = data.optString("group_id").takeIf { it.isNotBlank() } ?: error("Server did not return a group id.")
        val owner = _owner.value
        upsertGroup(owner, groupId, data)
        return dao.contact(owner, "group-$groupId")!!.toContact()
    }

    suspend fun renameGroup(groupId: String, name: String) {
        val token = currentTokenOrThrow()
        val data = api.renameGroup(token, groupId, name.trim())
        upsertGroup(_owner.value, groupId, data)
    }

    suspend fun addGroupMember(groupId: String, username: String) {
        val token = currentTokenOrThrow()
        val data = api.addGroupMember(token, groupId, username.trim().lowercase())
        upsertGroup(_owner.value, groupId, data)
    }

    suspend fun removeGroupMember(groupId: String, username: String) {
        val token = currentTokenOrThrow()
        val data = api.removeGroupMember(token, groupId, username.trim().lowercase())
        upsertGroup(_owner.value, groupId, data)
    }

    suspend fun leaveGroup(groupId: String) {
        val token = currentTokenOrThrow()
        api.leaveGroup(token, groupId)
        dao.deleteContact(_owner.value, "group-$groupId")
    }

    /** Creator, nicknames and photo state for the group profile. */
    suspend fun groupDetails(groupId: String): GroupDetails {
        val token = currentTokenOrThrow()
        val data = api.getGroup(token, groupId)
        upsertGroup(_owner.value, groupId, data)
        return parseGroupDetails(data)
    }

    suspend fun setGroupNickname(groupId: String, username: String, nickname: String): GroupDetails {
        val token = currentTokenOrThrow()
        val data = api.setGroupNickname(token, groupId, username, nickname.trim())
        upsertGroup(_owner.value, groupId, data)
        return parseGroupDetails(data)
    }

    suspend fun uploadGroupPhoto(groupId: String, bytes: ByteArray): GroupDetails {
        val token = currentTokenOrThrow()
        api.uploadGroupPhoto(token, groupId, bytes, "image/jpeg")
        return groupDetails(groupId)
    }

    suspend fun deleteGroupPhoto(groupId: String): GroupDetails {
        val token = currentTokenOrThrow()
        api.deleteGroupPhoto(token, groupId)
        return groupDetails(groupId)
    }

    private fun parseGroupDetails(json: JSONObject): GroupDetails {
        val nicknames = mutableMapOf<String, String>()
        val map = json.optJSONObject("nicknames")
        if (map != null) {
            val keys = map.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = map.optString(key)
                if (value.isNotBlank()) nicknames[key.lowercase()] = value
            }
        }
        return GroupDetails(
            creator = json.optString("creator"),
            nicknames = nicknames,
            hasPhoto = json.optBoolean("has_photo", false),
            photoVersion = json.optLong("photo_version", 0L),
        )
    }

    suspend fun groupInviteCode(groupId: String): String {
        val token = currentTokenOrThrow()
        return api.createGroupInvite(token, groupId).optString("invite_code").takeIf { it.isNotBlank() }
            ?: error("Server did not return an invite code.")
    }

    suspend fun joinGroup(code: String): Contact {
        val token = currentTokenOrThrow()
        val data = api.joinGroupViaInvite(token, code.trim())
        val groupId = data.optString("group_id").takeIf { it.isNotBlank() } ?: error("Server did not return a group id.")
        val owner = _owner.value
        upsertGroup(owner, groupId, data)
        return dao.contact(owner, "group-$groupId")!!.toContact()
    }

    private suspend fun upsertGroup(owner: String, groupId: String, json: JSONObject) {
        val chatId = "group-$groupId"
        val existing = dao.contact(owner, chatId)
        val members = json.optJSONArray("members") ?: JSONArray()
        val memberList = List(members.length()) { members.getString(it) }
        val createdAt = json.optLong("created_at", System.currentTimeMillis())
        val entity = ContactEntity(
            key = "$owner:$chatId",
            owner = owner,
            chatId = chatId,
            username = groupId,
            name = json.optString("name").ifBlank { "Group" },
            kind = "group",
            lastMessage = existing?.lastMessage ?: "Tap to open chat",
            lastTime = existing?.lastTime ?: createdAt,
            unread = existing?.unread ?: 0,
            hidden = existing?.hidden ?: false,
            pinned = existing?.pinned ?: false,
            muted = existing?.muted ?: false,
            members = JSONArray(memberList).toString(),
        )
        dao.putContact(entity)
    }

    private suspend fun sendGroupText(groupId: String, existing: Contact?, text: String, reply: ChatMessage?, sticker: Boolean = false): ChatMessage {
        val token = currentTokenOrThrow()
        val owner = _owner.value
        val members = existing?.members.orEmpty().filter { it.lowercase() != owner.lowercase() }
        members.forEach { e2ee.warmPeerKey(it) }
        val cipher = e2ee.encryptGroup(members, text, reply?.text)
        if (cipher == null) {
            val blocked = ChatMessage(
                id = "g${System.currentTimeMillis()}",
                chatId = "group-$groupId",
                text = text,
                mine = true,
                timestamp = System.currentTimeMillis(),
                kind = if (sticker) MessageKind.STICKER else MessageKind.TEXT,
                status = DeliveryStatus.PENDING,
                replyTo = reply?.text,
                replySender = if (reply == null) null else if (reply.mine) owner else existing?.name.orEmpty(),
                replyMine = reply?.mine ?: false,
                replyKind = reply?.kind?.wire,
                replyId = reply?.id,
                encrypted = false,
                localOnly = true,
            )
            putMessage(blocked)
            val contact = existing?.copy(lastMessage = text, lastTime = blocked.timestamp)
                ?: Contact(owner, "group-$groupId", groupId, "Group", "group", text, blocked.timestamp)
            putContact(contact)
            _warnings.tryEmit("This message could not be encrypted for every group member, so it was not sent.")
            return blocked
        }
        val now = System.currentTimeMillis()
        val local = ChatMessage(
            id = "g$now",
            chatId = "group-$groupId",
            text = text,
            mine = true,
            timestamp = now,
            kind = if (sticker) MessageKind.STICKER else MessageKind.TEXT,
            status = DeliveryStatus.SENT,
            replyTo = reply?.text,
            replySender = if (reply == null) null else if (reply.mine) owner else existing?.name.orEmpty(),
            replyMine = reply?.mine ?: false,
            replyKind = reply?.kind?.wire,
            replyId = reply?.id,
            encrypted = cipher != null,
        )
        putMessage(local)
        val sent = runCatching {
            api.sendGroupMessage(
                token = token,
                groupId = groupId,
                text = cipher,
                replyTo = null,
                replySender = local.replySender,
                replyMine = local.replyMine,
                replyKind = local.replyKind,
                replyId = local.replyId,
                mediaKind = if (sticker) "sticker" else null,
            )
        }.isSuccess
        val displayed = if (sent) local else local.copy(localOnly = true)
        if (!sent) {
            putMessage(displayed)
            _warnings.tryEmit("Could not send — saved on this phone only.")
        }
        val contact = existing?.copy(lastMessage = text, lastTime = now)
            ?: Contact(owner, "group-$groupId", groupId, "Group", "group", text, now)
        putContact(contact)
        return displayed
    }

    suspend fun setDisappearing(chatId: String, seconds: Int, peerUsername: String? = null) {
        val value = seconds.coerceAtLeast(0)
        settingsPrefs.edit().putInt("chat_disappearing_secs_$chatId", value).commit()
        _disappearing.value = _disappearing.value + (chatId to value)
        if (value > 0) pruneExpired(chatId, value)
        val peer = peerUsername?.takeIf { it.isNotBlank() } ?: return
        if (chatId == "live-$peer") sendControl(peer, MessageKind.DISAPPEARING, value.toString(), encrypt = true)
    }

    suspend fun pruneExpired(chatId: String, seconds: Int) {
        if (seconds <= 0) return
        val owner = _owner.value
        if (owner.isBlank()) return
        val before = System.currentTimeMillis() - seconds * 1000L
        for (row in dao.messagesBefore(owner, chatId, before)) {
            val message = MessageCodec.decode(row.json)
            if (message.kind != MessageKind.SYSTEM) dao.deleteMessage(owner, message.id)
        }
        syncContactPreview(chatId)
    }

    suspend fun react(to: String, chatId: String, targetId: String, emoji: String) {
        val owner = _owner.value
        val row = dao.message(owner, targetId) ?: return
        val message = MessageCodec.decode(row.json)
        val reactions = message.reactions.toMutableMap()
        reactions.remove("me")
        if (reactions[owner] == emoji) reactions.remove(owner) else reactions[owner] = emoji
        putMessage(message.copy(reactions = reactions))
        if (chatId == "live-$to") {
            val payload = JSONObject().put("id", targetId).put("emoji", reactions[owner] ?: "")
            sendControl(to, MessageKind.REACT, payload.toString(), encrypt = true)
        }
    }

    suspend fun editMessage(to: String, chatId: String, targetId: String, newText: String) {
        val text = newText.trim()
        if (text.isEmpty()) return
        val owner = _owner.value
        val row = dao.message(owner, targetId) ?: return
        val message = MessageCodec.decode(row.json)
        if (!message.mine || message.kind != MessageKind.TEXT || message.deletedBy != null) return
        putMessage(message.copy(text = text, edited = true))
        if (chatId == "live-$to") {
            val payload = JSONObject().put("id", targetId).put("text", text)
            sendControl(to, MessageKind.EDIT, payload.toString(), encrypt = true)
        }
        syncContactPreview(chatId)
    }

    suspend fun deleteForBoth(to: String, chatId: String, targetId: String) {
        val owner = _owner.value
        val row = dao.message(owner, targetId) ?: return
        val message = MessageCodec.decode(row.json)
        if (!message.mine) return
        putMessage(message.copy(text = "You deleted this message", deletedBy = owner, reactions = emptyMap()))
        if (chatId == "live-$to") {
            val payload = JSONObject().put("id", targetId)
            sendControl(to, MessageKind.DELETE, payload.toString(), encrypt = true)
        }
        syncContactPreview(chatId)
    }

    suspend fun deleteForMe(chatId: String, targetId: String) {
        dao.deleteMessage(_owner.value, targetId)
        syncContactPreview(chatId)
    }

    private suspend fun sendControl(to: String, kind: MessageKind, text: String, encrypt: Boolean = true) {
        // Control payloads (reactions, edits, deletes, timers) are
        // encrypted like message text; if that fails the change is
        // kept local instead of leaking readable.
        val wire = if (encrypt) {
            encryptTextWithRetry(to, text)?.text ?: run {
                _warnings.tryEmit("Could not encrypt — the change was not sent.")
                return
            }
        } else text
        val outgoing = OutgoingMessage(
            id = UUID.randomUUID().toString(),
            to = to,
            text = wire,
            kind = kind,
        )
        dao.enqueue(OutboxEntity(outgoing.id, _owner.value, MessageCodec.encodeOutgoing(outgoing), System.currentTimeMillis()))
        socket.send(outgoing)
        if (socket.connected.value) flushOutbox()
    }

    private suspend fun currentTokenOrThrow(): String {
        // The repository is bound to the active session by the app container.
        return activeToken ?: error("Log in first.")
    }

    @Volatile private var activeToken: String? = null
    fun setActiveToken(token: String?) { activeToken = token }

    suspend fun flushOutboxNow() = flushOutbox()

    private suspend fun flushOutbox() {
        val owner = _owner.value
        if (owner.isBlank()) return
        for (row in dao.outbox(owner)) {
            val message = MessageCodec.decodeOutgoing(row.json)
            if (!socket.send(message)) return
        }
    }

    private suspend fun receive(message: IncomingMessage) {
        val owner = _owner.value
        if (owner.isBlank() || message.fromUsername == owner) return
        val chatId = message.groupId?.let { "group-$it" } ?: "live-${message.fromUsername}"
        if (message.kind == MessageKind.DISAPPEARING) {
            val plain = if (message.encrypted) {
                runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()
            } else message.rawText
            val seconds = plain?.trim()?.toIntOrNull() ?: -1
            if (seconds >= 0) applyDisappearing(chatId, seconds)
            socket.sendAck(message.id)
            return
        }
        if (message.kind in setOf(MessageKind.EDIT, MessageKind.DELETE, MessageKind.REACT)) {
            applyRemoteControl(message, chatId)
            socket.sendAck(message.id)
            if (message.fromUsername.isNotBlank()) socket.sendReceipt(message.id, "delivered", message.fromUsername)
            return
        }
        val existing = dao.contact(owner, chatId)?.toContact()
        val isNewRequest = message.kind == MessageKind.REQUEST && (existing == null || existing.kind == "outgoing")
        val accepted = existing != null && existing.kind !in setOf("request", "outgoing")
        val repliedToOutgoing = existing?.kind == "outgoing" && message.kind != MessageKind.REQUEST
        val local = ChatMessage(
            id = message.id,
            chatId = chatId,
            text = message.text,
            mine = false,
            kind = message.kind,
            mediaId = message.mediaId,
            mediaKind = message.mediaKind,
            fileName = message.fileName,
            durationSec = message.durationSec,
            replyTo = message.replyTo,
            replySender = message.replySender,
            replyMine = message.replyMine,
            replyKind = message.replyKind,
            replyId = message.replyId,
            encrypted = message.encrypted,
            decryptFailed = message.decryptFailed,
            viewOnce = message.viewOnce,
            waveform = message.waveform,
            senderUsername = message.fromUsername,
        )
        val textIsEncrypted = message.rawText.startsWith("e2ee1.") || message.rawText.startsWith("e2ee2.") ||
            message.rawText.startsWith("e2ee3.") || message.rawText.startsWith("e2eeg1.")
        val clear = when {
            message.rawText.startsWith("e2eeg1.") ->
                runCatching { e2ee.decryptGroup(owner, message.fromUsername, message.rawText) }.getOrNull()
            textIsEncrypted -> runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()?.let {
                com.example.app.data.remote.DecryptedGroupText(it, null, null)
            }
            else -> null
        }
        val mediaMaterial = when {
            clear?.mediaKey != null -> clear.mediaKey
            message.mediaKeyWire != null -> runCatching { e2ee.decryptText(message.fromUsername, message.mediaKeyWire) }.getOrNull()
            else -> null
        }
        val displayed = when {
            textIsEncrypted && clear == null ->
                local.copy(text = "This message couldn’t be decrypted.", decryptFailed = true)
            clear != null -> local.copy(text = clear.text, replyTo = clear.replyTo ?: local.replyTo, decryptFailed = false)
            else -> local
        }.let { base ->
            val stickerText = base.text
            if ((base.kind == MessageKind.STICKER || message.mediaKind == "sticker" || stickerText.startsWith("sticker:")) && com.example.app.ui.components.StickerCatalog.parse(stickerText) != null) base.copy(kind = MessageKind.STICKER, mediaKind = "sticker") else base
        }.let { base ->
            val withKey = if (mediaMaterial != null) base.copy(mediaKey = mediaMaterial) else base
            if (message.mediaKeyWire != null && mediaMaterial == null) withKey.copy(mediaUnavailable = true) else withKey
        }
        putMessage(displayed)
        val preview = if (message.groupId != null) "@${message.fromUsername}: ${displayed.preview}" else displayed.preview
        val contact = existing?.copy(
            kind = when {
                isNewRequest -> "request"
                repliedToOutgoing -> "chat"
                else -> existing.kind
            },
            lastMessage = preview,
            lastTime = local.timestamp,
            unread = if (currentOpenChatId == chatId) 0 else existing.unread + 1,
        ) ?: Contact(
            owner = owner,
            chatId = chatId,
            username = message.fromUsername,
            name = message.fromUsername,
            kind = if (isNewRequest) "request" else "chat",
            lastMessage = preview,
            lastTime = local.timestamp,
            unread = if (currentOpenChatId == chatId) 0 else 1,
            members = message.groupId?.let { listOf(message.fromUsername) }.orEmpty(),
        )
        putContact(contact)
        // Audible system notification for a message in a chat that
        // is not open. Muted chats stay silent and hidden (Black
        // Hole) chats never surface a notification.
        if (currentOpenChatId != chatId && !contact.muted && !contact.hidden) {
            val title = contact.name.ifBlank { message.fromUsername }
            val body = when {
                displayed.decryptFailed -> "New message"
                isNewRequest -> "Sent you a message request"
                else -> preview
            }
            com.example.app.notify.MessageNotifier.notifyMessage(appContext, chatId, title, body)
        }
        if (displayed.mediaId != null && !displayed.mediaUnavailable) {
            scope.launch { downloadAndDecryptMedia(displayed, mediaMaterial) }
        }
        socket.sendAck(message.id)
        if (message.fromUsername.isNotBlank()) socket.sendReceipt(message.id, "delivered", message.fromUsername)
    }

    private fun loadDisappearingTimers(): Map<String, Int> {
        val out = linkedMapOf<String, Int>()
        val prefix = "chat_disappearing_secs_"
        val legacy = appContext.getSharedPreferences("FlutterSharedPreferences", android.content.Context.MODE_PRIVATE)
        for ((key, value) in legacy.all) {
            val clean = key.removePrefix("flutter.")
            if (clean.startsWith(prefix)) {
                val seconds = (value as? Number)?.toInt() ?: value?.toString()?.toIntOrNull() ?: continue
                if (seconds > 0) out[clean.removePrefix(prefix)] = seconds
            }
        }
        for ((key, value) in settingsPrefs.all) {
            if (key.startsWith(prefix) && value is Int && value > 0) out[key.removePrefix(prefix)] = value
        }
        return out
    }

    private suspend fun applyDisappearing(chatId: String, seconds: Int) {
        settingsPrefs.edit().putInt("chat_disappearing_secs_$chatId", seconds).commit()
        _disappearing.value = if (seconds > 0) _disappearing.value + (chatId to seconds) else _disappearing.value - chatId
        if (seconds > 0) pruneExpired(chatId, seconds)
    }

    private suspend fun applyRemoteControl(message: IncomingMessage, chatId: String) {
        val payloadText = if (message.encrypted) {
            runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()
        } else message.rawText
        val payload = runCatching { JSONObject(payloadText ?: return) }.getOrNull() ?: return
        val targetId = payload.optString("id").takeIf { it.isNotBlank() } ?: return
        val owner = _owner.value
        val row = dao.message(owner, targetId) ?: return
        val target = MessageCodec.decode(row.json)
        when (message.kind) {
            MessageKind.REACT -> {
                val emoji = payload.optString("emoji")
                val reactions = target.reactions.toMutableMap()
                if (emoji.isEmpty()) reactions.remove(message.fromUsername) else reactions[message.fromUsername] = emoji
                putMessage(target.copy(reactions = reactions))
            }
            MessageKind.DELETE -> {
                putMessage(target.copy(text = "@${message.fromUsername} deleted this message", deletedBy = message.fromUsername, reactions = emptyMap()))
                syncContactPreview(chatId)
            }
            MessageKind.EDIT -> {
                val text = payload.optString("text").takeIf { it.isNotBlank() } ?: return
                putMessage(target.copy(text = text, edited = true))
                syncContactPreview(chatId)
            }
            else -> Unit
        }
    }

    private suspend fun syncContactPreview(chatId: String) {
        val owner = _owner.value
        val contact = dao.contact(owner, chatId) ?: return
        val latest = dao.latestMessage(owner, chatId)?.let { MessageCodec.decode(it.json) }
        dao.putContact(
            contact.copy(
                lastMessage = latest?.preview ?: "Tap to open chat",
                lastTime = latest?.timestamp ?: contact.lastTime,
            ),
        )
    }

    suspend fun ensureMedia(message: ChatMessage) {
        if (message.mediaPath != null || message.mediaId == null) return
        downloadAndDecryptMedia(message, message.mediaKey)
    }

    private suspend fun downloadAndDecryptMedia(message: ChatMessage, mediaMaterial: String?) {
        val token = activeToken ?: return
        val mediaId = message.mediaId ?: return
        runCatching {
            var bytes = api.downloadMedia(token, mediaId)
            if (mediaMaterial != null) bytes = e2ee.decryptMediaBytes(bytes, mediaMaterial)
            val dir = java.io.File(appContext.cacheDir, "media")
            dir.mkdirs()
            val extension = message.fileName?.substringAfterLast('.', "bin") ?: "bin"
            val file = java.io.File(dir, "${message.id}.$extension")
            file.writeBytes(bytes)
            putMessage(message.copy(mediaPath = file.absolutePath))
        }.onFailure {
            putMessage(message.copy(mediaUnavailable = true))
        }
    }

    suspend fun acceptRequest(username: String) {
        val chatId = "live-$username"
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        putContact(contact.copy(kind = "chat", lastMessage = "Tap to open chat"))
    }

    suspend fun declineRequest(username: String) {
        val chatId = "live-$username"
        dao.deleteContact(_owner.value, chatId)
        dao.clearMessages(_owner.value, chatId)
    }

    suspend fun markReadMessages(chatId: String, messages: List<ChatMessage>) {
        val incoming = messages.filter { !it.mine }
        if (incoming.isEmpty()) return
        val contact = dao.contact(_owner.value, chatId)?.toContact()
        if (contact != null && contact.unread != 0) putContact(contact.copy(unread = 0))
        com.example.app.notify.MessageNotifier.cancelMessage(appContext, chatId)
        val username = contact?.username.orEmpty()
        if (username.isNotBlank()) {
            incoming.forEach { socket.sendReceipt(it.id, "read", username) }
        }
        incoming.forEach { putMessage(it.copy(status = DeliveryStatus.READ)) }
    }

    suspend fun setNickname(chatId: String, name: String) {
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        localStore.setNickname(chatId, name)
        putContact(contact.copy(name = name.ifBlank { contact.username }))
    }

    suspend fun sendBuddyRequest(username: String) {
        val chatId = "live-$username"
        val existing = dao.contact(_owner.value, chatId)?.toContact()
        putContact((existing ?: Contact(_owner.value, chatId, username, username, "outgoing", "Buddy request sent")).copy(kind = "outgoing", lastMessage = "Buddy request sent"))
    }

    suspend fun removeBuddy(chatId: String) {
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        putContact(contact.copy(kind = "outgoing"))
    }

    suspend fun setPinned(chatId: String, pinned: Boolean) {
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        putContact(contact.copy(pinned = pinned))
    }

    suspend fun setMuted(chatId: String, muted: Boolean) {
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        putContact(contact.copy(muted = muted))
    }

    suspend fun setHidden(chatId: String, hidden: Boolean) {
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        putContact(contact.copy(hidden = hidden))
    }

    suspend fun deleteChatData(owner: String) { dao.clearOwnerMessages(owner); dao.clearContacts(owner) }

    suspend fun deleteChat(chatId: String) {
        dao.deleteContact(_owner.value, chatId)
        dao.clearMessages(_owner.value, chatId)
    }

    fun sendShareInvite(to: String, payload: org.json.JSONObject) = socket.sendSignal(to, payload)
    fun sendCallSignal(to: String, payload: org.json.JSONObject) = socket.sendSignal(to, payload)

    suspend fun sendTyping(to: String) = socket.sendTyping(to)
    suspend fun warmPeerKey(username: String) = e2ee.warmPeerKey(username)

    suspend fun searchUser(username: String): Contact {
        val clean = username.lowercase()
        // Someone already in the contact list keeps their real kind
        // (chat / outgoing / request); a stranger is "new" so the
        // profile offers Add Buddy instead of pretending friendship.
        dao.contact(_owner.value, "live-$clean")?.toContact()?.let { return it }
        val profile = api.profile(clean)
        return Contact(
            owner = _owner.value,
            chatId = "live-$clean",
            username = clean,
            name = profile.displayName ?: clean,
            kind = "new",
            lastMessage = "",
        )
    }

    private suspend fun updateMessage(id: String, status: DeliveryStatus) {
        val previous = receiptCache[id]
        if (previous != null && previous.ordinal >= status.ordinal) return
        receiptCache[id] = status
        val row = dao.message(_owner.value, id) ?: return
        val message = MessageCodec.decode(row.json)
        if (message.status.ordinal >= status.ordinal) return
        putMessage(message.copy(status = status))
    }

    private val receiptCache = java.util.concurrent.ConcurrentHashMap<String, DeliveryStatus>()
    fun statusFor(id: String, fallback: DeliveryStatus): DeliveryStatus = receiptCache[id] ?: fallback

    private suspend fun touchContact(username: String, chatId: String, preview: String) {
        val existing = dao.contact(_owner.value, chatId)?.toContact()
        val contact = existing?.copy(lastMessage = preview, lastTime = System.currentTimeMillis())
            ?: Contact(
                owner = _owner.value, chatId = chatId, username = username,
                name = username, kind = "chat", lastMessage = preview,
                lastTime = System.currentTimeMillis(),
            )
        putContact(contact)
    }

    suspend fun putMessage(message: ChatMessage) {
        val owner = _owner.value
        dao.putMessage(MessageEntity(owner, message.id, message.chatId, MessageCodec.encode(message), message.timestamp))
    }

    suspend fun putContact(contact: Contact) {
        dao.putContact(contact.toEntity())
    }

    private fun ContactEntity.toContact(): Contact = Contact(
        owner = owner,
        chatId = chatId,
        username = username,
        name = name,
        kind = kind,
        lastMessage = lastMessage,
        lastTime = lastTime,
        unread = unread,
        hidden = hidden,
        pinned = pinned,
        muted = muted,
        members = runCatching {
            val array = JSONArray(members)
            List(array.length()) { array.getString(it) }
        }.getOrDefault(emptyList()),
    )

    private fun Contact.toEntity(): ContactEntity = ContactEntity(
        key = "$owner:$chatId",
        owner = owner,
        chatId = chatId,
        username = username,
        name = name,
        kind = kind,
        lastMessage = lastMessage,
        lastTime = lastTime,
        unread = unread,
        hidden = hidden,
        pinned = pinned,
        muted = muted,
        members = JSONArray(members).toString(),
    )

    companion object {
        @Volatile var currentOpenChatId: String? = null
    }
}

/** Small non-suspending wrapper used to expose warnings without leaking the internal flow type. */
class MutableSharedFlowExtra<T> {
    private val _flow = kotlinx.coroutines.flow.MutableSharedFlow<T>(extraBufferCapacity = 32)
    val flow: kotlinx.coroutines.flow.SharedFlow<T> get() = _flow
    fun tryEmit(value: T): Boolean = _flow.tryEmit(value)
}
