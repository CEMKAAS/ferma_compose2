package com.zaroslikov.data.room.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE farm_operation_table ADD COLUMN noteId INTEGER")
        db.execSQL("ALTER TABLE farm_operation_table ADD COLUMN previousNoteHash TEXT")
    }
}
