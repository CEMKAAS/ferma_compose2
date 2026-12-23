package com.zaroslikov.domain.operations

import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class FarmOperationTest {
    private val date = LocalDate.of(2026, 12, 18)
    private val scope = FarmScope(3, Suffix.RUBLE)
    private val sale = FarmChange.Sale("Молоко", 2.toBigDecimal(), Suffix.LITERS, date,
        15.toBigDecimal(), 30.toBigDecimal(), ProductOrigin.ADD)
    private val operation = FarmOperation("op", "chat", scope, sale, "snapshot", 100)

    @Test fun canonicalFormIgnoresDecimalScaleButBindsTheConfirmation() {
        val hash = operation.payloadHash()
        assertEquals(64, hash.length)
        assertEquals(hash, operation.copy(change = sale.copy(count = "2.00".toBigDecimal())).payloadHash())
        listOf(
            operation.copy(operationId = "op2"), operation.copy(sessionId = "chat2"),
            operation.copy(scope = scope.copy(projectId = 4)), operation.copy(scope = scope.copy(currency = Suffix.TENGE)),
            operation.copy(snapshot = "snapshot2"), operation.copy(startedAtMs = 101),
            operation.copy(change = sale.copy(perUnit = true)), operation.copy(change = sale.copy(buyer = "null")),
            operation.copy(change = sale.copy(origin = ProductOrigin.EXPENSES)),
            operation.copy(change = sale.copy(date = date.minusDays(1))),
            operation.copy(change = FarmChange.Undo("other"))
        ).forEach { assertNotEquals(hash, it.payloadHash()) }
        assertNotEquals(
            operation.copy(change = sale.copy(buyer = "А|Б", note = "В")).payloadHash(),
            operation.copy(change = sale.copy(buyer = "А", note = "Б|В")).payloadHash()
        )
    }

    @Test fun noteHashBindsOriginalFieldsAndDomainChecksProjectAndDate() {
        val before = DomainNoteTable(7, "Plan", "Water", "17.12.2026", scope.projectId)
        val edit = FarmChange.NoteEdit(before, "Plan", "Check water", date)
        validateFarmChange(scope, edit, date)
        validateFarmChange(scope, FarmChange.NoteAdd("Plan", "", date), date)
        val changed = before.copy(note = "Something else")
        fun hash(change: FarmChange) = operation.copy(change = change).payloadHash()
        assertNotEquals(hash(edit), hash(edit.copy(before = changed)))
        assertNotEquals(hash(edit), hash(edit.copy(title = "Other")))
        assertNotEquals(hash(FarmChange.NoteDelete(before)), hash(FarmChange.NoteDelete(changed)))
        assertNotEquals(hash(FarmChange.Undo("id", before)), hash(FarmChange.Undo("id", changed)))
        listOf(
            edit.copy(note = before.note), edit.copy(date = date.minusDays(1)), edit.copy(title = " "),
            edit.copy(note = "x".repeat(4097)), FarmChange.NoteDelete(before.copy(idPT = 4)),
            FarmChange.NoteAdd("Plan", " untrimmed", date), FarmChange.Undo("id", before.copy(id = 0))
        ).forEach { change ->
            assertThrows(IllegalArgumentException::class.java) { validateFarmChange(scope, change, date) }
        }
    }

    @Test fun validatesDirectDomainInputWithoutRecognizer() {
        validateFarmChange(scope, sale, date)
        validateFarmChange(scope, sale.copy(perUnit = true), date)
        listOf(
            sale.copy(price = "15.0001".toBigDecimal()), sale.copy(total = 31.toBigDecimal(), perUnit = true),
            sale.copy(title = " "), sale.copy(note = "\u0000"), sale.copy(date = date.plusDays(1)),
            sale.copy(suffix = Suffix.NO), FarmChange.Undo(" ")
        ).forEach { change ->
            assertThrows(IllegalArgumentException::class.java) { validateFarmChange(scope, change, date) }
        }
        listOf(scope.copy(projectId = 0), scope.copy(currency = Suffix.NO)).forEach {
            assertThrows(IllegalArgumentException::class.java) { validateFarmChange(it, sale, date) }
        }
        assertThrows(IllegalArgumentException::class.java) { operation.copy(change = FarmChange.Undo("op")).payloadHash() }
    }
}
