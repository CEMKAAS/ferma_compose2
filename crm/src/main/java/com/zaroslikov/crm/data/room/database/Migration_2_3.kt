package com.zaroslikov.crm.data.room.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Версия 2 существовала в двух ветках. В одной добавлен журнал, в другой — дата рождения.
val CRM_MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val hasJournal = db.query(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'crm_operation_table'"
        ).use { it.moveToFirst() }
        if (!hasJournal) CRM_MIGRATION_1_2.migrate(db)

        val hasBirthday = db.query("PRAGMA table_info(crm_client_table)").use { cursor ->
            val column = cursor.getColumnIndexOrThrow("name")
            generateSequence { if (cursor.moveToNext()) cursor.getString(column) else null }
                .any { it == "birth_date" }
        }
        if (!hasBirthday) db.execSQL("ALTER TABLE crm_client_table ADD COLUMN birth_date TEXT")
    }
}
