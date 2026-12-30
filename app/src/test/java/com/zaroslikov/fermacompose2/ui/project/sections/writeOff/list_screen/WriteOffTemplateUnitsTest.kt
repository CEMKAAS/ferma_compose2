package com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen

import com.zaroslikov.domain.models.dto.shared.DomainTitleSuffixCategory
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.list.suffixVolumeList
import com.zaroslikov.domain.models.list.suffixWeightList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WriteOffTemplateUnitsTest {
    private val catalog = WriteOffPickList(
        titles = listOf(
            DomainTitleSuffixCategory("Молоко", Suffix.LITERS, ProductOrigin.ADD),
            DomainTitleSuffixCategory("Молоко", Suffix.MILLILITRES, ProductOrigin.ADD),
            DomainTitleSuffixCategory("Молоко", Suffix.KILOGRAM, ProductOrigin.EXPENSES),
            DomainTitleSuffixCategory("Сено", Suffix.TONS, ProductOrigin.EXPENSES),
            DomainTitleSuffixCategory("Яйцо", Suffix.PIECES, ProductOrigin.ADD)
        )
    )

    @Test fun fixedUnitTakesPriorityOverCurrentCatalog() {
        assertEquals(suffixWeightList, catalog.templateUnits("Молоко", ProductOrigin.ADD, Suffix.GRAM))
    }

    @Test fun requestedUnitUsesMatchingProductAndOrigin() {
        assertEquals(suffixVolumeList, catalog.templateUnits("Молоко", ProductOrigin.ADD, null))
        assertEquals(suffixWeightList, catalog.templateUnits("Молоко", ProductOrigin.EXPENSES, null))
        assertEquals(suffixWeightList, catalog.templateUnits("Сено", ProductOrigin.EXPENSES, null))
    }

    @Test fun missingOriginKeepsAllMatchingDimensionsWithoutDuplicates() {
        assertEquals(suffixVolumeList + suffixWeightList, catalog.templateUnits("Молоко", null, null))
    }

    @Test fun unknownDimensionAllowsWeightAndVolumeInsteadOfOnlyPieces() {
        for (title in listOf("Сено", "Удалённый товар", null)) {
            val units = catalog.templateUnits(title, ProductOrigin.ADD, null)
            assertTrue(units.containsAll(suffixVolumeList + suffixWeightList + Suffix.PIECES))
            assertEquals(units.distinct(), units)
        }
    }
}
