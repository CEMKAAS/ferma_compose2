package com.zaroslikov.data.room.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE farm_operation_table (
                operationId TEXT NOT NULL PRIMARY KEY, projectId INTEGER NOT NULL,
                tool TEXT NOT NULL, payloadHash TEXT NOT NULL,
                addId INTEGER, saleId INTEGER, expenseId INTEGER, animalId INTEGER, countId INTEGER,
                originalId TEXT, rowHash TEXT NOT NULL, reported INTEGER NOT NULL,
                FOREIGN KEY(projectId) REFERENCES project_table(id) ON DELETE CASCADE
            )"""
        )
        db.execSQL("CREATE INDEX index_farm_operation_table_projectId_reported ON farm_operation_table(projectId, reported)")
        db.execSQL("CREATE UNIQUE INDEX index_farm_operation_table_originalId ON farm_operation_table(originalId)")
    }
}
