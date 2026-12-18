package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.tools.RecordArgs.Find
import com.zaroslikov.assistant.tools.RecordArgs.Group
import com.zaroslikov.assistant.util.moneyLabel
import com.zaroslikov.crm.domain.model.CrmInteractionType
import com.zaroslikov.crm.domain.model.DomainCrmClient
import com.zaroslikov.crm.domain.model.DomainCrmInteraction
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.DomainSaleTable
import com.zaroslikov.domain.models.dto.add.DomainAddItemDto2
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import java.lang.reflect.Proxy
import java.time.LocalDate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RecordReaderTest {
    private val ctx = ProjectContext(5, "Хозяйство", Suffix.RUBLE, NluContext(today = LocalDate.of(2026, 12, 18)))
    private val client = DomainCrmClient(4, 5, "Новый", "Старый", createdDate = "2026-01-01")
    private val sale = DomainSaleTable(12, "Молоко", 2.0, Suffix.LITERS, 30.0, 60.0,
        productOrigin = ProductOrigin.EXPENSES, day = 15, month = 12, year = 2026,
        category = null, buyer = " Старый ", note = "", idPT = 5)
    private val responses = mutableMapOf<String, Any>()

    private inline fun <reified T> repo(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            assertEquals(5L, args[0])
            when (method.name) {
                "getBuyerSales" -> assertEquals("Старый", args[1])
                "getForActiveClient" -> {
                    assertEquals(4L, args[1])
                    assertEquals(4, args[2])
                }
            }
            responses.getValue(method.name)
        } as T

    private val reader = RecordReader(repo(), repo(), repo(), repo(), repo(), repo(), repo(), repo())

    @Test fun activeClientLookupRejectsPartialAmbiguousArchivedAndForeignMatches() = runBlocking {
        responses["getClients"] = flowOf(listOf(client, client.copy(id = 9, name = "НОВЫЙ"),
            client.copy(id = 10, idPT = 6), client.copy(id = 11, isArchived = true)))
        assertNull(reader.client(5, "Нов"))
        assertNull(reader.client(5, "новый"))
        assertNull(reader.client(5, "№10"))
        assertNull(reader.client(5, "№11"))
        assertEquals(client, reader.client(5, "№4"))
        val result = reader.read(Find(Group.CLIENTS, "нов"), ctx)
        assertTrue(result.text.contains("2 из 2"))
        assertFalse(result.text.contains("№11"))
        assertNull(reader.read(Find(Group.CLIENT, "Новый"), ctx).analysis)
    }

    @Test fun renamedClientUsesImmutableSalesKeyAndOnlyRecentInteractions() = runBlocking {
        responses["getClients"] = flowOf(listOf(client))
        responses["getBuyerSales"] = flowOf(listOf(sale, sale.copy(priceAll = null),
            sale.copy(idPT = 6), sale.copy(buyer = "Новый")))
        responses["getForActiveClient"] = (1..4).map {
            DomainCrmInteraction(it.toLong(), 4, CrmInteractionType.NOTE, "2026-12-10", "Звонок $it")
        }
        val card = reader.read(Find(Group.CLIENT, "новый"), ctx).analysis!!
        assertEquals("2", card.rows.first().value)
        assertEquals(moneyLabel(90.0, ctx.currency), card.rows[1].value)
        assertEquals(3, card.list.size)
        assertEquals("Звонок 3", card.list.last().value)
    }

    @Test fun notesSearchIsBoundedAndNumberIsProjectScoped() = runBlocking {
        val notes = (1L..11L).map { DomainNoteTable(it, "Поле $it", "Покос травы", "17.12.2026", 5) }
        responses["getAllNote"] = flowOf(notes + notes.first().copy(id = 12, idPT = 6))
        val answer = reader.read(Find(Group.NOTES, "ПОКОС"), ctx)
        assertTrue(answer.text.contains("10 из 11"))
        assertFalse(answer.text.contains("№11"))
        assertTrue(reader.read(Find(Group.NOTE, "11"), ctx).text.contains("Поле 11"))
        assertNull(reader.note(5, 12))
        responses["getAllNote"] = flowOf(notes + notes.first())
        assertNull(reader.note(5, 1))
    }

    @Test fun combinedRecordsAreDateOrderedFilteredAndKeepOriginAndRecycling() = runBlocking {
        responses["getAllSaleItems"] = flowOf(listOf(sale, sale.copy(title = "Сыр"), sale.copy(idPT = 6)))
        responses["getAllItems"] = flowOf(listOf(DomainAddItemDto2(2, "Молоко", 500.0, Suffix.MILLILITRES, 18, 12, 2026)))
        responses["getAllExpensesItems"] = flowOf(listOf(DomainExpensesTable(3, "Молоко", 5.0, Suffix.LITERS,
            16, 12, 2026, price = 100.0, category = null, idPT = 5)))
        responses["getAllWriteOffItems"] = flowOf(listOf(DomainWriteOffTable(4, "Молоко", 1.0, Suffix.LITERS,
            productOrigin = ProductOrigin.ADD, day = 17, month = 12, year = 2026,
            status = false, note = "", idPT = 5, recyclingId = 99)))
        val text = reader.read(Find(Group.MOVEMENTS, "молок"), ctx).text
        assertTrue(text.contains("4 из 4"))
        assertTrue(text.contains("500 мл"))
        assertTrue(text.contains("В переработку · продукция"))
        assertTrue(text.contains("Продажа · покупки"))
        assertFalse(text.contains("Утилизация"))
        assertFalse(text.contains("Сыр"))
        assertTrue(text.indexOf("18.12") < text.indexOf("17.12"))
        assertTrue(text.indexOf("17.12") < text.indexOf("16.12"))
        assertTrue(text.indexOf("16.12") < text.indexOf("15.12"))
        listOf(Group.PRODUCTION, Group.SALES, Group.EXPENSES, Group.WRITE_OFF).forEach {
            assertTrue(reader.read(Find(it, "Молоко"), ctx).text.contains("1 из 1"))
        }
    }

    @Test fun readErrorsAreNotEmptyLists() = runBlocking {
        responses["getAllNote"] = flow<Any> { error("Ошибка чтения") }
        val result = runCatching { reader.read(Find(Group.NOTES), ctx) }
        assertEquals("Ошибка чтения", result.exceptionOrNull()?.message)
    }
}
