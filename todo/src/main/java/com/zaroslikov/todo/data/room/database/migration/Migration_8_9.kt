package com.zaroslikov.todo.data.room.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE todo_generation (projectId INTEGER NOT NULL PRIMARY KEY, token TEXT NOT NULL)")
        db.execSQL(
            """CREATE TABLE todo_operation (
                operationId TEXT NOT NULL PRIMARY KEY, projectId INTEGER NOT NULL,
                tool TEXT NOT NULL, payloadHash TEXT NOT NULL, taskId INTEGER NOT NULL,
                originalId TEXT, beforeHash TEXT NOT NULL, afterHash TEXT NOT NULL,
                previousDue TEXT, previousStatus INTEGER, previousCompleted TEXT,
                previousDestination INTEGER, reported INTEGER NOT NULL
            )"""
        )
        db.execSQL("CREATE INDEX index_todo_operation_projectId ON todo_operation(projectId)")
        db.execSQL("CREATE UNIQUE INDEX index_todo_operation_originalId ON todo_operation(originalId)")
    }
}
