package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.nlu.*
import com.zaroslikov.assistant.util.moneyLabel
import com.zaroslikov.assistant.util.quantityLabel
import com.zaroslikov.domain.models.DomainSaleTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalWithCount
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto2
import com.zaroslikov.domain.models.dto.sale.DomainCountSuffixPriceDate
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AnalyticsSelectionTest {
    private val today = LocalDate.of(2026, 11, 28)
    private val ctx = ProjectContext(5, "Хозяйство", Suffix.RUBLE, NluContext(today = today))
    private val milk = KnownProduct("Молоко", Suffix.LITERS, true)
    private val own = KnownProduct("Молоко", Suffix.LITERS)
    private fun query(kind: AnalysisKind, item: KnownProduct = milk) =
        ParsedCommand.Analysis(kind, item.title, Period.day(today, "сегодня"), selectedProduct = item)

    private inline fun <reified T> repo(vararg data: Pair<String, Any>): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            assertEquals(5L, args.first())
            flowOf(data.single { it.first == method.name }.second)
        } as T

    private val sale = DomainSaleTable(title = milk.title, count = 2.0, countSuffix = milk.suffix,
        price = 90.0, priceAll = 180.0, productOrigin = milk.origin, day = today.dayOfMonth,
        month = today.monthValue, year = today.year, category = null, buyer = "Иван", note = "", idPT = 5)
    private val service = AnalyticsService(
        repo("getAnalysisAddRangeList" to listOf(DomainCountSuffixPriceDate(5.0, Suffix.LITERS, 0.0, today.toString()),
            DomainCountSuffixPriceDate(9.0, Suffix.KILOGRAM, 0.0, today.toString()))),
        repo("getBrieflyDetailsItemSale" to listOf(sale, sale.copy(productOrigin = ProductOrigin.ADD),
            sale.copy(day = 26), sale.copy(countSuffix = Suffix.KILOGRAM), sale.copy(priceAll = null, count = 1.0))),
        repo(), repo(), repo(),
        repo("getCurrentExpensesWarehouse" to listOf(DomainTitleCountSuffix("Молоко", 4.0, Suffix.LITERS),
            DomainTitleCountSuffix("Молоко", -1.0, Suffix.LITERS), DomainTitleCountSuffix("Молоко", 8.0, Suffix.KILOGRAM)),
            "getCurrentBalanceWarehouse" to listOf(DomainTitleCountSuffix("Молоко", 10.0, Suffix.LITERS))),
        repo()
    )

    @Test fun unavailableSalesCannotLookLikeAnEmptyPeriod() = runBlocking {
        val type = com.zaroslikov.domain.repository.SaleRepository::class.java
        val broken = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            when (method.name) {
                "getIncomeMount" -> kotlinx.coroutines.flow.flow<Double> { error("База недоступна") }
                "getProductListCategoryIncomeCurrentMonth" -> flowOf(emptyList<Any>())
                else -> error(method.name)
            }
        } as com.zaroslikov.domain.repository.SaleRepository
        val unavailable = AnalyticsService(repo(), broken, repo(), repo(), repo(), repo(), repo())
        val request = query(AnalysisKind.SALES).copy(product = null, selectedProduct = null)
        val failure = runCatching { unavailable.answer(request, ctx) }.exceptionOrNull()
        assertEquals("База недоступна", failure?.message)
    }

    @Test fun warehouseUsesOriginAndUnit() = runBlocking {
        assertEquals(quantityLabel(3.0, milk.suffix), service.answer(query(AnalysisKind.STOCK), ctx).card!!.rows.single().value)
        assertEquals(quantityLabel(10.0, own.suffix), service.answer(query(AnalysisKind.STOCK, own), ctx).card!!.rows.single().value)
    }

    @Test fun salesUseMatchingRecordsForRevenueAndBuyers() = runBlocking {
        val card = service.answer(query(AnalysisKind.SALES), ctx).card!!
        assertEquals(quantityLabel(3.0, milk.suffix), card.rows.first().value)
        assertEquals(moneyLabel(270.0, ctx.currency), card.rows[1].value)
        assertEquals(card.rows[1].value, card.list.single().value)
    }

    @Test fun productionDoesNotMixUnitsOrPurchasedStock() = runBlocking {
        assertEquals(quantityLabel(5.0, own.suffix), service.answer(query(AnalysisKind.PRODUCTION, own), ctx).card!!.rows.first().value)
        assertNull(service.answer(query(AnalysisKind.PRODUCTION), ctx).card)
        assertNull(service.answer(query(AnalysisKind.PRODUCT_SUMMARY), ctx).card)
    }

    @Test fun profitIncludesOwnConsumptionAndScrapButBalanceIsCashOnly() = runBlocking {
        val reports = AnalyticsService(repo(), repo("getIncomeMount" to 100.0), repo("getExpensesMount" to 90.0),
            repo("getOwnNeedMonth" to 20.0, "getScrapMonth" to 45.0),
            repo("getCurrentBalance" to 112.0), repo(), repo())
        val card = reports.answer(query(AnalysisKind.FINANCE).copy(product = null, selectedProduct = null), ctx).card!!
        assertEquals(moneyLabel(15.0, ctx.currency), card.rows.single { it.label == "Убыток" }.value)
        assertEquals(moneyLabel(112.0, ctx.currency), card.rows.last().value)
    }

    @Test fun warehouseUsesProjectUnitsAndKeepsNegativeAndZeroStockInSeparateSources() = runBlocking {
        fun row(value: Double, unit: Suffix) = DomainTitleCountSuffix("Молоко", value, unit)
        val reports = AnalyticsService(repo(), repo(), repo(), repo(), repo(),
            repo("getCurrentBalanceWarehouse" to listOf(row(1.0, Suffix.LITERS), row(-1500.0, Suffix.MILLILITRES)),
                "getCurrentExpensesWarehouse" to listOf(row(0.0, Suffix.LITERS))), repo())
        val project = ctx.copy(settings = ctx.settings.copy(volumeSuffix = Suffix.MILLILITRES))
        val card = reports.answer(query(AnalysisKind.STOCK).copy(selectedProduct = null), project).card!!
        assertEquals(listOf(quantityLabel(-500.0, Suffix.MILLILITRES), quantityLabel(0.0, Suffix.MILLILITRES)),
            card.rows.map { it.value })
        assertTrue(card.rows[0].label.contains("продукция"))
        assertTrue(card.rows[1].label.contains("покупки"))
        assertTrue(card.subtitle!!.startsWith("По записям на "))
    }

    @Test fun productionOverviewFiltersPeriodAndBoundsRows() = runBlocking {
        val item = DomainAddItemDto2(title = own.title, count = 1.0, countSuffix = own.suffix,
            year = today.year, month = today.monthValue, day = today.dayOfMonth)
        val data = listOf(item, item.copy(count = 500.0, countSuffix = Suffix.MILLILITRES), item.copy(day = 26)) +
            (1..15).map { item.copy(title = "Товар $it") }
        val reports = AnalyticsService(repo("getAllItems" to data), repo(), repo(), repo(), repo(), repo(), repo())
        val card = reports.answer(query(AnalysisKind.PRODUCTION).copy(product = null, selectedProduct = null), ctx).card!!
        assertEquals(12, card.rows.size)
        assertEquals(quantityLabel(1.5, Suffix.LITERS), card.rows.first().value)
    }

    @Test fun summaryUsesOwnProductionRangesIncludingUnpricedWriteOffQuantities() = runBlocking {
        fun row(count: Double, price: Double) = DomainCountSuffixPriceDate(count, Suffix.MILLILITRES, price, today.toString())
        val reports = AnalyticsService(repo("getAnalysisAddRangeList" to listOf(row(3000.0, 0.0))),
            repo("getAnalysisSaleRangeList" to listOf(row(1500.0, 120.0))), repo(),
            repo("getAnalysisOwnNeedsScrapRangeList" to listOf(row(500.0, 0.0))), repo(),
            repo("getCurrentBalanceWarehouse" to listOf(DomainTitleCountSuffix(own.title, 0.5, own.suffix))), repo())
        val rows = reports.answer(query(AnalysisKind.PRODUCT_SUMMARY, own), ctx).card!!.rows
        assertEquals(quantityLabel(3.0, own.suffix), rows.first().value)
        assertEquals(quantityLabel(1.5, own.suffix), rows[1].value)
        assertEquals(moneyLabel(120.0, ctx.currency), rows[2].value)
        assertEquals(quantityLabel(0.5, own.suffix), rows.last().value)
    }

    @Test fun expenseUsesTotalOrLegacyPriceOnceWithinSelectedUnitFamily() = runBlocking {
        val item = DomainExpensesTable(title = milk.title, count = 3.0, countSuffix = milk.suffix, price = 20.0,
            priceAll = 60.0, idPT = ctx.idPT, category = null, year = today.year, month = today.monthValue, day = today.dayOfMonth)
        val reports = AnalyticsService(repo(), repo(), repo("getBrieflyDetailsItemExpenses" to listOf(
            item, item.copy(countSuffix = Suffix.MILLILITRES, priceAll = null),
            item.copy(countSuffix = Suffix.KILOGRAM), item.copy(day = 26))), repo(), repo(), repo(), repo())
        val card = reports.answer(query(AnalysisKind.EXPENSES), ctx).card!!
        assertEquals(moneyLabel(80.0, ctx.currency), card.rows.single().value)
    }

    @Test fun zeroIndividualIsNotCountedAsOneAndArchivedGroupsAreExcluded() = runBlocking {
        val animal = DomainAnimalWithCount(1, "Зорька", "Корова", null, "", null, false, false, 0.0,
            Suffix.GRAM_DAY, false, null, null, herdId = null, herdName = null, ownCount = 0.0, countSuffix = Suffix.HEADS)
        val reports = AnalyticsService(repo(), repo(), repo(), repo(), repo(), repo(), repo("getAllAnimalWithGroups" to listOf(
            animal, animal.copy(id = 2, group = true, ownCount = 5.0),
            animal.copy(id = 3, isArchive = true, group = true, ownCount = 8.0))))
        val card = reports.answer(query(AnalysisKind.ANIMALS).copy(product = null, selectedProduct = null), ctx).card!!
        assertEquals("5 гол", card.rows.single().value)
    }

    @Test fun incompatibleWarehouseUnitFailsInsteadOfReportingZeroLitres() = runBlocking {
        val reports = AnalyticsService(repo(), repo(), repo(), repo(), repo(),
            repo("getCurrentBalanceWarehouse" to listOf(DomainTitleCountSuffix("Мука", 10.0, Suffix.KILOGRAM))), repo())
        val request = query(AnalysisKind.STOCK, KnownProduct("Мука", Suffix.KILOGRAM))
        val invalid = ctx.copy(settings = ctx.settings.copy(weightSuffix = Suffix.LITERS))
        val failure = runCatching { reports.answer(request, invalid) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertEquals("Несовместимые единицы измерения", failure?.message)
    }

    @Test fun salesWithoutStockRemainSelectableOnlyForSalesReports() {
        val nlu = AssistantNlu()
        val standalone = own.copy(origin = ProductOrigin.SALE)
        val catalog = ctx.nlu.copy(productTitles = listOf(own, milk, standalone))
        val first = nlu.turn("Сколько молока продал сегодня", catalog, Dialogue())
        val question = first.command as ParsedCommand.Clarify
        assertTrue(question.question.contains("без списания"))
        val selected = nlu.turn("Без списания", catalog, first.next).command as ParsedCommand.Analysis
        assertEquals(standalone, selected.selectedProduct)
        val stock = nlu.turn("Остаток молока", catalog, Dialogue()).command as ParsedCommand.Clarify
        assertEquals(listOf(own, milk), stock.products)
        val units = catalog.copy(productTitles = listOf(own, own.copy(suffix = Suffix.MILLILITRES), standalone))
        val sale = nlu.turn("Продал 2 литра молока за 100 рублей", units, Dialogue()).command as ParsedCommand.AddSale
        assertTrue(sale.productChoices.isEmpty())
        assertEquals(ProductOrigin.ADD, sale.productOrigin)
        assertEquals(Suffix.LITERS, sale.suffix)
    }

    @Test fun dialogueAggregatesCompatibleUnitsWithoutLosingOriginOrMixingDimensions() = runBlocking {
        val nlu = AssistantNlu()
        val catalog = listOf(own, own.copy(suffix = Suffix.MILLILITRES))
        val project = ctx.copy(nlu = ctx.nlu.copy(productTitles = catalog))
        val question = "Покажи остаток молока"
        val turn = nlu.turn(question, project.nlu, Dialogue())
        val request = turn.command as ParsedCommand.Analysis
        val reports = AnalyticsService(repo(), repo(), repo(), repo(), repo(),
            repo("getCurrentBalanceWarehouse" to listOf(DomainTitleCountSuffix("Молоко", 1.0, Suffix.LITERS),
                DomainTitleCountSuffix("Молоко", 500.0, Suffix.MILLILITRES))), repo())
        assertEquals("1,5 л", reports.answer(request, project).card!!.rows.single().value)
        val mixed = nlu.turn(question, ctx.nlu.copy(productTitles = catalog + milk), Dialogue())
        assertEquals("ambiguous_origin", (mixed.command as ParsedCommand.Clarify).code)
        val weights = nlu.turn(question, ctx.nlu.copy(productTitles = catalog + own.copy(suffix = Suffix.KILOGRAM)), Dialogue())
        assertEquals("ambiguous_unit", (weights.command as ParsedCommand.Clarify).code)
    }
}
