package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.model.AnalysisCard
import com.zaroslikov.assistant.model.CardRow
import com.zaroslikov.assistant.tools.RecordArgs
import com.zaroslikov.assistant.tools.RecordArgs.Group
import com.zaroslikov.assistant.tools.RecordCommands
import com.zaroslikov.assistant.util.moneyLabel
import com.zaroslikov.assistant.util.quantityLabel
import com.zaroslikov.crm.domain.model.CrmInteractionType
import com.zaroslikov.crm.domain.model.DomainCrmClient
import com.zaroslikov.crm.domain.repository.CrmClientRepository
import com.zaroslikov.crm.domain.repository.CrmOperationRepository
import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.dto.BaseProductSection
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto2
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.AddRepository
import com.zaroslikov.domain.repository.ExpensesRepository
import com.zaroslikov.domain.repository.NoteRepository
import com.zaroslikov.domain.repository.SaleRepository
import com.zaroslikov.domain.repository.WriteOffRepository
import com.zaroslikov.domain.repository.crm.CrmSalesRepository
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/** Чтение существующих записей. Синхронизация CRM и завершение переработки здесь не запускаются. */
class RecordReader @Inject constructor(
    private val notes: NoteRepository,
    private val clients: CrmClientRepository,
    private val crmSales: CrmSalesRepository,
    private val crmOperations: CrmOperationRepository,
    private val production: AddRepository,
    private val sales: SaleRepository,
    private val expenses: ExpensesRepository,
    private val writeOffs: WriteOffRepository
) {
    private suspend fun active(idPT: Long) = clients.getClients(idPT).first()
        .filter { it.idPT == idPT && !it.isArchived && it.id > 0 }

    internal suspend fun client(idPT: Long, query: String): DomainCrmClient? {
        if (query.startsWith("№")) {
            val number = query.drop(1).trim().toLongOrNull() ?: return null
            return active(idPT).singleOrNull { it.id == number }
        }
        if (query.isBlank()) return null
        return active(idPT).singleOrNull { it.name.trim().equals(query, ignoreCase = true) }
    }

    private suspend fun projectNotes(idPT: Long) =
        notes.getAllNote(idPT).first().filter { it.idPT == idPT && it.id > 0 }

    internal suspend fun note(idPT: Long, number: Long): DomainNoteTable? =
        projectNotes(idPT).singleOrNull { it.id == number }

    suspend fun read(args: RecordArgs.Find, ctx: ProjectContext): AssistantReply {
        require(RecordCommands.accepts(RecordCommands.command(args)))
        val query = args.query
        return when (args.group) {
            Group.NOTES -> {
                val matches = projectNotes(ctx.idPT).filter {
                    it.title.contains(query, true) || it.note.contains(query, true)
                }
                listing("Заметки", matches) { "№${it.id} · ${it.date.short(16)} · ${it.title.short()}\n${it.note.short()}" }
            }
            Group.NOTE -> {
                val item = note(ctx.idPT, query.toLong()) ?: return AssistantReply("В проекте нет такой заметки.")
                AssistantReply("Заметка №${item.id} · ${item.date.short(16)}\n${item.title.short(100)}\n${item.note.short(1000)}")
            }
            Group.CLIENTS -> {
                val matches = active(ctx.idPT).filter { it.name.contains(query, true) || it.salesKey.contains(query, true) }
                listing("Клиенты CRM", matches) { "№${it.id} · ${it.name.short()}" }
            }
            Group.CLIENT -> clientDetails(ctx, query)
            else -> movements(ctx, args)
        }
    }

    private suspend fun clientDetails(ctx: ProjectContext, query: String): AssistantReply {
        val item = client(ctx.idPT, query)
            ?: return AssistantReply("Не удалось выбрать одного клиента. Посмотрите список клиентов и укажите номер, например «Клиент №5».")
        val purchases = crmSales.getBuyerSales(ctx.idPT, item.salesKey).first()
            .filter { it.idPT == ctx.idPT && it.buyer?.trim(' ') == item.salesKey }
        val events = crmOperations.getForActiveClient(ctx.idPT, item.id, HISTORY_LIMIT + 1)
        check(events.all { it.clientId == item.id })
        val total = moneyLabel(purchases.sumOf { it.priceAll ?: it.price }, ctx.currency)
        val rows = mutableListOf(CardRow("Продаж", purchases.size.toString()), CardRow("Выручка", total))
        purchases.take(HISTORY_LIMIT).forEach {
            rows += CardRow("${LocalDate.of(it.year, it.month, it.day).format(DATE)} · ${it.title.short(50)}",
                "${quantityLabel(it.count, it.countSuffix)} · ${moneyLabel(it.priceAll ?: it.price, ctx.currency)}")
        }
        val history = events.take(HISTORY_LIMIT).map {
            val type = when (it.type) {
                CrmInteractionType.CALL -> "Звонок"
                CrmInteractionType.MEETING -> "Встреча"
                CrmInteractionType.MESSAGE -> "Сообщение"
                CrmInteractionType.NOTE -> "Заметка"
            }
            CardRow("${it.date.short(16)} · $type", it.note.short())
        }
        val description = if (history.isEmpty()) "Взаимодействий нет. Показано до $HISTORY_LIMIT последних продаж."
            else "Продажи и взаимодействия за всё время. Для каждого списка показано до $HISTORY_LIMIT последних записей."
        return AssistantReply(description,
            analysis = AnalysisCard("№${item.id} · ${item.name.short()}", "Покупатель · ${item.salesKey.short()}", rows,
                "Взаимодействия", history))
    }

    private data class Entry(
        val date: LocalDate, val id: Long, val kind: String, val item: BaseProductSection
    )

    private suspend fun movements(ctx: ProjectContext, args: RecordArgs.Find): AssistantReply {
        val entries = mutableListOf<Entry>()
        fun wants(group: Group) = args.group == Group.MOVEMENTS || args.group == group
        fun collect(item: BaseProductSection, id: Long, year: Int, month: Int, day: Int, kind: String) {
            if (item.title.contains(args.query, ignoreCase = true)) {
                entries += Entry(LocalDate.of(year, month, day), id, kind, item)
            }
        }
        val id = ctx.idPT
        if (wants(Group.PRODUCTION)) production.getAllItems(id).first().forEach {
            collect(it, it.id, it.year, it.month, it.day, "Продукция")
        }
        if (wants(Group.SALES)) sales.getAllSaleItems(id).first().filter { it.idPT == id }.forEach {
            collect(it, it.id, it.year, it.month, it.day, "Продажа · ${(it.productOrigin ?: ProductOrigin.SALE).label()}")
        }
        if (wants(Group.EXPENSES)) expenses.getAllExpensesItems(id).first().filter { it.idPT == id }.forEach {
            collect(it, it.id, it.year, it.month, it.day, if (it.isFood) "Расход · корм" else "Расход")
        }
        if (wants(Group.WRITE_OFF)) writeOffs.getAllWriteOffItems(id).first().filter { it.idPT == id }.forEach {
            val kind = when {
                it.recyclingId != null -> "В переработку"
                it.status -> "Собственные нужды"
                else -> "Утилизация"
            }
            collect(it, it.id, it.year, it.month, it.day, "$kind · ${it.productOrigin.label()}")
        }
        entries.sortWith(compareByDescending<Entry> { it.date }.thenByDescending { it.id })
        return listing("Последние записи", entries) { entry ->
            val item = entry.item
            val amount = (item.priceAll ?: item.price)?.takeUnless { item is DomainAddItemDto2 }
            val price = amount?.let { " · ${moneyLabel(it, ctx.currency)}" }.orEmpty()
            "${entry.date.format(DATE)} · ${entry.kind} №${entry.id}\n${item.title.short()} · ${quantityLabel(item.count, item.countSuffix)}$price"
        }
    }

    private fun ProductOrigin?.label() = when (this) {
        ProductOrigin.ADD -> "продукция"
        ProductOrigin.EXPENSES -> "покупки"
        ProductOrigin.SALE -> "из продаж"
        null -> "источник не указан"
    }

    private fun String.short(limit: Int = 100) = if (length > limit) take(limit) + "…" else this

    private fun <T> listing(title: String, matches: List<T>, line: (T) -> String): AssistantReply {
        if (matches.isEmpty()) return AssistantReply("$title. По запросу ничего не найдено.")
        val shown = matches.take(LIST_LIMIT)
        return AssistantReply("$title · показано ${shown.size} из ${matches.size}\n" + shown.joinToString("\n", transform = line))
    }

    private companion object {
        const val LIST_LIMIT = 10
        const val HISTORY_LIMIT = 3
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    }
}
