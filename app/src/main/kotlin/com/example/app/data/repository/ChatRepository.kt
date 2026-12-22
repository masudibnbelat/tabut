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
import com.example.app.data.remote.ApiException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ChatRepository(
    private val appContext: android.content.Context,
    private val database: TabutDatabase,
    private val api: ApiClient,
    private val socket: TabutSocket,
    private val deviceSocket: TabutSocket,
    private val e2ee: E2eeService,
) {
    private val dao = database.chatDao()
    private val localStore = com.example.app.data.local.ChatLocalStore(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Outbox ids already handed to the socket and waiting for
     * the server ack. Without this every flush re-sent the same
     * message; cleared on disconnect so unacked rows retry.
     * Declared before init so the event collector can use it. */
    private val sentOutboxIds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    // When each outbox frame was last put on the wire, so a
    // forwarded-but-unconfirmed message retries on a timer
    // instead of on every flush (v4.1.9).
    private val outboxSentAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val _owner = MutableStateFlow("")
    val owner: StateFlow<String> = _owner.asStateFlow()

    private val _typingFrom = MutableStateFlow<Set<String>>(emptySet())
    val typingFrom: StateFlow<Set<String>> = _typingFrom.asStateFlow()
    private val typingJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    // When this phone last wrote its own missed-call record
    // per chat, so a late server missed-call envelope for
    // the same call does not become a second record.
    private val lastLocalMissedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val _presence = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val presence: StateFlow<Map<String, Boolean>> = _presence.asStateFlow()
    private val _lastSeen = MutableStateFlow<Map<String, Long>>(emptyMap())
    val lastSeen: StateFlow<Map<String, Long>> = _lastSeen.asStateFlow()

    /** Set by the app: a 401 from the server means the saved
     * session is dead (account gone / foreign token), so the
     * auth layer clears it and lands on login/register. */
    var onSessionRejected: (() -> Unit)? = null

    /**
     * Ask the server whether [username] is online right now
     * (v3.15.3). Presence frames only fire on a connect or
     * disconnect, so a peer who was already online before this
     * phone connected never produced one — the header sat on
     * grey + "Last seen" while they were active on web. The
     * chat screen and chat list poll this while visible.
     */
    suspend fun refreshPresence(username: String) {
        if (username.isBlank()) return
        val token = activeToken ?: return
        val result = try {
            api.presence(token, username)
        } catch (e: ApiException) {
            when (e.statusCode) {
                // No such account on this server: not "offline",
                // gone. Reconcile so the buddy leaves the
                // Buddies/Active lists instead of sitting grey.
                404 -> {
                    _presence.value = _presence.value + (username to false)
                    scope.launch { reconcileBuddiesWithServer() }
                }
                401 -> onSessionRejected?.invoke()
            }
            return
        } catch (_: Exception) {
            return
        }
        _presence.value = _presence.value + (username to result.online)
        result.lastSeenAt?.takeIf { it > 0 }?.let {
            _lastSeen.value = _lastSeen.value + (username to it)
        }
    }

    private val reconcileMutex = Mutex()
    @Volatile private var lastReconcileAt = 0L
    @Volatile private var reconcileOffset = 0

    /**
     * Server-authoritative buddies (v4.0.9). Buddies are a
     * local contacts table, so after a server move (Render →
     * Cloudflare, fresh database) an updated install kept
     * showing friends whose accounts do not exist here, all
     * grey. Once the server answers, any chat/request/
     * outgoing contact whose account is gone on THIS server
     * is demoted to kind "stale": it leaves Buddies, Active
     * and People, its presence dot goes away, but the chat
     * row and full local history stay in Chats. If that
     * person re-registers, Add Buddy / an incoming request
     * connects them again through the normal flow.
     * Network failure changes nothing — offline keeps cache.
     */
    /** Requests that arrived before v4.1.8 while the local
     * row still said "chat" were filed as normal messages
     * and never showed in Request. If a chat's newest
     * message is an incoming request, it is a request. */
    suspend fun healStuckRequests() {
        val owner = _owner.value
        if (owner.isBlank()) return
        val rows = dao.observeContacts(owner).first()
            .filter { it.kind == "chat" && it.chatId.startsWith("live-") }
        for (row in rows) {
            val latest = dao.observeMessages(owner, row.chatId).first()
                .mapNotNull { MessageCodec.decodeOrNull(it.json) }
                .maxByOrNull { it.timestamp } ?: continue
            if (!latest.mine && latest.kind == MessageKind.REQUEST) {
                val fresh = dao.contact(owner, row.chatId)?.toContact() ?: continue
                if (fresh.kind == "chat") {
                    putContact(fresh.copy(kind = "request", unread = maxOf(fresh.unread, 1)))
                }
            }
        }
    }

    suspend fun reconcileBuddiesWithServer() {
        val token = activeToken ?: return
        val owner = _owner.value
        if (owner.isBlank()) return
        if (!reconcileMutex.tryLock()) return
        try {
            val now = System.currentTimeMillis()
            if (now - lastReconcileAt < 60_000L) return
            lastReconcileAt = now
            val rows = dao.observeContacts(owner).first()
                .filter {
                    it.kind in setOf("chat", "request", "outgoing", "stale") &&
                        it.username.isNotBlank() &&
                        !it.username.equals(owner, true) &&
                        it.chatId.startsWith("live-")
                }
                .sortedBy { it.username.lowercase() }
            if (rows.isEmpty()) return
            // The exists endpoint is rate-limited (30/min):
            // check at most 25 per run and rotate, so a long
            // buddy list is fully covered over a few runs.
            val start = reconcileOffset % rows.size
            val batch = (rows.drop(start) + rows.take(start)).take(25)
            reconcileOffset = start + batch.size
            for (row in batch) {
                if (activeToken != token || _owner.value != owner) return
                val exists = try {
                    api.accountExists(token, row.username)
                } catch (e: ApiException) {
                    when (e.statusCode) {
                        401 -> { onSessionRejected?.invoke(); return }
                        429 -> return
                        else -> continue
                    }
                } catch (_: Exception) {
                    continue
                }
                if (!exists) {
                    val fresh = dao.contact(owner, row.chatId)?.toContact() ?: continue
                    if (fresh.kind in setOf("chat", "request", "outgoing")) {
                        putContact(fresh.copy(kind = "stale", unread = 0))
                    }
                    _presence.value = _presence.value - row.username
                } else if (row.kind == "stale") {
                    // They joined this server again (v4.1.7):
                    // an old buddy whose account exists here
                    // is a normal chat again — composer and
                    // call buttons come back by themselves,
                    // no re-adding needed. Keys refresh on
                    // the next message/call as usual.
                    val fresh = dao.contact(owner, row.chatId)?.toContact() ?: continue
                    if (fresh.kind == "stale") {
                        putContact(fresh.copy(kind = "chat"))
                    }
                }
            }
        } finally {
            reconcileMutex.unlock()
        }
    }

    /** Tell the server whose presence to stream to me (v4.0.8):
     * every non-group contact plus group members, capped at 500. */
    private fun sendPresenceWatch() {
        scope.launch {
            val names = runCatching {
                dao.observeContacts(_owner.value).first()
                    .flatMap { contact ->
                        val own = if (contact.kind != "group") listOf(contact.username) else emptyList()
                        val members = runCatching {
                            val arr = org.json.JSONArray(contact.members)
                            (0 until arr.length()).map { arr.optString(it) }
                        }.getOrDefault(emptyList())
                        own + members
                    }
                    .map { it.lowercase() }
                    .filter { it.isNotBlank() && it != _owner.value.lowercase() }
                    .distinct()
                    .take(500)
            }.getOrDefault(emptyList())
            if (names.isNotEmpty()) socket.sendWatch(names)
        }
    }

    suspend fun refreshPresenceFor(usernames: Collection<String>) {
        val wanted = usernames.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (wanted.isEmpty()) return
        val token = activeToken ?: return
        // One batch request instead of one per buddy
        // (v4.2.7). An older server without the batch
        // route answers 404 — fall back to asking one
        // by one so presence keeps working either way.
        for (chunk in wanted.chunked(100)) {
            val results = try {
                api.presenceBatch(token, chunk)
            } catch (e: ApiException) {
                when (e.statusCode) {
                    404 -> {
                        for (username in chunk) refreshPresence(username)
                        continue
                    }
                    401 -> onSessionRejected?.invoke()
                }
                return
            } catch (_: Exception) {
                return
            }
            // One map update for the whole batch, so the
            // lists redraw once, not once per buddy.
            _presence.value = _presence.value +
                results.associate { it.username to (it.exists && it.online) }
            val seen = results.mapNotNull { result ->
                result.lastSeenAt?.takeIf { it > 0 }?.let { result.username to it }
            }
            if (seen.isNotEmpty()) _lastSeen.value = _lastSeen.value + seen
            if (results.any { !it.exists }) {
                scope.launch { reconcileBuddiesWithServer() }
            }
        }
    }

    private val callFlow = MutableSharedFlowExtra<SocketEvent.Signal>()
    val callEvents = callFlow.flow
    private val serverMissedCallFlow = MutableSharedFlowExtra<String>()
    /** Senders whose call the server stored as a missed-call envelope. */
    val serverMissedCallEvents = serverMissedCallFlow.flow
    private val peerOfflineFlow = MutableSharedFlowExtra<String>()
    /** Usernames the server reported unreachable for a call signal. */
    val peerOfflineEvents = peerOfflineFlow.flow

    private val _warnings = MutableSharedFlowExtra<String>()
    val warnings get() = _warnings.flow
    private val settingsPrefs = appContext.getSharedPreferences("tabut_chat_settings", android.content.Context.MODE_PRIVATE)

    /** Bumped whenever an avatar or group-photo key arrives or
     * changes, so photo composables reload and decrypt afresh. */
    private val _photoKeyVersion = MutableStateFlow(0)
    val photoKeyVersion: StateFlow<Int> = _photoKeyVersion.asStateFlow()
    private val avatarKeyRequested = mutableMapOf<String, Long>()
    private val groupPhotoKeyRequested = mutableMapOf<String, Long>()
    private val photoBitmapCache = java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>()
    private val photoBitmapFetchedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Decode off the main thread, downsampled: avatars show
     * at a few dozen dp, so a full-size bitmap only wastes
     * memory and frame time. */
    private suspend fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int = 256): android.graphics.Bitmap? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxDim && bounds.outHeight / (sample * 2) >= maxDim) sample *= 2
                val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            }.getOrNull()
        }

    private fun cachedPhoto(key: String): android.graphics.Bitmap? {
        val bitmap = photoBitmapCache[key] ?: return null
        val fetchedAt = photoBitmapFetchedAt[key] ?: 0L
        // Photos change rarely; a 15-minute TTL keeps a changed
        // photo from being stale for the whole session.
        return if (System.currentTimeMillis() - fetchedAt < 15 * 60 * 1000L) bitmap else null
    }

    private fun cachePhoto(key: String, bitmap: android.graphics.Bitmap) {
        photoBitmapCache[key] = bitmap
        photoBitmapFetchedAt[key] = System.currentTimeMillis()
    }

    /** Instant peek for the UI: whatever photo is already in
     * memory, shown on the first frame instead of flashing
     * the built-in avatar while a load runs (v3.16.2). */
    fun peekAvatarBitmap(username: String, kind: String?): android.graphics.Bitmap? {
        val key = if (kind == "group") "group-$username" else "avatar-${username.lowercase()}"
        photoBitmapCache[key]?.let { return it }
        // First frame after opening a screen: decode the
        // saved copy synchronously (a small WebP) so the
        // photo is there immediately, never flashing the
        // built-in avatar while an async load runs. The
        // full-size copy the viewer saved counts too: a DP
        // that opens full-screen must also show in the
        // circle outside (v4.2.2).
        for (candidate in listOf(key, key.replaceFirst("-", "-full-"))) {
            val file = photoDiskFile(candidate)
            if (!file.exists()) continue
            val bitmap = runCatching {
                android.graphics.BitmapFactory.decodeFile(file.absolutePath)
            }.getOrNull() ?: continue
            cachePhoto(key, bitmap)
            return bitmap
        }
        return null
    }

    // Photos also live on disk (app-private filesDir) so they
    // survive app restarts: opening Settings shows the saved
    // profile picture at once, with no fetch and no flash.
    // A background refresh once per session picks up changes.
    private val photoRefreshedThisSession = mutableSetOf<String>()

    private fun photoDiskFile(cacheKey: String): java.io.File {
        val dir = java.io.File(appContext.filesDir, "photo_cache").apply { mkdirs() }
        return java.io.File(dir, cacheKey.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".webp")
    }

    private fun savePhotoToDisk(cacheKey: String, plain: ByteArray) {
        runCatching { photoDiskFile(cacheKey).writeBytes(plain) }
    }

    private fun deletePhotoFromDisk(cacheKey: String) {
        runCatching { photoDiskFile(cacheKey).delete() }
    }

    /** Keep the avatar/group-photo disk cache bounded
     * (v4.3.0): oldest copies go first past 32 MB; they
     * re-fetch encrypted from the server when needed.
     * Chat media in filesDir/media is the user's own
     * permanent copy and is never pruned here. */
    private fun prunePhotoCache() {
        runCatching {
            val dir = java.io.File(appContext.filesDir, "photo_cache")
            val files = dir.listFiles()?.filter { it.isFile } ?: return
            var total = files.sumOf { it.length() }
            val cap = 32L * 1024L * 1024L
            if (total <= cap) return
            for (file in files.sortedBy { it.lastModified() }) {
                if (total <= cap) break
                total -= file.length()
                file.delete()
            }
        }
    }

    private val _disappearing = MutableStateFlow(loadDisappearingTimers())
    val disappearing: StateFlow<Map<String, Int>> = _disappearing.asStateFlow()

    // Screen protect: chatIds whose screen is protected on
    // BOTH sides (no screenshots or screen recording, photo
    // and video cannot be saved, copied or forwarded out).
    // Synced like the disappearing timer — 1:1 over an
    // encrypted SCREEN_PROTECT control, groups over the
    // group-encrypted control channel — with a timestamp so
    // the newest toggle wins on every phone.
    private val _screenProtect = MutableStateFlow(loadScreenProtectChats())
    val screenProtect: StateFlow<Set<String>> = _screenProtect.asStateFlow()

    fun isScreenProtected(chatId: String): Boolean = chatId in _screenProtect.value

    init {
        scope.launch { prunePhotoCache() }
        // Two sockets, one event stream: the legacy slot
        // (calls, FCM wake-ups, old clients) and this phone's
        // device slot (per-device envelopes). Both feed the
        // same handler; acks go back on the socket a frame
        // arrived on, because the server scopes stored-copy
        // deletion per slot.
        scope.launch { socket.events.collect { event -> handleSocketEvent(event) } }
        scope.launch { deviceSocket.events.collect { event -> handleSocketEvent(event) } }
        // Zero-storage retry: queued messages and pending media
        // only move when both sides are online, so keep trying
        // while the app runs (presence/connect also trigger).
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(20_000)
                val owner = _owner.value
                if (owner.isNotBlank()) {
                    // Only work when something is actually
                    // pending (v4.2.5): the old loop flushed
                    // and re-scanned every message in the DB
                    // every 20 seconds even with nothing to
                    // send. Discovery of pending media after
                    // a restart still happens on reconnect.
                    if (runCatching { dao.outboxCount(owner) }.getOrDefault(0) > 0) {
                        runCatching { flushOutbox() }
                    }
                    for (mid in pendingMedia.keys.toList()) attemptMediaRelay(mid)
                }
            }
        }
    }

    // One frame at a time across BOTH sockets: ratchet
    // messages must decrypt in arrival order. Two sockets
    // feeding the handler concurrently let a burst (the Go
    // phone reconnecting after being killed) decrypt out of
    // order, burn ratchet counters, and cascade into
    // "could not be decrypted" bubbles.
    private val socketEventMutex = Mutex()

    private suspend fun handleSocketEvent(event: SocketEvent) = socketEventMutex.withLock {
        runCatching {
            when (event) {
                SocketEvent.Connected -> {
                    sendPresenceWatch()
                    scope.launch { reconcileBuddiesWithServer() }
                    flushOutbox()
                    retryPendingMediaFromDb()
                    retryPendingDeletes()
                    // Expired messages go even if that chat is
                    // never opened, and a timer set while the
                    // peer could not be reached re-syncs now.
                    scope.launch {
                        pruneAllExpired()
                        resyncAllDisappearing()
                    }
                }
                is SocketEvent.Incoming -> receive(event.message)
                is SocketEvent.Ack -> {
                    // "sent" only means the server forwarded the
                    // frame to a socket it believed live. If that
                    // phone was backgrounded/killed, the frame
                    // can vanish with nobody holding a copy —
                    // the message was lost forever (v4.1.9).
                    // Visible messages stay in the outbox until
                    // the recipient's delivered receipt; the
                    // retry timer resends and the recipient
                    // deduplicates by id. Controls/sync copies
                    // (no receipt ever comes) drop as before.
                    sentOutboxIds.remove(event.id)
                    outboxSentAt[event.id] = System.currentTimeMillis()
                    val row = dao.outbox(_owner.value).firstOrNull { it.id == event.id }
                    val frame = row?.let { MessageCodec.decodeOutgoingOrNull(it.json) }
                    val visible = frame != null && !frame.sync && frame.kind in setOf(
                        MessageKind.TEXT, MessageKind.REQUEST, MessageKind.STICKER,
                        MessageKind.IMAGE, MessageKind.VIDEO, MessageKind.VOICE,
                        MessageKind.DOCUMENT, MessageKind.DRAWING, MessageKind.CONTACT,
                    )
                    if (!visible) {
                        dao.removeOutbox(event.id)
                        outboxSentAt.remove(event.id)
                    }
                    val logical = event.id.substringBefore('~')
                    // Media stays PENDING until the file itself
                    // is acked, so a restart rebuilds the relay.
                    if (!pendingMedia.containsKey(logical)) {
                        updateMessage(logical, DeliveryStatus.SENT)
                    }
                }
                is SocketEvent.Queued -> {
                    // Zero-storage: recipient offline, server
                    // kept nothing. Keep the outbox row; the
                    // retry timer / presence / reconnect will
                    // send it again. Status stays PENDING.
                    sentOutboxIds.remove(event.id)
                }
                is SocketEvent.MediaStart -> onIncomingMediaStart(event)
                is SocketEvent.MediaChunk -> onIncomingMediaChunk(event.bytes)
                is SocketEvent.MediaEnd -> onIncomingMediaEnd(event.mid)
                is SocketEvent.MediaStarted -> mediaStartWaiters[event.mid]?.complete(true)
                is SocketEvent.MediaPending -> mediaStartWaiters[event.mid]?.complete(false)
                is SocketEvent.MediaEnded -> Unit
                is SocketEvent.MediaError -> mediaStartWaiters[event.mid]?.complete(false)
                is SocketEvent.MediaAck -> onMediaAck(event.mid, event.by)
                is SocketEvent.MediaNack -> scope.launch { kotlinx.coroutines.delay(10_000); attemptMediaRelay(event.mid) }
                is SocketEvent.Receipt -> {
                    // The recipient really has it: the outbox
                    // copy (all device variants) can finally go.
                    val logical = event.id.substringBefore('~')
                    for (row in dao.outbox(_owner.value)) {
                        if (row.id == logical || row.id.startsWith("$logical~")) {
                            dao.removeOutbox(row.id)
                            sentOutboxIds.remove(row.id)
                            outboxSentAt.remove(row.id)
                        }
                    }
                    updateMessage(logical, event.status)
                }
                is SocketEvent.Typing -> {
                    // Each fresh typing frame restarts the
                    // expiry, so a steady typist never
                    // flickers off between frames.
                    _typingFrom.value = _typingFrom.value + event.from
                    typingJobs.remove(event.from)?.cancel()
                    typingJobs[event.from] = scope.launch {
                        kotlinx.coroutines.delay(3_500)
                        _typingFrom.value = _typingFrom.value - event.from
                        typingJobs.remove(event.from)
                    }
                }
                is SocketEvent.Presence -> {
                    _presence.value = _presence.value + (event.username to event.online)
                    if (event.online) {
                        scope.launch { flushOutbox() }
                        retryPendingMediaFromDb()
                    }
                    event.lastSeenAt?.takeIf { it > 0 }?.let {
                        _lastSeen.value = _lastSeen.value + (event.username to it)
                    }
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
                is SocketEvent.DeviceRefused -> {
                    // The server no longer knows this phone's
                    // device (unlinked or server reset):
                    // re-register it, then reconnect the
                    // device socket.
                    scope.launch {
                        if (e2ee.ensurePhoneDevice(force = true)) {
                            val token = activeToken
                            val owner = _owner.value
                            val deviceId = e2ee.ownDeviceId()
                            if (token != null && owner.isNotBlank() && deviceId != null) {
                                deviceSocket.connect(token, owner, deviceId)
                            }
                        }
                    }
                }
                SocketEvent.Disconnected -> sentOutboxIds.clear()
                else -> Unit
            }
        }
    }

    /** The socket a frame's ack must return on. */
    private fun ackSocket(message: IncomingMessage): TabutSocket =
        if (message.viaDevice) deviceSocket else socket

    fun ownDeviceId(): String? = e2ee.ownDeviceId()

    /** The app came back on screen: whatever arrived in the
     * still-open chat while minimized is being read now, so
     * clear its badge and notification and send the seen
     * receipts. */
    fun onAppForeground() {
        val open = currentOpenChatId ?: return
        scope.launch { runCatching { markChatRead(open) } }
    }

    /** Re-reads device lists after linking or unlinking, so
     * the next send seals for the current set of devices. */
    suspend fun refreshDevices() {
        e2ee.invalidateDeviceCaches()
        runCatching { e2ee.ownDevices(force = true) }
    }

    fun bindSession(session: Session?) {
        _owner.value = session?.username.orEmpty()
    }

    fun pinned(chatId: String): List<ChatMessage> = localStore.pinned(chatId)
    fun togglePin(chatId: String, message: ChatMessage): Boolean = localStore.togglePin(chatId, message)
    suspend fun allMessages(): List<ChatMessage> = dao.observeContacts(_owner.value).first().flatMap { contact -> dao.observeMessages(_owner.value, contact.chatId).first().mapNotNull { MessageCodec.decodeOrNull(it.json) } }

    /** True when this chat has unread messages — the FCM
     * wake-up uses it to tell a real message push from a
     * control-envelope push. */
    suspend fun hasUnread(chatId: String): Boolean =
        dao.contact(_owner.value, chatId)?.let { it.unread > 0 && !it.hidden && !it.muted } ?: false

    /** Newest readable incoming message in a chat — the FCM
     * fallback shows its real text instead of a generic
     * "New message" whenever the sync already landed. */
    suspend fun latestIncomingMessage(chatId: String): ChatMessage? =
        dao.observeMessages(_owner.value, chatId).first()
            .mapNotNull { MessageCodec.decodeOrNull(it.json) }
            .filter { !it.mine && !it.decryptFailed && it.kind != MessageKind.SYSTEM }
            .maxByOrNull { it.timestamp }

    fun contacts(): Flow<List<Contact>> {
        val current = _owner.value
        return dao.observeContacts(current).map { rows -> rows.map { it.toContact() } }
    }

    fun messages(chatId: String): Flow<List<ChatMessage>> {
        val current = _owner.value
        return dao.observeMessages(current, chatId)
            .map { rows -> rows.mapNotNull { MessageCodec.decodeOrNull(it.json) } }
    }

    /** Latest [limit] messages of a chat, chronological
     * (v4.2.6). The chat screen grows the window as the
     * user scrolls up, so opening a long chat only decodes
     * its newest messages. */
    fun messagesWindow(chatId: String, limit: Int): Flow<List<ChatMessage>> {
        val current = _owner.value
        return dao.observeMessagesWindow(current, chatId, limit)
            .map { rows -> rows.asReversed().mapNotNull { MessageCodec.decodeOrNull(it.json) } }
    }

    /** Window size that reaches [messageId] (a pinned or
     * quoted message older than the loaded window), or
     * null when the message is not in this chat. */
    suspend fun windowLimitForMessage(chatId: String, messageId: String, currentLimit: Int): Int? {
        val owner = _owner.value
        val row = dao.message(owner, messageId) ?: return null
        if (row.chatId != chatId) return null
        val newer = dao.countMessagesAfter(owner, chatId, row.updatedAt)
        return maxOf(currentLimit, newer + 120)
    }

    /** One chat's contact only — the chat screen used to collect
     * every contact just to watch this one row. */
    fun contactFlow(chatId: String): Flow<Contact?> {
        val current = _owner.value
        return dao.observeContact(current, chatId).map { it?.toContact() }
    }

    suspend fun contact(chatId: String): Contact? =
        dao.contact(_owner.value, chatId)?.toContact()

    suspend fun sendText(to: String, text: String, chatId: String = "live-$to", reply: ChatMessage? = null): ChatMessage =
        sendTextInternal(to, text, chatId, reply, false)

    suspend fun sendSticker(to: String, chatId: String, reference: String, reply: ChatMessage? = null): ChatMessage =
        sendTextInternal(to, reference, chatId, reply, true)

    /** A phone contact as a card message. The card JSON is
     * the message text, so it encrypts like any text. */
    suspend fun sendContact(to: String, chatId: String, name: String, phones: List<String>, reply: ChatMessage? = null): ChatMessage =
        sendTextInternal(
            to,
            com.example.app.data.model.buildContactCard(name, phones),
            chatId,
            reply,
            sticker = false,
            contactCard = true,
            previewOverride = "👤 $name",
        )

    /** Encrypt, refreshing the peer's key once on failure. Null
     * means "cannot encrypt" — callers must not send plaintext. */
    private suspend fun encryptTextWithRetry(to: String, text: String, replyTo: String? = null): com.example.app.data.remote.EncryptedText? {
        e2ee.encryptFor(to, text, replyTo)?.let { return it }
        e2ee.warmPeerKey(to)
        return e2ee.encryptFor(to, text, replyTo)
    }

    // ---- Multi-device send frames (server 1.5.0) -------------------------
    // One logical message becomes one frame per recipient
    // device, each sealed for that device alone, plus a sync
    // copy for each of my own other devices. Frame ids are
    // "<logicalId>~<slot>" so acks and receipts map back to
    // the stored message without extra bookkeeping; the
    // legacy frame keeps the bare logical id, exactly as
    // before multi-device. A peer with no registered devices
    // (an old phone) gets the legacy frame only.

    private fun frameId(logicalId: String, slot: String, salt: String): String =
        if (salt.isEmpty()) "$logicalId~$slot" else "$logicalId~r$salt~$slot"

    private suspend fun buildTextFrames(
        to: String,
        logicalId: String,
        kind: MessageKind,
        plaintext: String,
        replyPreview: String?,
        replySender: String?,
        replyMine: Boolean,
        replyKind: String?,
        replyId: String?,
        includeSync: Boolean,
        syncKindWire: String = kind.wire,
        salt: String = "",
    ): List<OutgoingMessage>? {
        val devices = runCatching { e2ee.peerDevices(to) }.getOrDefault(emptyList())
        val frames = mutableListOf<OutgoingMessage>()
        if (devices.isNotEmpty() && e2ee.ownDeviceReady()) {
            for (device in devices) {
                val cipher = e2ee.encryptForDeviceWithRecovery(to, device.deviceId, plaintext, replyPreview)
                    ?: continue
                frames += OutgoingMessage(
                    id = frameId(logicalId, device.deviceId, salt),
                    to = to,
                    text = cipher.text,
                    kind = kind,
                    replyTo = cipher.replyTo,
                    replySender = replySender,
                    replyMine = replyMine,
                    replyKind = replyKind,
                    replyId = replyId,
                    toDevice = device.deviceId,
                    logicalId = logicalId,
                )
            }
            // Every device failed to encrypt: send nothing
            // rather than letting plaintext replace E2EE.
            if (frames.isEmpty()) return null
        } else {
            val cipher = encryptTextWithRetry(to, plaintext, replyPreview) ?: return null
            frames += OutgoingMessage(
                id = if (salt.isEmpty()) logicalId else frameId(logicalId, "l", salt),
                to = to,
                text = cipher.text,
                kind = kind,
                replyTo = cipher.replyTo,
                replySender = replySender,
                replyMine = replyMine,
                replyKind = replyKind,
                replyId = replyId,
                logicalId = logicalId,
            )
        }
        if (includeSync) {
            frames += buildSyncFrames(to, logicalId, syncKindWire, plaintext, null, null, null, salt)
        }
        return frames
    }

    private suspend fun buildMediaFrames(
        to: String,
        logicalId: String,
        kind: MessageKind,
        mediaId: String,
        material: String,
        salt: String = "",
    ): List<OutgoingMessage>? {
        val devices = runCatching { e2ee.peerDevices(to) }.getOrDefault(emptyList())
        val frames = mutableListOf<OutgoingMessage>()
        if (devices.isNotEmpty() && e2ee.ownDeviceReady()) {
            for (device in devices) {
                val wrapped = e2ee.encryptForDeviceWithRecovery(to, device.deviceId, material)
                    ?: continue
                frames += OutgoingMessage(
                    id = frameId(logicalId, device.deviceId, salt),
                    to = to,
                    text = "",
                    kind = kind,
                    mediaId = mediaId,
                    mediaKind = kind.wire,
                    mediaKeyWire = wrapped.text,
                    toDevice = device.deviceId,
                    logicalId = logicalId,
                )
            }
            if (frames.isEmpty()) return null
        } else {
            val wrapped = encryptTextWithRetry(to, material) ?: return null
            frames += OutgoingMessage(
                id = if (salt.isEmpty()) logicalId else frameId(logicalId, "l", salt),
                to = to,
                text = "",
                kind = kind,
                mediaId = mediaId,
                mediaKind = kind.wire,
                mediaKeyWire = wrapped.text,
                logicalId = logicalId,
            )
        }
        frames += buildSyncFrames(to, logicalId, kind.wire, "", mediaId, kind.wire, material, salt)
        return frames
    }

    /** Sync copies of my own sent message for my other
     * devices (the web), each sealed for that device and
     * flagged sync so it files as sent, never incoming.
     * Best effort: a device that cannot be sealed for
     * simply misses this copy. */
    private suspend fun buildSyncFrames(
        toPeer: String,
        logicalId: String,
        kindWire: String,
        text: String,
        mediaId: String?,
        mediaKind: String?,
        material: String?,
        salt: String,
    ): List<OutgoingMessage> {
        if (!e2ee.ownDeviceReady()) return emptyList()
        val owner = _owner.value
        if (owner.isBlank()) return emptyList()
        val mine = e2ee.ownDeviceId()
        val frames = mutableListOf<OutgoingMessage>()
        for (device in runCatching { e2ee.ownDevices() }.getOrDefault(emptyList())) {
            if (!device.approved || device.deviceId == mine) continue
            val payload = e2ee.syncPayload(toPeer, kindWire, text, logicalId, mediaId, mediaKind, material)
            val wire = e2ee.encryptForDeviceWithRecovery(owner, device.deviceId, payload) ?: continue
            frames += OutgoingMessage(
                id = frameId(logicalId, "s~" + device.deviceId, salt),
                to = owner,
                text = wire.text,
                kind = MessageKind.TEXT,
                toDevice = device.deviceId,
                sync = true,
                logicalId = logicalId,
            )
        }
        return frames
    }

    private suspend fun sendTextInternal(
        to: String,
        text: String,
        chatId: String,
        reply: ChatMessage?,
        sticker: Boolean,
        contactCard: Boolean = false,
        previewOverride: String? = null,
    ): ChatMessage {
        val clean = text.trim()
        require(clean.isNotEmpty()) { "Message cannot be empty." }
        val existing = dao.contact(_owner.value, chatId)?.toContact()
        // A stale contact is an old-server buddy whose
        // account does not exist on this server: refuse
        // plainly instead of queueing a message that can
        // never be delivered. The composer hides itself
        // for stale chats; this guards every other path.
        if (existing?.kind == "stale") {
            throw IllegalStateException("This account is not on this server yet.")
        }
        val localOnly = chatId == "note-self"
        val isRequest = !localOnly && (existing == null || existing.kind == "outgoing")
        if (chatId.startsWith("group-")) {
            return sendGroupText(chatId.removePrefix("group-"), existing, clean, reply, sticker, contactCard, previewOverride)
        }
        val kind = if (isRequest) MessageKind.REQUEST else if (contactCard) MessageKind.CONTACT else if (sticker) MessageKind.STICKER else MessageKind.TEXT
        val localKind = if (contactCard) MessageKind.CONTACT else if (sticker) MessageKind.STICKER else MessageKind.TEXT
        val listPreview = previewOverride ?: clean
        // Every message that leaves this phone is encrypted —
        // including the first request to a new contact. If
        // encryption is not possible the message is kept on this
        // phone only instead of going out readable.
        // The quote travels as the quoted message's preview,
        // not its raw text: a caption-less photo's text is
        // empty (and an empty quote never survives
        // encryption), a sticker's text is its raw reference
        // and a contact card's text is its JSON — the
        // preview is the readable label for all of them.
        val logicalId = UUID.randomUUID().toString()
        // Optimistic bubble (v3.14.6): store the message and
        // update the chat list BEFORE encrypting, so it
        // appears the instant Send is tapped. Encryption and
        // the network finish behind it; if encryption turns
        // out impossible the same bubble is marked local-only
        // below instead of vanishing.
        val autoAcceptEarly = existing?.kind == "request"
        if (!localOnly) {
            putMessage(
                ChatMessage(
                    id = logicalId,
                    chatId = chatId,
                    text = clean,
                    mine = true,
                    kind = localKind,
                    status = DeliveryStatus.PENDING,
                    replyTo = reply?.preview,
                    replySender = if (reply == null) null else if (reply.mine) _owner.value else to,
                    replyMine = reply?.mine ?: false,
                    replyKind = reply?.kind?.wire,
                    replyId = reply?.id,
                    encrypted = true,
                ),
            )
            putContact(
                existing?.copy(
                    kind = when {
                        isRequest -> "outgoing"
                        autoAcceptEarly -> "chat"
                        else -> existing.kind
                    },
                    lastMessage = listPreview,
                    lastTime = System.currentTimeMillis(),
                ) ?: Contact(
                    owner = _owner.value,
                    chatId = chatId,
                    username = to,
                    name = to,
                    kind = "outgoing",
                    lastMessage = listPreview,
                    lastTime = System.currentTimeMillis(),
                ),
            )
        }
        val frames = if (!localOnly) buildTextFrames(
            to = to,
            logicalId = logicalId,
            kind = kind,
            plaintext = clean,
            replyPreview = reply?.preview,
            replySender = if (reply == null) null else if (reply.mine) _owner.value else to,
            replyMine = reply?.mine ?: false,
            replyKind = reply?.kind?.wire,
            replyId = reply?.id,
            includeSync = localKind in setOf(MessageKind.TEXT, MessageKind.STICKER, MessageKind.CONTACT),
            syncKindWire = localKind.wire,
        ) else null
        if (!localOnly && frames == null) {
            val blocked = ChatMessage(
                id = logicalId,
                chatId = chatId,
                text = clean,
                mine = true,
                kind = localKind,
                status = DeliveryStatus.PENDING,
                replyTo = reply?.preview,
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
                lastMessage = listPreview,
                lastTime = blocked.timestamp,
            ) ?: Contact(
                owner = _owner.value,
                chatId = chatId,
                username = to,
                name = to,
                kind = "outgoing",
                lastMessage = listPreview,
                lastTime = blocked.timestamp,
            )
            putContact(contact)
            _warnings.tryEmit("This message could not be encrypted, so it was not sent. Check your connection and try again.")
            return blocked
        }
        val local = ChatMessage(
            id = logicalId,
            chatId = chatId,
            text = clean,
            mine = true,
            kind = localKind,
            status = DeliveryStatus.PENDING,
            replyTo = reply?.preview,
            replySender = if (reply == null) null else if (reply.mine) _owner.value else to,
            replyMine = reply?.mine ?: false,
            replyKind = reply?.kind?.wire,
            replyId = reply?.id,
            encrypted = frames != null,
        )
        if (localOnly) {
            putMessage(local.copy(status = DeliveryStatus.READ, localOnly = true))
            return local.copy(status = DeliveryStatus.READ, localOnly = true)
        }
        putMessage(local)
        frames.orEmpty().forEach { frame ->
            dao.enqueue(OutboxEntity(frame.id, _owner.value, MessageCodec.encodeOutgoing(frame), System.currentTimeMillis()))
        }
        // Replying to someone who asked me is an acceptance:
        // promote my side to a chat and tell theirs, so the
        // request does not sit in Buddies → Request forever
        // after we are already talking.
        val autoAccept = existing?.kind == "request"
        val contact = existing?.copy(
            kind = when {
                isRequest -> "outgoing"
                autoAccept -> "chat"
                else -> existing.kind
            },
            lastMessage = listPreview,
            lastTime = local.timestamp,
        ) ?: Contact(
            owner = _owner.value,
            chatId = chatId,
            username = to,
            name = to,
            kind = "outgoing",
            lastMessage = listPreview,
            lastTime = local.timestamp,
        )
        putContact(contact)
        // The socket write + stranded recovery must not hold
        // up the send path (v3.14.6 smoothness).
        scope.launch { flushOutbox() }
        if (autoAccept) {
            sendControl(
                to,
                MessageKind.REACT,
                JSONObject().put("tabut_control", "buddy_accepted").toString(),
                encrypt = true,
                notify = false,
            )
            sendAvatarKeyTo(to)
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
        // Same stale guard as sendTextInternal: no media
        // queueing to an account that is not on this server.
        if (dao.contact(_owner.value, chatId)?.toContact()?.kind == "stale") {
            throw IllegalStateException("This account is not on this server yet.")
        }
        val token = currentTokenOrThrow()
        val id = UUID.randomUUID().toString()
        // Convert before anything else: photos and drawings
        // become WebP, videos become lightweight MP4. The
        // converted bytes are what get encrypted and uploaded.
        var effBytes = bytes
        var effName = fileName
        when (kind) {
            MessageKind.IMAGE, MessageKind.DRAWING -> {
                if (com.example.app.data.media.MediaConverter.isGif(bytes)) {
                    // GIFs keep their original bytes and get a
                    // .gif name even when the source name (e.g.
                    // a clipboard paste) carries no extension.
                    if (!effName.lowercase().endsWith(".gif")) {
                        effName = fileName.substringBeforeLast('.', fileName) + ".gif"
                    }
                } else if (com.example.app.data.media.MediaConverter.isAnimatedWebP(bytes)) {
                    if (!effName.lowercase().endsWith(".webp")) {
                        effName = fileName.substringBeforeLast('.', fileName) + ".webp"
                    }
                } else {
                    effBytes = com.example.app.data.media.MediaConverter.imageToWebP(bytes)
                    if (com.example.app.data.media.MediaConverter.isWebP(effBytes)) {
                        effName = fileName.substringBeforeLast('.', fileName) + ".webp"
                    }
                }
            }
            MessageKind.VIDEO -> {
                val converted = com.example.app.data.media.MediaConverter.videoToMp4(appContext, bytes)
                if (converted != null) {
                    effBytes = converted
                    effName = fileName.substringBeforeLast('.', fileName) + ".mp4"
                } else if (!com.example.app.data.media.MediaConverter.isMp4(bytes)) {
                    _warnings.tryEmit("This video could not be converted to MP4, so it was not sent.")
                    val dir = mediaDir()
                    val localFile = java.io.File(dir, "$id.${fileName.substringAfterLast('.', "bin").take(8)}")
                    localFile.writeBytes(bytes)
                    val blocked = ChatMessage(
                        id = id, chatId = chatId, text = "", mine = true, kind = kind,
                        status = DeliveryStatus.PENDING, mediaKind = kind.wire, fileName = effName,
                        mediaPath = localFile.absolutePath, encrypted = false, localOnly = true,
                        durationSec = durationSec, waveform = waveform,
                    )
                    putMessage(blocked)
                    touchContact(to, chatId, blocked.preview)
                    return blocked
                }
            }
            else -> Unit
        }
        // The server caps uploads (image 16 MB, everything
        // else 100 MB). Say so plainly here instead of
        // letting the upload fail with a server error.
        val sizeLimit = if (kind == MessageKind.IMAGE || kind == MessageKind.DRAWING || kind == MessageKind.VOICE) 16L * 1024 * 1024 else 100L * 1024 * 1024
        if (effBytes.size >= sizeLimit) {
            val dir = mediaDir()
            val extension = effName.substringAfterLast('.', "bin").take(8)
            val localFile = java.io.File(dir, "$id.$extension")
            localFile.writeBytes(effBytes)
            val blocked = ChatMessage(
                id = id, chatId = chatId, text = "", mine = true, kind = kind,
                status = DeliveryStatus.PENDING, mediaKind = kind.wire, fileName = effName,
                mediaPath = localFile.absolutePath, encrypted = false, localOnly = true,
                durationSec = durationSec, waveform = waveform,
            )
            putMessage(blocked)
            touchContact(to, chatId, blocked.preview)
            _warnings.tryEmit("This file is larger than ${sizeLimit / (1024 * 1024)} MB, so it was not sent.")
            return blocked
        }
        // Idea (note to self): everything other inboxes can
        // send works here too, saved on this phone only —
        // no upload, no relay, nothing leaves the device.
        if (chatId == "note-self") {
            val dir = mediaDir()
            val extension = effName.substringAfterLast('.', "bin").take(8)
            val localFile = java.io.File(dir, "$id.$extension")
            localFile.writeBytes(effBytes)
            val local = ChatMessage(
                id = id, chatId = chatId, text = "", mine = true, kind = kind,
                status = DeliveryStatus.READ, mediaKind = kind.wire, fileName = effName,
                mediaPath = localFile.absolutePath, encrypted = false, localOnly = true,
                durationSec = durationSec, waveform = waveform,
            )
            putMessage(local)
            onProgress(100)
            return local
        }
        // File name, voice length and waveform ride inside the
        // wrapped key material — they are never sent readable.
        val material = e2ee.generateMediaKeyMaterial(effName, durationSec, waveform)
        val groupContact = if (chatId.startsWith("group-")) dao.contact(_owner.value, chatId)?.toContact() else null
        val groupMembers = groupContact?.let { freshGroupMembers(chatId.removePrefix("group-"), it) }.orEmpty()
        if (groupContact != null) {
            groupMembers.forEach { e2ee.warmPeerKey(it) }
        } else {
            e2ee.warmPeerKey(to)
        }
        // Seal the key material per recipient device before
        // uploading anything: if no device can be sealed
        // for, the file never leaves this phone. The frames
        // are built with a placeholder media id and stamped
        // with the real one after the upload.
        val preFrames = if (groupContact != null) null else buildMediaFrames(to, id, kind, "", material)
        // WithSelf (v3.14.4): my own web device gets an entry
        // too, so group media sent from this phone shows on
        // desktop instead of "Couldn't decrypt this media".
        val (groupCipher, groupBlockedBy) = if (groupContact != null) {
            e2ee.encryptGroupWithSelf(groupMembers, _owner.value, "", material)
        } else null to null
        val encrypted = preFrames != null || groupCipher != null
        if (!encrypted) {
            // Fail closed: media is never uploaded readable.
            val dir = mediaDir()
            val extension = effName.substringAfterLast('.', "bin").take(8)
            val localFile = java.io.File(dir, "$id.$extension")
            localFile.writeBytes(effBytes)
            val blocked = ChatMessage(
                id = id,
                chatId = chatId,
                text = "",
                mine = true,
                kind = kind,
                status = DeliveryStatus.PENDING,
                mediaKind = kind.wire,
                fileName = effName,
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
            _warnings.tryEmit(
                if (groupBlockedBy != null) "Could not encrypt for @$groupBlockedBy — ask them to open Tabut once, then try again. File not sent."
                else "This file could not be encrypted, so it was not sent. Check your connection and try again.",
            )
            return blocked
        }
        // Zero-storage (v4.0.8): the file is NOT uploaded.
        // It stays on this phone, streams live to each target
        // as ciphertext, and the message stays PENDING until
        // every target acks that it saved the file locally.
        // media_id in the envelope is the relay mid (= id).
        val mediaId = id
        val dir = mediaDir()
        val extension = effName.substringAfterLast('.', "bin").take(8)
        val localFile = java.io.File(dir, "$id.$extension")
        localFile.writeBytes(effBytes)
        if (groupContact != null) {
            val local = ChatMessage(
                id = id,
                chatId = chatId,
                text = "",
                mine = true,
                kind = kind,
                status = DeliveryStatus.PENDING,
                mediaId = mediaId,
                mediaKind = kind.wire,
                fileName = effName,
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
                    mid = id,
                )
            }.isSuccess
            if (!sent) {
                _warnings.tryEmit("Group is unreachable right now — the file will go when you are back online.")
            }
            putContact(groupContact.copy(lastMessage = local.preview, lastTime = local.timestamp))
            registerPendingMedia(
                PendingMedia(
                    mid = id,
                    chatId = chatId,
                    kindWire = relayKindWire(kind),
                    material = material,
                    localPath = localFile.absolutePath,
                    targets = groupMembers.map { MediaTarget(it) }.toMutableSet(),
                )
            )
            onProgress(100)
            return local
        }
        val frames = preFrames.orEmpty().filter { !it.sync }.map { it.copy(mediaId = mediaId) } +
            buildSyncFrames(to, id, kind.wire, "", mediaId, kind.wire, material, "")
        val local = ChatMessage(
            id = id,
            chatId = chatId,
            text = "",
            mine = true,
            kind = kind,
            mediaId = mediaId,
            mediaKind = kind.wire,
            fileName = effName,
            mediaPath = localFile.absolutePath,
            mediaKey = material,
            encrypted = true,
            durationSec = durationSec,
            waveform = waveform,
        )
        putMessage(local)
        frames.forEach { frame ->
            dao.enqueue(OutboxEntity(frame.id, _owner.value, MessageCodec.encodeOutgoing(frame), System.currentTimeMillis()))
        }
        touchContact(to, chatId, local.preview)
        flushOutbox()
        registerPendingMedia(
            PendingMedia(
                mid = id,
                chatId = chatId,
                kindWire = relayKindWire(kind),
                material = material,
                localPath = localFile.absolutePath,
                targets = mutableSetOf(MediaTarget(to)),
            )
        )
        onProgress(100)
        return local
    }

    suspend fun refreshGroups() {
        val token = activeToken ?: return
        val owner = _owner.value
        if (owner.isBlank()) return
        val data = try {
            api.myGroups(token)
        } catch (e: ApiException) {
            if (e.statusCode == 401) onSessionRejected?.invoke()
            return
        } catch (_: Exception) {
            return
        }
        val groups = data.optJSONArray("groups") ?: return
        val serverGroupIds = mutableSetOf<String>()
        for (i in 0 until groups.length()) {
            val json = groups.optJSONObject(i) ?: continue
            val groupId = json.optString("group_id").takeIf { it.isNotBlank() } ?: continue
            serverGroupIds += groupId
            upsertGroup(owner, groupId, json)
        }
        // Same stale rule as buddies (v4.0.9): a local group
        // the server does not return (e.g. from the old
        // server) leaves the Group list; history stays.
        // upsertGroup restores kind "group" if it reappears.
        dao.observeContacts(owner).first()
            .filter { it.kind == "group" && it.chatId.startsWith("group-") }
            .forEach { row ->
                if (row.chatId.removePrefix("group-") !in serverGroupIds) {
                    putContact(row.toContact().copy(kind = "stale", unread = 0))
                }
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
        // WebP first, then encrypted (TPE1): the server stores
        // only ciphertext; members get the key over the
        // group-encrypted control channel.
        // The server caps photos at 512 KB; step down until the
        // WebP (plus tiny TPE1 overhead) fits under it.
        var webp = com.example.app.data.media.MediaConverter.imageToWebP(bytes, maxDim = 1024, quality = 85)
        if (webp.size > 480_000) webp = com.example.app.data.media.MediaConverter.imageToWebP(bytes, maxDim = 768, quality = 70)
        if (webp.size > 480_000) webp = com.example.app.data.media.MediaConverter.imageToWebP(bytes, maxDim = 512, quality = 55)
        val material = e2ee.generateMediaKeyMaterial()
        val cipher = "TPE1".toByteArray(Charsets.US_ASCII) + e2ee.encryptMediaBytes(webp, material)
        api.uploadGroupPhoto(token, groupId, cipher, "application/octet-stream")
        val version = System.currentTimeMillis()
        storePhotoKey("group_photo_key_$groupId", material, version)
        savePhotoToDisk("group-$groupId", webp)
        savePhotoToDisk("group-full-$groupId", webp)
        decodeSampledBitmap(webp)?.let { cachePhoto("group-$groupId", it) }
        synchronized(photoRefreshedThisSession) {
            photoRefreshedThisSession.remove("group-$groupId")
            photoRefreshedThisSession.remove("group-full-$groupId")
        }
        _photoKeyVersion.value++
        sendGroupControl(
            groupId,
            JSONObject().put("tabut_control", "group_photo_key").put("material", material).put("version", version),
            notify = false,
        )
        return groupDetails(groupId)
    }

    suspend fun deleteGroupPhoto(groupId: String): GroupDetails {
        val token = currentTokenOrThrow()
        api.deleteGroupPhoto(token, groupId)
        e2ee.removeSecure("group_photo_key_$groupId")
        photoBitmapCache.remove("group-$groupId")
        photoBitmapCache.remove("group-full-$groupId")
        deletePhotoFromDisk("group-$groupId")
        deletePhotoFromDisk("group-full-$groupId")
        _photoKeyVersion.value++
        return groupDetails(groupId)
    }

    // ---- Encrypted photos (profile + group) --------------------
    // Photos are converted to WebP, encrypted with a fresh key
    // and uploaded as TPE1 ciphertext. Keys travel only over
    // the existing end-to-end encrypted control channels, so
    // the server never sees a readable photo or key.

    private fun storePhotoKey(secureKey: String, material: String, version: Long) {
        val existing = e2ee.getSecure(secureKey)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (existing != null && existing.optLong("version", 0L) > version) return
        e2ee.putSecure(secureKey, JSONObject().put("material", material).put("version", version).toString())
    }

    private fun photoKey(secureKey: String): Pair<String, Long>? {
        val raw = e2ee.getSecure(secureKey) ?: return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val material = json.optString("material").takeIf { it.isNotBlank() } ?: return null
        return material to json.optLong("version", 0L)
    }

    /** Uploads my profile photo encrypted and shares its key
     * with every buddy. Returns the WebP bytes for local use. */
    suspend fun uploadMyAvatar(bitmap: android.graphics.Bitmap): ByteArray {
        val token = currentTokenOrThrow()
        var webp = com.example.app.data.media.MediaConverter.bitmapToWebP(bitmap, quality = 85)
        if (webp.size > 480_000) webp = com.example.app.data.media.MediaConverter.bitmapToWebP(bitmap, quality = 65)
        if (webp.size > 480_000) webp = com.example.app.data.media.MediaConverter.bitmapToWebP(bitmap, quality = 45)
        val material = e2ee.generateMediaKeyMaterial()
        val cipher = "TPE1".toByteArray(Charsets.US_ASCII) + e2ee.encryptMediaBytes(webp, material)
        api.uploadAvatar(token, cipher, "application/octet-stream")
        val version = System.currentTimeMillis()
        storePhotoKey("my_avatar_key", material, version)
        savePhotoToDisk("avatar-${_owner.value.lowercase()}", webp)
        savePhotoToDisk("avatar-full-${_owner.value.lowercase()}", webp)
        cachePhoto("avatar-${_owner.value.lowercase()}", bitmap)
        synchronized(photoRefreshedThisSession) {
            photoRefreshedThisSession.remove("avatar-${_owner.value.lowercase()}")
            photoRefreshedThisSession.remove("avatar-full-${_owner.value.lowercase()}")
        }
        _photoKeyVersion.value++
        val buddies = contacts().first()
            .filter { it.kind == "chat" && it.username.isNotBlank() }
        buddies.forEach { sendAvatarKeyTo(it.username) }
        return webp
    }

    suspend fun deleteMyAvatar() {
        val token = currentTokenOrThrow()
        api.deleteAvatar(token)
        e2ee.removeSecure("my_avatar_key")
        deletePhotoFromDisk("avatar-${_owner.value.lowercase()}")
        deletePhotoFromDisk("avatar-full-${_owner.value.lowercase()}")
        photoBitmapCache.remove("avatar-${_owner.value.lowercase()}")
        photoBitmapCache.remove("avatar-full-${_owner.value.lowercase()}")
        _photoKeyVersion.value++
    }

    private suspend fun sendAvatarKeyTo(username: String) {
        val key = photoKey("my_avatar_key") ?: return
        val payload = JSONObject()
            .put("tabut_control", "avatar_key")
            .put("material", key.first)
            .put("version", key.second)
        sendControl(username.lowercase(), MessageKind.REACT, payload.toString(), encrypt = true, notify = false)
    }

    private suspend fun requestAvatarKey(username: String) {
        val user = username.lowercase()
        if (user.isBlank() || user == _owner.value.lowercase()) return
        synchronized(avatarKeyRequested) {
            val now = System.currentTimeMillis()
            if (now - (avatarKeyRequested[user] ?: 0L) < 60_000L) return
            avatarKeyRequested[user] = now
        }
        val payload = JSONObject().put("tabut_control", "avatar_key_request")
        sendControl(user, MessageKind.REACT, payload.toString(), encrypt = true, notify = false)
    }

    private suspend fun requestGroupPhotoKey(groupId: String) {
        synchronized(groupPhotoKeyRequested) {
            val now = System.currentTimeMillis()
            if (now - (groupPhotoKeyRequested[groupId] ?: 0L) < 60_000L) return
            groupPhotoKeyRequested[groupId] = now
        }
        sendGroupControl(groupId, JSONObject().put("tabut_control", "group_photo_key_request"), notify = false)
    }

    /** Once per session, quietly re-fetch an avatar behind
     * the saved copy so a changed photo lands in the local
     * cache without ever blocking or flashing the UI. */
    private fun refreshAvatarInBackground(user: String, cacheKey: String) {
        synchronized(photoRefreshedThisSession) {
            if (!photoRefreshedThisSession.add(cacheKey)) return
        }
        scope.launch {
            val token = activeToken
            val bytes = if (token == null) null else runCatching {
                api.authenticatedBytes(token, "/users/${android.net.Uri.encode(user)}/avatar")
            }.getOrNull()
            val plain = bytes?.let {
                decryptPhotoBytes(it, "avatar_key_$user", mine = user == _owner.value.lowercase())
            }
            if (plain == null) {
                // Nothing landed (offline, key not here yet):
                // let a later load try the refresh again
                // instead of keeping the stale copy all
                // session (v4.2.2).
                synchronized(photoRefreshedThisSession) { photoRefreshedThisSession.remove(cacheKey) }
                if (bytes != null && isTpe1(bytes)) requestAvatarKey(user)
                return@launch
            }
            val old = runCatching { photoDiskFile(cacheKey).readBytes() }.getOrNull()
            if (old == null || !old.contentEquals(plain)) {
                savePhotoToDisk("avatar-$user", plain)
                savePhotoToDisk("avatar-full-$user", plain)
                decodeSampledBitmap(plain)?.let { cachePhoto(cacheKey, it) }
                _photoKeyVersion.value++
            }
        }
    }

    /** Decrypted avatar bitmap for [username], or null when
     * there is no photo or its key has not arrived yet. */
    suspend fun loadAvatarBitmap(username: String, maxDim: Int = 256): android.graphics.Bitmap? {
        val user = username.lowercase()
        if (user.isBlank()) return null
        // The full-screen viewer asks for a large decode; the
        // small avatar decode stays cached separately.
        val cacheKey = if (maxDim <= 256) "avatar-$user" else "avatar-full-$user"
        cachedPhoto(cacheKey)?.let { return it }
        // Saved copy first: no fetch, no flash on revisit.
        // Either saved copy counts — the viewer's full-size
        // file must light up the small circle too, and the
        // other way round (v4.2.2).
        for (candidate in listOf(cacheKey, "avatar-$user", "avatar-full-$user").distinct()) {
            val disk = runCatching { photoDiskFile(candidate).takeIf { it.exists() }?.readBytes() }.getOrNull()
                ?: continue
            val bitmap = decodeSampledBitmap(disk, maxDim) ?: continue
            cachePhoto(cacheKey, bitmap)
            refreshAvatarInBackground(user, cacheKey)
            return bitmap
        }
        val token = activeToken ?: return null
        val bytes = runCatching { api.authenticatedBytes(token, "/users/${android.net.Uri.encode(user)}/avatar") }.getOrNull() ?: return null
        val plain = decryptPhotoBytes(bytes, "avatar_key_$user", mine = user == _owner.value.lowercase())
        if (plain == null) {
            if (isTpe1(bytes)) requestAvatarKey(user)
            return null
        }
        savePhotoToDisk("avatar-$user", plain)
        savePhotoToDisk("avatar-full-$user", plain)
        val bitmap = decodeSampledBitmap(plain, maxDim) ?: return null
        cachePhoto(cacheKey, bitmap)
        return bitmap
    }

    /** Decrypted group photo bitmap, or null when absent or
     * its key has not arrived yet. */
    suspend fun loadGroupPhotoBitmap(groupId: String, maxDim: Int = 256): android.graphics.Bitmap? {
        if (groupId.isBlank()) return null
        val cacheKey = if (maxDim <= 256) "group-$groupId" else "group-full-$groupId"
        cachedPhoto(cacheKey)?.let { return it }
        for (candidate in listOf(cacheKey, "group-$groupId", "group-full-$groupId").distinct()) {
            val disk = runCatching { photoDiskFile(candidate).takeIf { it.exists() }?.readBytes() }.getOrNull()
                ?: continue
            val bitmap = decodeSampledBitmap(disk, maxDim) ?: continue
            cachePhoto(cacheKey, bitmap)
            return bitmap
        }
        val token = activeToken ?: return null
        val bytes = runCatching { api.authenticatedBytes(token, "/groups/${android.net.Uri.encode(groupId)}/photo") }.getOrNull() ?: return null
        val plain = decryptPhotoBytes(bytes, "group_photo_key_$groupId", mine = false)
        if (plain == null) {
            if (isTpe1(bytes)) requestGroupPhotoKey(groupId)
            return null
        }
        savePhotoToDisk("group-$groupId", plain)
        savePhotoToDisk("group-full-$groupId", plain)
        val bitmap = decodeSampledBitmap(plain, maxDim) ?: return null
        cachePhoto(cacheKey, bitmap)
        return bitmap
    }

    private fun isTpe1(bytes: ByteArray): Boolean =
        bytes.size >= 4 && bytes[0] == 'T'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'E'.code.toByte() && bytes[3] == '1'.code.toByte()

    private fun decryptPhotoBytes(bytes: ByteArray, secureKey: String, mine: Boolean): ByteArray? {
        if (!isTpe1(bytes)) return bytes
        val key = photoKey(if (mine) "my_avatar_key" else secureKey) ?: return null
        return runCatching { e2ee.decryptMediaBytes(bytes.copyOfRange(4, bytes.size), key.first) }.getOrNull()
    }

    // ---- Story encryption --------------------------------------

    /** Fresh story media key material (also carries no
     * metadata: story media has no file name to hide). */
    fun newStoryMaterial(): String = e2ee.generateMediaKeyMaterial()

    fun encryptStoryMedia(bytes: ByteArray, material: String): ByteArray = e2ee.encryptMediaBytes(bytes, material)

    fun decryptStoryMedia(bytes: ByteArray, material: String): ByteArray? =
        runCatching { e2ee.decryptMediaBytes(bytes, material) }.getOrNull()

    /** Result of sealing a story: the envelope, who it was
     * sealed for, and who had to be left out because their
     * encryption key is not ready yet. */
    data class StoryEnvelope(
        val envelope: String?,
        val included: List<String>,
        val skipped: List<String>,
    )

    /** Envelope for a story: every audience member plus my own
     * entry, so the server only stores ciphertext. One member
     * whose key is not ready (they have not opened Tabut since
     * signing up) no longer blocks the whole story: they are
     * left out of this story and named in [StoryEnvelope.skipped]
     * so the UI can say so. Still fail-closed per person —
     * nobody ever receives a readable copy. The envelope is
     * null only when nobody in the audience could be sealed
     * for. */
    suspend fun encryptStoryEnvelope(audience: List<String>, text: String, mediaMaterial: String?): StoryEnvelope {
        val members = audience.map { it.lowercase() }.filter { it.isNotBlank() && it != _owner.value.lowercase() }.distinct()
        members.forEach { e2ee.warmPeerKey(it) }
        var remaining = members
        val skipped = mutableListOf<String>()
        while (true) {
            val (envelope, blockedBy) = e2ee.encryptGroupWithSelf(remaining, _owner.value, text, mediaMaterial)
            if (envelope != null) return StoryEnvelope(envelope, remaining, skipped)
            if (blockedBy == null || blockedBy !in remaining) {
                return StoryEnvelope(null, emptyList(), skipped + remaining)
            }
            skipped += blockedBy
            remaining = remaining - blockedBy
            if (remaining.isEmpty()) return StoryEnvelope(null, emptyList(), skipped)
        }
    }

    /** Decrypted story text + media material for a story by
     * [author]; null when I have no entry or it fails. */
    suspend fun decryptStoryEnvelope(author: String, envelope: String): com.example.app.data.remote.DecryptedGroupText? {
        if (!envelope.startsWith("e2eeg1.")) return null
        return runCatching { e2ee.decryptGroup(_owner.value, author, envelope) }.getOrNull()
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
            name = json.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: "Group",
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

    /**
     * The group's current members, refreshed from the server so
     * encryption targets the real member list — a stale local
     * list (someone added or removed elsewhere) must not block
     * or misdirect group encryption. Falls back to the local
     * list when the refresh fails.
     */
    private suspend fun freshGroupMembers(groupId: String, existing: Contact?): List<String> {
        val owner = _owner.value
        val refreshed = runCatching {
            val token = activeToken ?: return@runCatching null
            val json = api.getGroup(token, groupId)
            upsertGroup(owner, groupId, json)
            dao.contact(owner, "group-$groupId")?.toContact()?.members
        }.getOrNull()
        return (refreshed ?: existing?.members.orEmpty())
            .filter { it.isNotBlank() && !it.equals(owner, true) }
            .distinctBy { it.lowercase() }
    }

    private suspend fun sendGroupText(
        groupId: String,
        existing: Contact?,
        text: String,
        reply: ChatMessage?,
        sticker: Boolean = false,
        contactCard: Boolean = false,
        previewOverride: String? = null,
    ): ChatMessage {
        val localKind = if (contactCard) MessageKind.CONTACT else if (sticker) MessageKind.STICKER else MessageKind.TEXT
        val listPreview = previewOverride ?: text
        val token = currentTokenOrThrow()
        val owner = _owner.value
        val members = freshGroupMembers(groupId, existing)
        members.forEach { e2ee.warmPeerKey(it) }
        // WithSelf (v3.14.4): my own web device gets an entry
        // too, so group text sent from this phone syncs to
        // desktop instead of showing as undecryptable there.
        val (cipher, blockedBy) = e2ee.encryptGroupWithSelf(members, owner, text, null, reply?.preview)
        if (cipher == null) {
            val blocked = ChatMessage(
                id = "g${System.currentTimeMillis()}",
                chatId = "group-$groupId",
                text = text,
                mine = true,
                timestamp = System.currentTimeMillis(),
                kind = localKind,
                status = DeliveryStatus.PENDING,
                replyTo = reply?.preview,
                // The quoted sender is the member who wrote
                // the original, never the group's name.
                replySender = if (reply == null) null else if (reply.mine) owner else (reply.senderUsername ?: existing?.name.orEmpty()),
                replyMine = reply?.mine ?: false,
                replyKind = reply?.kind?.wire,
                replyId = reply?.id,
                encrypted = false,
                localOnly = true,
            )
            putMessage(blocked)
            val contact = existing?.copy(lastMessage = listPreview, lastTime = blocked.timestamp)
                ?: Contact(owner, "group-$groupId", groupId, "Group", "group", listPreview, blocked.timestamp)
            putContact(contact)
            _warnings.tryEmit(
                if (blockedBy != null) "Could not encrypt for @$blockedBy — ask them to open Tabut once, then try again. Message not sent."
                else "This message could not be encrypted for every group member, so it was not sent.",
            )
            return blocked
        }
        val now = System.currentTimeMillis()
        val local = ChatMessage(
            id = "g$now",
            chatId = "group-$groupId",
            text = text,
            mine = true,
            timestamp = now,
            kind = localKind,
            status = DeliveryStatus.SENT,
            replyTo = reply?.preview,
            replySender = if (reply == null) null else if (reply.mine) owner else (reply.senderUsername ?: existing?.name.orEmpty()),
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
                mediaKind = if (contactCard) "contact" else if (sticker) "sticker" else null,
                mid = local.id,
            )
        }.isSuccess
        val displayed = if (sent) local else local.copy(localOnly = true)
        if (!sent) {
            putMessage(displayed)
            _warnings.tryEmit("Could not send — saved on this phone only.")
        }
        val contact = existing?.copy(lastMessage = listPreview, lastTime = now)
            ?: Contact(owner, "group-$groupId", groupId, "Group", "group", listPreview, now)
        putContact(contact)
        return displayed
    }

    suspend fun setDisappearing(chatId: String, seconds: Int, peerUsername: String? = null) {
        val value = seconds.coerceAtLeast(0)
        val at = System.currentTimeMillis()
        applyDisappearing(chatId, value, at)
        val peer = peerUsername?.takeIf { it.isNotBlank() } ?: return
        if (chatId == "live-$peer") {
            // Legacy bare-seconds first, so a peer still on
            // the old build applies the timer too; then the
            // timestamped form new builds use for re-sync.
            sendControl(peer, MessageKind.DISAPPEARING, value.toString(), encrypt = true, notify = false)
            sendControl(
                peer,
                MessageKind.DISAPPEARING,
                JSONObject().put("tabut_control", "disappearing").put("seconds", value).put("at", at).toString(),
                encrypt = true,
            )
        }
    }

    /** Group timer: stored locally and synced to every member
     * over the group-encrypted control channel. */
    suspend fun setGroupDisappearing(groupId: String, seconds: Int) {
        val value = seconds.coerceAtLeast(0)
        val at = System.currentTimeMillis()
        applyDisappearing("group-$groupId", value, at)
        sendGroupControl(
            groupId,
            JSONObject().put("tabut_control", "disappearing").put("seconds", value).put("at", at),
        )
    }

    /** Re-sends this chat's auto-delete timer (with its
     * original timestamp) so a timer that could not reach
     * the peer when it was set — offline, key not ready, a
     * decrypt failure on their side — still lands in BOTH
     * inboxes. Last-writer-wins on the other side makes a
     * stale re-send harmless, exactly like screen protect. */
    private suspend fun resyncDisappearing(username: String) {
        val chatId = "live-$username"
        val at = settingsPrefs.getLong("chat_disappearing_at_$chatId", 0L)
        if (at <= 0L) return
        sendControl(
            username,
            MessageKind.DISAPPEARING,
            JSONObject().put("tabut_control", "disappearing")
                .put("seconds", _disappearing.value[chatId] ?: 0).put("at", at).toString(),
            encrypt = true,
            notify = false,
        )
    }

    /** On connect, re-sync every timer this phone has set
     * (DM and group, including turned-off) and prune every
     * timer chat, so neither side waits for a chat open. */
    private suspend fun resyncAllDisappearing() {
        val prefix = "chat_disappearing_at_"
        for ((key, value) in settingsPrefs.all) {
            if (!key.startsWith(prefix) || (value as? Number)?.toLong()?.let { it <= 0L } != false) continue
            val chatId = key.removePrefix(prefix)
            when {
                chatId.startsWith("live-") -> resyncDisappearing(chatId.removePrefix("live-"))
                chatId.startsWith("group-") -> sendGroupControl(
                    chatId.removePrefix("group-"),
                    JSONObject().put("tabut_control", "disappearing")
                        .put("seconds", _disappearing.value[chatId] ?: 0)
                        .put("at", (value as Number).toLong()),
                    notify = false,
                )
            }
        }
    }

    private suspend fun pruneAllExpired() {
        for ((chatId, seconds) in _disappearing.value) pruneExpired(chatId, seconds)
    }

    /**
     * Screen protect for one chat, synced to the other side so
     * it holds in both inboxes: applied on this phone at once,
     * then sent as an encrypted control. If the peer's key is
     * not ready the send reports it (and the state re-syncs
     * silently the next time the chat opens — see warmPeerKey).
     */
    suspend fun setScreenProtect(chatId: String, on: Boolean, peerUsername: String? = null) {
        val at = System.currentTimeMillis()
        applyScreenProtect(chatId, on, at)
        val peer = peerUsername?.takeIf { it.isNotBlank() } ?: return
        if (chatId == "live-$peer") {
            sendControl(
                peer,
                MessageKind.SCREEN_PROTECT,
                JSONObject().put("tabut_control", "screen_protect").put("on", on).put("at", at).toString(),
                encrypt = true,
            )
        }
    }

    /** Group screen protect: stored locally and synced to
     * every member over the group-encrypted control channel. */
    suspend fun setGroupScreenProtect(groupId: String, on: Boolean) {
        val at = System.currentTimeMillis()
        applyScreenProtect("group-$groupId", on, at)
        sendGroupControl(
            groupId,
            JSONObject().put("tabut_control", "screen_protect").put("on", on).put("at", at),
        )
    }

    /** Re-sends this chat's screen-protect state (with its
     * original timestamp) so a toggle that could not reach the
     * peer earlier still lands. Last-writer-wins on the other
     * side makes a stale re-send harmless. */
    private suspend fun resyncScreenProtect(username: String) {
        val chatId = "live-$username"
        val at = settingsPrefs.getLong("chat_screen_protect_at_$chatId", 0L)
        if (at <= 0L) return
        sendControl(
            username,
            MessageKind.SCREEN_PROTECT,
            JSONObject().put("tabut_control", "screen_protect")
                .put("on", isScreenProtected(chatId)).put("at", at).toString(),
            encrypt = true,
            notify = false,
        )
    }

    suspend fun pruneExpired(chatId: String, seconds: Int) {
        if (seconds <= 0) return
        val owner = _owner.value
        if (owner.isBlank()) return
        val before = System.currentTimeMillis() - seconds * 1000L
        for (row in dao.messagesBefore(owner, chatId, before)) {
            val message = MessageCodec.decode(row.json)
            if (message.kind != MessageKind.SYSTEM) {
                message.mediaPath?.let { path -> runCatching { java.io.File(path).delete() } }
                dao.deleteMessage(owner, message.id)
            }
        }
        syncContactPreview(chatId)
    }

    /**
     * Sends a group control payload (reaction, edit, delete) as a
     * group-encrypted envelope. The payload JSON itself is inside
     * the group cipher, so reactions and edits are end-to-end
     * encrypted in groups exactly like message text. If any
     * member cannot be encrypted for, nothing is sent.
     */
    private suspend fun sendGroupControl(groupId: String, payload: JSONObject, notify: Boolean = true): Boolean {
        val token = activeToken ?: return false
        val existing = dao.contact(_owner.value, "group-$groupId")?.toContact()
        val members = freshGroupMembers(groupId, existing)
        members.forEach { e2ee.warmPeerKey(it) }
        val (cipher, blockedBy) = e2ee.encryptGroupWithSelf(members, _owner.value, payload.toString())
        if (cipher == null) {
            if (notify) {
                _warnings.tryEmit(
                    if (blockedBy != null) "Could not encrypt for @$blockedBy — the change was not sent."
                    else "Could not encrypt — the change was not sent.",
                )
            }
            return false
        }
        val sent = runCatching {
            api.sendGroupMessage(token = token, groupId = groupId, text = cipher, mediaKind = "control")
        }.isSuccess
        if (!sent && notify) _warnings.tryEmit("Could not send — saved on this phone only.")
        return sent
    }

    suspend fun react(to: String, chatId: String, targetId: String, emoji: String) {
        val owner = _owner.value
        val row = dao.message(owner, targetId) ?: return
        val message = MessageCodec.decode(row.json)
        val reactions = message.reactions.toMutableMap()
        reactions.remove("me")
        if (reactions[owner] == emoji) reactions.remove(owner) else reactions[owner] = emoji
        putMessage(message.copy(reactions = reactions))
        if (chatId.startsWith("group-")) {
            val payload = JSONObject().put("tabut_control", "react").put("id", targetId).put("emoji", reactions[owner] ?: "")
            sendGroupControl(chatId.removePrefix("group-"), payload)
        } else if (chatId == "live-$to") {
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
        if (chatId.startsWith("group-")) {
            val payload = JSONObject().put("tabut_control", "edit").put("id", targetId).put("text", text)
            sendGroupControl(chatId.removePrefix("group-"), payload)
        } else if (chatId == "live-$to") {
            val payload = JSONObject().put("id", targetId).put("text", text)
            sendControl(to, MessageKind.EDIT, payload.toString(), encrypt = true)
        }
        syncContactPreview(chatId)
    }

    /** The deleted-for-everyone replacement: only the tombstone
     * line remains. Media fields are cleared and the local
     * media file removed, so a deleted photo or voice note
     * cannot still render or play. */
    private fun tombstoneOf(message: ChatMessage, text: String, by: String): ChatMessage {
        message.mediaPath?.let { path -> runCatching { java.io.File(path).delete() } }
        return message.copy(
            text = text,
            deletedBy = by,
            reactions = emptyMap(),
            mediaId = null,
            mediaPath = null,
            mediaKey = null,
            fileName = null,
            durationSec = 0,
            waveform = emptyList(),
            replyTo = null,
            replyId = null,
            viewOnce = false,
            uploadProgress = -1,
            downloadProgress = -1,
        )
    }

    private suspend fun sendDeleteControl(to: String, chatId: String, targetId: String): Boolean {
        // Silent on failure: deleteForBoth shows the one user
        // message ("Delete saved — ...") and the retry loop
        // must never toast on every attempt.
        return if (chatId.startsWith("group-")) {
            val payload = JSONObject().put("tabut_control", "delete").put("id", targetId)
            sendGroupControl(chatId.removePrefix("group-"), payload, notify = false)
        } else if (chatId == "live-$to") {
            val payload = JSONObject().put("id", targetId)
            sendControl(to, MessageKind.DELETE, payload.toString(), encrypt = true, notify = false)
        } else {
            // Note-to-self and other local-only chats have no
            // peer to notify; the local tombstone is the delete.
            true
        }
    }

    // Delete-for-everyone sends that could not go out yet
    // (encryption not ready, socket down). They retry on
    // reconnect and on key warm-up, so a delete is never
    // silently lost.
    private fun pendingDeleteSends(): MutableList<JSONObject> {
        val raw = settingsPrefs.getString("pending_delete_sends_v1", null) ?: return mutableListOf()
        val arr = runCatching { org.json.JSONArray(raw) }.getOrNull() ?: return mutableListOf()
        return MutableList(arr.length()) { arr.optJSONObject(it) ?: JSONObject() }
    }

    private fun savePendingDeleteSends(list: List<JSONObject>) {
        val arr = org.json.JSONArray()
        list.forEach { arr.put(it) }
        settingsPrefs.edit().putString("pending_delete_sends_v1", arr.toString()).apply()
    }

    private suspend fun retryPendingDeletes() {
        val pending = pendingDeleteSends()
        if (pending.isEmpty()) return
        val now = System.currentTimeMillis()
        val remaining = mutableListOf<JSONObject>()
        for (item in pending) {
            val targetId = item.optString("targetId")
            val chatId = item.optString("chatId")
            val to = item.optString("to")
            // A delete whose message is gone from this phone
            // (chat deleted, data cleared) can never complete;
            // drop it instead of retrying it forever.
            if (targetId.isBlank() || dao.message(_owner.value, targetId) == null) continue
            if (chatId.startsWith("live-") && to.isBlank()) continue
            // Back off between attempts: this runs on every
            // reconnect and every chat open, so an unthrottled
            // retry of a peer whose key is not ready yet would
            // fire constantly. Silent either way (see
            // sendDeleteControl).
            if (item.optLong("nextAt", 0L) > now) {
                remaining += item
                continue
            }
            val sent = sendDeleteControl(to, chatId, targetId)
            if (!sent) {
                item.put("attempts", item.optInt("attempts", 0) + 1)
                item.put("nextAt", now + 5 * 60_000L)
                remaining += item
            }
        }
        savePendingDeleteSends(remaining)
    }

    suspend fun deleteForBoth(to: String, chatId: String, targetId: String): Boolean {
        val owner = _owner.value
        val row = dao.message(owner, targetId) ?: return false
        val message = MessageCodec.decode(row.json)
        if (!message.mine) return false
        putMessage(tombstoneOf(message, "You deleted this message", owner))
        syncContactPreview(chatId)
        if (!sendDeleteControl(to, chatId, targetId)) {
            val pending = pendingDeleteSends()
            if (pending.none { it.optString("targetId") == targetId }) {
                pending += JSONObject().put("to", to).put("chatId", chatId).put("targetId", targetId)
                savePendingDeleteSends(pending)
            }
            _warnings.tryEmit("Delete saved — it will reach the other side when the connection is ready.")
        }
        return true
    }

    suspend fun deleteForMe(chatId: String, targetId: String): Boolean {
        val owner = _owner.value
        val existed = dao.message(owner, targetId) != null
        if (existed) {
            dao.deleteMessage(owner, targetId)
            syncContactPreview(chatId)
        }
        return existed
    }

    private suspend fun sendControl(to: String, kind: MessageKind, text: String, encrypt: Boolean = true, notify: Boolean = true): Boolean {
        // Control payloads (reactions, edits, deletes, timers) are
        // encrypted like message text; if that fails the change is
        // kept local instead of leaking readable. Returns true
        // when the encrypted control is queued for delivery.
        // Background housekeeping (delete retries, avatar-key and
        // resend requests) passes notify = false: it retries on
        // its own, so a toast on every failed attempt is spam.
        // Controls fan out per recipient device like messages,
        // so the peer's web and phone both apply them; they
        // carry no sync copy (my own other device does not
        // need to re-apply my own control).
        val logicalId = UUID.randomUUID().toString()
        val frames = if (encrypt) {
            buildTextFrames(
                to = to,
                logicalId = logicalId,
                kind = kind,
                plaintext = text,
                replyPreview = null,
                replySender = null,
                replyMine = false,
                replyKind = null,
                replyId = null,
                includeSync = false,
            ) ?: run {
                if (notify) {
                    val peerKeyReady = runCatching { e2ee.peerPublicKey(to) }.getOrNull() != null
                    _warnings.tryEmit(
                        if (!peerKeyReady) "Could not encrypt for @${to.lowercase()} — ask them to open Tabut once, then try again. The change was not sent."
                        else "Could not encrypt — the change was not sent.",
                    )
                }
                return false
            }
        } else {
            listOf(OutgoingMessage(id = logicalId, to = to, text = text, kind = kind, logicalId = logicalId))
        }
        frames.forEach { frame ->
            dao.enqueue(OutboxEntity(frame.id, _owner.value, MessageCodec.encodeOutgoing(frame), System.currentTimeMillis()))
        }
        if (socket.connected.value) flushOutbox()
        return true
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
            if (row.id in sentOutboxIds) continue
            // Forwarded recently but unconfirmed: give the
            // delivered receipt a chance before resending.
            if (System.currentTimeMillis() - (outboxSentAt[row.id] ?: 0L) < 30_000L) continue
            val message = MessageCodec.decodeOutgoingOrNull(row.json)
            if (message == null) {
                // A row written by a broken build can never be
                // sent; drop it instead of failing every flush.
                dao.removeOutbox(row.id)
                continue
            }
            // A frame sealed for a device that has since been
            // unlinked can never be acked (the server answers
            // "no such device" with no ack): drop the row
            // instead of resending it on every reconnect. The
            // message itself already reached the peer's other
            // devices, or the stranded-message recovery below
            // rebuilds it.
            val targetDevice = message.toDevice
            if (targetDevice != null) {
                val known = if (message.sync) e2ee.ownDevicesKnown() else e2ee.peerDevicesKnown(message.to)
                val stillLinked = if (message.sync) {
                    runCatching { e2ee.ownDevices() }.getOrDefault(emptyList()).any { it.deviceId == targetDevice && it.approved }
                } else {
                    runCatching { e2ee.peerDevices(message.to) }.getOrDefault(emptyList()).any { it.deviceId == targetDevice }
                }
                if (known && !stillLinked) {
                    dao.removeOutbox(row.id)
                    continue
                }
            }
            if (!socket.send(message)) return
            sentOutboxIds += row.id
        }
        recoverStrandedPending(owner)
    }

    private var lastStrandedRecoveryAt = 0L
    @Volatile private var sentHealDone = false

    /**
     * Messages stuck on the clock forever: still PENDING but
     * their outbox row is gone (dropped as unreadable, or a
     * build died between saving the message and queueing it).
     * Re-encrypt the stored text and queue it again under the
     * same message id, so the clock finally clears on ack.
     */
    private suspend fun recoverStrandedPending(owner: String) {
        val now = System.currentTimeMillis()
        if (now - lastStrandedRecoveryAt < 2 * 60 * 1000L) return
        lastStrandedRecoveryAt = now
        val healSent = !sentHealDone
        sentHealDone = true
        val queuedLogical = dao.outbox(owner).map { it.id.substringBefore('~') }.toHashSet()
        val stranded = dao.allMessages(owner)
            .mapNotNull { MessageCodec.decodeOrNull(it.json) }
            .filter { message ->
                // SENT-but-never-delivered (forwarded to a dead
                // socket before v4.1.9) heals once per launch:
                // requeue recent ones, the peer dedups by id
                // and its delivered receipt ends the retry.
                message.mine && (message.status == DeliveryStatus.PENDING ||
                    (message.status == DeliveryStatus.SENT && healSent &&
                        now - message.timestamp < 7L * 24 * 3600 * 1000)) && !message.localOnly &&
                    message.deletedBy == null && message.kind in setOf(MessageKind.TEXT, MessageKind.STICKER) &&
                    message.chatId.startsWith("live-") && message.id !in queuedLogical &&
                    now - message.timestamp > 60_000L && message.text.isNotBlank()
            }
        for (message in stranded) {
            val to = message.chatId.removePrefix("live-")
            if (to.isBlank()) continue
            // Fresh frame ids (salted): the server dedups on
            // frame id forever, so reusing the original frame
            // ids would be answered "sent" without forwarding.
            // The logical id stays the same, so the peer's
            // copies dedup to this one message.
            val frames = buildTextFrames(
                to = to,
                logicalId = message.id,
                kind = message.kind,
                plaintext = message.text,
                replyPreview = message.replyTo,
                replySender = message.replySender,
                replyMine = message.replyMine,
                replyKind = message.replyKind,
                replyId = message.replyId,
                includeSync = true,
                syncKindWire = message.kind.wire,
                salt = UUID.randomUUID().toString().take(8),
            ) ?: continue
            frames.forEach { frame ->
                dao.enqueue(OutboxEntity(frame.id, owner, MessageCodec.encodeOutgoing(frame), now))
                if (socket.send(frame)) sentOutboxIds += frame.id
            }
        }
    }

    /** A control envelope (reaction, edit, timer…) synced
     * with nothing unread behind it: drop any generic
     * placeholder alert the FCM wake-up may have posted, so
     * controls never look like phantom messages. */
    private suspend fun clearStaleNotification(chatId: String) {
        if (!hasUnread(chatId)) {
            com.example.app.notify.MessageNotifier.cancelMessage(appContext, chatId)
        }
    }

    private suspend fun receive(message: IncomingMessage) {
        val owner = _owner.value
        if (owner.isBlank()) return
        // A sync copy of my own sent message, sealed for this
        // phone by my other device (the web): file it as sent
        // in the chat it names, never as an incoming message.
        // A sync flag from anyone else is not trusted — it
        // falls through to the normal incoming path.
        if (message.sync && message.fromUsername == owner) {
            receiveSync(message)
            return
        }
        if (message.fromUsername == owner) return
        val logicalId = message.effectiveId
        val chatId = message.groupId?.let { "group-$it" } ?: "live-${message.fromUsername}"
        com.example.app.notify.MessageNotifier.noteActivity(chatId)
        if (message.kind == MessageKind.DISAPPEARING) {
            // Timers are encrypted like everything else; a
            // readable timer payload is never applied.
            var plain = if (message.encrypted) {
                runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()
            } else null
            if (plain == null && message.encrypted) {
                // One retry after a forced key refresh, like
                // other controls; if it still fails, the
                // sender's re-sync (chat open / connect)
                // delivers the timer again.
                runCatching { e2ee.peerPublicKey(message.fromUsername, force = true) }
                plain = runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()
            }
            val payload = plain?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (payload != null && payload.optString("tabut_control") == "disappearing") {
                val seconds = payload.optInt("seconds", -1)
                if (seconds >= 0) applyDisappearing(chatId, seconds, payload.optLong("at", 0L))
            } else {
                // Legacy sender: bare seconds, no timestamp.
                val seconds = plain?.trim()?.toIntOrNull() ?: -1
                if (seconds >= 0) applyDisappearing(chatId, seconds, System.currentTimeMillis())
            }
            clearStaleNotification(chatId)
            ackSocket(message).sendAck(message.id)
            return
        }
        if (message.kind == MessageKind.SCREEN_PROTECT) {
            // Screen-protect toggles are encrypted like timers;
            // a readable one is never applied.
            val plain = if (message.encrypted) {
                runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()
            } else null
            val payload = plain?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (payload != null && payload.optString("tabut_control") == "screen_protect") {
                applyScreenProtect(chatId, payload.optBoolean("on", false), payload.optLong("at", 0L))
            }
            clearStaleNotification(chatId)
            ackSocket(message).sendAck(message.id)
            return
        }
        if (message.groupId != null && message.mediaKind == "control") {
            // Group reaction / edit / delete: the payload is
            // inside the group cipher, never readable.
            val clear = runCatching { e2ee.decryptGroup(owner, message.fromUsername, message.rawText) }.getOrNull()
            val payload = clear?.text?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (payload != null) applyControlPayload(payload, message.fromUsername, chatId, null)
            clearStaleNotification(chatId)
            ackSocket(message).sendAck(message.id)
            if (message.fromUsername.isNotBlank()) ackSocket(message).sendReceipt(logicalId, "delivered", message.fromUsername)
            return
        }
        if (message.kind in setOf(MessageKind.EDIT, MessageKind.DELETE, MessageKind.REACT)) {
            applyRemoteControl(message, chatId)
            clearStaleNotification(chatId)
            ackSocket(message).sendAck(message.id)
            if (message.fromUsername.isNotBlank()) ackSocket(message).sendReceipt(logicalId, "delivered", message.fromUsername)
            return
        }
        // The server fans group envelopes out to every slot,
        // so the same group frame can arrive twice (legacy +
        // device socket) under the same frame id. A stored
        // readable copy makes the second arrival a no-op —
        // decrypting it again would fail on the already-used
        // ratchet counter and overwrite the good copy.
        if (message.groupId != null) {
            val storedCopy = dao.message(owner, logicalId)?.let { MessageCodec.decodeOrNull(it.json) }
            if (storedCopy != null && !storedCopy.decryptFailed) {
                ackSocket(message).sendAck(message.id)
                if (message.fromUsername.isNotBlank()) ackSocket(message).sendReceipt(logicalId, "delivered", message.fromUsername)
                return
            }
        }
        val existing = dao.contact(owner, chatId)?.toContact()
        // A REQUEST envelope means the sender is not my
        // buddy on THEIR side (fresh account / new server),
        // so it must surface in Request even when my local
        // row still says "chat" from the old server —
        // otherwise it lands as a silent normal message and
        // no request ever appears (v4.1.8). Mutual (my own
        // request outstanding) still connects directly.
        val isNewRequest = message.kind == MessageKind.REQUEST &&
            (existing == null || existing.kind in setOf("stale", "chat"))
        // Both sides asked: a request arriving while my own
        // request is outstanding is a mutual yes — connect
        // both sides instead of flipping me into "request"
        // and making me accept a request I already answered
        // by asking.
        val mutualRequest = message.kind == MessageKind.REQUEST && existing?.kind == "outgoing"
        val accepted = existing != null && existing.kind !in setOf("request", "outgoing", "stale")
        val repliedToOutgoing = existing?.kind == "outgoing" && message.kind != MessageKind.REQUEST
        val local = ChatMessage(
            id = logicalId,
            chatId = chatId,
            text = message.text,
            mine = false,
            // Unread until the chat is opened: markChatRead is
            // what moves incoming messages to READ and sends the
            // seen receipt.
            status = DeliveryStatus.DELIVERED,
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
                // Keep the cipher: a later key refresh, chat
                // reopen or peer resend can still recover this
                // message instead of losing it permanently.
                local.copy(text = "This message couldn’t be decrypted.", decryptFailed = true, rawCipher = message.rawText)
            clear != null -> local.copy(text = clear.text, replyTo = clear.replyTo ?: local.replyTo, decryptFailed = false)
            // Media-only envelope (web file/photo): no text
            // cipher at all, the media key is the encrypted
            // part. Once that decrypts, this is a good
            // message — not "couldn't be decrypted" (v3.16.4).
            mediaMaterial != null -> local.copy(text = "", decryptFailed = false)
            else -> local
        }.let { base ->
            val stickerText = base.text
            if ((base.kind == MessageKind.STICKER || message.mediaKind == "sticker" || stickerText.startsWith("sticker:")) && com.example.app.ui.components.StickerCatalog.parse(stickerText) != null) base.copy(kind = MessageKind.STICKER, mediaKind = "sticker") else base
        }.let { base ->
            // Group contact cards arrive as text with a
            // "contact" media kind (1:1 cards carry the kind
            // on the wire directly).
            if (message.mediaKind == "contact" || base.kind == MessageKind.CONTACT) base.copy(kind = MessageKind.CONTACT, mediaKind = "contact") else base
        }.let { base ->
            val withKey = if (mediaMaterial != null) base.copy(mediaKey = mediaMaterial) else base
            if (message.mediaKeyWire != null && mediaMaterial == null) {
                withKey.copy(mediaUnavailable = true, rawMediaKeyWire = message.mediaKeyWire)
            } else withKey
        }.let { base ->
            // File name, voice length and waveform travel inside
            // the wrapped key material, not in the envelope.
            val extras = mediaMaterial?.let { e2ee.mediaMaterialExtras(it) }
            if (extras == null) base else base.copy(
                fileName = extras.fileName.ifBlank { base.fileName },
                durationSec = if (extras.durationSec > 0) extras.durationSec else base.durationSec,
                waveform = extras.waveform.ifEmpty { base.waveform },
            )
        }
        // Per-device copies of one 1-1 message arrive as
        // separate frames (legacy + device, or a resend).
        // Each copy is decrypted above so its own session
        // stays in step, but the message is stored once: a
        // readable stored copy is never overwritten, and a
        // copy that failed never replaces a readable one.
        val existingStored = dao.message(owner, logicalId)?.let { MessageCodec.decodeOrNull(it.json) }
        if (existingStored != null && !existingStored.decryptFailed) {
            ackSocket(message).sendAck(message.id)
            if (message.fromUsername.isNotBlank()) ackSocket(message).sendReceipt(logicalId, "delivered", message.fromUsername)
            return
        }
        // A server missed-call envelope ends any push ring
        // still running for that caller; if this phone
        // already wrote its own missed record moments ago,
        // the envelope is the same call — ack it without
        // storing a second record.
        val serverMissedCall = message.kind == MessageKind.SYSTEM &&
            (message.text == "📹 Missed video call" || message.text == "📞 Missed voice call")
        if (serverMissedCall) {
            serverMissedCallFlow.tryEmit(message.fromUsername)
            val lastLocal = lastLocalMissedAt[chatId] ?: 0L
            if (System.currentTimeMillis() - lastLocal < 120_000) {
                ackSocket(message).sendAck(message.id)
                return
            }
        }
        // A delete that arrived before this message applies
        // now, so the original content never shows.
        val tombstoneSender = takePendingTombstone(logicalId)
        val stored = if (tombstoneSender != null) {
            tombstoneOf(displayed, "@$tombstoneSender deleted this message", tombstoneSender)
        } else displayed
        // A peer resend carries the same logical id: it
        // replaces the undecryptable copy instead of counting
        // as a new unread message or notifying twice.
        val alreadyStored = existingStored != null
        putMessage(stored)
        val preview = if (message.groupId != null) "@${message.fromUsername}: ${stored.preview}" else stored.preview
        val contact = existing?.copy(
            kind = when {
                isNewRequest -> "request"
                mutualRequest -> "chat"
                repliedToOutgoing -> "chat"
                else -> existing.kind
            },
            lastMessage = preview,
            lastTime = local.timestamp,
            unread = when {
                isChatVisible(chatId) -> 0
                alreadyStored -> existing.unread
                else -> existing.unread + 1
            },
        ) ?: Contact(
            owner = owner,
            chatId = chatId,
            username = message.fromUsername,
            name = message.fromUsername,
            kind = if (isNewRequest) "request" else "chat",
            lastMessage = preview,
            lastTime = local.timestamp,
            unread = if (isChatVisible(chatId)) 0 else 1,
            members = message.groupId?.let { listOf(message.fromUsername) }.orEmpty(),
        )
        putContact(contact)
        if (mutualRequest) {
            sendControl(
                message.fromUsername,
                MessageKind.REACT,
                JSONObject().put("tabut_control", "buddy_accepted").toString(),
                encrypt = true,
                notify = false,
            )
            sendAvatarKeyTo(message.fromUsername)
        }
        // Audible system notification for a message in a chat that
        // is not open. Muted chats stay silent and hidden (Black
        // Hole) chats never surface a notification.
        // A resend that healed an undecryptable copy earns a
        // fresh notification with the real text, replacing
        // the generic one the failed copy posted.
        val healed = existingStored?.decryptFailed == true && !stored.decryptFailed
        val chatVisible = isChatVisible(chatId)
        if (chatVisible) {
            com.example.app.notify.MessageNotifier.cancelMessage(appContext, chatId)
        }
        // Never alert the same message id twice (v4.3.4): a
        // healed resend is the one exception, replacing the
        // generic alert with the real text. A server missed-
        // call record also stays quiet when the FCM missed-
        // call push already alerted for this chat moments ago.
        val alreadyAlerted = !healed &&
            stored.id == com.example.app.notify.MessageNotifier.lastNotifiedMessageId(appContext, chatId)
        val missedAlreadyAlerted = serverMissedCall &&
            System.currentTimeMillis() -
                com.example.app.notify.MessageNotifier.lastNotifiedAt(appContext, chatId) < 120_000
        if ((!alreadyStored || healed) && !alreadyAlerted && !missedAlreadyAlerted &&
            !chatVisible && !contact.muted && !contact.hidden && tombstoneSender == null) {
            val title = contact.name.ifBlank { message.fromUsername }
            val body = when {
                stored.decryptFailed -> "New message"
                isNewRequest -> "Sent you a message request"
                // Group notifications name the sender in the
                // style itself, so the "@sender:" prefix the
                // chat list uses would only duplicate it.
                message.groupId != null -> stored.preview
                else -> preview
            }
            com.example.app.notify.MessageNotifier.notifyMessage(
                appContext,
                chatId,
                title,
                body,
                senderName = message.fromUsername.takeIf { message.groupId != null },
                peerUsername = message.fromUsername,
                messageId = stored.id.takeIf { !stored.decryptFailed },
            )
        }
        if (stored.mediaId != null && !stored.mediaUnavailable) {
            scope.launch { finalizeHeldMedia(stored.id, message.fromUsername) }
        }
        ackSocket(message).sendAck(message.id)
        if (message.fromUsername.isNotBlank()) ackSocket(message).sendReceipt(logicalId, "delivered", message.fromUsername)
        // Could not decrypt (stale key, ratchet desync, version
        // skew): ask the sender to re-encrypt and resend the
        // same message id. The sender refreshes my key and
        // starts a fresh session, so the resend decrypts.
        if (stored.decryptFailed && message.groupId == null) {
            requestResend(message.fromUsername, logicalId)
        }
    }

    /** Files a sync copy of my own sent message (from my web
     * device) as a sent message in the chat it names. */
    private suspend fun receiveSync(message: IncomingMessage) {
        val owner = _owner.value
        ackSocket(message).sendAck(message.id)
        val plain = runCatching { e2ee.decryptText(owner, message.rawText) }.getOrNull() ?: return
        val payload = e2ee.parseSyncPayload(plain) ?: return
        if (payload.to.isBlank() || payload.to == owner) return
        val chatId = "live-" + payload.to
        val syncId = payload.syncOf.ifBlank { message.effectiveId }
        if (dao.message(owner, syncId) != null) return
        val kind = MessageKind.fromWire(payload.kind)
        var stored = ChatMessage(
            id = syncId,
            chatId = chatId,
            text = payload.text,
            mine = true,
            timestamp = payload.ts,
            kind = kind,
            status = DeliveryStatus.DELIVERED,
            mediaId = payload.mediaId,
            mediaKind = payload.mediaKind,
            mediaKey = payload.material,
            encrypted = true,
        )
        if ((kind == MessageKind.STICKER || payload.text.startsWith("sticker:")) &&
            com.example.app.ui.components.StickerCatalog.parse(payload.text) != null
        ) {
            stored = stored.copy(kind = MessageKind.STICKER, mediaKind = "sticker")
        }
        payload.material?.let { material ->
            val extras = e2ee.mediaMaterialExtras(material)
            stored = stored.copy(
                fileName = extras.fileName.ifBlank { stored.fileName },
                durationSec = if (extras.durationSec > 0) extras.durationSec else stored.durationSec,
                waveform = extras.waveform.ifEmpty { stored.waveform },
            )
        }
        putMessage(stored)
        val existing = dao.contact(owner, chatId)?.toContact()
        putContact(
            existing?.copy(lastMessage = stored.preview, lastTime = stored.timestamp)
                ?: Contact(
                    owner = owner,
                    chatId = chatId,
                    username = payload.to,
                    name = payload.to,
                    kind = "chat",
                    lastMessage = stored.preview,
                    lastTime = stored.timestamp,
                ),
        )
        if (stored.mediaId != null && payload.material != null) {
            scope.launch { finalizeHeldMedia(stored.id) }
        }
    }

    private val resendRequestedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Resend asks sent per message id (recipient side): the
     * second ask escalates to a fresh session, see
     * [requestResend]. */
    private val resendRequestCounts = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Resend asks received per message id (sender side):
     * count + last-ask time, for the escalation in
     * [resendMessage]. */
    private val resendAsks = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Long>>()

    private fun requestResend(sender: String, messageId: String) {
        if (sender.isBlank() || messageId.isBlank()) return
        // One request per message per 30s: a resend that
        // arrives but still cannot be read must be askable
        // again, or the message stays stuck for the whole
        // app run.
        val now = System.currentTimeMillis()
        val last = resendRequestedAt[messageId]
        if (last != null && now - last < 30_000) return
        resendRequestedAt[messageId] = now
        val askCount = (resendRequestCounts[messageId] ?: 0) + 1
        resendRequestCounts[messageId] = askCount
        scope.launch {
            // First ask rides the existing session: resetting on
            // every failure cascaded one bad message into a
            // screen of undecryptable bubbles (burst arrivals
            // after a kill), and the peer's resend continuing
            // the session heals the ordinary desync.
            //
            // Second ask (v4.4.2) means that did not heal it —
            // the session itself is dead (server move, peer
            // re-registered with a new identity, stale cached
            // keys). The request is encrypted, so asking again
            // on the dead session deadlocks: the peer cannot
            // read the ask, never resends, and buddy_accepted
            // controls fail the same way, which is how chats
            // looped on "could not be decrypted" plus repeated
            // buddy requests. Escalate instead: refresh the
            // peer's key and device list from this server, drop
            // every session with them (old states are archived,
            // so queued frames can still be read), and let the
            // ask start a fresh X3DH session the peer adopts.
            if (askCount >= 2) {
                runCatching { e2ee.peerPublicKey(sender, force = true) }
                runCatching { e2ee.peerDevices(sender, force = true) }
                e2ee.resetAllPeerRatchets(sender)
            }
            val payload = JSONObject().put("tabut_control", "resend_request").put("id", messageId)
            val sent = sendControl(sender, MessageKind.REACT, payload.toString(), encrypt = true, notify = false)
            // A failed request (key not ready yet) may be asked
            // again on a later chat open instead of being
            // forgotten for the rest of the app run.
            if (!sent) resendRequestedAt.remove(messageId)
        }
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

    private suspend fun applyDisappearing(chatId: String, seconds: Int, at: Long) {
        val previous = _disappearing.value[chatId] ?: 0
        val storedAt = settingsPrefs.getLong("chat_disappearing_at_$chatId", 0L)
        // Last-writer-wins: a re-sync of the current timer
        // (or an older one) never overrides a newer setting
        // and never repeats the pill, so both inboxes settle
        // on the most recent change either side made.
        if (at in 1L until storedAt) return
        if (at == storedAt && at > 0L && previous == seconds) {
            if (seconds > 0) pruneExpired(chatId, seconds)
            return
        }
        settingsPrefs.edit()
            .putInt("chat_disappearing_secs_$chatId", seconds)
            .putLong("chat_disappearing_at_$chatId", if (at > 0L) at else storedAt)
            .commit()
        _disappearing.value = if (seconds > 0) _disappearing.value + (chatId to seconds) else _disappearing.value - chatId
        if (seconds > 0) pruneExpired(chatId, seconds)
        // A small system pill in the chat marks the change, so
        // both sides can see the timer moved.
        if (previous != seconds && _owner.value.isNotBlank()) {
            putMessage(
                ChatMessage(
                    chatId = chatId,
                    text = if (seconds > 0) "Messages disappear after ${disappearingLabelText(seconds)}" else "Disappearing messages turned off",
                    mine = false,
                    timestamp = System.currentTimeMillis(),
                    kind = MessageKind.SYSTEM,
                    status = DeliveryStatus.READ,
                    localOnly = true,
                ),
            )
            syncContactPreview(chatId)
        }
    }

    private fun loadScreenProtectChats(): Set<String> {
        val prefix = "chat_screen_protect_"
        val out = linkedSetOf<String>()
        for ((key, value) in settingsPrefs.all) {
            // The timestamp keys share the prefix; only the
            // boolean state keys count as protected chats.
            if (key.startsWith(prefix) && !key.startsWith("chat_screen_protect_at_") && value == true) {
                out += key.removePrefix(prefix)
            }
        }
        return out
    }

    /**
     * Applies a screen-protect state with last-writer-wins:
     * an older toggle (or a re-sync of the current one) never
     * overrides a newer state, so both phones settle on the
     * most recent switch either side made. Changes are
     * silent — screen protect just holds inside the inbox,
     * with no timeline notice on either side.
     */
    private suspend fun applyScreenProtect(chatId: String, on: Boolean, at: Long) {
        val storedAt = settingsPrefs.getLong("chat_screen_protect_at_$chatId", 0L)
        val current = isScreenProtected(chatId)
        if (at < storedAt || (at == storedAt && current == on)) return
        settingsPrefs.edit()
            .putBoolean("chat_screen_protect_$chatId", on)
            .putLong("chat_screen_protect_at_$chatId", at)
            .commit()
        _screenProtect.value = if (on) _screenProtect.value + chatId else _screenProtect.value - chatId
    }

    private fun disappearingLabelText(seconds: Int): String = when {
        seconds == 180 * 86400 -> "6 months"
        seconds == 365 * 86400 -> "1 year"
        seconds % 86400 == 0 -> "${seconds / 86400} ${if (seconds == 86400) "day" else "days"}"
        seconds % 3600 == 0 -> "${seconds / 3600} ${if (seconds == 3600) "hour" else "hours"}"
        seconds % 60 == 0 -> "${seconds / 60} ${if (seconds == 60) "minute" else "minutes"}"
        else -> "$seconds seconds"
    }

    private suspend fun applyRemoteControl(message: IncomingMessage, chatId: String) {
        // Control payloads must arrive encrypted; a readable one
        // is ignored instead of applied.
        if (!message.encrypted) return
        var payloadText = runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()
        if (payloadText == null) {
            // One retry after a forced key refresh, so a stale
            // cached key cannot silently swallow a delete.
            runCatching { e2ee.peerPublicKey(message.fromUsername, force = true) }
            payloadText = runCatching { e2ee.decryptText(message.fromUsername, message.rawText) }.getOrNull()
        }
        val payload = runCatching { JSONObject(payloadText ?: return) }.getOrNull() ?: return
        applyControlPayload(payload, message.fromUsername, chatId, message.kind)
    }

    // Deletes that arrived before their message (out-of-order
    // delivery). Applied the moment the message lands, so the
    // original never flashes on screen.
    private fun pendingTombstones(): MutableList<JSONObject> {
        val raw = settingsPrefs.getString("pending_tombstones_v1", null) ?: return mutableListOf()
        val arr = runCatching { org.json.JSONArray(raw) }.getOrNull() ?: return mutableListOf()
        return MutableList(arr.length()) { arr.optJSONObject(it) ?: JSONObject() }
    }

    private fun savePendingTombstones(list: List<JSONObject>) {
        val arr = org.json.JSONArray()
        list.forEach { arr.put(it) }
        settingsPrefs.edit().putString("pending_tombstones_v1", arr.toString()).apply()
    }

    private fun takePendingTombstone(messageId: String): String? {
        val pending = pendingTombstones()
        val hit = pending.firstOrNull { it.optString("id") == messageId } ?: return null
        savePendingTombstones(pending.filter { it.optString("id") != messageId })
        return hit.optString("sender").ifBlank { "Someone" }
    }

    private suspend fun applyControlPayload(payload: JSONObject, sender: String, chatId: String, kindHint: MessageKind?) {
        val control = payload.optString("tabut_control").ifBlank {
            when (kindHint) {
                MessageKind.REACT -> "react"
                MessageKind.DELETE -> "delete"
                MessageKind.EDIT -> "edit"
                else -> ""
            }
        }
        // Photo keys ride the same encrypted control channels.
        // They carry no message id, so they are handled before
        // the message-targeted controls below.
        when (control) {
            "buddy_accepted" -> {
                // The peer accepted my buddy request: connect
                // this side now — the contact leaves the
                // Active (outgoing) list and becomes a chat,
                // with a system pill marking the moment.
                val owner = _owner.value
                if (owner.isBlank() || sender.isBlank()) return
                val existing = dao.contact(owner, chatId)?.toContact()
                if (existing != null && existing.kind == "chat") return
                putContact(
                    (existing ?: Contact(owner, chatId, sender, sender, "chat", "Tap to open chat"))
                        .copy(kind = "chat", lastMessage = "Tap to open chat"),
                )
                putMessage(
                    ChatMessage(
                        chatId = chatId,
                        text = "@$sender accepted your buddy request",
                        mine = false,
                        timestamp = System.currentTimeMillis(),
                        kind = MessageKind.SYSTEM,
                        status = DeliveryStatus.READ,
                        localOnly = true,
                    ),
                )
                syncContactPreview(chatId)
                // A new buddy gets my profile photo key right away.
                sendAvatarKeyTo(sender)
                return
            }
            "avatar_key" -> {
                val material = payload.optString("material").takeIf { it.isNotBlank() } ?: return
                storePhotoKey("avatar_key_${sender.lowercase()}", material, payload.optLong("version", 0L))
                photoBitmapCache.remove("avatar-${sender.lowercase()}")
                photoBitmapCache.remove("avatar-full-${sender.lowercase()}")
                synchronized(photoRefreshedThisSession) {
                    photoRefreshedThisSession.remove("avatar-${sender.lowercase()}")
                    photoRefreshedThisSession.remove("avatar-full-${sender.lowercase()}")
                }
                synchronized(avatarKeyRequested) { avatarKeyRequested.remove(sender.lowercase()) }
                _photoKeyVersion.value++
                return
            }
            "avatar_key_request" -> {
                sendAvatarKeyTo(sender)
                return
            }
            "group_photo_key" -> {
                val groupId = chatId.removePrefix("group-")
                val material = payload.optString("material").takeIf { it.isNotBlank() } ?: return
                storePhotoKey("group_photo_key_$groupId", material, payload.optLong("version", 0L))
                photoBitmapCache.remove("group-$groupId")
                photoBitmapCache.remove("group-full-$groupId")
                synchronized(photoRefreshedThisSession) {
                    photoRefreshedThisSession.remove("group-$groupId")
                    photoRefreshedThisSession.remove("group-full-$groupId")
                }
                synchronized(groupPhotoKeyRequested) { groupPhotoKeyRequested.remove(groupId) }
                _photoKeyVersion.value++
                return
            }
            "group_photo_key_request" -> {
                val groupId = chatId.removePrefix("group-")
                val key = photoKey("group_photo_key_$groupId") ?: return
                sendGroupControl(
                    groupId,
                    JSONObject().put("tabut_control", "group_photo_key").put("material", key.first).put("version", key.second),
                    notify = false,
                )
                return
            }
            "disappearing" -> {
                val seconds = payload.optInt("seconds", -1)
                if (seconds >= 0) {
                    val at = payload.optLong("at", 0L)
                    applyDisappearing(chatId, seconds, if (at > 0L) at else System.currentTimeMillis())
                }
                return
            }
            "screen_protect" -> {
                applyScreenProtect(chatId, payload.optBoolean("on", false), payload.optLong("at", 0L))
                return
            }
        }
        val targetId = payload.optString("id").takeIf { it.isNotBlank() } ?: return
        val owner = _owner.value
        val row = dao.message(owner, targetId)
        if (row == null) {
            // The delete beat its message here: remember it and
            // apply the tombstone when the message arrives.
            if (control == "delete") {
                val pending = pendingTombstones()
                if (pending.none { it.optString("id") == targetId }) {
                    pending += JSONObject().put("id", targetId).put("sender", sender)
                    savePendingTombstones(pending)
                }
            }
            return
        }
        val target = MessageCodec.decode(row.json)
        when (control) {
            "react" -> {
                val emoji = payload.optString("emoji")
                val reactions = target.reactions.toMutableMap()
                if (emoji.isEmpty()) reactions.remove(sender) else reactions[sender] = emoji
                putMessage(target.copy(reactions = reactions))
            }
            "delete" -> {
                putMessage(tombstoneOf(target, "@$sender deleted this message", sender))
                syncContactPreview(chatId)
            }
            "edit" -> {
                val text = payload.optString("text").takeIf { it.isNotBlank() } ?: return
                putMessage(target.copy(text = text, edited = true))
                syncContactPreview(chatId)
            }
            "resend_request" -> resendMessage(sender, target)
            else -> Unit
        }
    }

    /**
     * The peer could not decrypt one of my messages (stale key,
     * ratchet desync, version skew). Re-encrypt it under a
     * freshly fetched key and a fresh session, under the same
     * message id, so the peer's undecryptable copy is replaced
     * by a readable one.
     */
    private suspend fun resendMessage(requester: String, message: ChatMessage) {
        if (!message.mine || message.localOnly || message.deletedBy != null) return
        if (message.chatId != "live-$requester") return
        if (message.kind !in setOf(
                MessageKind.TEXT, MessageKind.STICKER, MessageKind.IMAGE, MessageKind.VIDEO,
                MessageKind.VOICE, MessageKind.DOCUMENT, MessageKind.DRAWING,
            )
        ) return
        e2ee.peerPublicKey(requester, force = true)
        runCatching { e2ee.peerDevices(requester, force = true) }
        // The resend request just decrypted on a current
        // session, which means that state adopted the
        // requester's initiation — encrypting the resend
        // on it produces a message the requester can read.
        // Resetting here would start a rival initiation
        // and ping-pong the session between roots. Only
        // when no session with the requester is established
        // are they all reset.
        //
        // Escalation (v4.4.1): if the peer asks AGAIN for
        // the same message at least 20s later, the first
        // resend plainly did not heal it (it arrived still
        // unreadable, or never arrived) — continuing the
        // same session would loop forever, which is how a
        // bubble stayed "could not be decrypted" for
        // minutes with both phones online. A repeat ask
        // therefore resets every session with the peer
        // (old states are archived, so queued frames can
        // still be read) and the resend starts a fresh
        // initiation the peer can adopt. Asks closer than
        // 20s are duplicates of the same ask, not proof
        // the first resend failed.
        val now = System.currentTimeMillis()
        val previousAsk = resendAsks[message.id]
        val askCount = when {
            previousAsk == null -> 1
            now - previousAsk.second < 20_000 -> previousAsk.first
            else -> previousAsk.first + 1
        }
        resendAsks[message.id] = askCount to now
        if (askCount >= 2 || !e2ee.hasAnyEstablishedSession(requester)) {
            e2ee.resetAllPeerRatchets(requester)
        }
        // Fresh frame ids (salted): the server dedups on
        // frame id forever, so the original frame ids would
        // be answered "sent" without forwarding. The logical
        // id is unchanged, so the resend replaces the
        // requester's undecryptable copy.
        val salt = UUID.randomUUID().toString().take(8)
        val frames = if (message.mediaId != null) {
            val material = message.mediaKey ?: return
            buildMediaFrames(requester, message.id, message.kind, message.mediaId, material, salt)
        } else {
            if (message.text.isBlank()) return
            buildTextFrames(
                to = requester,
                logicalId = message.id,
                kind = message.kind,
                plaintext = message.text,
                replyPreview = message.replyTo,
                replySender = message.replySender,
                replyMine = message.replyMine,
                replyKind = message.replyKind,
                replyId = message.replyId,
                includeSync = false,
                salt = salt,
            )
        } ?: return
        // A resend of a media message must keep the envelope
        // extras the original carried (file name rides in
        // the wrapped material; view-once and waveform ride
        // in the envelope).
        val stamped = frames.map { frame ->
            if (message.mediaId != null && !frame.sync) frame.copy(
                fileName = message.fileName,
                durationSec = message.durationSec,
                viewOnce = message.viewOnce,
                waveform = message.waveform,
            ) else frame
        }
        stamped.forEach { frame ->
            dao.enqueue(OutboxEntity(frame.id, _owner.value, MessageCodec.encodeOutgoing(frame), System.currentTimeMillis()))
            if (socket.send(frame)) sentOutboxIds += frame.id
        }
        // Zero-storage: the envelope alone is not the file —
        // relay the ciphertext to the requester again too.
        if (message.mediaId != null && message.mediaKey != null && message.mediaPath != null &&
            java.io.File(message.mediaPath).exists()
        ) {
            registerPendingMedia(
                PendingMedia(
                    mid = message.id,
                    chatId = message.chatId,
                    kindWire = relayKindWire(message.kind),
                    material = message.mediaKey,
                    localPath = message.mediaPath,
                    targets = mutableSetOf(MediaTarget(requester)),
                )
            )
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

    // -----------------------------------------------------------------
    // Zero-storage live media relay (v4.0.8, server v2.3.0)
    //
    // Chat files are never stored on the server. The sender
    // streams ciphertext chunks over the socket; the recipient
    // saves the decrypted file locally and answers media_ack.
    // Until every target acks, the message stays PENDING and
    // the relay retries on reconnect / presence / timer. The
    // pending set is rebuilt from PENDING media messages after
    // an app restart, so nothing needs a new table.
    // -----------------------------------------------------------------

    private data class MediaTarget(val to: String, val toDevice: String? = null)

    private class PendingMedia(
        val mid: String,
        val chatId: String,
        val kindWire: String,
        val material: String,
        val localPath: String,
        val targets: MutableSet<MediaTarget>,
        val acked: MutableSet<MediaTarget> = mutableSetOf(),
    )

    private val pendingMedia = java.util.concurrent.ConcurrentHashMap<String, PendingMedia>()
    private val mediaRelayMutex = kotlinx.coroutines.sync.Mutex()
    private val mediaStartWaiters =
        java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<Boolean>>()

    private class IncomingMedia(
        val from: String,
        val mid: String,
        val kind: String,
        val size: Long,
        val file: java.io.File,
        var received: Long = 0,
    )

    @Volatile private var incomingMedia: IncomingMedia? = null
    private val heldMediaFiles = java.util.concurrent.ConcurrentHashMap<String, java.io.File>()

    private fun relayKindWire(kind: MessageKind): String = when (kind) {
        MessageKind.IMAGE, MessageKind.DRAWING -> "image"
        MessageKind.VIDEO -> "video"
        MessageKind.VOICE -> "voice"
        else -> "document"
    }

    private fun registerPendingMedia(pending: PendingMedia) {
        pendingMedia[pending.mid] = pending
        scope.launch { attemptMediaRelay(pending.mid) }
    }

    /** Rebuild pending relays from PENDING media messages
     * (app restart / reconnect). Targets: the peer (or every
     * group member) on their legacy slot. */
    private fun retryPendingMediaFromDb() {
        scope.launch {
            val owner = _owner.value
            if (owner.isBlank()) return@launch
            val pending = dao.allMessages(owner)
                .mapNotNull { MessageCodec.decodeOrNull(it.json) }
                .filter { message ->
                    message.mine && !message.localOnly && message.deletedBy == null &&
                        message.status == DeliveryStatus.PENDING &&
                        message.mediaId != null && message.mediaKey != null &&
                        message.mediaPath != null && java.io.File(message.mediaPath).exists()
                }
            for (message in pending) {
                if (pendingMedia.containsKey(message.id)) continue
                val targets = if (message.chatId.startsWith("group-")) {
                    val contact = dao.contact(owner, message.chatId)?.toContact()
                    val members = contact?.let {
                        freshGroupMembers(message.chatId.removePrefix("group-"), it)
                    }.orEmpty()
                    members.map { MediaTarget(it) }.toMutableSet()
                } else {
                    mutableSetOf(MediaTarget(message.chatId.removePrefix("live-")))
                }
                if (targets.isEmpty()) continue
                pendingMedia[message.id] = PendingMedia(
                    mid = message.id,
                    chatId = message.chatId,
                    kindWire = relayKindWire(message.kind),
                    material = message.mediaKey!!,
                    localPath = message.mediaPath!!,
                    targets = targets,
                )
            }
            // Group envelopes have no outbox row: re-send the
            // sealed envelope for pending group media so
            // offline members get the key, not just bytes.
            val token = activeToken
            if (token != null) {
                for (message in pending.filter { it.chatId.startsWith("group-") }) {
                    val contact = dao.contact(owner, message.chatId)?.toContact() ?: continue
                    val members = freshGroupMembers(message.chatId.removePrefix("group-"), contact)
                    val (cipher, _) = e2ee.encryptGroupWithSelf(members, owner, "", message.mediaKey!!)
                    if (cipher != null) {
                        runCatching {
                            api.sendGroupMessage(
                                token = token,
                                groupId = message.chatId.removePrefix("group-"),
                                text = cipher,
                                mediaKind = message.kind.wire,
                                mediaId = message.id,
                                mid = message.id,
                            )
                        }
                    }
                }
            }
            for (mid in pendingMedia.keys.toList()) attemptMediaRelay(mid)
        }
    }

    private suspend fun attemptMediaRelay(mid: String) {
        val pending = pendingMedia[mid] ?: return
        if (!mediaRelayMutex.tryLock()) return
        try {
            val plain = runCatching { java.io.File(pending.localPath).readBytes() }.getOrNull()
                ?: return
            val cipher = e2ee.encryptMediaBytes(plain, pending.material)
            for (target in pending.targets.toList()) {
                if (target in pending.acked) continue
                val waiter = kotlinx.coroutines.CompletableDeferred<Boolean>()
                mediaStartWaiters[mid] = waiter
                socket.sendMediaStart(target.to, mid, pending.kindWire, cipher.size.toLong(), target.toDevice)
                val started = kotlinx.coroutines.withTimeoutOrNull(15_000) { waiter.await() } ?: false
                mediaStartWaiters.remove(mid)
                if (!started) continue // offline: stays pending, retried later
                var offset = 0
                while (offset < cipher.size) {
                    val end = minOf(offset + 256 * 1024, cipher.size)
                    socket.sendMediaChunk(cipher.copyOfRange(offset, end))
                    offset = end
                }
                socket.sendMediaEnd(mid)
                // media_ack arrives as an event; give it a
                // moment before relaying to the next target so
                // one socket never carries two transfers.
                kotlinx.coroutines.delay(300)
            }
        } finally {
            mediaRelayMutex.unlock()
        }
    }

    private fun onMediaAck(mid: String, by: String) {
        val pending = pendingMedia[mid] ?: return
        pending.targets.filter { it.to == by }.forEach { pending.acked += it }
        if (pending.acked.containsAll(pending.targets)) {
            pendingMedia.remove(mid)
            scope.launch { updateMessage(mid, DeliveryStatus.DELIVERED) }
        }
    }

    private fun onIncomingMediaStart(event: SocketEvent.MediaStart) {
        val current = incomingMedia
        if (current != null && current.mid != event.mid) {
            // One transfer per socket: ask the other sender
            // to retry instead of interleaving chunks.
            socket.sendMediaNack(event.fromUsername, event.mid)
            return
        }
        val dir = java.io.File(mediaDir(), "incoming").apply { mkdirs() }
        val file = java.io.File(dir, event.mid.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".part")
        runCatching { file.writeBytes(ByteArray(0)) }
        incomingMedia = IncomingMedia(event.fromUsername, event.mid, event.kind, event.size, file)
    }

    private fun onIncomingMediaChunk(bytes: ByteArray) {
        val current = incomingMedia ?: return
        if (current.size > 0 && current.received + bytes.size > current.size) {
            incomingMedia = null
            runCatching { current.file.delete() }
            socket.sendMediaNack(current.from, current.mid)
            return
        }
        runCatching { current.file.appendBytes(bytes) }
        current.received += bytes.size
    }

    private fun onIncomingMediaEnd(mid: String) {
        val current = incomingMedia ?: return
        if (current.mid != mid) return
        incomingMedia = null
        if (current.size > 0 && current.received != current.size) {
            runCatching { current.file.delete() }
            socket.sendMediaNack(current.from, mid)
            return
        }
        heldMediaFiles[mid] = current.file
        scope.launch { finalizeHeldMedia(mid, current.from) }
    }

    /** The ciphertext file is here; decrypt it into place once
     * the envelope (and its key material) is known, then ack. */
    private suspend fun finalizeHeldMedia(mid: String, fromUsername: String? = null) {
        val held = heldMediaFiles[mid] ?: return
        val owner = _owner.value
        val stored = dao.message(owner, mid)?.let { MessageCodec.decodeOrNull(it.json) }
            ?: return // envelope not here yet; receive() retries
        if (stored.mediaPath != null && java.io.File(stored.mediaPath).exists()) {
            heldMediaFiles.remove(mid)
            runCatching { held.delete() }
            val sender = fromUsername ?: stored.chatId.removePrefix("live-")
            if (sender.isNotBlank() && sender != owner) socket.sendMediaAck(sender, mid)
            return
        }
        val material = stored.mediaKey ?: stored.rawMediaKeyWire?.let { wire ->
            runCatching { e2ee.decryptText(stored.chatId.removePrefix("live-"), wire) }.getOrNull()
        }
        if (material == null) {
            val sender = fromUsername ?: stored.chatId.removePrefix("live-")
            if (sender.isNotBlank() && sender != owner) socket.sendMediaNack(sender, mid)
            return
        }
        val cipher = runCatching { held.readBytes() }.getOrNull() ?: return
        val plain = runCatching { e2ee.decryptMediaBytes(cipher, material) }.getOrNull()
        if (plain == null) {
            heldMediaFiles.remove(mid)
            runCatching { held.delete() }
            val sender = fromUsername ?: stored.chatId.removePrefix("live-")
            if (sender.isNotBlank() && sender != owner) socket.sendMediaNack(sender, mid)
            return
        }
        val extension = stored.fileName?.substringAfterLast('.', "bin")?.take(8) ?: "bin"
        val file = java.io.File(mediaDir(), "${stored.id}.$extension")
        file.writeBytes(plain)
        putMessage(stored.copy(mediaPath = file.absolutePath, mediaUnavailable = false))
        heldMediaFiles.remove(mid)
        runCatching { held.delete() }
        val sender = fromUsername ?: stored.chatId.removePrefix("live-")
        if (sender.isNotBlank() && sender != owner) {
            socket.sendMediaAck(sender, mid)
            socket.sendReceipt(mid, "delivered", sender)
        }
    }

    // Media ids with a download already running, so the chat
    // sweep and the arrival download never fetch twice.
    private val mediaDownloadsInFlight =
        java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * Where chat media files live on this phone. Permanent
     * app storage, NOT the cache folder: the system (and
     * cache-cleaner apps) can purge the cache at any time,
     * which used to leave documents pointing at files that
     * no longer exist — taps then failed with ENOENT.
     */
    private fun mediaDir(): java.io.File =
        java.io.File(appContext.filesDir, "media").apply { mkdirs() }

    /**
     * Makes sure a media message's file is on this phone,
     * downloading and decrypting it if needed. Returns the
     * up-to-date message. A network failure leaves the message
     * pending so the next attempt retries; only a decrypt
     * failure (bad key material) marks it unavailable for good.
     */
    suspend fun ensureMedia(message: ChatMessage): ChatMessage {
        val path = message.mediaPath
        if (path != null && java.io.File(path).exists()) {
            // Files downloaded by older builds sit in the
            // cache folder; move survivors into permanent
            // storage so they keep opening.
            val file = java.io.File(path)
            val dir = mediaDir()
            if (!file.absolutePath.startsWith(dir.absolutePath)) {
                val moved = java.io.File(dir, file.name)
                val ok = runCatching {
                    file.copyTo(moved, overwrite = true)
                    file.delete()
                }.isSuccess
                if (ok) {
                    val updated = message.copy(mediaPath = moved.absolutePath)
                    putMessage(updated)
                    return updated
                }
            }
            return message
        }
        if (message.mediaId == null || message.mediaUnavailable) return message
        return downloadAndDecryptMedia(message, message.mediaKey)
    }

    /**
     * Zero-storage: there is nothing to download. If the
     * ciphertext already arrived live, finalize it; otherwise
     * ask the sender to relay the file again (their outbox
     * holds it until we ack) and leave the bubble in its
     * downloading state.
     */
    private suspend fun downloadAndDecryptMedia(message: ChatMessage, mediaMaterial: String?): ChatMessage {
        finalizeHeldMedia(message.id)
        val fresh = dao.message(_owner.value, message.id)?.let { MessageCodec.decodeOrNull(it.json) }
        if (fresh?.mediaPath != null && java.io.File(fresh.mediaPath).exists()) return fresh
        if (!message.mine && message.chatId.startsWith("live-") &&
            System.currentTimeMillis() - message.timestamp > 60_000
        ) {
            requestResend(message.chatId.removePrefix("live-"), message.id)
        }
        return fresh ?: message
    }

    /**
     * Forwards a message to another chat. Media is re-sent from
     * the local decrypted file, so it is encrypted fresh for the
     * new chat — the original chat's keys never travel. Deleted,
     * undecryptable and view-once messages never forward.
     */
    suspend fun forwardMessage(message: ChatMessage, target: Contact): Boolean {
        if (message.deletedBy != null || message.decryptFailed || message.viewOnce) return false
        // Screen protect: nothing forwards out of a protected
        // chat — forwarding to an unprotected chat would defeat
        // the save block. The UI hides the forward button while
        // it is on; this is the enforcement behind it.
        if (isScreenProtected(message.chatId)) return false
        return runCatching {
            when (message.kind) {
                MessageKind.TEXT -> {
                    if (message.text.isBlank()) return false
                    val sent = sendText(target.username, message.text, target.chatId)
                    !sent.localOnly
                }
                MessageKind.STICKER -> {
                    val sticker = com.example.app.ui.components.StickerCatalog.parse(message.text)
                        ?: return false
                    val sent = sendSticker(
                        target.username,
                        target.chatId,
                        com.example.app.ui.components.StickerCatalog.reference(sticker.first, sticker.second),
                    )
                    !sent.localOnly
                }
                MessageKind.CONTACT -> {
                    val (name, phones) = com.example.app.data.model.parseContactCard(message.text)
                    val sent = sendContact(target.username, target.chatId, name, phones)
                    !sent.localOnly
                }
                MessageKind.IMAGE, MessageKind.VIDEO, MessageKind.VOICE,
                MessageKind.DOCUMENT, MessageKind.DRAWING -> {
                    val ready = ensureMedia(message)
                    val file = ready.mediaPath?.let { java.io.File(it) }?.takeIf { it.exists() }
                        ?: return false
                    val sent = sendMedia(
                        to = target.username,
                        chatId = target.chatId,
                        bytes = file.readBytes(),
                        mime = mimeForFile(ready.fileName ?: file.name, ready.kind),
                        fileName = ready.fileName ?: file.name,
                        kind = ready.kind,
                        durationSec = ready.durationSec,
                        waveform = ready.waveform,
                    ) { }
                    if (!sent.localOnly && ready.text.isNotBlank()) {
                        sendText(target.username, ready.text, target.chatId)
                    }
                    !sent.localOnly
                }
                // System lines and control kinds (request,
                // edit, delete, react, …) are not messages a
                // person can forward.
                else -> false
            }
        }.getOrDefault(false)
    }

    private fun mimeForFile(name: String, kind: MessageKind): String {
        val extension = name.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "mp4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "mkv" -> "video/x-matroska"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "ogg" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "pdf" -> "application/pdf"
            else -> android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(extension)
                ?: when (kind) {
                    MessageKind.IMAGE, MessageKind.DRAWING -> "image/jpeg"
                    MessageKind.VIDEO -> "video/mp4"
                    MessageKind.VOICE -> "audio/mp4"
                    else -> "application/octet-stream"
                }
        }
    }

    suspend fun acceptRequest(username: String) {
        val chatId = "live-$username"
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        putContact(contact.copy(kind = "chat", lastMessage = "Tap to open chat"))
        if (_owner.value.isNotBlank()) {
            putMessage(
                ChatMessage(
                    chatId = chatId,
                    text = "You accepted @$username's buddy request",
                    mine = false,
                    timestamp = System.currentTimeMillis(),
                    kind = MessageKind.SYSTEM,
                    status = DeliveryStatus.READ,
                    localOnly = true,
                ),
            )
        }
        // Tell the requester right away, so their side
        // connects at the same moment instead of waiting
        // for my first message. The control is encrypted
        // like every other control; if it cannot go out
        // now, my first message still connects them.
        //
        // Fresh session first (v4.4.2): a request arriving
        // again after a server move / peer reinstall means
        // the old session is exactly what is broken, and a
        // buddy_accepted sealed on it never lands — the peer
        // keeps sending requests and this side keeps
        // accepting them. Refresh their key/device list from
        // this server and start clean (old states archived).
        runCatching { e2ee.peerPublicKey(username, force = true) }
        runCatching { e2ee.peerDevices(username, force = true) }
        e2ee.resetAllPeerRatchets(username)
        sendControl(
            username,
            MessageKind.REACT,
            JSONObject().put("tabut_control", "buddy_accepted").toString(),
            encrypt = true,
            notify = false,
        )
        // A new buddy gets my profile photo key right away.
        sendAvatarKeyTo(username)
    }

    suspend fun declineRequest(username: String) {
        val chatId = "live-$username"
        // A re-request from a former buddy (stale row) carries
        // real chat history: declining must not wipe it.
        val history = dao.observeMessages(_owner.value, chatId).first()
        val contact = dao.contact(_owner.value, chatId)?.toContact()
        if (contact != null && history.size > 1) {
            putContact(contact.copy(kind = "stale", unread = 0))
            return
        }
        dao.deleteContact(_owner.value, chatId)
        dao.clearMessages(_owner.value, chatId)
    }

    /**
     * Marks a whole chat read: clears the chat-list unread
     * badge, cancels its notification, moves incoming messages
     * to READ and sends the seen receipt to each sender.
     *
     * Legacy heal: builds before this fix stored incoming
     * messages as READ on arrival, so the badge stuck above
     * zero and no seen receipt was ever sent. When the badge
     * is still above zero, every incoming message is receipted
     * once here, even ones already marked READ locally.
     */
    suspend fun markChatRead(chatId: String) {
        val owner = _owner.value
        if (owner.isBlank()) return
        val messages = dao.observeMessages(owner, chatId).first()
            .mapNotNull { MessageCodec.decodeOrNull(it.json) }
        markReadMessages(chatId, messages)
    }

    suspend fun markReadMessages(chatId: String, messages: List<ChatMessage>) {
        val incoming = messages.filter { !it.mine && !it.localOnly && it.kind != MessageKind.SYSTEM }
        val contact = dao.contact(_owner.value, chatId)?.toContact()
        val badgeWasStuck = (contact?.unread ?: 0) > 0
        if (contact != null && contact.unread != 0) putContact(contact.copy(unread = 0))
        com.example.app.notify.MessageNotifier.cancelMessage(appContext, chatId)
        if (incoming.isEmpty()) return
        val toReceipt = if (badgeWasStuck) incoming else incoming.filter { it.status != DeliveryStatus.READ }
        toReceipt.forEach { message ->
            // Receipts go to the actual sender. A group's
            // contact username is the group id, never a person.
            val to = message.senderUsername?.takeIf { it.isNotBlank() }
                ?: if (chatId.startsWith("group-")) "" else contact?.username.orEmpty()
            if (to.isNotBlank()) socket.sendReceipt(message.id, "read", to)
        }
        incoming.filter { it.status != DeliveryStatus.READ }
            .forEach { putMessage(it.copy(status = DeliveryStatus.READ)) }
    }

    /**
     * Retries every undecryptable message in a chat from its
     * preserved cipher. Runs when the chat opens: keys may
     * have settled since arrival, and anything still stuck
     * asks the sender for a resend.
     */
    suspend fun retryDecryptFailed(chatId: String) {
        val owner = _owner.value
        if (owner.isBlank()) return
        val contact = dao.contact(owner, chatId)?.toContact()
        val stuck = dao.observeMessages(owner, chatId).first()
            .mapNotNull { MessageCodec.decodeOrNull(it.json) }
            .filter { !it.mine && ((it.decryptFailed && it.rawCipher != null) || (it.mediaUnavailable && it.rawMediaKeyWire != null)) }
        if (stuck.isEmpty()) return
        var changed = false
        for (message in stuck) {
            val sender = message.senderUsername?.takeIf { it.isNotBlank() }
                ?: if (chatId.startsWith("group-")) "" else contact?.username.orEmpty()
            if (sender.isBlank()) continue
            val raw = message.rawCipher
            val clear = when {
                raw == null -> null
                raw.startsWith("e2eeg1.") -> runCatching { e2ee.decryptGroup(owner, sender, raw) }.getOrNull()
                else -> runCatching { e2ee.decryptText(sender, raw) }.getOrNull()
                    ?.let { com.example.app.data.remote.DecryptedGroupText(it, null, null) }
            }
            val mediaMaterial = clear?.mediaKey
                ?: message.rawMediaKeyWire?.let { runCatching { e2ee.decryptText(sender, it) }.getOrNull() }
            if (clear == null && mediaMaterial == null) {
                if (!chatId.startsWith("group-")) requestResend(sender, message.id)
                continue
            }
            var updated = message.copy(
                text = clear?.text ?: message.text,
                decryptFailed = if (clear != null) false else message.decryptFailed,
                rawCipher = if (clear != null) null else message.rawCipher,
                replyTo = clear?.replyTo ?: message.replyTo,
                mediaKey = mediaMaterial ?: message.mediaKey,
                mediaUnavailable = if (mediaMaterial != null) false else message.mediaUnavailable,
                rawMediaKeyWire = if (mediaMaterial != null) null else message.rawMediaKeyWire,
            )
            val extras = mediaMaterial?.let { e2ee.mediaMaterialExtras(it) }
            if (extras != null) {
                updated = updated.copy(
                    fileName = extras.fileName.ifBlank { updated.fileName },
                    durationSec = if (extras.durationSec > 0) extras.durationSec else updated.durationSec,
                    waveform = extras.waveform.ifEmpty { updated.waveform },
                )
            }
            putMessage(updated)
            changed = true
            if (updated.mediaId != null && !updated.mediaUnavailable) {
                scope.launch { finalizeHeldMedia(updated.id) }
            }
        }
        if (changed) syncContactPreview(chatId)
    }

    suspend fun setNickname(chatId: String, name: String) {
        val contact = dao.contact(_owner.value, chatId)?.toContact() ?: return
        localStore.setNickname(chatId, name)
        putContact(contact.copy(name = name.ifBlank { contact.username }))
    }

    suspend fun sendBuddyRequest(username: String) {
        val chatId = "live-$username"
        val existing = dao.contact(_owner.value, chatId)?.toContact()
        if (existing?.kind == "chat") return
        if (existing?.kind == "request") {
            // They already asked me: asking back accepts.
            acceptRequest(username)
            return
        }
        // No account on this server: say so instead of
        // leaving a "Waiting" row that can never arrive.
        // A network failure does not block the request.
        val token = activeToken
        if (token != null) {
            val exists = try {
                api.accountExists(token, username)
            } catch (e: ApiException) {
                if (e.statusCode == 401) onSessionRejected?.invoke()
                null
            } catch (_: Exception) {
                null
            }
            if (exists == false) {
                _warnings.tryEmit("No Tabut account with that username.")
                return
            }
        }
        // The request must actually travel: seal a REQUEST
        // envelope for the other phone (per-device when they
        // have devices, exactly like a first message). The
        // receiving phone files it under Buddies → Request
        // with Accept / Decline. Writing only a local
        // "outgoing" row — the old behaviour — sent nothing,
        // so no request ever arrived on either side.
        val text = "Hi! I'd like to add you as a buddy on Tabut."
        val logicalId = UUID.randomUUID().toString()
        val frames = buildTextFrames(
            to = username,
            logicalId = logicalId,
            kind = MessageKind.REQUEST,
            plaintext = text,
            replyPreview = null,
            replySender = null,
            replyMine = false,
            replyKind = null,
            replyId = null,
            includeSync = false,
        )
        val now = System.currentTimeMillis()
        if (frames == null) {
            putContact(
                (existing ?: Contact(_owner.value, chatId, username, username, "outgoing", "Buddy request sent"))
                    .copy(kind = "outgoing", lastMessage = "Buddy request sent", lastTime = now),
            )
            _warnings.tryEmit("The buddy request could not be encrypted, so it was not sent. Check your connection and try again.")
            return
        }
        putMessage(
            ChatMessage(
                id = logicalId,
                chatId = chatId,
                text = text,
                mine = true,
                timestamp = now,
                kind = MessageKind.TEXT,
                status = DeliveryStatus.PENDING,
                encrypted = true,
            ),
        )
        frames.forEach { frame ->
            dao.enqueue(OutboxEntity(frame.id, _owner.value, MessageCodec.encodeOutgoing(frame), now))
        }
        putContact(
            (existing ?: Contact(_owner.value, chatId, username, username, "outgoing", "Buddy request sent"))
                .copy(kind = "outgoing", lastMessage = text, lastTime = now),
        )
        flushOutbox()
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
        // Pending delete-for-everyone sends for a chat that no
        // longer exists here have nothing left to act on.
        savePendingDeleteSends(pendingDeleteSends().filter { it.optString("chatId") != chatId })
    }

    fun sendShareInvite(to: String, payload: org.json.JSONObject) = socket.sendSignal(to, payload)
    fun sendCallSignal(to: String, payload: org.json.JSONObject) = socket.sendSignal(to, payload)

    suspend fun sendTyping(to: String) {
        socket.sendTyping(to)
        // The peer's web only sees typing addressed to its
        // device slot; cached devices only, no fetch here.
        e2ee.cachedPeerDevices(to).forEach { socket.sendTyping(to, it.deviceId) }
    }
    suspend fun warmPeerKey(username: String) {
        e2ee.warmPeerKey(username)
        e2ee.warmPeerDevices(username)
        // A delete that was waiting on this peer's key can go now.
        retryPendingDeletes()
        // A screen-protect toggle that could not reach this
        // peer earlier goes now, silently.
        resyncScreenProtect(username)
        // Same for the auto-delete timer: it must hold in
        // both inboxes, not only the setter's.
        resyncDisappearing(username)
    }

    suspend fun searchUser(username: String): Contact {
        val clean = username.lowercase()
        // Someone already in the contact list keeps their real kind
        // (chat / outgoing / request); a stranger is "new" so the
        // profile offers Add Buddy instead of pretending friendship.
        dao.contact(_owner.value, "live-$clean")?.toContact()?.let { existing ->
            if (existing.kind != "stale") return existing
            // Former buddy from another server: only offer
            // Add Buddy again once the account exists here.
            val token = activeToken ?: return existing
            val exists = try {
                api.accountExists(token, clean)
            } catch (e: ApiException) {
                if (e.statusCode == 401) onSessionRejected?.invoke()
                null
            } catch (_: Exception) {
                null
            }
            if (exists == false) throw ApiException("No such username.", 404)
            return existing
        }
        val profile = api.profile(currentTokenOrThrow(), clean)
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
        val message = MessageCodec.decodeOrNull(row.json) ?: return
        if (message.status.ordinal >= status.ordinal) return
        putMessage(message.copy(status = status))
    }

    private val receiptCache = java.util.concurrent.ConcurrentHashMap<String, DeliveryStatus>()

    fun statusFor(id: String, fallback: DeliveryStatus): DeliveryStatus = receiptCache[id] ?: fallback

    private suspend fun touchContact(username: String, chatId: String, preview: String) {
        val existing = dao.contact(_owner.value, chatId)?.toContact()
        val contact = existing?.copy(lastMessage = preview, lastTime = System.currentTimeMillis())
            ?: if (chatId.startsWith("group-")) Contact(
                owner = _owner.value, chatId = chatId, username = chatId.removePrefix("group-"),
                name = "Group", kind = "group", lastMessage = preview,
                lastTime = System.currentTimeMillis(),
            ) else Contact(
                owner = _owner.value, chatId = chatId, username = username,
                name = username, kind = "chat", lastMessage = preview,
                lastTime = System.currentTimeMillis(),
            )
        putContact(contact)
    }

    suspend fun putMessage(message: ChatMessage) {
        val owner = _owner.value
        dao.putMessage(MessageEntity(owner, message.id, message.chatId, MessageCodec.encode(message), message.timestamp))
        // Media downloads itself the moment it lands — voice,
        // photo, video, document — so opening the chat (or
        // tapping the bubble) never waits on the network.
        // The in-flight guard in downloadAndDecryptMedia
        // keeps repeat stores of the same message from
        // downloading twice, and a stored mediaPath stops
        // this from firing again.
        if (!message.mine && message.mediaId != null && message.mediaPath == null &&
            !message.mediaUnavailable && message.deletedBy == null && !message.decryptFailed &&
            message.kind in setOf(
                MessageKind.IMAGE, MessageKind.VIDEO, MessageKind.VOICE,
                MessageKind.DOCUMENT, MessageKind.DRAWING,
            )
        ) {
            scope.launch { finalizeHeldMedia(message.id) }
        }
    }

    /**
     * Stores one call-history entry (missed call, call duration,
     * declined, no answer) in the chat like a message, and shows
     * it as the chat's last message in the inbox. The entry is
     * local to this phone — each phone records its own view of
     * the call, so nothing is sent and nothing duplicates.
     * A missed call also raises the unread badge when the chat
     * is not open, exactly like an unread message.
     */
    suspend fun addCallRecord(
        chatId: String,
        text: String,
        mine: Boolean,
        missed: Boolean,
        peerUsername: String,
        peerName: String,
        isGroup: Boolean,
    ) {
        val owner = _owner.value
        if (owner.isBlank() || chatId.isBlank() || text.isBlank()) return
        val now = System.currentTimeMillis()
        if (missed) lastLocalMissedAt[chatId] = now
        putMessage(
            ChatMessage(
                chatId = chatId,
                text = text,
                mine = mine,
                timestamp = now,
                kind = MessageKind.SYSTEM,
                status = DeliveryStatus.READ,
                localOnly = true,
                senderUsername = if (mine) owner else peerUsername,
            ),
        )
        val existing = dao.contact(owner, chatId)?.toContact()
        val bumpUnread = missed && !isChatVisible(chatId)
        val contact = existing?.copy(
            // A call (missed or answered) is a real conversation:
            // promote request/outgoing rows so the entry shows in
            // the inbox instead of staying hidden in Requests.
            kind = if (existing.kind in setOf("request", "outgoing")) "chat" else existing.kind,
            lastMessage = text,
            lastTime = now,
            unread = if (bumpUnread) existing.unread + 1 else existing.unread,
        ) ?: Contact(
            owner = owner,
            chatId = chatId,
            username = if (isGroup) "" else peerUsername,
            name = peerName.ifBlank { peerUsername },
            kind = if (isGroup) "group" else "chat",
            lastMessage = text,
            lastTime = now,
            unread = if (bumpUnread) 1 else 0,
        )
        putContact(contact)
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

        /** True while the app is on screen. An open chat only
         * counts as "being read" while the app is in the
         * foreground: minimize the app with a chat open and
         * new messages must notify (and vibrate) like any
         * other, instead of being silently swallowed because
         * the chat screen is still composed behind the
         * launcher. */
        // Default false: a process woken by FCM for a closed
        // app is not on screen, and defaulting true made the
        // still-open chat swallow its notification (v4.1.8).
        @Volatile var appInForeground: Boolean = false

        fun isChatVisible(chatId: String): Boolean =
            appInForeground && currentOpenChatId == chatId
    }
}

/** Small non-suspending wrapper used to expose warnings without leaking the internal flow type. */
class MutableSharedFlowExtra<T> {
    private val _flow = kotlinx.coroutines.flow.MutableSharedFlow<T>(extraBufferCapacity = 32)
    val flow: kotlinx.coroutines.flow.SharedFlow<T> get() = _flow
    fun tryEmit(value: T): Boolean = _flow.tryEmit(value)
}
