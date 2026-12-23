package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.nlu.KnownAnimal
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.lang.reflect.Proxy
import java.time.LocalDate

class FarmPreviewTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val context = ProjectContext(5, "Хозяйство", Suffix.RUBLE, NluContext(today = today))

    private inline fun <reified T> unused(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            error("Неожиданный вызов " + method.name)
        } as T

    private val engine = RuleBasedAssistantEngine(AnalyticsService(
        unused(), unused(), unused(), unused(), unused(), unused(), unused()
    ))

    private fun rows(command: ParsedCommand.Write) =
        engine.describe(command, context).rows.associate { it.label to it.value }

    @Test fun saleShowsActualOriginStockChangeAndExactTotal() {
        val sale = ParsedCommand.AddSale("Яйца", 10.0, Suffix.PIECES, 12.0, null,
            "Иван", today, productOrigin = ProductOrigin.ADD)
        val own = rows(sale)
        assertEquals("120 ₽", own["Сумма"])
        assertEquals("Свой", own["Товар"])
        assertEquals("−10 шт", own["Склад"])
        val purchased = rows(sale.copy(pricePerUnit = null, priceTotal = 12.0, productOrigin = ProductOrigin.EXPENSES))
        assertEquals("1,2 ₽", purchased["Цена за шт"])
        assertEquals("12 ₽", purchased["Сумма"])
        assertEquals("Покупной", purchased["Товар"])
        val separate = rows(sale.copy(count = 3.0, pricePerUnit = 0.1, productOrigin = null))
        assertEquals("0,3 ₽", separate["Сумма"])
        assertEquals("Без списания", separate["Склад"])
        assertThrows(IllegalArgumentException::class.java) { rows(sale.copy(suffix = Suffix.DOLLAR)) }
    }

    @Test fun productionIdentifiesTheAnimalAndExpenseShowsTheEnteredRate() {
        val milk = ParsedCommand.AddProduction("Молоко", 0.00001, Suffix.LITERS, today,
            KnownAnimal(81, "Зорька", "Корова", false), "Утро")
        val production = rows(milk)
        assertEquals("Зорька (Корова, №81)", production["Животное"])
        assertEquals("0,00001 л", production["Количество"])
        assertEquals("Утро", production["Примечание"])
        val expense = rows(ParsedCommand.AddExpense("Сено", 0.3, Suffix.KILOGRAM, 0.1, null, "Корм", today))
        assertEquals("0,03 ₽", expense["Сумма"])
        assertEquals("0,1 ₽", expense["Цена за кг"])
        assertEquals("Корм", expense["Категория"])
    }

    @Test fun purchasedGroupShowsTheLinkedExpenseAndArrivalDate() {
        val group = rows(ParsedCommand.AddAnimal(null, "Куры", AnimalSpecies.CHICKEN, false, 3,
            today.minusDays(3), 1500.0, 500.0, "Партия 1"))
        assertEquals("15.12.2026", group["Дата поступления"])
        assertEquals("1 500 ₽", group["Расход"])
        assertEquals("500 ₽", group["За голову"])
        assertEquals("Покупка животных", group["Категория"])
        assertEquals("Партия 1", group["Примечание"])
    }
}
