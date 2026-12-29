package com.zaroslikov.domain.models.table

import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class RecyclingBackupTest {
    @Test
    fun legacyBackupsKeepAutomaticReceiptAndNoHistory() {
        val batch = Json.decodeFromString<DomainRecycling>(
            """{"id":11,"day":12,"month":2,"year":2024,"idPT":7}"""
        )
        val output = Json.decodeFromString<DomainRecyclingProduct>(
            """{"id":3,"recyclingId":11,"title":"Сыр","count":1.5,"countSuffix":"KILOGRAM","idPT":7}"""
        )
        assertNull(batch.interruptedAt)
        assertNull(batch.interruption)
        assertFalse(output.manualReceipt)
        assertFalse(output.useRelativeTime)
        assertNull(output.unitPrice)
        assertEquals(batch.id, output.recyclingId)
    }

    @Test
    fun incompleteHistoryIsRejectedBeforeImportStarts() {
        val incomplete = listOf(
            """"interruptedAt":"2024-02-13T10:00"""",
            """"interruption":{"products":[],"ingredients":[]}"""
        )
        for (field in incomplete) {
            val json = """{"day":12,"month":2,"year":2024,"idPT":7,$field}"""
            assertThrows(IllegalArgumentException::class.java) {
                Json.decodeFromString<DomainRecycling>(json)
            }
        }
    }

    @Test
    fun invalidInterruptionDateIsRejectedEvenWithSnapshot() {
        val json = """{
            "day":12,"month":2,"year":2024,"idPT":7,
            "interruptedAt":"2024-02-30T10:00",
            "interruption":{"products":[],"ingredients":[]}
        }"""
        assertThrows(IllegalArgumentException::class.java) {
            Json.decodeFromString<DomainRecycling>(json)
        }
    }

    @Test
    fun interruptedBatchRoundTripsIncludingPricesAndManualReceipt() {
        val output = DomainRecyclingProduct(
            title = "Творог", count = 0.0, countSuffix = Suffix.GRAM, idPT = 7,
            manualReceipt = true, unitPrice = 0.36, useRelativeTime = true
        )
        val batch = DomainRecycling(
            day = 12, month = 2, year = 2024, idPT = 7,
            interruptedAt = "2024-02-13T10:00", interruption = RecyclingInterruption(listOf(output), emptyList())
        )
        val json = Json.encodeToString(DomainRecycling.serializer(), batch)
        assertEquals(batch, Json.decodeFromString<DomainRecycling>(json))
    }
}
