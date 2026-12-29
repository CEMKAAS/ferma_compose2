package com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen

import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainRecycling
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingItem
import com.zaroslikov.fermacompose2.ui.project.sections.recycling.RecyclingProductItem
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.WriteOffListState
import com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen.withBatchDetail as withRawBatch
import org.junit.Assert.*
import org.junit.Test

class LinkedRecyclingTest {
    private val batch = DomainRecycling(id = 10, day = 12, month = 6, year = 2026, idPT = 1)
    private val output = DomainRecyclingProduct(
        id = 12, recyclingId = 10, title = "Творог", count = 2.0, countSuffix = Suffix.KILOGRAM,
        addId = 30, isCompleted = true, idPT = 1, unitPrice = 330.0
    )
    private fun item(product: DomainRecyclingProduct) =
        RecyclingItem(batch, listOf(RecyclingProductItem(product, null, 1f)), emptyList())

    @Test
    fun receivedProductStaysLinkedUntilDismissEvenWhenBatchDisappears() {
        val source = item(output)
        val sheets = BottomSheetState(isOpenGroup = true, isOpenDetail = true, isOpenEntry = true)
        val opened = AddListState(bottomSheetState = sheets)
            .withBatchDetail(batch.id, output.id, source)
        val removed = opened.copy(recyclingItems = emptyList())
        assertEquals(batch.id, removed.linkedBatchId)
        assertFalse(removed.bottomSheetState.isOpenDetail)
        assertFalse(removed.bottomSheetState.isOpenGroup)
        assertFalse(removed.bottomSheetState.isOpenEntry)
        assertNull(removed.withBatchDetail(null).linkedBatchId)
    }

    @Test
    fun disposingIngredientsDoesNotDismissReceiptSummary() {
        val opened = WriteOffListState(recyclingItems = listOf(item(output))).withRawBatch(batch.id)
        val disposed = opened.copy(recyclingItems = emptyList())
        assertEquals(batch.id, disposed.linkedBatchId)
        assertNull(disposed.withRawBatch(null).linkedBatchId)
    }

    @Test
    fun legacyProductAndIngredientStillOpenOriginalSheets() {
        val items = listOf(item(output.copy(unitPrice = null)))
        val add = AddListState(recyclingItems = items).withBatchDetail(batch.id, output.id)
        val raw = WriteOffListState(recyclingItems = items).withRawBatch(batch.id)
        assertNull(add.linkedBatchId)
        assertEquals(output.id, add.recyclingDetailProductId)
        assertEquals(batch.id, add.recyclingDetailId)
        assertNull(raw.linkedBatchId)
        assertEquals(batch.id, raw.recyclingDetailId)
    }
}
