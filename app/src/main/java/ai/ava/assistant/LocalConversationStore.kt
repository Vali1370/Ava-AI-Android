package ai.ava.assistant

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class LocalStoredMessage(
    val role: String,
    val content: String,
    val createdAt: Long
)

/**
 * Private, on-device storage for offline conversations.
 * No account identifier, network transport, or cloud backup is used.
 */
class LocalConversationStore private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DATABASE_NAME, null, DATABASE_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                conversation_id TEXT NOT NULL,
                role TEXT NOT NULL CHECK(role IN ('user', 'assistant')),
                content TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX index_messages_conversation_id_id ON messages(conversation_id, id)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first durable local-chat schema.
    }

    fun latestConversationId(): String? {
        readableDatabase.rawQuery(
            "SELECT conversation_id FROM messages GROUP BY conversation_id ORDER BY MAX(id) DESC LIMIT 1",
            null
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    fun readConversation(conversationId: String): List<LocalStoredMessage> {
        val result = mutableListOf<LocalStoredMessage>()
        readableDatabase.query(
            "messages",
            arrayOf("role", "content", "created_at"),
            "conversation_id = ?",
            arrayOf(conversationId),
            null,
            null,
            "id ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += LocalStoredMessage(
                    role = cursor.getString(0),
                    content = cursor.getString(1),
                    createdAt = cursor.getLong(2)
                )
            }
        }
        return result
    }

    fun saveExchange(conversationId: String, userText: String, assistantText: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = System.currentTimeMillis()
            insertMessage(db, conversationId, "user", userText, now)
            insertMessage(db, conversationId, "assistant", assistantText, now + 1L)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun insertMessage(
        db: SQLiteDatabase,
        conversationId: String,
        role: String,
        content: String,
        createdAt: Long
    ) {
        val values = ContentValues().apply {
            put("conversation_id", conversationId)
            put("role", role)
            put("content", content)
            put("created_at", createdAt)
        }
        db.insertOrThrow("messages", null, values)
    }

    companion object {
        private const val DATABASE_NAME = "ava_local_conversations.db"
        private const val DATABASE_VERSION = 1

        @Volatile private var instance: LocalConversationStore? = null

        fun get(context: Context): LocalConversationStore =
            instance ?: synchronized(this) {
                instance ?: LocalConversationStore(context).also { instance = it }
            }
    }
}
