package com.zaroslikov.fermacompose2.ui.start.settings

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.table.DomainProjectTable
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.FeedBackup
import com.zaroslikov.domain.models.table.FeedBatchRecord
import com.zaroslikov.domain.models.table.FeedConsumptionRecord
import com.zaroslikov.domain.models.table.FeedIngredientRecord
import com.zaroslikov.domain.models.table.FeedPlanRecord
import com.zaroslikov.domain.models.table.FeedShareRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedBackupTest {
    @Test
    fun missingFeedInOlderFilesIsEmpty() {
        assertEquals(FeedBackup(), BackupParser.parse("""{"version":1}""").feed)
    }

    private val time = "2026-12-19T09:30"
    private val schedule = """{"portions":[{"animalId":10,"quantity":1.0}],"automatic":true,"start":"2026-12-19","slots":[{"time":"09:30","quantity":1.0}]}"""

    private fun sample(): BackupData {
        val feed = FeedBackup(
            batches = listOf(FeedBatchRecord(1, 2, "Сено", 2.0, Suffix.KILOGRAM, 15.0, Suffix.RUBLE, time, 9)),
            ingredients = listOf(FeedIngredientRecord(4, 1, null, 9, "Сено", ProductOrigin.EXPENSES,
                Suffix.KILOGRAM, 2.0, 2.0, 15.0, 7.5)),
            plans = listOf(FeedPlanRecord(1, schedule, time, null)),
            consumptions = listOf(FeedConsumptionRecord(6, 1, "manual:1", null, time, 1.0, 7.5, false, null)),
            shares = listOf(FeedShareRecord(6, 10, "Козы", 3, 1.0, 7.5, 3.75))
        )
        return BackupData(
            version = 1, feed = feed,
            projectTable = listOf(DomainProjectTable(id = 2)),
            expensesTable = listOf(DomainExpensesTable(id = 9, category = null, isFood = true, idPT = 2))
        )
    }

    @Test
    fun anOpenReservationHasNoWriteOffButAClosedServingNeedsOne() {
        val source = sample()
        val batch = source.feed.batches.single().copy(legacyId = null)
        val reservation = source.copy(
            expensesTable = listOf(source.expensesTable.single().copy(isFood = false, count = 2.0)),
            feed = source.feed.copy(batches = listOf(batch))
        )
        assertEquals(reservation, BackupParser.parse(Json.encodeToString(reservation)))
        val invalid = reservation.copy(feed = reservation.feed.copy(
            consumptions = listOf(reservation.feed.consumptions.single().copy(quantity = 2.0))))
        assertTrue(runCatching { BackupParser.parse(Json.encodeToString(invalid)) }.isFailure)
    }

    @Test
    fun onlyARealFeedTransferCanBeLinkedToAReservation() {
        val source = sample()
        val original = source.feed
        val part = original.ingredients.single().copy(writeOffId = 12L)
        val batch = original.batches.single().copy(legacyId = null)
        val movement = DomainWriteOffTable(id = 12, title = part.title, count = 2.0,
            countSuffix = part.suffix, productOrigin = part.origin, category = "На корм",
            day = 19, month = 12, year = 2026, status = false, note = "Приготовлено — Сено", idPT = 2)
        val older = source.copy(
            expensesTable = listOf(source.expensesTable.single().copy(isFood = false, count = 2.0)),
            writeOff = listOf(movement),
            feed = original.copy(ingredients = listOf(part), batches = listOf(batch))
        )
        fun roundTrip(data: BackupData) = BackupParser.parse(Json.encodeToString(data))
        assertEquals(older, roundTrip(older))
        val collision = older.copy(writeOff = listOf(movement.copy(note = "Вручную")))
        assertTrue(runCatching { roundTrip(collision) }.isFailure)
        val scrap = movement.copy(id = 13, count = 1.0, note = "Утилизация корма",
            category = "Утилизация корма", productOrigin = null)
        val served = movement.copy(note = "На корм — Сено", count = 1.0)
        val closure = older.copy(writeOff = listOf(served, scrap), feed = older.feed.copy(
            consumptions = original.consumptions + FeedConsumptionRecord(7, 1, "dispose:1", null,
                time, 1.0, 7.5, true, 13)))
        assertEquals(closure, roundTrip(closure))
        for (invalid in listOf(
            closure.copy(writeOff = listOf(served.copy(count = 2.0), scrap)),
            closure.copy(writeOff = listOf(served, scrap.copy(productOrigin = ProductOrigin.EXPENSES)))
        )) assertTrue(runCatching { roundTrip(invalid) }.isFailure)
    }

    @Test
    fun feedReferencesChargesAndScheduledTimesRoundTrip() {
        val backup = sample()
        assertEquals(backup, BackupParser.parse(Json.encodeToString(backup)))
    }

    @Test
    fun migratedFeedMayHaveNoScheduleOrRecipients() {
        val backup = sample()
        val plan = FeedPlanRecord(1, """{"portions":[]}""", null, null)
        val legacy = backup.copy(feed = backup.feed.copy(plans = listOf(plan)))
        assertEquals(legacy, BackupParser.parse(Json.encodeToString(legacy)))
    }

    @Test
    fun rejectsDamagedSchedulesAndOrphansBeforeImport() {
        val backup = sample()
        val feed = backup.feed
        val plan = feed.plans.single()
        val event = feed.consumptions.single()
        fun rejected(data: FeedBackup) {
            val text = Json.encodeToString(backup.copy(feed = data))
            assertTrue(runCatching { BackupParser.parse(text) }.isFailure)
        }
        listOf(
            plan.copy(payload = "{"),
            plan.copy(payload = "null"),
            plan.copy(payload = schedule.replace("2026-12-19", "2026-02-31")),
            plan.copy(next = "bad"),
            plan.copy(next = "2026-12-19T09:31"),
            plan.copy(batchId = 99)
        ).forEach { rejected(feed.copy(plans = listOf(it))) }
        rejected(feed.copy(shares = listOf(feed.shares.single().copy(consumptionId = 999))))
        rejected(feed.copy(consumptions = listOf(event, event.copy(id = 7))))
        rejected(feed.copy(consumptions = listOf(event.copy(planned = time, token = "auto:$time"))))
        rejected(feed.copy(consumptions = listOf(event.copy(actual = "2026-02-31T12:00"))))
        rejected(feed.copy(ingredients = listOf(feed.ingredients.single().copy(sourceId = 999))))
    }
}
