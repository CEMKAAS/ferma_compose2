package com.zaroslikov.calendar.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "calendar_operation", indices = [Index("projectId"), Index("originalId", unique = true)])
internal data class CalendarOperationRow(
    @PrimaryKey val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val eventId: Long,
    val originalId: String?,
    val beforeHash: String?,
    val afterHash: String?,
    val delivered: Boolean = false
)

// Замена данных из копии инвалидирует даже карточку создания, у которой ещё нет ID события.
@Entity(tableName = "calendar_generation")
internal data class CalendarGeneration(@PrimaryKey val projectId: Long, val token: String)

@Dao
internal interface CalendarOperationDao {
    @Insert
    suspend fun record(row: CalendarOperationRow): Long

    @Query("SELECT * FROM calendar_operation WHERE operationId = :id")
    suspend fun find(id: String): CalendarOperationRow?

    @Query("SELECT EXISTS(SELECT 1 FROM calendar_operation WHERE originalId = :id)")
    suspend fun undone(id: String): Boolean

    @Query("SELECT * FROM calendar_operation WHERE projectId = :project AND delivered = 0 ORDER BY rowid")
    suspend fun unreported(project: Long): List<CalendarOperationRow>

    @Query("UPDATE calendar_operation SET delivered = 1 WHERE projectId = :project AND operationId = :id")
    suspend fun acknowledge(project: Long, id: String): Int

    @Query("DELETE FROM calendar_operation WHERE projectId = :project")
    suspend fun deleteForProject(project: Long)

    @Query("DELETE FROM calendar_operation")
    suspend fun clear()

    @Query("SELECT token FROM calendar_generation WHERE projectId = :project")
    suspend fun generation(project: Long): String?

    @Query("DELETE FROM calendar_generation")
    suspend fun clearGenerations()

    @androidx.room.Upsert
    suspend fun rotate(generation: CalendarGeneration)

    @Query("SELECT EXISTS(SELECT 1 FROM calendar_series WHERE id = :id)")
    suspend fun exists(id: Long): Boolean
}

internal val CALENDAR_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE calendar_operation (
                operationId TEXT NOT NULL PRIMARY KEY, projectId INTEGER NOT NULL,
                tool TEXT NOT NULL, payloadHash TEXT NOT NULL, eventId INTEGER NOT NULL,
                originalId TEXT, beforeHash TEXT, afterHash TEXT, delivered INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX index_calendar_operation_projectId ON calendar_operation(projectId)")
        db.execSQL("CREATE UNIQUE INDEX index_calendar_operation_originalId ON calendar_operation(originalId)")
        db.execSQL("CREATE TABLE calendar_generation (projectId INTEGER NOT NULL PRIMARY KEY, token TEXT NOT NULL)")
    }
}
