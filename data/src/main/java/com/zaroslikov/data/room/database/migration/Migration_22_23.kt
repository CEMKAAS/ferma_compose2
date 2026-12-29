package com.zaroslikov.data.room.database.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** В отдельной версии 19 переработки уже были ручная приёмка, цены и снимки прерываний. */
val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        val products = db.columnsOf("recycling_product_table")
        if ("manual_receipt" !in products) {
            db.execSQL("ALTER TABLE recycling_product_table ADD COLUMN manual_receipt INTEGER NOT NULL DEFAULT 0")
        }
        if ("unit_price" !in products) {
            db.execSQL("ALTER TABLE recycling_product_table ADD COLUMN unit_price REAL")
        }
        if ("use_relative_time" !in products) {
            db.execSQL("ALTER TABLE recycling_product_table ADD COLUMN use_relative_time INTEGER NOT NULL DEFAULT 0")
        }
        val batches = db.columnsOf("recycling_table")
        if ("interrupted_at" !in batches) {
            db.execSQL("ALTER TABLE recycling_table ADD COLUMN interrupted_at TEXT")
        }
        if ("interruption_json" !in batches) {
            db.execSQL("ALTER TABLE recycling_table ADD COLUMN interruption_json TEXT")
        }

        // В версии со снимками журнала склада ещё не было. Только частичное прерывание
        // оставляет готовые товары, которые нельзя засчитать как завершённую партию.
        if ("interrupted_at" in batches) {
            db.execSQL(
                """
                INSERT INTO recycling_interruption_table (idPT, recycling_id, ended_current_cycle)
                SELECT b.idPT, p.recycling_id, p.recycling_id IS NOT NULL
                FROM recycling_table b
                LEFT JOIN recycling_product_table p ON p.recycling_id = b._id AND p.is_completed = 1
                WHERE b.interrupted_at IS NOT NULL
                  AND NOT EXISTS (SELECT 1 FROM recycling_interruption_table)
                GROUP BY b._id, b.idPT, p.recycling_id
                """.trimIndent()
            )
        }
    }
}
