package com.zaroslikov.data.room.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// В версиях 19 и 20 встречаются разные схемы склада, переработки и журнала помощника.
// Миграция 20→21 создаёт только таблицы кормов и подходит для всех этих схем.
val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        if ("warehouse_card_codes" !in db.columnsOf("settings_table")) {
            MIGRATION_18_19.migrate(db)
            MIGRATION_19_20.migrate(db)
        }

        db.execSQL(
            """CREATE TABLE IF NOT EXISTS farm_operation_table (
                operationId TEXT NOT NULL PRIMARY KEY, projectId INTEGER NOT NULL,
                tool TEXT NOT NULL, payloadHash TEXT NOT NULL,
                addId INTEGER, saleId INTEGER, expenseId INTEGER, animalId INTEGER, countId INTEGER,
                originalId TEXT, rowHash TEXT NOT NULL, reported INTEGER NOT NULL,
                noteId INTEGER, previousNoteHash TEXT,
                FOREIGN KEY(projectId) REFERENCES project_table(id) ON DELETE CASCADE
            )"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_farm_operation_table_projectId_reported ON farm_operation_table(projectId, reported)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_farm_operation_table_originalId ON farm_operation_table(originalId)")
        val columns = db.columnsOf("farm_operation_table")
        if ("noteId" !in columns) db.execSQL("ALTER TABLE farm_operation_table ADD COLUMN noteId INTEGER")
        if ("previousNoteHash" !in columns) db.execSQL("ALTER TABLE farm_operation_table ADD COLUMN previousNoteHash TEXT")
    }
}

internal fun SupportSQLiteDatabase.columnsOf(table: String): Set<String> =
    query("PRAGMA table_info($table)").use { cursor ->
        val name = cursor.getColumnIndexOrThrow("name")
        buildSet { while (cursor.moveToNext()) add(cursor.getString(name)) }
    }
