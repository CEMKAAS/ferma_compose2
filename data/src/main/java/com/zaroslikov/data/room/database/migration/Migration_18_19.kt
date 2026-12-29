package com.zaroslikov.data.room.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** У прежних партий сохраняется автоматическое зачисление по сроку. */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE recycling_product_table ADD COLUMN manual_receipt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE recycling_product_table ADD COLUMN unit_price REAL")
        db.execSQL("ALTER TABLE recycling_product_table ADD COLUMN use_relative_time INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE recycling_table ADD COLUMN interrupted_at TEXT")
        db.execSQL("ALTER TABLE recycling_table ADD COLUMN interruption_json TEXT")
    }
}
