package com.zaroslikov.crm.data.room.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val CRM_MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE crm_operation_table (
                operationId TEXT NOT NULL PRIMARY KEY, projectId INTEGER NOT NULL,
                tool TEXT NOT NULL, payloadHash TEXT NOT NULL, clientId INTEGER NOT NULL,
                interactionId INTEGER NOT NULL, originalId TEXT, rowHash TEXT NOT NULL,
                delivered INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX index_crm_operation_table_originalId ON crm_operation_table(originalId)")
        db.execSQL("CREATE INDEX index_crm_operation_table_projectId ON crm_operation_table(projectId)")
    }
}
