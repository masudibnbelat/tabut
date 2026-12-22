package com.example.app.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.example.app.data.model.ChatMessage
import com.example.app.data.model.OutgoingMessage
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Entity(
    tableName = "messages",
    primaryKeys = ["owner", "id"],
    indices = [Index(value = ["owner", "chatId", "updatedAt"])],
)
data class MessageEntity(
    val owner: String,
    val id: String,
    val chatId: String,
    val json: String,
    val updatedAt: Long,
)

@Entity(tableName = "outbox", indices = [Index(value = ["owner", "createdAt"])])
data class OutboxEntity(
    @PrimaryKey val id: String,
    val owner: String,
    val json: String,
    val createdAt: Long,
)

@Entity(
    tableName = "contacts",
    indices = [
        Index(value = ["owner", "lastTime"]),
        Index(value = ["owner", "chatId"]),
    ],
)
data class ContactEntity(
    @PrimaryKey(autoGenerate = false) val key: String,
    val owner: String,
    val chatId: String,
    val username: String,
    val name: String,
    val kind: String,
    val lastMessage: String,
    val lastTime: Long,
    val unread: Int,
    val hidden: Boolean,
    val pinned: Boolean,
    val muted: Boolean,
    val members: String,
) {
    val contactKey: String get() = "$owner:$chatId"
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM messages WHERE owner = :owner AND chatId = :chatId ORDER BY updatedAt ASC")
    fun observeMessages(owner: String, chatId: String): Flow<List<MessageEntity>>

    // Newest [limit] messages only (v4.2.6): a long chat
    // opens on its latest window instead of decoding its
    // whole history; the caller reverses to chronological.
    @Query("SELECT * FROM messages WHERE owner = :owner AND chatId = :chatId ORDER BY updatedAt DESC LIMIT :limit")
    fun observeMessagesWindow(owner: String, chatId: String, limit: Int): Flow<List<MessageEntity>>

    @Query("SELECT COUNT(*) FROM messages WHERE owner = :owner AND chatId = :chatId AND updatedAt > :after")
    suspend fun countMessagesAfter(owner: String, chatId: String, after: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMessages(messages: List<MessageEntity>)

    @Query("SELECT * FROM messages WHERE owner = :owner AND id = :id LIMIT 1")
    suspend fun message(owner: String, id: String): MessageEntity?

    @Query("DELETE FROM messages WHERE owner = :owner AND id = :id")
    suspend fun deleteMessage(owner: String, id: String)

    @Query("SELECT * FROM messages WHERE owner = :owner AND chatId = :chatId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestMessage(owner: String, chatId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE owner = :owner AND chatId = :chatId AND updatedAt < :before")
    suspend fun messagesBefore(owner: String, chatId: String, before: Long): List<MessageEntity>

    @Query("DELETE FROM messages WHERE owner = :owner AND chatId = :chatId")
    suspend fun clearMessages(owner: String, chatId: String)

    @Query("DELETE FROM messages WHERE owner = :owner")
    suspend fun clearOwnerMessages(owner: String)

    @Query("SELECT * FROM contacts WHERE owner = :owner ORDER BY lastTime DESC")
    fun observeContacts(owner: String): Flow<List<ContactEntity>>

    @Query("SELECT * FROM contacts WHERE owner = :owner AND chatId = :chatId LIMIT 1")
    suspend fun contact(owner: String, chatId: String): ContactEntity?

    @Query("SELECT * FROM contacts WHERE owner = :owner AND chatId = :chatId LIMIT 1")
    fun observeContact(owner: String, chatId: String): Flow<ContactEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putContact(contact: ContactEntity)

    @Query("DELETE FROM contacts WHERE owner = :owner AND chatId = :chatId")
    suspend fun deleteContact(owner: String, chatId: String)

    @Query("DELETE FROM contacts WHERE owner = :owner")
    suspend fun clearContacts(owner: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(message: OutboxEntity)

    @Query("SELECT * FROM outbox WHERE owner = :owner ORDER BY createdAt ASC")
    suspend fun outbox(owner: String): List<OutboxEntity>

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun removeOutbox(id: String)

    @Query("SELECT COUNT(*) FROM outbox WHERE owner = :owner")
    suspend fun outboxCount(owner: String): Int

    @Query("SELECT * FROM messages WHERE owner = :owner")
    suspend fun allMessages(owner: String): List<MessageEntity>
}

@Database(entities = [MessageEntity::class, ContactEntity::class, OutboxEntity::class], version = 2, exportSchema = false)
abstract class TabutDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao

    companion object {
        /** v4.3.0: indexes so chat windows, the chat list
         * and the outbox stop scanning whole tables.
         * Index names match Room's generated names. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_messages_owner_chatId_updatedAt` " +
                        "ON `messages` (`owner`, `chatId`, `updatedAt`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_outbox_owner_createdAt` " +
                        "ON `outbox` (`owner`, `createdAt`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_contacts_owner_lastTime` " +
                        "ON `contacts` (`owner`, `lastTime`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_contacts_owner_chatId` " +
                        "ON `contacts` (`owner`, `chatId`)",
                )
            }
        }
    }
}

object MessageCodec {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(message: ChatMessage): String = json.encodeToString(message)
    fun decode(value: String): ChatMessage = json.decodeFromString(value)
    fun encodeOutgoing(message: OutgoingMessage): String = json.encodeToString(message)
    fun decodeOutgoing(value: String): OutgoingMessage = json.decodeFromString(value)

    /** One unreadable row must never take the whole chat (or
     * the outbox flush) down with it — callers skip nulls. */
    fun decodeOrNull(value: String): ChatMessage? = runCatching { decode(value) }.getOrNull()
    fun decodeOutgoingOrNull(value: String): OutgoingMessage? = runCatching { decodeOutgoing(value) }.getOrNull()
}
