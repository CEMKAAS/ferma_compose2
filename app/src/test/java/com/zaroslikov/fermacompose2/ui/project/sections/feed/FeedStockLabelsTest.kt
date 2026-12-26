package com.zaroslikov.fermacompose2.ui.project.sections.feed

import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedAnimal
import com.zaroslikov.domain.repository.FeedBatch
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.domain.repository.FeedPlan
import com.zaroslikov.domain.repository.FeedPortion
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedStockLabelsTest {
    private val animals = listOf(
        FeedAnimal(1, "Зорька", 1, 4.0, 10, "Коровник", pregnant = true),
        FeedAnimal(2, "Милка", 1, 4.0, 10, "Коровник"),
        FeedAnimal(3, "Телята", 3, 5.0, 10, "Коровник", isGroup = true),
        FeedAnimal(4, "Козы", 1, 1.0, null, null, isGroup = true),
        FeedAnimal(5, "Роза", 1, 2.0, 20, "Луг")
    ).associateBy { it.id }
    private val plan = FeedPlan(emptyList(), automatic = true, start = "2026-12-21")

    private fun recipients(vararg ids: Long): List<StockRecipient> {
        val batch = FeedBatch(1, "Сено", 40.0, Suffix.KILOGRAM, 0.0, Suffix.RUBLE, "2026-12-20T15:00",
            null, emptyList(), plan.copy(portions = ids.map { FeedPortion(it, 1.0) }), null, null, emptyList())
        return batch.stockRecipients(animals, mapOf(10L to 3, 20L to 1))
    }

    @Test fun singleAnimalHasNoHeadCountAndGroupOfOneKeepsIt() {
        assertEquals("Зорька", recipients(1).single().label)
        assertEquals("Роза", recipients(5).single().label)
        assertEquals("Козы - 1 голова", recipients(4).single().label)
        assertEquals("Телята - 3 головы", recipients(3).single().label)
        assertEquals("Тамара - 12 голов", StockRecipient("Тамара", 12).label)
        assertEquals("Стадо - 1\u00A0021 голова", StockRecipient("Стадо", 1021, herd = true).label)
    }

    @Test fun partialHerdKeepsIndividualNamesAndPregnancy() {
        assertEquals(listOf(StockRecipient("Милка"), StockRecipient("Зорька", pregnant = true),
            StockRecipient("Получатель недоступен")), recipients(2, 1, 99))
    }

    @Test fun wholeHerdOccupiesFirstMemberPositionAndIncludesAllHeads() {
        val mixed = recipients(4, 1, 5, 3, 2)
        assertEquals(listOf("Козы - 1 голова", "Коровник - 5 голов", "Роза"), mixed.map { it.label })
        assertEquals(StockRecipient("Коровник", 5, herd = true), mixed[1])
        assertEquals(mixed[1], recipients(3, 2, 1).single())
    }

    @Test fun dailyAndWeeklySchedulesUseCalendarOrder() {
        assertEquals("Каждый день", plan.stockPeriod())
        assertEquals("Каждый день", plan.copy(weekdays = (1..7).toSet()).stockPeriod())
        assertEquals("Еженедельно · Пн, Ср", plan.copy(weekdays = setOf(3, 1)).stockPeriod())
        assertEquals("Еженедельно · Пн", plan.copy(everyDays = 7).stockPeriod())
        assertEquals("Вручную", plan.copy(automatic = false).stockPeriod())
    }

    @Test fun intervalLabelsUseRussianPlurals() {
        assertEquals("Через день", plan.copy(everyDays = 2).stockPeriod())
        assertEquals("Каждые 3 дня", plan.copy(everyDays = 3).stockPeriod())
        assertEquals("Каждые 12 дней", plan.copy(everyDays = 12).stockPeriod())
        assertEquals("Раз в 21 день", plan.copy(everyDays = 21).stockPeriod())
        assertEquals("Каждые 1\u00A0002 дня", plan.copy(everyDays = 1002).stockPeriod())
    }

    @Test fun amountsGroupThousandsAndOmitOnlyTrailingFractionalZeros() {
        assertEquals("1", 1.0.stockAmount())
        assertEquals("1,5", 1.5.stockAmount())
        assertEquals("1\u00A0000", 1000.0.stockAmount())
        assertEquals("1\u00A0000\u00A0023,5", 1000023.5.stockAmount())
        assertEquals("0,005", 0.005.stockAmount())
        assertEquals("0,00001", 0.000005.stockAmount())
        assertEquals("1\u00A0000", 999.999999.stockAmount())
    }

    @Test fun wholeCountsKeepPrecisionAndPluralForms() {
        assertEquals("9\u00A0223\u00A0372\u00A0036\u00A0854\u00A0775\u00A0807", Long.MAX_VALUE.stockCount())
        assertEquals("66\u00A0731 порция", 66731L.stockServings())
        assertEquals("1\u00A0002 порции", 1002L.stockServings())
        assertEquals("1\u00A0012 порций", 1012L.stockServings())
    }

    @Test fun longMixListsUseCommasAndPreserveOrder() {
        val keys = listOf("Овёс", "Ячмень", "Сено", "Отруби").map {
            FeedKey(it, ProductOrigin.ADD, Suffix.KILOGRAM)
        }
        assertEquals("", keys.take(0).stockIngredients())
        assertEquals("Овёс", keys.take(1).stockIngredients())
        assertEquals("Овёс и Ячмень", keys.take(2).stockIngredients())
        assertEquals("Овёс, Ячмень и Сено", keys.take(3).stockIngredients())
        assertEquals("Овёс, Ячмень, Сено, Отруби", keys.stockIngredients())
    }
}
