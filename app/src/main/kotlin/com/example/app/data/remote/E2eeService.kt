package com.example.app.data.remote

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.app.data.model.PrekeyBundle
import com.example.app.data.local.LegacySecureStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedText(val text: String, val replyTo: String?)
data class DecryptedGroupText(val text: String, val replyTo: String?, val mediaKey: String?)

private data class PeerKey(val key: String, val fetchedAt: Long)

private data class RatchetState(
    var root: ByteArray,
    var myDhPriv: ByteArray,
    var myDhPub: ByteArray,
    var sendChain: ByteArray? = null,
    var recvChain: ByteArray? = null,
    var sendCounter: Int = 0,
    var recvCounter: Int = 0,
    var peerDhPub: ByteArray? = null,
    var needsRatchet: Boolean = false,
    var skipped: MutableMap<Int, ByteArray> = mutableMapOf(),
    var prevRecvChain: ByteArray? = null,
    var prevRecvCounter: Int = 0,
    var prevRecvDhPub: ByteArray? = null,
    var prevSkipped: MutableMap<Int, ByteArray> = mutableMapOf(),
    var x3dhSpkPub: ByteArray? = null,
    var x3dhSpkId: Int = 0,
    var x3dhOpkId: Int = 0,
    // Root and DH private from before my last send-side
    // ratchet step. When both sides ratchet at the same
    // time (rapid two-way chat), the peer's new chain was
    // derived against my PREVIOUS public key and root —
    // deriving with only the current pair fails, so the
    // receive path retries once with these.
    var prevRoot: ByteArray? = null,
    var prevMyDhPriv: ByteArray? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("root", b64(root)); put("myDhPriv", b64(myDhPriv)); put("myDhPub", b64(myDhPub))
        put("sendChain", b64n(sendChain)); put("recvChain", b64n(recvChain))
        put("sendCounter", sendCounter); put("recvCounter", recvCounter)
        put("peerDhPub", b64n(peerDhPub)); put("needsRatchet", needsRatchet)
        put("skipped", skippedJson(skipped)); put("prevRecvChain", b64n(prevRecvChain))
        put("prevRecvCounter", prevRecvCounter); put("prevRecvDhPub", b64n(prevRecvDhPub))
        put("prevSkipped", skippedJson(prevSkipped)); put("x3dhSpkPub", b64n(x3dhSpkPub))
        put("x3dhSpkId", x3dhSpkId); put("x3dhOpkId", x3dhOpkId)
        put("prevRoot", b64n(prevRoot)); put("prevMyDhPriv", b64n(prevMyDhPriv))
    }

    companion object {
        fun fromJson(raw: String): RatchetState {
            val j = JSONObject(raw)
            return RatchetState(
                root = unb64(j.getString("root"))!!,
                myDhPriv = unb64(j.getString("myDhPriv"))!!,
                myDhPub = unb64(j.getString("myDhPub"))!!,
                sendChain = unb64n(j.optString("sendChain")),
                recvChain = unb64n(j.optString("recvChain")),
                sendCounter = j.optInt("sendCounter", 0),
                recvCounter = j.optInt("recvCounter", 0),
                peerDhPub = unb64n(j.optString("peerDhPub")),
                needsRatchet = j.optBoolean("needsRatchet", false),
                skipped = readSkipped(j.optJSONObject("skipped")),
                prevRecvChain = unb64n(j.optString("prevRecvChain")),
                prevRecvCounter = j.optInt("prevRecvCounter", 0),
                prevRecvDhPub = unb64n(j.optString("prevRecvDhPub")),
                prevSkipped = readSkipped(j.optJSONObject("prevSkipped")),
                x3dhSpkPub = unb64n(j.optString("x3dhSpkPub")),
                x3dhSpkId = j.optInt("x3dhSpkId", 0),
                x3dhOpkId = j.optInt("x3dhOpkId", 0),
                prevRoot = unb64n(j.optString("prevRoot")),
                prevMyDhPriv = unb64n(j.optString("prevMyDhPriv")),
            )
        }

        private fun readSkipped(j: JSONObject?): MutableMap<Int, ByteArray> {
            val out = mutableMapOf<Int, ByteArray>()
            if (j != null) for (key in j.keys()) out[key.toIntOrNull() ?: continue] = unb64(j.getString(key))!!
            return out
        }
    }
}

/** Wire-compatible with the Flutter build's X25519 + HKDF + AES-GCM ratchet protocol. */
class E2eeService(
    context: Context,
    private val api: ApiClient,
    private val tokenProvider: suspend () -> String?,
    private val usernameProvider: () -> String? = { null },
) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
    private val secure: SharedPreferences = openSecurePreferences()
    private val random = SecureRandom()
    private val peerKeys = ConcurrentHashMap<String, PeerKey>()
    private val states = ConcurrentHashMap<String, RatchetState>()
    private val peerLocks = ConcurrentHashMap<String, Mutex>()
    private val peerFetchLocks = ConcurrentHashMap<String, Mutex>()
    private val ensureMutex = Mutex()
    private val prekeyMutex = Mutex()

    @Volatile private var ownPriv: ByteArray? = null
    @Volatile private var ownPub: ByteArray? = null
    @Volatile private var ownUploaded = false
    @Volatile private var prekeysLoaded = false
    private var spkId = 0
    private var spkSeed: ByteArray? = null
    private var nextOpkId = 1
    private val opkSeeds = mutableMapOf<Int, ByteArray>()

    private fun openSecurePreferences(): SharedPreferences {
        // Never open FlutterSecureStorage here: flutter_secure_storage uses its own
        // RSA/AES value format, not EncryptedSharedPreferences. A separate store keeps
        // the Flutter installation intact if the user ever switches back.
        val master = MasterKey.Builder(appContext, "tabut_secure_master_key")
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            "tabut_secure",
            master,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    suspend fun ensureOwnKey(): Boolean = withContext(Dispatchers.IO) {
        ensureMutex.withLock {
            ownPriv?.let { if (!ownUploaded) uploadOwnKey(); return@withLock true }
            LegacySecureStorage.migrate(appContext, secure)
            val stored = secure.getString("e2ee_privkey_v1", null)
            val seed = stored?.let { runCatching { Base64.decode(it, Base64.DEFAULT) }.getOrNull() }
                ?.takeIf { it.size == 32 }
            val priv = seed ?: randomBytes(32).also {
                secure.edit().putString("e2ee_privkey_v1", Base64.encodeToString(it, Base64.NO_WRAP)).commit()
                prefs.edit().putBoolean("flutter.e2ee_pubkey_uploaded_v1", false).apply()
            }
            ownPriv = priv
            ownPub = publicFromPrivate(priv)
            ownUploaded = prefs.getBoolean("flutter.e2ee_pubkey_uploaded_v1", false)
            if (!ownUploaded) uploadOwnKey()
            ensurePrekeys()
            true
        }
    }

    private suspend fun uploadOwnKey() {
        val token = tokenProvider() ?: return
        val pub = ownPub ?: return
        runCatching { api.uploadIdentityKey(token, Base64.encodeToString(pub, Base64.NO_WRAP)) }
            .onSuccess {
                ownUploaded = true
                prefs.edit().putBoolean("flutter.e2ee_pubkey_uploaded_v1", true).apply()
            }
    }

    suspend fun warmPeerKey(username: String) {
        runCatching { peerPublicKey(username) }
    }

    private suspend fun loadPeerCache() {
        if (peerKeys.isNotEmpty()) return
        val raw = prefs.getString("flutter.e2ee_peer_keys_v1", null) ?: return
        runCatching {
            val j = JSONObject(raw)
            for (name in j.keys()) {
                val value = j.optJSONObject(name) ?: continue
                val key = value.optString("key")
                if (key.isNotBlank()) peerKeys[name.lowercase()] = PeerKey(key, value.optLong("at"))
            }
        }
    }

    private fun savePeerCache() {
        val j = JSONObject()
        peerKeys.forEach { (name, value) -> j.put(name, JSONObject().put("key", value.key).put("at", value.fetchedAt)) }
        prefs.edit().putString("flutter.e2ee_peer_keys_v1", j.toString()).apply()
    }

    suspend fun peerPublicKey(username: String, force: Boolean = false): String? {
        val peer = username.lowercase()
        if (peer.isBlank()) return null
        loadPeerCache()
        val cached = peerKeys[peer]
        val now = System.currentTimeMillis()
        if (!force && cached != null && now - cached.fetchedAt < 24 * 60 * 60 * 1000L) return cached.key
        val lock = peerFetchLocks.computeIfAbsent(peer) { Mutex() }
        return lock.withLock {
            val token = tokenProvider() ?: return@withLock cached?.key
            val fresh = runCatching { api.fetchIdentityKey(token, peer) }.getOrNull()
            if (!fresh.isNullOrBlank()) {
                peerKeys[peer] = PeerKey(fresh, System.currentTimeMillis())
                savePeerCache()
                states.remove(peer)
                // The peer's identity key changed (reinstall or
                // new phone): the saved ratchet session was
                // built on the old key and can neither encrypt
                // for nor decrypt from the new one. Drop it so
                // the next message starts a fresh session
                // instead of failing forever.
                if (cached != null && cached.key != fresh) {
                    secure.edit().remove("e2ee_ratchet_v2_$peer").apply()
                }
                fresh
            } else cached?.key
        }
    }

    private suspend fun sharedKey(peer: String, peerKeyB64: String): ByteArray? {
        val priv = ownPriv ?: return null
        val remote = runCatching { Base64.decode(peerKeyB64, Base64.DEFAULT) }.getOrNull() ?: return null
        if (remote.size != 32) return null
        return runCatching {
            val shared = x25519(priv, remote)
            hkdf(shared, salt = null, info = "tabut-e2ee-v1".toByteArray(), length = 32)
        }.getOrNull()
    }

    suspend fun encryptFor(peerUsername: String, plaintext: String, replyTo: String? = null): EncryptedText? {
        if (plaintext.isEmpty()) return null
        val peer = peerUsername.lowercase()
        if (peer.isBlank() || !ensureOwnKey() || !ownUploaded) return null
        val peerKey = peerPublicKey(peer) ?: return null
        val staticKey = sharedKey(peer, peerKey) ?: return null
        return withPeerLock(peer) {
            runCatching {
                val state = ratchetState(peer, staticKey, peerKey, forSend = true)
                val step = ratchetSendStep(state, Base64.decode(peerKey, Base64.DEFAULT))
                val encrypted = aesGcmEncrypt(plaintext.toByteArray(Charsets.UTF_8), step.key)
                saveState(peer, state)
                val wireReply = replyTo?.takeIf { it.isNotEmpty() }?.let {
                    runCatching { encryptStringLocked(peer, it) }.getOrNull()
                }
                EncryptedText(pack(encrypted, state.myDhPub, step.counter, step.spkId, step.opkId), wireReply)
            }.getOrNull()
        }
    }

    /** Caller must hold the peer lock (used for reply quotes inside an existing ratchet operation). */
    private suspend fun encryptStringLocked(peer: String, plaintext: String): String? {
        val peerKey = peerPublicKey(peer) ?: return null
        val staticKey = sharedKey(peer, peerKey) ?: return null
        val state = ratchetState(peer, staticKey, peerKey, forSend = true)
        val step = ratchetSendStep(state, Base64.decode(peerKey, Base64.DEFAULT))
        val encrypted = aesGcmEncrypt(plaintext.toByteArray(Charsets.UTF_8), step.key)
        saveState(peer, state)
        return pack(encrypted, state.myDhPub, step.counter, step.spkId, step.opkId)
    }

    suspend fun decryptText(sender: String, wire: String): String = withContext(Dispatchers.IO) {
        val peer = sender.lowercase()
        if (peer.isBlank()) throw IllegalArgumentException("e2ee: no sender")
        if (!ensureOwnKey()) throw IllegalArgumentException("e2ee: no own key")
        if (wire.startsWith("e2ee1.")) {
            val first = runCatching { decryptV1(peer, wire) }
            if (first.isSuccess) return@withContext first.getOrThrow()
            peerPublicKey(peer, force = true)
            return@withContext decryptV1(peer, wire)
        }
        val first = runCatching { decryptRatchet(peer, wire) }
        if (first.isSuccess) return@withContext first.getOrThrow()
        peerPublicKey(peer, force = true)
        decryptRatchet(peer, wire)
    }

    private suspend fun decryptV1(peer: String, wire: String): String {
        val parts = wire.removePrefix("e2ee1.").split('.')
        if (parts.size != 3) throw IllegalArgumentException("e2ee1: bad envelope")
        val keyB64 = peerPublicKey(peer) ?: throw IllegalArgumentException("e2ee: no sender key")
        val key = sharedKey(peer, keyB64) ?: throw IllegalArgumentException("e2ee: no shared key")
        val nonce = b64urlDecode(parts[0]); val ct = b64urlDecode(parts[1]); val tag = b64urlDecode(parts[2])
        return String(aesGcmDecrypt(ct, nonce, tag, key), Charsets.UTF_8)
    }

    private suspend fun decryptRatchet(peer: String, wire: String): String {
        val isV3 = wire.startsWith("e2ee3.")
        val prefix = if (isV3) "e2ee3." else "e2ee2."
        val parts = wire.removePrefix(prefix).split('.')
        if (parts.size != if (isV3) 7 else 5) throw IllegalArgumentException("e2ee: bad envelope")
        val spkId = if (isV3) parts[0].toIntOrNull() ?: throw IllegalArgumentException("bad spk") else 0
        val opkId = if (isV3) parts[1].toIntOrNull() ?: throw IllegalArgumentException("bad opk") else 0
        val senderDh = b64urlDecode(parts[if (isV3) 2 else 0])
        val counter = parts[if (isV3) 3 else 1].toIntOrNull()?.takeIf { it >= 0 } ?: throw IllegalArgumentException("bad counter")
        val nonce = b64urlDecode(parts[if (isV3) 4 else 2])
        val ct = b64urlDecode(parts[if (isV3) 5 else 3])
        val tag = b64urlDecode(parts[if (isV3) 6 else 4])
        val peerKey = peerPublicKey(peer) ?: throw IllegalArgumentException("e2ee: no sender key")
        val staticKey = sharedKey(peer, peerKey) ?: throw IllegalArgumentException("e2ee: no shared key")
        var x3dhRoot: ByteArray? = null
        var x3dhDh3: ByteArray? = null
        if (isV3) {
            val result = x3dhReceiverSecret(Base64.decode(peerKey, Base64.DEFAULT), senderDh, spkId, opkId)
            x3dhRoot = hkdf(result.first, null, "tabut-ratchet-root-v2".toByteArray(), 32)
            x3dhDh3 = result.second
        }
        return withPeerLock(peer) {
            // Transactional decrypt: work on a copy and commit
            // only after the AES check passes. Mutating the live
            // state first meant one failed decrypt (stale key,
            // desync) advanced the chain and burned skipped
            // keys, so the retry — and later messages — failed
            // too, permanently.
            val committed = ratchetState(peer, staticKey, peerKey, forSend = false)
            // Simultaneous X3DH initiation: both sides sent a
            // first message before receiving the other's, so
            // each built a session on a different root and
            // neither can read the other — forever. One side
            // must win: the lexicographically smaller
            // username is the initiator. The loser abandons
            // its own initiation and adopts the winner's
            // session (its earlier messages heal through the
            // resend flow); the winner refuses the loser's
            // initiation so it never adopts the wrong root.
            val ownInitUnacked = committed.sendChain != null &&
                committed.recvChain == null && committed.peerDhPub == null
            if (isV3 && ownInitUnacked) {
                val me = usernameProvider()?.lowercase().orEmpty()
                if (me.isNotEmpty()) {
                    if (me < peer) {
                        throw IllegalArgumentException("e2ee: simultaneous initiation — this side is the initiator, peer must resend")
                    }
                    val adopted = RatchetState(
                        root = hkdf(staticKey, null, "tabut-ratchet-root-v2".toByteArray(), 32),
                        myDhPriv = ownPriv!!,
                        myDhPub = ownPub!!,
                    )
                    val adoptedClear = attemptRatchetDecrypt(adopted, senderDh, counter, nonce, ct, tag, isV3, x3dhRoot, x3dhDh3)
                    saveState(peer, adopted)
                    if (opkId != 0) consumeOwnOneTimePrekey(opkId)
                    return@withPeerLock adoptedClear
                }
            }
            val working = committed.copy(
                skipped = committed.skipped.toMutableMap(),
                prevSkipped = committed.prevSkipped.toMutableMap(),
            )
            val clear = runCatching {
                attemptRatchetDecrypt(working, senderDh, counter, nonce, ct, tag, isV3, x3dhRoot, x3dhDh3)
            }.getOrElse {
                // The saved session cannot read this message:
                // try a fresh session derived from the static
                // key (the sender restarted theirs, e.g. after
                // a reinstall or ratchet reset). Committed only
                // if it actually decrypts.
                val fresh = RatchetState(
                    root = hkdf(staticKey, null, "tabut-ratchet-root-v2".toByteArray(), 32),
                    myDhPriv = ownPriv!!,
                    myDhPub = ownPub!!,
                )
                val freshClear = attemptRatchetDecrypt(fresh, senderDh, counter, nonce, ct, tag, isV3, x3dhRoot, x3dhDh3)
                saveState(peer, fresh)
                if (isV3 && opkId != 0) consumeOwnOneTimePrekey(opkId)
                return@withPeerLock freshClear
            }
            saveState(peer, working)
            if (isV3 && opkId != 0) consumeOwnOneTimePrekey(opkId)
            clear
        }
    }

    /**
     * One decrypt attempt against [state], mutating it as the
     * ratchet advances. Throws without any commit when the
     * message cannot be read; the caller decides whether the
     * mutated state is saved.
     */
    private fun attemptRatchetDecrypt(
        state: RatchetState,
        senderDh: ByteArray,
        counter: Int,
        nonce: ByteArray,
        ct: ByteArray,
        tag: ByteArray,
        isV3: Boolean,
        x3dhRoot: ByteArray?,
        x3dhDh3: ByteArray?,
    ): String {
        var chain = state.recvChain
        var chainCounter = state.recvCounter
        var skipped = state.skipped
        var isPrev = false
        var canRetryPrev = false
        when {
            state.peerDhPub?.contentEquals(senderDh) == true -> Unit
            state.prevRecvDhPub?.contentEquals(senderDh) == true -> {
                chain = state.prevRecvChain; chainCounter = state.prevRecvCounter
                skipped = state.prevSkipped; isPrev = true
            }
            else -> {
                if (state.recvChain != null) {
                    state.prevRecvChain = state.recvChain
                    state.prevRecvCounter = state.recvCounter
                    state.prevRecvDhPub = state.peerDhPub
                    state.prevSkipped = state.skipped
                }
                val pair = if (isV3 && x3dhRoot != null && x3dhDh3 != null) {
                    kdfRoot(x3dhRoot, x3dhDh3)
                } else {
                    val private = if (state.sendChain == null) ownPriv!! else state.myDhPriv
                    val shared = x25519(private, senderDh)
                    kdfRoot(state.root, shared)
                }
                state.root = pair.first
                state.recvChain = pair.second
                state.recvCounter = 0
                state.skipped = mutableMapOf()
                state.peerDhPub = senderDh
                state.needsRatchet = true
                chain = state.recvChain; chainCounter = 0; skipped = state.skipped
                canRetryPrev = !(isV3 && x3dhRoot != null && x3dhDh3 != null) &&
                    state.prevRoot != null && state.prevMyDhPriv != null
            }
        }
        fun walkAndDecrypt(): String {
            val activeChain = chain ?: throw IllegalArgumentException("e2ee: no receiving chain")
            val messageKey: ByteArray
            if (counter < chainCounter) {
                messageKey = skipped.remove(counter) ?: throw IllegalArgumentException("e2ee: key already used")
            } else {
                var working = activeChain
                var workingCounter = chainCounter
                while (workingCounter < counter) {
                    if (skipped.size >= 100) throw IllegalArgumentException("e2ee: too many skipped messages")
                    val step = chainStep(working)
                    skipped[workingCounter] = step.first
                    working = step.second
                    workingCounter++
                }
                val step = chainStep(working)
                messageKey = step.first
                if (isPrev) {
                    state.prevRecvChain = step.second; state.prevRecvCounter = counter + 1
                } else {
                    state.recvChain = step.second; state.recvCounter = counter + 1
                }
            }
            val clear = aesGcmDecrypt(ct, nonce, tag, messageKey)
            return String(clear, Charsets.UTF_8)
        }
        return try {
            walkAndDecrypt()
        } catch (e: Exception) {
            if (!canRetryPrev) throw e
            // Simultaneous ratchet: the peer derived this
            // chain against my previous public key and the
            // root from before my last send step. Derive
            // from that pair instead — the chains then
            // match and the session stays rooted.
            val pair = kdfRoot(state.prevRoot!!, x25519(state.prevMyDhPriv!!, senderDh))
            state.root = pair.first
            state.recvChain = pair.second
            state.recvCounter = 0
            state.skipped = mutableMapOf()
            state.peerDhPub = senderDh
            state.needsRatchet = true
            chain = state.recvChain; chainCounter = 0; skipped = state.skipped
            walkAndDecrypt()
        }
    }

    /**
     * Drops a peer's ratchet state so the next encrypt starts a
     * fresh session. Used only as a recovery step when encrypting
     * for that peer fails — a stale or damaged state must not
     * block the chat forever.
     */
    /**
     * True when this peer's session has a receiving chain —
     * the peer's latest initiation was adopted and read
     * successfully, so encrypting on the current state
     * produces messages the peer can read. A resend on
     * such a session must not reset it: resetting would
     * start yet another initiation and ping-pong the two
     * sides between roots forever.
     */
    fun hasEstablishedSession(peerUsername: String): Boolean {
        val peer = peerUsername.lowercase()
        val state = states[peer] ?: secure.getString("e2ee_ratchet_v2_$peer", null)?.let { raw ->
            runCatching { RatchetState.fromJson(raw) }.getOrNull()
        }
        return state?.recvChain != null
    }

    fun resetPeerRatchet(peerUsername: String) {
        val peer = peerUsername.lowercase()
        states.remove(peer)
        secure.edit().remove("e2ee_ratchet_v2_$peer").apply()
    }

    /** Encrypts for one peer, recovering once from a stale key
     * or damaged ratchet state before giving up. */
    private suspend fun encryptForWithRecovery(peer: String, plaintext: String): String? {
        encryptFor(peer, plaintext)?.text?.let { return it }
        peerPublicKey(peer, force = true)
        encryptFor(peer, plaintext)?.text?.let { return it }
        resetPeerRatchet(peer)
        return encryptFor(peer, plaintext)?.text
    }

    /**
     * Group encryption that names the member who blocks the send
     * (second value) instead of failing silently, so the UI can
     * say exactly whose key is not ready. Still fail-closed:
     * one unencryptable member blocks the whole send.
     */
    suspend fun encryptGroupDetailed(members: List<String>, text: String, replyTo: String? = null, mediaKey: String? = null): Pair<String?, String?> {
        val entries = JSONObject()
        val expected = members.distinctBy { it.lowercase() }.map { it.lowercase() }.filter { it.isNotBlank() }
        if (expected.isEmpty()) return null to null
        ensureOwnKey()
        for (member in expected) {
            val entry = JSONObject()
            // Fail closed: if any member cannot be encrypted for,
            // the whole send fails instead of silently leaving
            // that member (or everyone) with plaintext.
            if (text.isNotEmpty()) {
                val cipher = encryptForWithRecovery(member, text) ?: return null to member
                entry.put("t", cipher)
            }
            if (!replyTo.isNullOrBlank()) encryptForWithRecovery(member, replyTo)?.let { entry.put("r", it) }
            if (!mediaKey.isNullOrBlank()) {
                val wrapped = encryptForWithRecovery(member, mediaKey) ?: return null to member
                entry.put("m", wrapped)
            }
            if (entry.length() > 0) entries.put(member, entry)
        }
        if (entries.length() == 0) return null to null
        return ("e2eeg1." + b64url(entries.toString().toByteArray())) to null
    }

    suspend fun encryptGroup(members: List<String>, text: String, replyTo: String? = null, mediaKey: String? = null): String? =
        encryptGroupDetailed(members, text, replyTo, mediaKey).first

    /**
     * Encrypts for myself only, with a key derived from my own
     * identity key. Used so my own copies of broadcast content
     * (my stories) stay readable on my phone without ever being
     * readable by the server.
     */
    suspend fun encryptForSelf(plaintext: String): String? = runCatching {
        ensureOwnKey()
        val priv = ownPriv ?: return null
        val key = hkdf(priv, null, "tabut-self-v1".toByteArray(), 32)
        val box = aesGcmEncrypt(plaintext.toByteArray(Charsets.UTF_8), key)
        "e2ees1." + b64url(box.nonce) + "." + b64url(box.ciphertext) + "." + b64url(box.tag)
    }.getOrNull()

    suspend fun decryptForSelf(wire: String): String? = runCatching {
        ensureOwnKey()
        val priv = ownPriv ?: return null
        val parts = wire.removePrefix("e2ees1.").split(".")
        if (parts.size != 3) return null
        val key = hkdf(priv, null, "tabut-self-v1".toByteArray(), 32)
        String(aesGcmDecrypt(b64urlDecode(parts[1]), b64urlDecode(parts[0]), b64urlDecode(parts[2]), key), Charsets.UTF_8)
    }.getOrNull()

    /**
     * Group-style envelope that also carries an entry for the
     * author, encrypted to the author's own key. Stories use
     * this: every viewer in the audience gets an entry, and the
     * author can still read their own story.
     */
    suspend fun encryptGroupWithSelf(members: List<String>, myUsername: String, text: String, mediaKey: String? = null): Pair<String?, String?> {
        val (cipher, blockedBy) = encryptGroupDetailed(members, text, null, mediaKey)
        if (cipher == null && members.isNotEmpty()) return null to blockedBy
        val entries = if (cipher != null) {
            JSONObject(String(b64urlDecode(cipher.removePrefix("e2eeg1.")), Charsets.UTF_8))
        } else JSONObject()
        val selfEntry = JSONObject()
        if (text.isNotEmpty()) encryptForSelf(text)?.let { selfEntry.put("t", it) }
        if (!mediaKey.isNullOrBlank()) encryptForSelf(mediaKey)?.let { selfEntry.put("m", it) }
        if (selfEntry.length() > 0) entries.put(myUsername.lowercase(), selfEntry)
        if (entries.length() == 0) return null to null
        return ("e2eeg1." + b64url(entries.toString().toByteArray())) to null
    }

    suspend fun decryptGroup(myUsername: String, sender: String, wire: String): DecryptedGroupText {
        val map = JSONObject(String(b64urlDecode(wire.removePrefix("e2eeg1.")), Charsets.UTF_8))
        val entry = map.optJSONObject(myUsername.lowercase()) ?: throw IllegalArgumentException("e2ee group: no entry")
        if (sender.equals(myUsername, true)) {
            val text = entry.optString("t").takeIf { it.isNotEmpty() }?.let { decryptForSelf(it) }.orEmpty()
            val media = entry.optString("m").takeIf { it.isNotEmpty() }?.let { decryptForSelf(it) }
            return DecryptedGroupText(text, null, media)
        }
        val text = entry.optString("t").takeIf { it.isNotEmpty() }?.let { decryptText(sender, it) }.orEmpty()
        val reply = entry.optString("r").takeIf { it.isNotEmpty() }?.let { runCatching { decryptText(sender, it) }.getOrNull() }
        val media = entry.optString("m").takeIf { it.isNotEmpty() }?.let { runCatching { decryptText(sender, it) }.getOrNull() }
        return DecryptedGroupText(text, reply, media)
    }

    /** Small secure key-value access for photo keys (avatar and
     * group photo materials live beside the ratchet state). */
    fun putSecure(key: String, value: String) { secure.edit().putString(key, value).apply() }
    fun getSecure(key: String): String? = secure.getString(key, null)
    fun removeSecure(key: String) { secure.edit().remove(key).apply() }

    private suspend fun ratchetState(peer: String, staticKey: ByteArray, peerKeyB64: String, forSend: Boolean): RatchetState {
        val existing = states[peer] ?: secure.getString("e2ee_ratchet_v2_$peer", null)?.let { raw ->
            runCatching { RatchetState.fromJson(raw) }.getOrNull()?.also { states[peer] = it }
        }
        if (existing != null) {
            // A state with neither chain established and no
            // peer DH yet is not a session — it is the
            // leftover of a decrypt attempt that never
            // succeeded. Sending on its static root makes
            // messages the peer can never read (their side
            // derives a different root), so a send replaces
            // it with a real X3DH initiation.
            val unestablished = existing.sendChain == null && existing.recvChain == null &&
                existing.peerDhPub == null && existing.x3dhSpkPub == null
            if (forSend && unestablished) {
                val x3dh = tryX3dhInit(peer, peerKeyB64)
                if (x3dh != null) {
                    existing.root = x3dh.root
                    existing.myDhPriv = x3dh.priv
                    existing.myDhPub = x3dh.pub
                    existing.x3dhSpkPub = x3dh.spkPub
                    existing.x3dhSpkId = x3dh.spkId
                    existing.x3dhOpkId = x3dh.opkId
                }
            }
            return existing
        }
        var root: ByteArray
        var dhPriv: ByteArray
        var dhPub: ByteArray
        var x3dhSpkPub: ByteArray? = null
        var x3dhSpkId = 0
        var x3dhOpkId = 0
        val x3dh = if (forSend) tryX3dhInit(peer, peerKeyB64) else null
        if (x3dh != null) {
            root = x3dh.root; dhPriv = x3dh.priv; dhPub = x3dh.pub
            x3dhSpkPub = x3dh.spkPub; x3dhSpkId = x3dh.spkId; x3dhOpkId = x3dh.opkId
        } else {
            root = hkdf(staticKey, null, "tabut-ratchet-root-v2".toByteArray(), 32)
            dhPriv = randomBytes(32); dhPub = publicFromPrivate(dhPriv)
        }
        val created = RatchetState(root, dhPriv, dhPub, x3dhSpkPub = x3dhSpkPub, x3dhSpkId = x3dhSpkId, x3dhOpkId = x3dhOpkId)
        // A receive-side state is only real once a decrypt
        // succeeds (decryptRatchet saves it then). Caching
        // or persisting it here would leave a poisoned
        // static-root state behind every failed first
        // decrypt, and the next send would build on it.
        if (forSend) {
            states[peer] = created
            saveState(peer, created)
        }
        return created
    }

    private suspend fun ratchetSendStep(state: RatchetState, peerStaticPub: ByteArray): RatchetStep {
        var spkId = 0; var opkId = 0
        if (state.needsRatchet || state.sendChain == null) {
            if (state.x3dhSpkPub != null) {
                val shared = x25519(state.myDhPriv, state.x3dhSpkPub!!)
                val pair = kdfRoot(state.root, shared)
                state.root = pair.first; state.sendChain = pair.second; state.sendCounter = 0; state.needsRatchet = false
                spkId = state.x3dhSpkId; opkId = state.x3dhOpkId
                state.x3dhSpkPub = null; state.x3dhSpkId = 0; state.x3dhOpkId = 0
            } else {
                val partner = state.peerDhPub ?: peerStaticPub
                val fresh = randomBytes(32)
                val shared = x25519(fresh, partner)
                val pair = kdfRoot(state.root, shared)
                // Keep the pre-step root + private: a peer
                // chain created against my previous public
                // key (simultaneous ratchet) can only be
                // derived from these.
                state.prevRoot = state.root
                state.prevMyDhPriv = state.myDhPriv
                state.root = pair.first; state.sendChain = pair.second; state.sendCounter = 0; state.needsRatchet = false
                state.myDhPriv = fresh; state.myDhPub = publicFromPrivate(fresh)
            }
        }
        val step = chainStep(state.sendChain!!)
        state.sendChain = step.second
        val counter = state.sendCounter++
        return RatchetStep(step.first, counter, spkId, opkId)
    }

    private data class RatchetStep(val key: ByteArray, val counter: Int, val spkId: Int, val opkId: Int)
    private data class X3dhInit(val root: ByteArray, val priv: ByteArray, val pub: ByteArray, val spkPub: ByteArray, val spkId: Int, val opkId: Int)

    private suspend fun tryX3dhInit(peer: String, peerKeyB64: String): X3dhInit? {
        val token = tokenProvider() ?: return null
        val bundle = runCatching { api.fetchPrekeyBundle(token, peer) }.getOrNull() ?: return null
        return runCatching {
            val spkPub = Base64.decode(bundle.signedPrekey, Base64.DEFAULT)
            val ekPriv = randomBytes(32); val ekPub = publicFromPrivate(ekPriv)
            val dh = mutableListOf<ByteArray>()
            dh += x25519(ownPriv!!, spkPub)
            dh += x25519(ekPriv, Base64.decode(peerKeyB64, Base64.DEFAULT))
            dh += x25519(ekPriv, spkPub)
            bundle.oneTimePrekey?.let { dh += x25519(ekPriv, Base64.decode(it, Base64.DEFAULT)) }
            val sk = hkdf(dh.fold(byteArrayOf()) { acc, bytes -> acc + bytes }, null, "tabut-x3dh-v1".toByteArray(), 32)
            val root = hkdf(sk, null, "tabut-ratchet-root-v2".toByteArray(), 32)
            X3dhInit(root, ekPriv, ekPub, spkPub, bundle.signedPrekeyId, bundle.oneTimePrekeyId ?: 0)
        }.getOrNull()
    }

    private suspend fun x3dhReceiverSecret(senderIdentity: ByteArray, senderDh: ByteArray, spkId: Int, opkId: Int): Pair<ByteArray, ByteArray> {
        loadPrekeys()
        val seed = spkSeed ?: throw IllegalArgumentException("x3dh: no signed prekey")
        if (this.spkId != spkId) throw IllegalArgumentException("x3dh: unknown signed prekey")
        val spkPriv = seed
        val dh1 = x25519(spkPriv, senderIdentity)
        val dh2 = x25519(ownPriv!!, senderDh)
        val dh3 = x25519(spkPriv, senderDh)
        val dh = mutableListOf(dh1, dh2, dh3)
        if (opkId != 0) {
            val opk = opkSeeds[opkId] ?: throw IllegalArgumentException("x3dh: one-time prekey already used")
            dh += x25519(opk, senderDh)
        }
        val sk = hkdf(dh.fold(byteArrayOf()) { acc, bytes -> acc + bytes }, null, "tabut-x3dh-v1".toByteArray(), 32)
        return sk to dh3
    }

    private suspend fun ensurePrekeys(force: Boolean = false) {
        prekeyMutex.withLock {
            val token = tokenProvider() ?: return
            loadPrekeys()
            val now = System.currentTimeMillis()
            val last = prefs.getLong("flutter.e2ee_prekey_check_at_v1", 0)
            val hasSpk = spkId != 0 && spkSeed != null
            if (!force && hasSpk && now - last < 60 * 60 * 1000L) return
            prefs.edit().putLong("flutter.e2ee_prekey_check_at_v1", now).apply()
            if (!hasSpk) {
                spkId = 1; spkSeed = randomBytes(32); opkSeeds.clear(); nextOpkId = 1
                val uploads = JSONArray()
                repeat(50) {
                    val id = nextOpkId++; val seed = randomBytes(32); opkSeeds[id] = seed
                    uploads.put(JSONObject().put("id", id).put("public_key", Base64.encodeToString(publicFromPrivate(seed), Base64.NO_WRAP)))
                }
                savePrekeys()
                val spk = JSONObject().put("id", spkId).put("public_key", Base64.encodeToString(publicFromPrivate(spkSeed!!), Base64.NO_WRAP))
                runCatching { api.uploadPrekeys(token, spk, (0 until uploads.length()).map { uploads.getJSONObject(it) }) }
            } else {
                val count = api.myPrekeys(token) ?: return
                if (count >= 10) return
                val uploads = JSONArray()
                repeat(50 - count) {
                    val id = nextOpkId++; val seed = randomBytes(32); opkSeeds[id] = seed
                    uploads.put(JSONObject().put("id", id).put("public_key", Base64.encodeToString(publicFromPrivate(seed), Base64.NO_WRAP)))
                }
                savePrekeys()
                runCatching { api.uploadPrekeys(token, null, (0 until uploads.length()).map { uploads.getJSONObject(it) }) }
            }
        }
    }

    private fun loadPrekeys() {
        if (prekeysLoaded) return
        prekeysLoaded = true
        runCatching {
            val raw = secure.getString("e2ee_prekeys_v1", null) ?: return
            val j = JSONObject(raw)
            spkId = j.optInt("spkId", 0)
            spkSeed = j.optString("spkSeed").takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
            nextOpkId = j.optInt("nextOpkId", 1)
            j.optJSONObject("opks")?.let { opks -> for (key in opks.keys()) opkSeeds[key.toInt()] = Base64.decode(opks.getString(key), Base64.DEFAULT) }
        }
    }

    private fun savePrekeys() {
        val opks = JSONObject()
        opkSeeds.forEach { (id, seed) -> opks.put(id.toString(), Base64.encodeToString(seed, Base64.NO_WRAP)) }
        val j = JSONObject().put("spkId", spkId).put("spkSeed", spkSeed?.let { Base64.encodeToString(it, Base64.NO_WRAP) })
            .put("nextOpkId", nextOpkId).put("opks", opks)
        secure.edit().putString("e2ee_prekeys_v1", j.toString()).commit()
    }

    private suspend fun consumeOwnOneTimePrekey(opkId: Int) {
        loadPrekeys()
        if (!opkSeeds.containsKey(opkId)) return
        opkSeeds.remove(opkId)
        savePrekeys()
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("flutter.e2ee_prekey_topup_at_v1", 0) >= 10 * 60 * 1000L) {
            prefs.edit().putLong("flutter.e2ee_prekey_topup_at_v1", now).apply()
            ensurePrekeys(force = true)
        }
    }

    private fun saveState(peer: String, state: RatchetState) {
        states[peer] = state
        secure.edit().putString("e2ee_ratchet_v2_$peer", state.toJson().toString()).commit()
    }

    private suspend fun <T> withPeerLock(peer: String, block: suspend () -> T): T =
        peerLocks.computeIfAbsent(peer) { Mutex() }.withLock { block() }

    private fun chainStep(chain: ByteArray): Pair<ByteArray, ByteArray> =
        hmac(chain, byteArrayOf(1)) to hmac(chain, byteArrayOf(2))

    private fun kdfRoot(oldRoot: ByteArray, dh: ByteArray): Pair<ByteArray, ByteArray> {
        val out = hkdf(dh, oldRoot, "tabut-ratchet-v2".toByteArray(), 64)
        return out.copyOfRange(0, 32) to out.copyOfRange(32, 64)
    }

    private fun x25519(privateKey: ByteArray, publicKey: ByteArray): ByteArray {
        val agreement = X25519Agreement()
        agreement.init(X25519PrivateKeyParameters(privateKey, 0))
        val secret = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(X25519PublicKeyParameters(publicKey, 0), secret, 0)
        return secret
    }

    private fun publicFromPrivate(privateKey: ByteArray): ByteArray =
        X25519PrivateKeyParameters(privateKey, 0).generatePublicKey().encoded

    private fun hkdf(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        val effectiveSalt = if (salt == null || salt.isEmpty()) ByteArray(32) else salt
        mac.init(SecretKeySpec(effectiveSalt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        var previous = ByteArray(0)
        val output = ByteArrayOutputStream()
        var counter = 1
        while (output.size() < length) {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(previous); mac.update(info); mac.update(counter.toByte())
            previous = mac.doFinal()
            output.write(previous)
            counter++
        }
        return output.toByteArray().copyOf(length)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(data) }

    private data class AesBox(val ciphertext: ByteArray, val nonce: ByteArray, val tag: ByteArray)

    private fun aesGcmEncrypt(plain: ByteArray, key: ByteArray, nonce: ByteArray = randomBytes(12)): AesBox {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        val out = cipher.doFinal(plain)
        return AesBox(out.copyOfRange(0, out.size - 16), nonce, out.copyOfRange(out.size - 16, out.size))
    }

    private fun aesGcmDecrypt(ciphertext: ByteArray, nonce: ByteArray, tag: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        return cipher.doFinal(ciphertext + tag)
    }

    private fun pack(box: AesBox, dhPub: ByteArray, counter: Int, spkId: Int, opkId: Int): String {
        val prefix = if (spkId != 0) "e2ee3.$spkId.$opkId." else "e2ee2."
        return prefix + b64url(dhPub) + ".$counter." + b64url(box.nonce) + "." + b64url(box.ciphertext) + "." + b64url(box.tag)
    }

    /**
     * The wrapped media material carries the file's name, voice
     * length and waveform inside the encrypted key envelope, so
     * none of that metadata travels readable either — the server
     * only ever sees ciphertext bytes and a media kind.
     */
    fun generateMediaKeyMaterial(fileName: String = "", durationSec: Int = 0, waveform: List<Double> = emptyList()): String {
        val key = Base64.encodeToString(randomBytes(32), Base64.NO_WRAP)
        val nonce = Base64.encodeToString(randomBytes(12), Base64.NO_WRAP)
        val json = JSONObject().put("k", key).put("n", nonce)
        if (fileName.isNotBlank()) json.put("f", fileName)
        if (durationSec > 0) json.put("d", durationSec)
        if (waveform.isNotEmpty()) json.put("w", waveform.joinToString("") { ((it.coerceIn(0.0, 1.0) * 9).toInt()).toString() })
        return b64url(json.toString().toByteArray())
    }

    data class MediaMaterialExtras(val fileName: String, val durationSec: Int, val waveform: List<Double>)

    /** File metadata recovered from a decrypted media material.
     * Older materials without the extra fields yield blanks. */
    fun mediaMaterialExtras(material: String): MediaMaterialExtras = runCatching {
        val j = JSONObject(String(b64urlDecode(material), Charsets.UTF_8))
        MediaMaterialExtras(
            fileName = j.optString("f"),
            durationSec = j.optInt("d", 0),
            waveform = j.optString("w").map { c -> (c.digitToIntOrNull() ?: 0) / 9.0 },
        )
    }.getOrDefault(MediaMaterialExtras("", 0, emptyList()))

    fun encryptMediaBytes(bytes: ByteArray, material: String): ByteArray {
        val parsed = parseMediaMaterial(material)
        val box = aesGcmEncrypt(bytes, parsed.first, parsed.second)
        return box.nonce + box.ciphertext + box.tag
    }

    fun decryptMediaBytes(bytes: ByteArray, material: String): ByteArray {
        if (bytes.size < 28) throw IllegalArgumentException("e2ee media: file too short")
        val parsed = parseMediaMaterial(material)
        return aesGcmDecrypt(
            bytes.copyOfRange(12, bytes.size - 16),
            bytes.copyOfRange(0, 12),
            bytes.copyOfRange(bytes.size - 16, bytes.size),
            parsed.first,
        )
    }

    private fun parseMediaMaterial(material: String): Pair<ByteArray, ByteArray> {
        val j = JSONObject(String(b64urlDecode(material), Charsets.UTF_8))
        val key = Base64.decode(j.getString("k"), Base64.DEFAULT)
        val nonce = Base64.decode(j.getString("n"), Base64.DEFAULT)
        if (key.size != 32 || nonce.size != 12) throw IllegalArgumentException("e2ee media: bad key")
        return key to nonce
    }

    private fun randomBytes(count: Int) = ByteArray(count).also { random.nextBytes(it) }
    private fun b64url(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    private fun b64urlDecode(value: String) = Base64.decode(value, Base64.URL_SAFE or Base64.NO_PADDING)
}

private fun b64(bytes: ByteArray?): String? = bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
private fun b64n(bytes: ByteArray?): String? = bytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
private fun unb64(value: String?): ByteArray? = value?.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
private fun unb64n(value: String?): ByteArray? = value?.takeIf { it.isNotBlank() }?.let { Base64.decode(it, Base64.DEFAULT) }
private fun skippedJson(map: Map<Int, ByteArray>): JSONObject = JSONObject().apply { map.forEach { (k, v) -> put(k.toString(), b64(v)) } }
