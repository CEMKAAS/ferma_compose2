package com.zaroslikov.data.room.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE feed_batch (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                projectId INTEGER NOT NULL,
                name TEXT NOT NULL,
                quantity REAL NOT NULL,
                suffix INTEGER NOT NULL,
                cost REAL NOT NULL,
                currency INTEGER NOT NULL,
                created TEXT NOT NULL,
                legacyId INTEGER,
                FOREIGN KEY (projectId) REFERENCES project_table(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_feed_batch_projectId ON feed_batch (projectId)")
        db.execSQL("CREATE UNIQUE INDEX index_feed_batch_legacyId ON feed_batch (legacyId)")

        db.execSQL(
            """
            CREATE TABLE feed_ingredient (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                batchId INTEGER NOT NULL,
                writeOffId INTEGER,
                sourceId INTEGER,
                title TEXT NOT NULL,
                origin INTEGER NOT NULL,
                suffix INTEGER NOT NULL,
                amount REAL NOT NULL,
                quantity REAL NOT NULL,
                cost REAL NOT NULL,
                allocated REAL NOT NULL,
                FOREIGN KEY (batchId) REFERENCES feed_batch(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_feed_ingredient_batchId ON feed_ingredient (batchId)")
        db.execSQL("CREATE INDEX index_feed_ingredient_writeOffId ON feed_ingredient (writeOffId)")
        db.execSQL("CREATE INDEX index_feed_ingredient_origin_sourceId ON feed_ingredient (origin, sourceId)")

        db.execSQL(
            """
            CREATE TABLE feed_plan (
                batchId INTEGER PRIMARY KEY NOT NULL,
                payload TEXT NOT NULL,
                next TEXT,
                warning TEXT,
                FOREIGN KEY (batchId) REFERENCES feed_batch(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_feed_plan_next ON feed_plan (next)")

        db.execSQL(
            """
            CREATE TABLE feed_consumption (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                batchId INTEGER NOT NULL,
                token TEXT NOT NULL,
                planned TEXT,
                actual TEXT NOT NULL,
                quantity REAL NOT NULL,
                cost REAL NOT NULL,
                disposal INTEGER NOT NULL,
                writeOffId INTEGER,
                FOREIGN KEY (batchId) REFERENCES feed_batch(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX index_feed_consumption_batchId_token ON feed_consumption (batchId, token)")
        db.execSQL("CREATE INDEX index_feed_consumption_writeOffId ON feed_consumption (writeOffId)")

        db.execSQL(
            """
            CREATE TABLE feed_share (
                consumptionId INTEGER NOT NULL,
                animalId INTEGER NOT NULL,
                name TEXT NOT NULL,
                heads INTEGER NOT NULL,
                quantity REAL NOT NULL,
                cost REAL NOT NULL,
                charged REAL NOT NULL,
                PRIMARY KEY (consumptionId, animalId),
                FOREIGN KEY (consumptionId) REFERENCES feed_consumption(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX index_feed_share_animalId ON feed_share (animalId)")
    }
}
