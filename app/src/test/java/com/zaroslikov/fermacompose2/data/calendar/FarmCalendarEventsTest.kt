package com.zaroslikov.fermacompose2.data.calendar

import com.zaroslikov.calendar.domain.CalendarCategory
import com.zaroslikov.calendar.domain.CalendarEventKind
import com.zaroslikov.domain.repository.FeedMath
import com.zaroslikov.domain.repository.FeedBatch
import java.time.LocalDateTime
import com.zaroslikov.domain.repository.FeedPlan
import com.zaroslikov.domain.repository.FeedSlot
import com.zaroslikov.calendar.domain.eventsInMonth
import java.time.YearMonth
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.PregnancyStatus
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainAnimalPregnancy
import com.zaroslikov.domain.models.table.DomainAnimalVaccination
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainRecyclingWithProducts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class FarmCalendarEventsTest {
    @Test
    fun parsesLegacyAndIsoDatesAndRejectsImpossibleDates() {
        assertEquals(LocalDate.of(2024, 2, 9), calendarDate("9.2.2024"))
        assertEquals(LocalDate.of(2024, 2, 29), calendarDate("2024-02-29"))
        assertNull(calendarDate("29.02.2025"))
        assertNull(calendarDate("2025-02-29"))
        assertNull(calendarDate("0"))
        assertEquals(LocalTime.of(9, 5), calendarTime("09:05"))
        assertNull(calendarTime("24:00"))
    }

    @Test
    fun keepsArchivedHistoryAndUsesOnlyLatestValidDosePerVaccine() {
        val vaccinations = listOf(
            DomainAnimalVaccination(1, "Вакцина A", date = "01.01.2026", nextVaccination = "01.02.2026", idAnimal = 10),
            DomainAnimalVaccination(2, "Вакцина A", date = "2026-01-15", idAnimal = 10),
            DomainAnimalVaccination(3, "Вакцина B", date = "09.01.2026", nextVaccination = "09.02.2026", idAnimal = 10),
            DomainAnimalVaccination(4, "Вакцина A", date = "10.01.2026", nextVaccination = "10.02.2026", idAnimal = 20),
            DomainAnimalVaccination(5, "Вакцина B", date = "31.02.2026", nextVaccination = "01.03.2026", idAnimal = 10)
        )
        val animals = mapOf(10L to CalendarAnimal("Белка", false), 20L to CalendarAnimal("Стрелка", true))
        val events = vaccinationEvents(vaccinations, animals)

        assertEquals(
            mapOf(
                "vaccination:1" to CalendarEventKind.VACCINATION,
                "vaccination:2" to CalendarEventKind.VACCINATION,
                "vaccination:3" to CalendarEventKind.VACCINATION,
                "vaccination:4" to CalendarEventKind.VACCINATION,
                "vaccination-next:3" to CalendarEventKind.NEXT_VACCINATION,
            ),
            events.associate { it.id to it.kind }
        )
        assertEquals(setOf(CalendarCategory.VACCINATIONS), events.map { it.category }.toSet())
    }

    @Test
    fun replacesExpectedBirthWithActualDate() {
        val pregnancy = DomainAnimalPregnancy(
            id = 1, animalId = 10, species = AnimalSpecies.COW, matingDate = "01.01.2026"
        )
        val animals = mapOf(10L to CalendarAnimal("Белка", false))
        val expected = birthEvents(listOf(pregnancy), animals).single()
        val actual = birthEvents(
            listOf(pregnancy.copy(status = PregnancyStatus.BIRTH, endDate = "01.10.2026")),
            animals
        ).single()
        assertEquals(expected.id, actual.id)
        assertEquals(CalendarEventKind.EXPECTED_BIRTH, expected.kind)
        assertEquals(CalendarEventKind.BIRTH, actual.kind)
        assertEquals(LocalDate.of(2026, 10, 1), actual.date)
    }

    @Test
    fun forecastStartsAtNextSlotAndStopsBeforeAnIncompletePortion() {
        val plan = FeedPlan(emptyList(), automatic = true, everyDays = 2,
            slots = listOf(FeedSlot("08:00", 2.0), FeedSlot("18:00", 1.0)))
        val feed = FeedBatch(8, "Овёс", 3.5, Suffix.KILOGRAM, 42.0, Suffix.RUBLE, "2026-11-18",
            null, emptyList(), plan, "2026-11-18T18:00", null, emptyList())
        val events = feedEvents(listOf(feed)).eventsInMonth(YearMonth.of(2026, 11))
        val servings = events.filter { it.kind == CalendarEventKind.FEEDING }.sortedBy { it.date }
        assertEquals(listOf(18, 20), servings.map { it.date.dayOfMonth })
        assertEquals(listOf(18, 8), servings.map { it.time?.hour })
        val end = events.single { it.kind == CalendarEventKind.FEED_END }
        assertEquals(CalendarCategory.PROCESSING_AND_FEED, end.category)
        assertEquals(LocalDate.of(2026, 11, 20), end.date)
        assertEquals(LocalTime.of(18, 0), end.time)
        assertTrue(feedEvents(listOf(feed.copy(plan = plan.copy(paused = true)))).isEmpty())
        assertTrue(feedEvents(listOf(feed.copy(plan = plan.copy(automatic = false)))).isEmpty())
    }

    @Test
    fun weekdaysRespectEndDateAndDoNotPredictDepletionAfterTheEnd() {
        val plan = FeedPlan(emptyList(), automatic = true, weekdays = setOf(1, 3),
            end = "2026-11-25", slots = listOf(FeedSlot("08:00", 1.0)))
        val batch = FeedBatch(10, "Ячмень", 15.0, Suffix.KILOGRAM, 15.0, Suffix.RUBLE, "2026-11-18",
            null, emptyList(), plan, "2026-11-18T08:00", null, emptyList())
        val events = feedEvents(listOf(batch)).eventsInMonth(YearMonth.of(2026, 11))
        assertEquals(listOf(18, 23, 25), events.map { it.date.dayOfMonth }.sorted())
        assertTrue(events.all { it.kind == CalendarEventKind.FEEDING })
    }

    @Test
    fun calendarMatchesScheduledIssuesAcrossMonthAndYearBoundaries() {
        val daily = FeedPlan(emptyList(), automatic = true, start = "2026-12-27", end = "2027-01-27",
            slots = listOf(FeedSlot("08:00", 0.1), FeedSlot("18:00", 0.2)))
        val plans = listOf(daily, daily.copy(everyDays = 3), daily.copy(weekdays = setOf(1, 3, 5)))
        for (plan in plans) for (quantity in listOf(0.1, 0.2, 0.3, 1.0, 3.8, 25.0)) {
            val first = requireNotNull(FeedMath.next(plan, LocalDateTime.parse("2026-12-28T12:00")))
            val batch = FeedBatch(7, "Сено", quantity, Suffix.KILOGRAM, 10.0, Suffix.RUBLE, "2026-12-27",
                null, emptyList(), plan, first.toString(), null, emptyList())
            val calendar = feedEvents(listOf(batch))
            val events = listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1)).flatMap(calendar::eventsInMonth)
            val actual = events.filter { it.kind == CalendarEventKind.FEEDING }
                .map { it.date.atTime(it.time) }.sorted()
            val expected = mutableListOf<LocalDateTime>()
            var left = quantity.toBigDecimal()
            var next: LocalDateTime? = first
            while (next != null) {
                val due = next
                val amount = plan.slots.single { it.time == due.toLocalTime().toString() }.quantity.toBigDecimal()
                if (left < amount) break
                expected += due
                left -= amount
                if (left.signum() == 0) break
                next = FeedMath.next(plan, due)
            }
            assertEquals(expected, actual)
            val forecast = events.singleOrNull { it.kind == CalendarEventKind.FEED_END }
            assertEquals(next, forecast?.let { it.date.atTime(it.time) })
        }
    }

    @Test
    fun includesCompletedRecyclingProductWithSavedReadyTime() {
        val product = DomainRecyclingProduct(
            id = 9, title = "Сыр", count = 1.0, countSuffix = Suffix.PIECES, idPT = 1,
            readyYear = 2026, readyMonth = 11, readyDay = 19, readyHour = 16, readyMinute = 30,
            isCompleted = true
        )
        val batch = DomainRecyclingWithProducts(
            recycling = DomainRecycling(day = 18, month = 11, year = 2026, idPT = 1),
            products = listOf(product, product.copy(id = 10, readyDay = 31)),
            ingredients = emptyList()
        )
        val event = recyclingEvents(listOf(batch)).single()
        assertEquals("recycling:9", event.id)
        assertEquals(CalendarEventKind.RECYCLING_READY, event.kind)
        assertEquals(CalendarCategory.PROCESSING_AND_FEED, event.category)
        assertEquals("Готово", event.statusTitle)
        assertEquals(LocalDate.of(2026, 11, 19), event.date)
        assertEquals(LocalTime.of(16, 30), event.time)
    }

    @Test
    fun birthdayKeepsItsOwnKindAndRepeatsAnnually() {
        val event = requireNotNull(birthdayEvent("client:3", "Анна", "1990-11-20"))

        assertEquals(CalendarEventKind.BIRTHDAY, event.kind)
        assertTrue(event.annual)
    }
}
