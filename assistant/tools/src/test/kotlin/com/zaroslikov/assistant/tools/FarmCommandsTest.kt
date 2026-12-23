package com.zaroslikov.assistant.tools

import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Origin
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class FarmCommandsTest {
    private val sale = SaleArgs(title = "Яйца", count = 10.0, suffix = Suffix.PIECES, pricePerUnit = 12.0,
        date = LocalDate.of(2026, 12, 17), titleResolved = true, productOrigin = ProductOrigin.ADD)

    @Test fun saleContractV1() {
        val c = FarmCommands.command(sale)
        assertEquals("farm.sale.add", c.name)
        assertEquals(1, c.version)
        assertEquals(Access.WRITE, c.access)
        assertTrue(c.required.containsAll(setOf("title", "count", "unit", "date", "price")))
        assertTrue(c.missing.isEmpty())
        assertTrue(FarmCommands.accepts(c.copy(origins = mapOf("title" to Origin.EXPLICIT))))
        assertFalse(FarmCommands.accepts(c.copy(version = 0)))
        assertFalse(FarmCommands.accepts(c.copy(name = "unknown")))
        assertFalse(FarmCommands.accepts(c.copy(arguments = sale.copy(count = null))))
        assertFalse(FarmCommands.accepts(c.copy(required = emptySet())))
    }

    @Test fun incompleteAndAmbiguousAreDistinct() {
        val c = FarmCommands.command(sale.copy(count = null, buyerChoices = listOf("Иван", "Иван П."),
            productChoices = listOf(ProductRef("Яйца", Suffix.PIECES), ProductRef("Яйца", Suffix.PIECES, true))))
        assertEquals(setOf("buyer", "origin"), c.ambiguous)
        assertTrue(c.missing.containsAll(setOf("count", "buyer", "origin")))
        assertTrue(FarmCommands.accepts(c))
    }
}
