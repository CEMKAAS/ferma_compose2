package com.zaroslikov.assistant.data.history

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton

data class HistorySnapshot(val lease: String, val messages: List<String>, val context: String?)

/** Открытие передаёт право изменять историю новой сессии чата. */
interface ChatHistory {
    suspend fun open(projectId: Long): HistorySnapshot
    /** Позиции с null уже сохранены этой сессией и остаются без изменений. */
    suspend fun save(projectId: Long, lease: String, messages: List<String?>, context: String?): Boolean
    suspend fun clear(projectId: Long, lease: String, nextLease: String): Boolean
    suspend fun deleteForProject(projectId: Long)
    suspend fun clearAll()
}

@Entity(tableName = "chat_session")
internal data class ChatSession(
    @PrimaryKey val projectId: Long,
    val lease: String,
    val context: String? = null,
)

@Entity(
    tableName = "chat_message",
    primaryKeys = ["projectId", "position"],
    foreignKeys = [ForeignKey(
        entity = ChatSession::class,
        parentColumns = ["projectId"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
internal data class StoredMessage(val projectId: Long, val position: Int, val payload: String)

@Dao
internal abstract class RoomChatHistory : ChatHistory {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insert(session: ChatSession)

    @Query("UPDATE chat_session SET lease = :lease WHERE projectId = :projectId")
    protected abstract suspend fun acquire(projectId: Long, lease: String)

    @Query("SELECT * FROM chat_session WHERE projectId = :projectId")
    protected abstract suspend fun session(projectId: Long): ChatSession

    @Query("SELECT payload FROM chat_message WHERE projectId = :projectId ORDER BY position")
    protected abstract suspend fun messages(projectId: Long): List<String>

    @Query("""UPDATE chat_session SET lease = :nextLease, context = :context
              WHERE projectId = :projectId AND lease = :lease""")
    protected abstract suspend fun update(projectId: Long, lease: String, nextLease: String, context: String?): Int

    @Query("DELETE FROM chat_message WHERE projectId = :projectId AND position >= :fromPosition")
    protected abstract suspend fun truncate(projectId: Long, fromPosition: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun write(rows: List<StoredMessage>)

    @Transaction
    override suspend fun open(projectId: Long): HistorySnapshot {
        require(projectId > 0)
        val lease = UUID.randomUUID().toString()
        insert(ChatSession(projectId, lease))
        acquire(projectId, lease)
        return HistorySnapshot(lease, messages(projectId), session(projectId).context)
    }

    @Transaction
    override suspend fun save(projectId: Long, lease: String, messages: List<String?>, context: String?): Boolean {
        if (update(projectId, lease, lease, context) != 1) return false
        // Одна строка должна целиком помещаться в окно курсора даже на старых устройствах.
        require(context == null || context.toByteArray().size <= MAX_ROW_BYTES)
        val changes = messages.mapIndexedNotNull { position, payload ->
            if (payload == null) return@mapIndexedNotNull null
            require(payload.toByteArray().size <= MAX_ROW_BYTES)
            StoredMessage(projectId, position, payload)
        }
        truncate(projectId, messages.size)
        if (changes.isNotEmpty()) write(changes)
        return true
    }

    @Transaction
    override suspend fun clear(projectId: Long, lease: String, nextLease: String): Boolean {
        require(nextLease != lease && nextLease.isNotBlank())
        if (update(projectId, lease, nextLease, null) != 1) return false
        truncate(projectId, 0)
        return true
    }

    @Query("DELETE FROM chat_session WHERE projectId = :projectId")
    abstract override suspend fun deleteForProject(projectId: Long)

    @Query("DELETE FROM chat_session")
    abstract override suspend fun clearAll()

    private companion object {
        const val MAX_ROW_BYTES = 512 * 1024
    }
}

@Database(entities = [ChatSession::class, StoredMessage::class], version = 2, exportSchema = true)
internal abstract class HistoryDatabase : RoomDatabase() {
    abstract fun history(): RoomChatHistory
}

internal val HISTORY_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE chat_session ADD COLUMN context TEXT")
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal object HistoryModule {
    @Provides
    @Singleton
    fun history(@ApplicationContext context: Context): ChatHistory {
        val path = context.noBackupFilesDir.resolve("assistant_history.db")
        return Room.databaseBuilder(context, HistoryDatabase::class.java, path.absolutePath)
            .addMigrations(HISTORY_MIGRATION_1_2)
            .build().history()
    }
}
