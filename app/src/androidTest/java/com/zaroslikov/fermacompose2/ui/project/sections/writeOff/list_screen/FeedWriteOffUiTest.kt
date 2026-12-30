package com.zaroslikov.fermacompose2.ui.project.sections.writeOff.list_screen

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.FeedRepositoryImpl
import com.zaroslikov.data.room.repository.WriteOffRepositoryImpl
import com.zaroslikov.data.room.table.animal.AnimalTable
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.DomainSettings
import com.zaroslikov.domain.models.table.DomainWriteOffTable
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedPortion
import com.zaroslikov.domain.repository.FeedStockReserved
import com.zaroslikov.domain.repository.WriteOffJournal
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.project.sections.add.list_screen.Page
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.BaseSectionScreen
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.StockEntryGuard
import com.zaroslikov.fermacompose2.ui.project.sections.baseComposable.StockReservationWarning
import com.zaroslikov.fermacompose2.utils.ResourceProviderImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class FeedWriteOffUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val reducer = WriteOffListReduce(ResourceProviderImpl(context))

    private fun showScrolledJournal(): SemanticsNodeInteraction {
        val entries = List(80) { index ->
            DomainWriteOffTable(id = index + 1L, title = "Овёс №${index + 1}", count = 1.0,
                countSuffix = Suffix.KILOGRAM, productOrigin = ProductOrigin.ADD, category = "На корм",
                day = 15, month = 12, year = 2026, status = true, note = "", idPT = 1)
        }
        val loaded = WriteOffListIntent.JournalLoaded(
            1, WriteOffJournal(entries, emptySet(), emptySet()), DomainSettings(), emptyList(),
            hasProducts = true, isArchive = false
        )
        var state by mutableStateOf(reducer.reducer(WriteOffListState(), loaded))
        fun dispatch(intent: WriteOffListIntent) { state = reducer.reducer(state, intent) }
        compose.setContent {
            FermaCompose2Theme {
                BaseSectionScreen(
                    page = Page.WRITE_OFF,
                    state = state,
                    onGroupModeClick = { dispatch(WriteOffListIntent.GroupClicked(it)) },
                    onSearchChanged = { dispatch(WriteOffListIntent.SearchChanged(it)) },
                    onAddProductClick = {}, onQrCodeIntent = {}, onTemplateIntent = {}
                ) { padding, list ->
                    WriteOffContainer(state, ::dispatch, Modifier.padding(padding), list)
                }
            }
        }
        val list = compose.onNode(hasScrollToIndexAction()).performScrollToIndex(40)
        list.performTouchInput { swipeUp(durationMillis = 500) }
        compose.waitForIdle()
        return list
    }

    @Test fun partialReturnRevealsSearchBeforeAnySectionHeading() {
        val list = showScrolledJournal()
        val title = compose.onNodeWithText("Списания")
        title.assertIsNotDisplayed()
        compose.mainClock.autoAdvance = false
        // Палец ещё на экране, панель раскрыта лишь частично и список не успел сдвинуться.
        val distance = with(compose.density) { 40.dp.toPx() }
        list.performTouchInput {
            down(center)
            moveBy(Offset(0f, distance))
        }
        try {
            compose.mainClock.advanceTimeBy(32)
            title.assertIsNotDisplayed()
            compose.onNode(hasSetTextAction()).assertIsDisplayed().assertIsNotFocused()
            compose.onNodeWithContentDescription("Закрыть поиск").assertDoesNotExist()
        } finally {
            list.performTouchInput { up() }
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun journalSearchCanReturnOnAnotherSwipeAfterClosingWithoutTyping() {
        val list = showScrolledJournal()
        val field = compose.onNode(hasSetTextAction())
        list.performTouchInput { swipeDown(durationMillis = 500) }
        field.assertIsDisplayed().assertIsNotFocused()
        compose.onNodeWithContentDescription("Закрыть поиск").assertDoesNotExist()
        field.performClick().assertIsFocused()
        compose.onNodeWithContentDescription("Закрыть поиск").performClick()
        field.assertDoesNotExist()
        list.performTouchInput { swipeDown(durationMillis = 500) }
        field.assertIsDisplayed().assertIsNotFocused()
        compose.onNodeWithContentDescription("Сгруппировать").performClick()
        compose.onNodeWithContentDescription("Показать списком").assertIsDisplayed()
        field.assertDoesNotExist()
    }

    @Test fun reservationWarningAllowsCorrectionBeforeSuccess() {
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        try {
            val guard = StockEntryGuard(scope)
            var saved = 0
            fun submit(amount: Int) = guard.save {
                if (amount > 2) throw FeedStockReserved("Овёс")
                saved = amount
            }
            compose.setContent { FermaCompose2Theme { StockReservationWarning(guard) } }
            compose.runOnIdle { submit(3) }
            compose.onNodeWithText("Овёс", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Исправить").performClick()
            compose.runOnIdle {
                assertNull(guard.warning)
                assertEquals(0, saved)
                submit(2)
            }
            compose.runOnIdle { assertEquals(2, saved) }
            compose.onNodeWithText("Исправить").assertDoesNotExist()
        } finally {
            scope.cancel()
        }
    }

    @Test fun feedFilterShowsOnlyClosedFeedAndProtectsBothOutcomes() {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val journal = try {
            runBlocking {
                val feed = FeedRepositoryImpl(db)
                val writeOff = WriteOffRepositoryImpl(db.writeOffDao())
                db.projectDao().insertProject(ProjectTable(id = 1, title = "Ферма", date = "", dateEnd = "",
                    mode = true, archive = false, imagePath = null, currentIcon = null))
                db.addDao().insert(AddTable(title = "Овёс", count = 12.0, day = 15, month = 12, year = 2026,
                    price = 0.0, countSuffix = Suffix.KILOGRAM, priceSuffix = Suffix.RUBLE, category = null,
                    animalId = null, note = "", idPT = 1))
                val animal = db.animalDao().insertAnimalTable(AnimalTable(name = "Марта", type = "Корова",
                    date = "2026-01-01", dateFactory = null, isGroup = false, sex = false, note = "",
                    archive = false, foodDay = 4.0, foodDaySuffix = Suffix.KILOGRAM_DAY, idPT = 1))
                val stock = feed.observe(1).first().stock.single()
                val batch = feed.prepare(1, "Рацион", listOf(FeedInput(stock.key, 10.0)), Suffix.RUBLE)
                feed.give(1, batch, listOf(FeedPortion(animal, 6.0)), "one")
                assertTrue(writeOff.observeJournal(1).first().items.isEmpty())
                feed.dispose(1, batch, 4.0)
                // A manual category with the same spelling must remain editable and outside the filter.
                writeOff.insertWriteOff(DomainWriteOffTable(title = "Овёс", count = 1.0,
                    countSuffix = Suffix.KILOGRAM, productOrigin = ProductOrigin.ADD, category = "На корм",
                    day = 15, month = 12, year = 2026, status = true, note = "Заметка", idPT = 1))
                writeOff.observeJournal(1).first()
            }
        } finally {
            db.close()
        }
        val served = journal.feedIds.single()
        val scrap = journal.feedDisposalIds.single()
        assertEquals(6.0, journal.items.single { it.id == served }.count, 1e-10)
        assertEquals(4.0, journal.items.single { it.id == scrap }.count, 1e-10)
        assertFalse(journal.items.single { it.id == scrap }.status)
        val loaded = WriteOffListIntent.JournalLoaded(1, journal, DomainSettings(), emptyList(),
            hasProducts = true, isArchive = false)
        var state by mutableStateOf(reducer.reducer(WriteOffListState(), loaded))
        fun dispatch(intent: WriteOffListIntent) { state = reducer.reducer(state, intent) }
        compose.setContent {
            FermaCompose2Theme {
                WriteOffContainer(state = state, onIntent = ::dispatch)
            }
        }
        val filter = hasText("На корм") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        compose.onNode(filter).performClick()
        compose.onNode(filter).assertIsSelected()
        compose.onAllNodesWithText("На корм", useUnmergedTree = true).assertCountEquals(2)
        compose.onNodeWithContentDescription("More").assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.ration_button_disposal)).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(served, state.mainList.items.single().id)
            assertEquals(1, state.mainList.brieflyItems.single().rowCount)
            dispatch(WriteOffListIntent.LoadDataForDetailNomenclatura("Овёс"))
            assertEquals(served, state.detailNomenclatura.productItems.single().id)
            dispatch(WriteOffListIntent.LoadDataForDetailNomenclatura(null))
            dispatch(WriteOffListIntent.SearchChanged("овёс"))
            dispatch(loaded)
            assertEquals(served, state.searchState.searchResults.single().id)
            dispatch(WriteOffListIntent.SearchChanged(""))
        }
        compose.onNodeWithText("Все списания").performClick()
        compose.runOnIdle {
            assertEquals(3, state.mainList.items.size)
            for (id in listOf(served, scrap)) {
                dispatch(WriteOffListIntent.OpenBottomSheetDelete(id))
                assertFalse(state.bottomSheetState.isOpenProductDelete)
            }
            val manual = journal.items.single { !journal.isFeedLinked(it.id) }
            dispatch(WriteOffListIntent.OpenBottomSheetDelete(manual.id))
            assertTrue(state.bottomSheetState.isOpenProductDelete)
        }
    }
}
