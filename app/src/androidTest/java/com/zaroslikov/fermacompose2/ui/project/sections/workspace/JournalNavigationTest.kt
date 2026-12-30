package com.zaroslikov.fermacompose2.ui.project.sections.workspace

import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.domain.models.enums.TemplateType
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.QrPayload
import com.zaroslikov.fermacompose2.utils.IncubatorChicksManager
import com.zaroslikov.fermacompose2.utils.QrNavigationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JournalNavigationTest {
    @Test
    fun qrOpensTheMatchingSectionAfterTabReordering() {
        val destinations = mapOf(
            TemplateType.WRITE_OFF to Page.WRITE_OFF,
            TemplateType.SALE to Page.SALE,
            TemplateType.ADD to Page.ADD,
            TemplateType.EXPENSES to Page.EXPENSES
        )
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            destinations.forEach { (type, page) ->
                val qr = QrNavigationManager()
                qr.put(QrPayload(type, isMultiProjectTemplate = false, deviceId = null, itemId = 1, idPT = 1))
                val workspace = SectionWorkspaceViewModel(qr, IncubatorChicksManager())
                assertEquals(page, Page.entries[checkNotNull(workspace.pageRequest)])
                workspace.onPageRequestHandled()
                assertNull(workspace.pageRequest)
            }
        }
    }
}
