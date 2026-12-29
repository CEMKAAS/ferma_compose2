package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.matcher.RootMatchers
import androidx.test.espresso.matcher.ViewMatchers
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.*
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.ferma.ExpensesTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.table.*
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedKey
import com.zaroslikov.desing.theme.FermaCompose2Theme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.*
import org.junit.Assert.*
import java.io.File

class RecyclingFlowUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val repo = RecyclingRepositoryImpl(db.recyclingDao())
    private val settings = SettingsRepositoryImpl(db.settingsDao())
    private val vm = RecyclingViewModel(
        SavedStateHandle(mapOf("itemId" to 1L)), repo, ProjectRepositoryImpl(db.projectDao()),
        WarehouseRepositoryImpl(db.warehouseDao()), ExpensesRepositoryImpl(db.expensesDao()), settings
    )

    @Before fun init() = runBlocking {
        db.projectDao().insertProject(ProjectTable(id = 1, title = "Ферма", date = "", dateEnd = "", mode = true,
            archive = false, imagePath = null, currentIcon = null))
        settings.insertSettings(DomainSettings(idPT = 1))
        db.addDao().insert(AddTable(title = "Молоко", count = 18.0, countSuffix = Suffix.LITERS, price = 60.0,
            priceSuffix = Suffix.RUBLE, day = 12, month = 11, year = 2024, idPT = 1,
            category = null, animalId = null, note = ""))
    }

    @After fun close() {
        compose.runOnIdle { vm.viewModelScope.cancel() }
        db.close()
    }

    private fun open() {
        compose.setContent {
            FermaCompose2Theme { Box(Modifier.safeDrawingPadding()) { RecyclingScreen(viewModel = vm) } }
        }
    }

    private fun waitFor(text: String) {
        compose.waitUntil(12_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun click(text: String) {
        waitFor(text)
        compose.onNodeWithText(text).reveal().assertIsEnabled().assertIsDisplayed().performClick()
    }

    private fun input(label: String, text: String) {
        compose.onNodeWithContentDescription(label).performScrollTo().performTextReplacement(text)
    }

    private fun capture(name: String, withPopup: Boolean = false) {
        if (InstrumentationRegistry.getArguments().getString("recyclingScreens") != "true") return
        val directory = File(context.filesDir, "screens").apply { mkdirs() }
        compose.waitForIdle()
        if (!withPopup) onView(ViewMatchers.isRoot()).inRoot(RootMatchers.isDialog()).perform(closeSoftKeyboard())
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val bitmap = if (withPopup) {
            // Список единиц и форма находятся в разных окнах.
            checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        } else compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(directory, "$name.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }

    @Test fun plannedQuantityIsReplacedByActualStockOnlyAfterReceipt() {
        open()
        click("История переработки")
        click("Прерванные")
        compose.onNodeWithContentDescription("Назад").performClick()
        click("Добавить переработку")
        waitFor("Новая переработка")
        compose.revealStockRow("Молоко")
        click("Молоко")
        click("Далее")
        input("Количество сырья · Молоко", "6")
        click("Далее")
        input("Название", "Творог")
        click("Будет готово позже")
        input("Часы", "8")
        click("Далее")
        click("Далее")
        click("Сохранить")
        waitFor("Открыть партию")
        capture("created")
        click("Открыть партию")
        waitFor("Количество не указано")
        capture("details")
        click("Готово сейчас")
        compose.onNodeWithText("На склад").assertIsNotEnabled()
        capture("receipt")
        input("Количество · Творог", "0,95")
        click("Выбрать")
        compose.onNode(isPopup() and hasAnyDescendant(hasText("Килограммы"))).assertExists()
        capture("units", withPopup = true)
        compose.onNodeWithText("Миллиметры").performScrollTo().assertIsDisplayed()
        click("Килограммы")
        compose.onNode(isPopup()).assertDoesNotExist()
        click("кг")
        compose.onNodeWithText("Килограммы").assertIsSelected().assertIsDisplayed()
        capture("units-selected", withPopup = true)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNode(isPopup()).assertDoesNotExist()
        compose.onNode(hasText("Единица") and hasText("кг")).reveal().assertIsDisplayed()
        compose.onNodeWithText("На склад").assertIsDisplayed().assertIsEnabled()
        capture("receipt-filled")
        click("На склад")
        waitFor("Партия завершена. Продукция появилась на складе.")
        capture("received")
        click("К истории")
        waitFor("История переработки")
        compose.onNodeWithText("Завершённые").assertIsSelected()
        compose.onNodeWithText("Творог").assertExists()
        runBlocking {
            val result = repo.getRecyclingList(1).first().single()
            assertEquals(6.0, result.ingredients.single().count, 0.0001)
            assertEquals(360.0, result.ingredients.single().priceAll!!, 0.0001)
            assertEquals(0.95, result.products.single().count, 0.0001)
            assertEquals(0.95, repo.getRecyclingSources(1).first().single { it.title == "Творог" }.count, 0.0001)
        }
    }

    private fun seed() {
        runBlocking {
            val plan = DomainRecyclingProduct(title = "Сыр", count = 1.0, countSuffix = Suffix.KILOGRAM,
                readyYear = 2035, readyMonth = 1, readyDay = 2, idPT = 1, manualReceipt = true,
                unitPrice = 450.0)
            repo.insertRecycling(DomainRecycling(day = 26, month = 12, year = 2024, idPT = 1),
                listOf(plan, plan.copy(title = "Сыворотка", count = 4.5, countSuffix = Suffix.LITERS,
                    readyDay = 3, unitPrice = 40.0)),
                listOf(DomainWriteOffTable(title = "Молоко", count = 10.0, countSuffix = Suffix.LITERS,
                    productOrigin = ProductOrigin.ADD, day = 26, month = 12, year = 2024, status = true, note = "", idPT = 1)),
                "2024-12-26T10:00")
        }
    }

    @Test fun partialReceiptThenDisposalKeepsOnlyReceivedProductAndAnInterruptedHistory() {
        seed()
        open()
        click("Сыр")
        capture("multi-details")
        click("Готово сейчас")
        compose.onNodeWithContentDescription("Убрать из приёмки · Сыворотка").reveal().assertIsDisplayed().performClick()
        click("Заполнить по плану")
        capture("receipt-partial")
        click("На склад")
        waitFor("К партии")
        click("К партии")
        waitFor("На складе 1 из 2")
        capture("partial-details")
        compose.onNodeWithContentDescription("Действия с партией").performClick()
        click("Списать в утиль")
        waitFor("Останется на складе")
        capture("dispose")
        click("Списать в утиль")
        waitFor("К переработке")
        compose.onNodeWithText("Осталось на складе").reveal().assertIsDisplayed()
        capture("disposed")
        runBlocking {
            assertEquals(listOf("Сыр", "Молоко"), repo.getRecyclingSources(1).first().map { it.title })
            assertEquals(2, repo.getInterruptedRecycling(1).first().single().products.size)
        }
    }

    @Test fun deletionRollsBackRawIngredientsAndKeepsNoInterruptedRecord() {
        seed()
        open()
        click("Сыр")
        compose.onNodeWithContentDescription("Действия с партией").performClick()
        click("Удалить партию")
        waitFor("Вернётся на склад")
        capture("delete")
        click("Удалить партию")
        waitFor("К переработке")
        compose.onNodeWithText("Вернулось на склад").assertIsDisplayed()
        capture("deleted")
        runBlocking {
            assertTrue(repo.getRecyclingList(1).first().isEmpty())
            assertTrue(repo.getInterruptedRecycling(1).first().isEmpty())
            assertEquals(18.0, db.warehouseDao().getCurrentBalanceWarehouse(1).first().sumOf { it.count }, 0.0)
        }
    }

    @Test fun secondReceiptOnlyShowsNewOutputAndNoteAndPriceReachStock() {
        seed()
        open()
        click("Сыр")
        compose.onNodeWithContentDescription("Изменить примечание").assertDoesNotExist()
        click("Примечание")
        input("Примечание", "Вечерняя партия")
        capture("note")
        click("Сохранить")
        waitFor("Вечерняя партия")
        compose.onNodeWithContentDescription("Изменить стоимость").reveal().assertIsDisplayed().performClick()
        input("Цена за кг", "520")
        compose.onNodeWithText("700 ₽").assertExists()
        capture("prices")
        click("Сохранить")
        waitFor("Готово сейчас")
        click("Готово сейчас")
        compose.onNodeWithContentDescription("Убрать из приёмки · Сыворотка").reveal().assertIsDisplayed().performClick()
        click("Заполнить по плану")
        click("На склад")
        click("К партии")
        waitFor("На складе 1 из 2")
        click("Готово сейчас")
        click("Заполнить по плану")
        input("Количество · Сыворотка", "4,1")
        click("На склад")
        waitFor("К истории")
        compose.onNode(hasText("Сыр") and hasAnyAncestor(isDialog())).assertDoesNotExist()
        compose.onNode(hasText("Сыворотка") and hasAnyAncestor(isDialog())).reveal().assertIsDisplayed()
        compose.onNodeWithText("164 ₽").reveal().assertIsDisplayed()
        capture("second-receipt")
        runBlocking {
            val saved = repo.getRecyclingSources(1).first().filter { it.title != "Молоко" }
            assertEquals(2, saved.size)
            assertTrue(saved.all { it.note == "Вечерняя партия" })
            assertEquals(520.0, saved.single { it.title == "Сыр" }.price, 0.0)
            assertEquals(4.1, saved.single { it.title == "Сыворотка" }.count, 0.0)
        }
    }

    @Test fun catalogExcludesTheSpecificPurchaseReservedForFeed() = runBlocking {
        val older = ExpensesTable(
            title = "Зерно", count = 10.0, day = 1, month = 11, year = 2024,
            price = 100.0, priceAll = 100.0, countSuffix = Suffix.KILOGRAM, priceSuffix = Suffix.RUBLE,
            category = null, note = "", isFood = false, isShowFood = false, feedFood = null,
            feedFoodSuffix = null, countAnimal = null, foodDesignedDay = null, lastDayFood = null,
            weight = null, weightSuffix = null, idPT = 1
        )
        db.expensesDao().insertExpenses(older)
        val newerId = db.expensesDao().insertExpenses(older.copy(day = 2, price = 1000.0, priceAll = 1000.0))
        val key = FeedKey("Зерно", ProductOrigin.EXPENSES, Suffix.KILOGRAM, newerId)
        FeedRepositoryImpl(db).prepare(1, "Корм", listOf(FeedInput(key, 10.0)), Suffix.RUBLE)

        val row = withTimeout(10_000) { vm.catalog.filterNotNull().first() }.stock.single { it.title == "Зерно" }
        assertEquals(10.0, row.count, 1e-8)
        assertEquals(10.0, row.priceFor(1.0)!!, 1e-8)
        assertEquals("Добавлено 01.11.2024", row.purchaseDateLabel)
    }

    @Test fun twoImmediateBatchesUsePricesOfTheTwoActualPurchases() {
        runBlocking {
            listOf(10.0, 50.0).forEachIndexed { index, price ->
                db.expensesDao().insertExpenses(ExpensesTable(
                    title = "Сахар", count = 1.0, day = index + 1, month = 11, year = 2024,
                    price = price, priceAll = price, countSuffix = Suffix.KILOGRAM, priceSuffix = Suffix.RUBLE,
                    category = null, note = "", isFood = false, isShowFood = false, feedFood = null,
                    feedFoodSuffix = null, countAnimal = null, foodDesignedDay = null, lastDayFood = null,
                    weight = null, weightSuffix = null, idPT = 1
                ))
            }
        }
        open()
        click("Добавить переработку")
        listOf("Сироп", "Карамель").forEachIndexed { index, product ->
            waitFor("Новая переработка")
            compose.revealStockRow("Сахар")
            waitFor(if (index == 0) "2 кг" else "1 кг")
            compose.onNode(hasText("Сахар") and hasText("02.11.2024", substring = true)).assertIsDisplayed()
            click("Сахар")
            click("Далее")
            input("Количество сырья · Сахар", "1")
            click("Далее")
            input("Название", product)
            input("Количество", "1")
            click("Выбрать")
            compose.onNode(isPopup() and hasAnyDescendant(hasText("Килограммы"))).assertExists()
            if (index == 0) capture("wizard-units", withPopup = true)
            click("Килограммы")
            click("Далее")
            waitFor(if (index == 0) "10 ₽" else "50 ₽")
            click("Далее")
            click("Сохранить")
            waitFor("Продукция на складе")
            if (index == 0) {
                capture("immediate")
                click("Добавить ещё")
            }
        }
        runBlocking {
            val rows = repo.getRecyclingList(1).first().sortedBy { it.recycling.id }
            assertEquals(listOf(10.0, 50.0), rows.map { it.ingredients.single().priceAll })
            assertTrue(rows.all { it.products.single().isCompleted })
        }
    }
}
