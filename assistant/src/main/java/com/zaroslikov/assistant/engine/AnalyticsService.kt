package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.model.AnalysisCard
import com.zaroslikov.assistant.model.CardRow
import com.zaroslikov.assistant.nlu.AnalysisKind
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.RuDates
import com.zaroslikov.assistant.nlu.Units
import com.zaroslikov.assistant.util.assistantFormat
import com.zaroslikov.assistant.util.moneyLabel
import com.zaroslikov.assistant.util.plural
import com.zaroslikov.assistant.util.quantityLabel
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.farmProfit
import com.zaroslikov.domain.checkedInProjectUnits
import com.zaroslikov.domain.checkedProjectUnit
import com.zaroslikov.domain.models.dto.sale.DomainCountSuffixPriceDate
import com.zaroslikov.domain.models.dto.shared.DomainTitleCountSuffix
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.LocalDate
import com.zaroslikov.domain.repository.AddRepository
import com.zaroslikov.domain.repository.AnimalRepository
import com.zaroslikov.domain.repository.ExpensesRepository
import com.zaroslikov.domain.repository.FinanceRepository
import com.zaroslikov.domain.repository.SaleRepository
import com.zaroslikov.domain.repository.WarehouseRepository
import com.zaroslikov.domain.repository.WriteOffRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Ответ аналитики: текст + карточка. */
data class AnalysisReply(val text: String, val card: AnalysisCard?)

/** Отвечает на вопросы «сколько…» запросами к domain-репозиториям. */
class AnalyticsService @Inject constructor(
    private val addRepository: AddRepository,
    private val saleRepository: SaleRepository,
    private val expensesRepository: ExpensesRepository,
    private val writeOffRepository: WriteOffRepository,
    private val financeRepository: FinanceRepository,
    private val warehouseRepository: WarehouseRepository,
    private val animalRepository: AnimalRepository
) {

    private fun unavailable() = AnalysisReply("Не могу отдельно посчитать этот товар с выбранным происхождением и единицей.", null)

    suspend fun answer(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply = when (q.kind) {
        AnalysisKind.PRODUCTION -> production(q, ctx)
        AnalysisKind.SALES -> sales(q, ctx)
        AnalysisKind.EXPENSES -> expenses(q, ctx)
        AnalysisKind.FINANCE -> finance(q, ctx)
        AnalysisKind.STOCK -> stock(q, ctx)
        AnalysisKind.ANIMALS -> animals(q, ctx)
        AnalysisKind.PRODUCT_SUMMARY -> summary(q, ctx)
    }

    private fun List<DomainCountSuffixPriceDate>.inUnits(ctx: ProjectContext, suffix: Suffix?) =
        filter { suffix == null || it.suffix.checkedProjectUnit(ctx.settings) == suffix.checkedProjectUnit(ctx.settings) }
            .map { it.copy(count = it.count.checkedInProjectUnits(it.suffix, ctx.settings), suffix = it.suffix.checkedProjectUnit(ctx.settings)) }

    private fun asOf() = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))

    // ---------- Продукция ----------

    private suspend fun production(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply {
        val period = q.period
        val begin = RuDates.iso(period.begin)
        val end = RuDates.iso(period.end)
        if (q.product == null) {
            val rows = addRepository.getAllItems(ctx.idPT).first()
                .filter { LocalDate.of(it.year, it.month, it.day) in period.begin..period.end }
                .groupBy { it.title to it.countSuffix.checkedProjectUnit(ctx.settings) }
                .map { (key, items) ->
                    CardRow(key.first, quantityLabel(items.sumOf { it.count.checkedInProjectUnits(it.countSuffix, ctx.settings) }, key.second))
                }
            if (rows.isEmpty()) return AnalysisReply("${period.label.capitalizeFirst()} записей о продукции нет.", null)
            return AnalysisReply(
                "Получено ${period.label} (показано ${minOf(12, rows.size)} из ${rows.size}):",
                AnalysisCard(title = "Продукция", subtitle = period.label.capitalizeFirst(), rows = rows.take(12))
            )
        }
        val selected = q.selectedProduct
        if (selected != null && selected.origin != ProductOrigin.ADD) return unavailable()
        val list = addRepository.getAnalysisAddRangeList(ctx.idPT, q.product, begin, end).first()
            .inUnits(ctx, selected?.suffix)
        if (list.map { it.suffix }.distinct().size > 1) return unavailable()
        if (list.isEmpty()) return AnalysisReply("${period.label.capitalizeFirst()} записей по «${q.product}» нет.", null)
        val suffix = list.first().suffix
        val total = list.sumOf { it.count }
        val perDay = total / period.days.coerceAtLeast(1)
        val rows = mutableListOf(
            CardRow("Получено", quantityLabel(total, suffix)),
            CardRow("Записей", list.size.toString())
        )
        if (!period.isAllTime && period.days > 1) rows += CardRow("В среднем в день", quantityLabel(perDay, suffix))
        if (list.size > 1) rows += CardRow("Максимум за раз", quantityLabel(list.maxOf { it.count }, suffix))
        val periodNote = if (q.periodExplicit) "" else " (период не указан — взял текущий месяц)"
        return AnalysisReply(
            "${q.product}: ${period.label} получено ${quantityLabel(total, suffix)}$periodNote.",
            AnalysisCard(title = q.product, subtitle = "Продукция ${period.label}", rows = rows)
        )
    }

    // ---------- Продажи ----------

    private suspend fun sales(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply {
        val period = q.period
        val begin = RuDates.iso(period.begin)
        val end = RuDates.iso(period.end)
        if (q.product == null) {
            val income = saleRepository.getIncomeMount(ctx.idPT, begin, end).first()
            val byProduct = saleRepository.getProductListCategoryIncomeCurrentMonth(ctx.idPT, begin, end).first()
            if (income == 0.0 && byProduct.isEmpty()) return AnalysisReply("${period.label.capitalizeFirst()} продаж не было.", null)
            return AnalysisReply(
                "Выручка ${period.label} — ${moneyLabel(income, ctx.currency)}.",
                AnalysisCard(
                    title = "Продажи",
                    subtitle = period.label.capitalizeFirst(),
                    rows = listOf(CardRow("Выручка", moneyLabel(income, ctx.currency))),
                    listTitle = "По продуктам",
                    list = byProduct.sortedByDescending { it.price }.take(8).map { CardRow(it.title, moneyLabel(it.price, ctx.currency)) }
                )
            )
        }
        val selected = q.selectedProduct
        val list = saleRepository.getBrieflyDetailsItemSale(ctx.idPT, q.product).first().filter {
            (selected == null || (it.productOrigin ?: ProductOrigin.SALE) == selected.origin) &&
                (selected == null || it.countSuffix.checkedProjectUnit(ctx.settings) == selected.suffix.checkedProjectUnit(ctx.settings)) &&
                LocalDate.of(it.year, it.month, it.day) in period.begin..period.end
        }
        if (list.isEmpty()) return AnalysisReply("${period.label.capitalizeFirst()} продаж «${q.product}» не было.", null)
        if (list.map { it.productOrigin ?: ProductOrigin.SALE }.distinct().size > 1) return unavailable()
        val suffix = list.map { it.countSuffix.checkedProjectUnit(ctx.settings) }.distinct().singleOrNull() ?: return unavailable()
        val count = list.sumOf { it.count.checkedInProjectUnits(it.countSuffix, ctx.settings) }
        val income = list.sumOf { it.priceAll ?: it.price }
        val buyers = list
            .groupBy { it.buyer?.trim()?.ifEmpty { null } ?: "Без покупателя" }
            .map { (buyer, rows) -> buyer to rows.sumOf { it.priceAll ?: it.price } }
            .sortedByDescending { it.second }
            .map { (buyer, sum) -> CardRow(buyer, moneyLabel(sum, ctx.currency)) }
        val rows = mutableListOf(
            CardRow("Продано", quantityLabel(count, suffix)),
            CardRow("Выручка", moneyLabel(income, ctx.currency)),
            CardRow("Продаж", list.size.toString())
        )
        if (count > 0) rows += CardRow("Средняя цена", "${moneyLabel(income / count, ctx.currency)} за ${Units.label(suffix)}")
        return AnalysisReply(
            "${q.product}: ${period.label} продано ${quantityLabel(count, suffix)} на ${moneyLabel(income, ctx.currency)}.",
            AnalysisCard(
                title = q.product,
                subtitle = "Продажи ${period.label}",
                rows = rows,
                listTitle = if (buyers.size > 1 || buyers.firstOrNull()?.label != "Без покупателя") "Покупатели" else null,
                list = if (buyers.size > 1 || buyers.firstOrNull()?.label != "Без покупателя") buyers.take(6) else emptyList()
            )
        )
    }

    // ---------- Расходы ----------

    private suspend fun expenses(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply {
        val period = q.period
        q.selectedProduct?.let { selected ->
            if (selected.origin != ProductOrigin.EXPENSES) return unavailable()
            val amount = expensesRepository.getBrieflyDetailsItemExpenses(ctx.idPT, selected.title).first()
                .filter { it.countSuffix.checkedProjectUnit(ctx.settings) == selected.suffix.checkedProjectUnit(ctx.settings) && LocalDate.of(it.year, it.month, it.day) in period.begin..period.end }
                .sumOf { it.priceAll ?: it.price }
            val value = moneyLabel(amount, ctx.currency)
            return AnalysisReply("На «${selected.title}» ${period.label} потрачено $value.",
                AnalysisCard("Расходы", period.label.capitalizeFirst(), listOf(CardRow(selected.title, value))))
        }
        val begin = RuDates.iso(period.begin)
        val end = RuDates.iso(period.end)
        val total = expensesRepository.getExpensesMount(ctx.idPT, begin, end).first()
        val byCategory = expensesRepository.getCategoryExpensesCurrentMonth(ctx.idPT, begin, end).first()
        val byProduct = expensesRepository.getProductLisCategoryExpensesCurrentMonth(ctx.idPT, begin, end).first()
        if (total == 0.0 && byProduct.isEmpty() && byCategory.isEmpty()) return AnalysisReply("${period.label.capitalizeFirst()} расходов не было.", null)
        val productRows = if (q.product != null) byProduct.filter { it.title.equals(q.product, ignoreCase = true) } else byProduct
        val list = if (q.product == null && byCategory.isNotEmpty())
            byCategory.sortedByDescending { it.price }.take(8).map { CardRow(it.category?.ifBlank { null } ?: "Без категории", moneyLabel(it.price, ctx.currency)) }
        else productRows.sortedByDescending { it.price }.take(8).map { CardRow(it.title, moneyLabel(it.price, ctx.currency)) }
        val rows = mutableListOf(CardRow("Расходы", moneyLabel(total, ctx.currency)))
        if (q.product != null) {
            val productTotal = productRows.sumOf { it.price }
            rows.add(0, CardRow(q.product, moneyLabel(productTotal, ctx.currency)))
        }
        return AnalysisReply(
            if (q.product != null) "На «${q.product}» ${period.label} потрачено ${moneyLabel(productRows.sumOf { it.price }, ctx.currency)}; все расходы — ${moneyLabel(total, ctx.currency)}."
            else "Расходы ${period.label} — ${moneyLabel(total, ctx.currency)}.",
            AnalysisCard(
                title = "Расходы",
                subtitle = period.label.capitalizeFirst(),
                rows = rows,
                listTitle = if (list.isNotEmpty()) (if (q.product == null && byCategory.isNotEmpty()) "По категориям" else "По статьям") else null,
                list = list
            )
        )
    }

    // ---------- Финансы ----------

    private suspend fun finance(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply {
        val period = q.period
        val begin = RuDates.iso(period.begin)
        val end = RuDates.iso(period.end)
        val income = saleRepository.getIncomeMount(ctx.idPT, begin, end).first()
        val expenses = expensesRepository.getExpensesMount(ctx.idPT, begin, end).first()
        val ownNeed = writeOffRepository.getOwnNeedMonth(ctx.idPT, begin, end).first()
        val scrap = writeOffRepository.getScrapMonth(ctx.idPT, begin, end).first()
        val balance = financeRepository.getCurrentBalance(ctx.idPT).first()
        val profit = farmProfit(income, ownNeed, expenses, scrap)
        val rows = mutableListOf(
            CardRow("Выручка", moneyLabel(income, ctx.currency)),
            CardRow("Расходы", moneyLabel(expenses, ctx.currency)),
            CardRow(if (profit >= 0) "Прибыль" else "Убыток", moneyLabel(kotlin.math.abs(profit), ctx.currency))
        )
        if (ownNeed > 0) rows += CardRow("Собственные нужды", moneyLabel(ownNeed, ctx.currency))
        if (scrap > 0) rows += CardRow("Утилизация", moneyLabel(scrap, ctx.currency))
        rows += CardRow("Баланс за всё время", moneyLabel(balance, ctx.currency))
        val text = if (income == 0.0 && expenses == 0.0 && ownNeed == 0.0 && scrap == 0.0) "${period.label.capitalizeFirst()} движений денег не было. Баланс — ${moneyLabel(balance, ctx.currency)}."
        else "${period.label.capitalizeFirst()}: выручка ${moneyLabel(income, ctx.currency)}, расходы ${moneyLabel(expenses, ctx.currency)}, " +
                (if (profit >= 0) "прибыль " else "убыток ") + moneyLabel(kotlin.math.abs(profit), ctx.currency) + "."
        return AnalysisReply(text, AnalysisCard(title = "Финансы", subtitle = period.label.capitalizeFirst(), rows = rows))
    }

    // ---------- Склад ----------

    private fun balances(items: List<DomainTitleCountSuffix>, ctx: ProjectContext) =
        items.groupBy { it.title to it.suffix.checkedProjectUnit(ctx.settings) }
            .map { (key, movements) ->
                DomainTitleCountSuffix(key.first, movements.sumOf { it.count.checkedInProjectUnits(it.suffix, ctx.settings) }, key.second)
            }

    private suspend fun stock(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply {
        val selected = q.selectedProduct
        if (selected?.origin == ProductOrigin.SALE) return unavailable()
        val rows = mutableListOf<CardRow>()
        fun append(source: String, items: List<DomainTitleCountSuffix>) {
            balances(items, ctx).filter {
                (q.product == null || it.title == q.product) &&
                    (selected == null || it.suffix == selected.suffix.checkedProjectUnit(ctx.settings))
            }.sortedByDescending { it.count }.forEach {
                rows += CardRow("${it.title} · $source", quantityLabel(it.count, it.suffix))
            }
        }
        if (selected == null || selected.origin == ProductOrigin.ADD)
            append("продукция", warehouseRepository.getCurrentBalanceWarehouse(ctx.idPT).first())
        if (selected == null || selected.origin == ProductOrigin.EXPENSES)
            append("покупки", warehouseRepository.getCurrentExpensesWarehouse(ctx.idPT).first())

        val time = asOf()
        if (rows.isEmpty()) return AnalysisReply("На $time складских движений по запросу нет.", null)
        val message = if (rows.size == 1) "${rows.single().label}: ${rows.single().value}."
            else "Остатки на складе (показано ${minOf(12, rows.size)} из ${rows.size})."
        return AnalysisReply(message, AnalysisCard("Склад", "По записям на $time", rows.take(12)))
    }

    // ---------- Животные ----------

    private suspend fun animals(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply {
        val all = animalRepository.getAllAnimalWithGroups(ctx.idPT).first().filter { !it.isArchive }
        if (all.isEmpty()) return AnalysisReply("В хозяйстве пока нет животных.", null)
        val filtered = if (q.species != null) all.filter { AnimalSpecies.resolve(it.type) == q.species } else all
        if (filtered.isEmpty()) return AnalysisReply("Животных вида «${q.species?.commonName}» в хозяйстве нет.", null)
        val heads = filtered.sumOf { it.totalCount }
        val byType = filtered.groupBy { it.type }
            .map { (type, list) -> type to list.sumOf { it.totalCount } }
            .sortedByDescending { it.second }
            .map { (type, heads) -> CardRow(type, heads.assistantFormat() + " гол") }
        val headsLabel = "${heads.assistantFormat()} ${plural(heads.toLong(), "голова", "головы", "голов")}"
        val text = if (q.species != null) "${q.species.groupName}: $headsLabel (${filtered.size} ${plural(filtered.size.toLong(), "запись", "записи", "записей")})."
        else "Всего в хозяйстве $headsLabel, ${filtered.size} ${plural(filtered.size.toLong(), "животное и группа", "животных и группы", "животных и групп")}."
        return AnalysisReply(text, AnalysisCard(title = "Поголовье", subtitle = q.species?.groupName ?: "Все животные", rows = byType.take(12)))
    }

    // ---------- Сводка по продукту ----------

    private suspend fun summary(q: ParsedCommand.Analysis, ctx: ProjectContext): AnalysisReply {
        val product = requireNotNull(q.product)
        val selected = q.selectedProduct
        // Сводка сопоставляет продажи с собственной выработкой.
        if (selected != null && selected.origin != ProductOrigin.ADD) return unavailable()
        val period = q.period
        val begin = RuDates.iso(period.begin)
        val end = RuDates.iso(period.end)
        val produced = addRepository.getAnalysisAddRangeList(ctx.idPT, product, begin, end).first().inUnits(ctx, selected?.suffix)
        val sold = saleRepository.getAnalysisSaleRangeList(ctx.idPT, product, begin, end).first().inUnits(ctx, selected?.suffix)
        val stock = balances(warehouseRepository.getCurrentBalanceWarehouse(ctx.idPT).first(), ctx)
            .filter { it.title == product && (selected == null || it.suffix == selected.suffix.checkedProjectUnit(ctx.settings)) }
        suspend fun writeOffs(own: Boolean) = writeOffRepository
            .getAnalysisOwnNeedsScrapRangeList(ctx.idPT, product, own, begin, end).first().inUnits(ctx, selected?.suffix)
        val ownNeed = writeOffs(true)
        val scrap = writeOffs(false)
        val units = (produced + sold + ownNeed + scrap).map { it.suffix } + stock.map { it.suffix }
        if (units.distinct().size > 1) return unavailable()
        val suffix = units.firstOrNull() ?: Suffix.PIECES
        if (units.isEmpty()) {
            return AnalysisReply("${period.label.capitalizeFirst()} по «$product» нет ни производства, ни продаж.", null)
        }
        val producedTotal = produced.sumOf { it.count }
        val soldCount = sold.sumOf { it.count }
        val income = sold.sumOf { it.price }
        val rows = mutableListOf<CardRow>()
        rows += CardRow("Получено", quantityLabel(producedTotal, suffix))
        rows += CardRow("Продано", quantityLabel(soldCount, sold.firstOrNull()?.suffix ?: suffix))
        rows += CardRow("Выручка", moneyLabel(income, ctx.currency))
        if (soldCount > 0) rows += CardRow("Средняя цена", "${moneyLabel(income / soldCount, ctx.currency)} за ${Units.label(sold.first().suffix)}")
        if (producedTotal > 0) rows += CardRow("Продано от полученного", "${(soldCount / producedTotal * 100).assistantFormat()} %")
        if (stock.isNotEmpty()) rows += CardRow("Склад на ${asOf()}", quantityLabel(stock.sumOf { it.count }, suffix))
        if (ownNeed.isNotEmpty()) rows += CardRow("На собственные нужды", quantityLabel(ownNeed.sumOf { it.count }, ownNeed.first().suffix))
        if (scrap.isNotEmpty()) rows += CardRow("Утилизировано", quantityLabel(scrap.sumOf { it.count }, scrap.first().suffix))
        return AnalysisReply(
            "$product ${period.label}: получено ${quantityLabel(producedTotal, suffix)}, продано ${quantityLabel(soldCount, suffix)} на ${moneyLabel(income, ctx.currency)}.",
            AnalysisCard(title = product, subtitle = "Сводка ${period.label}", rows = rows)
        )
    }

}

private fun String.capitalizeFirst(): String = if (isEmpty()) this else substring(0, 1).uppercase() + substring(1)
