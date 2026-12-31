package com.zaroslikov.fermacompose2.ui.project.sections.feed

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.*
import com.zaroslikov.data.room.table.animal.AnimalCountTable
import com.zaroslikov.data.room.table.animal.AnimalHerdTable
import com.zaroslikov.data.room.table.animal.AnimalPregnancyTable
import com.zaroslikov.data.room.table.animal.AnimalTable
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.data.room.table.project.SettingsTable
import com.zaroslikov.desing.theme.FermaCompose2Theme
import com.zaroslikov.desing.theme.Typography
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.models.enums.PregnancyStatus
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.FeedInput
import com.zaroslikov.domain.repository.FeedPlan
import com.zaroslikov.domain.repository.FeedPortion
import com.zaroslikov.domain.repository.FeedSlot
import com.zaroslikov.fermacompose2.R
import com.zaroslikov.fermacompose2.ui.project.sections.workspace.HomeDestination
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

class FeedJournalUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val repo = FeedRepositoryImpl(db)
    private val darkTheme = mutableStateOf(false)
    private lateinit var vm: FeedViewModel

    @Before fun setup() {
        runBlocking {
            db.projectDao().insertProject(ProjectTable(id = 1, title = "Ферма", date = "", dateEnd = "",
                mode = true, archive = false, imagePath = null, currentIcon = null))
            db.settingsDao().insertSettings(SettingsTable(currencySuffix = Suffix.RUBLE, weightSuffix = Suffix.KILOGRAM,
                volumeSuffix = Suffix.LITERS, linearSuffix = Suffix.METERS, idPT = 1))
            ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
                title = "Овёс", count = 50.0, countSuffix = Suffix.KILOGRAM, price = 25.0, priceAll = 1250.0,
                day = 15, month = 12, year = 2026, category = null, idPT = 1))
            addProduct("Ячмень")
            addProduct("Сено луговое")
            val herd = db.animalHerdDao().insertHerd(AnimalHerdTable(name = "Дойные коровы", note = "", idPT = 1))
            for (name in listOf("Зорька", "Милка")) {
                val id = db.animalDao().insertAnimalTable(AnimalTable(name = name, type = "Корова",
                    date = "2026-01-01", dateFactory = null, isGroup = false, sex = false, note = "",
                    archive = false, foodDay = 4.0, foodDaySuffix = Suffix.KILOGRAM_DAY, idPT = 1, herdId = herd))
                db.animalCountDao().insertAnimalCountTable(AnimalCountTable(count = "1", suffix = Suffix.HEADS,
                    date = "2026-01-01", note = "", version = AnimalCountVersion.ADD, animalId = id))
            }
        }
        vm = FeedViewModel(SavedStateHandle(mapOf(HomeDestination.itemIdArg to 1L)), repo,
            SettingsRepositoryImpl(db.settingsDao()), ProjectRepositoryImpl(db.projectDao()))
        compose.setContent {
            FermaCompose2Theme(darkTheme = darkTheme.value) {
                Box(Modifier.safeDrawingPadding()) { FeedScreen(vm) }
            }
        }
        compose.waitUntil(10000) { vm.ui.value != null }
    }

    @Test fun themeSwitchPreservesMixDraft() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Ячмень")
        pick("Овёс")
        tap("Далее")
        enter("Название смеси", "Зерносмесь")
        enter("Общий вес партии", "40")
        compose.onNodeWithContentDescription("Общий вес партии").performImeAction()
        for (dark in listOf(false, true, false)) {
            compose.runOnIdle { darkTheme.value = dark }
            assertProgress(33)
            compose.onNodeWithContentDescription("Название смеси").assertTextContains("Зерносмесь")
            compose.onNodeWithContentDescription("Общий вес партии").assertTextContains("40")
            val progressStyle = textLayout(inHeader and hasText("33 %")).layoutInput.style
            assertEquals(if (dark) Color(0xFF5EE9B5) else Color(0xFF00765B), progressStyle.color)
            screen(if (dark) "theme-mix-dark" else "theme-mix-light")
        }
    }

    private suspend fun addProduct(title: String, count: Double = 50.0, unit: Suffix = Suffix.KILOGRAM) {
        db.addDao().insert(AddTable(title = title, count = count, day = 15, month = 12, year = 2026,
            price = 0.0, countSuffix = unit, priceSuffix = Suffix.RUBLE,
            category = null, animalId = null, note = "", idPT = 1))
    }

    @After fun close() {
        if (::vm.isInitialized) vm.viewModelScope.cancel()
        db.close()
    }

    private fun screen(name: String) {
        if (InstrumentationRegistry.getArguments().getString("feedScreens") != "true") return
        if (name.startsWith("K32-")) compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        val directory = File(context.filesDir, "feedScreens").apply { mkdirs() }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(300, 5000)
        val bitmap = checkNotNull(automation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun tap(text: String) = compose.onNodeWithText(text).assertIsEnabled().performClick()
    private fun pick(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsEnabled().performClick()
    private fun enter(label: String, value: String) =
        compose.onNodeWithContentDescription(label).performScrollTo().performTextReplacement(value)

    private val inHeader = hasAnyAncestor(isDialog()) and
        !hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
    private val headerBar = inHeader and SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)

    private fun progress() = compose.onNode(headerBar).assertIsDisplayed()
        .fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

    private fun assertProgress(percent: Int) {
        assertEquals(percent, (progress() * 100).roundToInt())
        compose.onNode(inHeader and hasText("$percent %")).assertIsDisplayed()
        compose.onNodeWithText("Шаг ", substring = true).assertDoesNotExist()
    }

    private fun fillMix(capture: Boolean = false) {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Ячмень")
        compose.onNodeWithText("Далее").assertIsEnabled()
        pick("Овёс")
        if (capture) screen("K1-selection")
        tap("Далее")
        enter("Название смеси", "Зерносмесь")
        compose.onNode(inHeader and text("Зерносмесь")).assertIsDisplayed()
        enter("Общий вес партии", "40")
        val shares = compose.onAllNodesWithContentDescription("Значение, %")
        shares[0].performScrollTo().performTextReplacement("60")
        shares[1].performScrollTo().performTextReplacement("40")
        shares[1].performImeAction()
        compose.onNodeWithText("К животным").assertIsEnabled()
        if (capture) {
            mixTop()
            screen("K2-percent")
        }
    }

    private fun allocateMix(capture: Boolean = false, byHerd: Boolean = false) {
        fillMix(capture)
        // Нижняя панель смещается, пока закрывается клавиатура.
        compose.onNodeWithText("К животным").assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onNodeWithText("Распределить").isDisplayed() }
        if (byHerd) pick("Дойные коровы") else {
            pick("Зорька")
            pick("Милка")
        }
        if (capture) screen("K3-animals")
        assertProgress(50)
        tap("Распределить")
        assertProgress(67)
        compose.onNodeWithText("Дойные коровы").assertHasNoClickAction()
        compose.onNodeWithText("Общий расход корма").assertExists()
        enter("Количество за одну выдачу", "4")
        compose.onNodeWithContentDescription("Количество за одну выдачу").performImeAction()
        compose.onAllNodesWithText("2 кг × 1 выдача", substring = true).assertCountEquals(2)
        compose.onAllNodesWithText("Норма", substring = true).assertCountEquals(2)
        compose.onNodeWithText("Итого", substring = true).assertDoesNotExist()
        if (capture) {
            val parts = compose.onAllNodesWithContentDescription("Значение, %")
            parts[0].performScrollTo().performTextReplacement("70")
            parts[1].performScrollTo().performTextReplacement("30")
            parts[1].performImeAction()
            pick("Поровну")
            parts[0].assertTextContains("50")
            pick("Вернуть доли")
            parts[0].assertTextContains("70")
            parts[1].assertTextContains("30")
            pick("Поровну")
            compose.onNodeWithText("Дойные коровы").performScrollTo()
            screen("K3-split")
        }
        tap("К выдаче")
        compose.onNodeWithText("Списание корма").assertIsDisplayed()
        compose.onNodeWithText("Без расписания").assertDoesNotExist()
    }

    @Test fun productCountDeterminesRecipeAfterReturningToSelection() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        compose.onNodeWithText("Кормосмесь").assertDoesNotExist()
        compose.onNodeWithText("Один продукт").assertDoesNotExist()
        val next = compose.onNodeWithText("Далее")
        next.assertIsNotEnabled()
        pick("Ячмень")
        next.assertIsEnabled()
        pick("Овёс")
        screen("K1-selected")
        tap("Далее")
        compose.onNode(inHeader and text("Состав кормосмеси")).assertIsDisplayed()
        tap("Назад")
        for (title in listOf("Ячмень", "Овёс")) {
            compose.onNode(isToggleable() and (hasText(title) or hasAnyDescendant(hasText(title)))).assertIsOn()
        }
        pick("Ячмень")
        compose.onNodeWithText("Для смеси выберите ещё один продукт.").assertDoesNotExist()
        tap("Далее")
        compose.onNode(inHeader and text("Корм из продукта")).assertIsDisplayed()
        compose.onNodeWithText("Овёс").assertExists()
        tap("Назад")
        pick("Овёс")
        next.assertIsNotEnabled()
    }

    @Test fun stockAmountsAlignBesideCheckboxesForBothSources() {
        runBlocking { addProduct("Отруби", 12.5) }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 4 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        compose.onNodeWithText("Остаток", useUnmergedTree = true).assertDoesNotExist()
        fun checkAmount(title: String, quantity: String, cost: String? = null) {
            val row = compose.onNodeWithText(title).performScrollTo().getUnclippedBoundsInRoot()
            val inRow = hasAnyAncestor(isToggleable() and hasAnyDescendant(hasText(title)))
            val amount = compose.onNode(inRow and text(quantity), useUnmergedTree = true)
                .assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(title, amount.left > (row.left + row.right) / 2f)
            assertTrue(title, row.right - amount.right in 30.dp..52.dp)
            val bottom = if (cost == null) amount.bottom else {
                val price = compose.onNode(inRow and text(cost), useUnmergedTree = true)
                    .assertIsDisplayed().getUnclippedBoundsInRoot()
                assertTrue(title, price.top >= amount.bottom)
                assertTrue(title, price.right - amount.right in (-1).dp..1.dp)
                price.bottom
            }
            val offset = (amount.top + bottom - row.top - row.bottom) / 2f
            assertTrue(title, offset in (-1).dp..1.dp)
        }
        checkAmount("Отруби", "12,5 кг")
        checkAmount("Овёс", "50 кг", "1250 ₽")
        compose.onNodeWithText("Овёс").assert(hasText("25\u00a0₽/кг", substring = true) and
            hasText("15.12.2026", substring = true))
        screen("K1-stock")
    }

    @Test fun stockSectionsCollapseIndependentlyAndKeepSelection() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Ячмень")
        pick("Овёс")
        val own = compose.onNodeWithText("Своя продукция").performScrollTo()
        val purchases = compose.onNodeWithText("Покупки")
        fun gap() = purchases.getUnclippedBoundsInRoot().top - own.getUnclippedBoundsInRoot().bottom
        val expanded = gap()
        compose.mainClock.autoAdvance = false
        val shrinking = try {
            own.performClick()
            compose.mainClock.advanceTimeBy(80)
            gap()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertTrue(gap() < shrinking && shrinking < expanded)
        compose.onNodeWithText("Ячмень").assertDoesNotExist()
        compose.onNodeWithText("Сено луговое").assertDoesNotExist()
        compose.onNodeWithText("Овёс").assertIsDisplayed()
        screen("K1-collapsed")
        purchases.performClick()
        compose.onNodeWithText("Овёс").assertDoesNotExist()
        tap("Далее")
        compose.onNode(inHeader and text("Состав кормосмеси")).assertIsDisplayed()
        tap("Назад")
        pick("Своя продукция")
        compose.onNodeWithText("Ячмень").assertIsDisplayed()
        compose.onNodeWithText("Овёс").assertDoesNotExist()
        pick("Покупки")
        for (title in listOf("Ячмень", "Овёс")) {
            compose.onNode(isToggleable() and (hasText(title) or hasAnyDescendant(hasText(title)))).assertIsOn()
        }
        compose.onNodeWithText("Далее").assertIsEnabled()
    }

    @Test fun stockSearchTemporarilyRevealsMatchesInCollapsedSection() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Своя продукция")
        compose.onNodeWithText("Ячмень").assertDoesNotExist()
        enter("Поиск по остаткам", "Ячм")
        compose.onNodeWithContentDescription("Поиск по остаткам").performImeAction()
        pick("Ячмень")
        compose.onNodeWithContentDescription("Очистить поиск").performClick()
        compose.onNodeWithText("Своя продукция").assertIsDisplayed()
        compose.onNodeWithText("Ячмень").assertDoesNotExist()
        compose.onNodeWithText("Овёс").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Далее").assertIsEnabled()
    }

    @Test fun recipeStepsSlideInBothDirectionsInsideTheSameDialog() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        assertProgress(17)
        pick("Сено луговое")
        val close = compose.onNodeWithContentDescription("Закрыть").getUnclippedBoundsInRoot()
        val percent = compose.onNode(inHeader and hasText("17 %")).getUnclippedBoundsInRoot()
        assertTrue("Кнопка закрытия перекрывает процент", close.bottom <= percent.top)
        val dialog = compose.onNode(isDialog()).fetchSemanticsNode()
        val bounds = dialog.boundsInWindow
        val track = compose.onNode(headerBar).getUnclippedBoundsInRoot()

        fun slide(button: String, from: String, to: String, forward: Boolean) {
            val start = compose.onNodeWithText(from).getUnclippedBoundsInRoot()
            val before = progress()
            val during: Float
            compose.mainClock.autoAdvance = false
            try {
                tap(button)
                compose.mainClock.advanceTimeBy(128)
                val current = compose.onNode(isDialog()).fetchSemanticsNode()
                assertEquals(dialog.id, current.id)
                assertEquals(bounds, current.boundsInWindow)
                assertEquals(track, compose.onNode(headerBar).getUnclippedBoundsInRoot())
                during = progress()
                val outgoing = compose.onNodeWithText(from).getUnclippedBoundsInRoot()
                val incoming = compose.onNodeWithText(to).getUnclippedBoundsInRoot()
                assertEquals(start.top, outgoing.top)
                assertEquals(start.top, incoming.top)
                assertTrue("$from → $to", if (forward) {
                    outgoing.left < start.left && incoming.left > start.left
                } else {
                    outgoing.left > start.left && incoming.left < start.left
                })
                screen("slide-$from-$to")
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.onNodeWithText(from).assertDoesNotExist()
            compose.onNodeWithText(to).assertIsDisplayed()
            val after = progress()
            assertTrue("$from → $to ($before → $during → $after)", if (forward) {
                before < during && during < after
            } else {
                before > during && during > after
            })
            assertEquals(dialog.id, compose.onNode(isDialog()).fetchSemanticsNode().id)
        }

        slide("Далее", "Добавить корм", "Корм из продукта", forward = true)
        assertProgress(33)
        enter("Количество на корм", "12")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        slide("К животным", "Корм из продукта", "Кому выдать корм", forward = true)
        assertProgress(50)
        slide("Назад", "Кому выдать корм", "Корм из продукта", forward = false)
        assertProgress(33)
        compose.onNodeWithContentDescription("Количество на корм").assertTextContains("12")
        slide("Назад", "Корм из продукта", "Добавить корм", forward = false)
        assertProgress(17)
    }

    @Test fun recipientDetailsAndSelection() {
        val photo = File.createTempFile("recipient", ".png", context.cacheDir)
        try {
            context.resources.openRawResource(R.drawable.duck).use { input ->
                photo.outputStream().use { input.copyTo(it) }
            }
            val animal = AnimalTable(name = "Ася", type = "Коза", date = "2026-01-01", dateFactory = null,
                isGroup = false, sex = false, note = "", archive = false, foodDay = 750.0,
                foodDaySuffix = Suffix.GRAM_DAY, idPT = 1)
            runBlocking {
                val dao = db.animalDao()
                dao.insertAnimalTable(animal.copy(breed = "Зааненская", currentIcon = AppIcon.GOAT))
                dao.insertAnimalTable(animal.copy(name = "Буран", type = "Конь", sex = true, foodDay = 0.0,
                    currentIcon = AppIcon.HORSE))
                dao.insertAnimalTable(animal.copy(name = "Варя", type = "Утка", foodDay = 150.0,
                    breed = "Пекинская", imagePath = photo.absolutePath))
            }
            compose.waitUntil(10000) { vm.ui.value?.state?.animals?.any { it.name == "Варя" } == true }
            fillMix()
            tap("К животным")
            val label = hasText("Расход корма", substring = true)
            val grams = context.getString(R.string.suffix_gram_day)
            compose.onNode(hasText("Ася") and hasText("Зааненская", substring = true) and label and
                hasText("750", substring = true) and hasText(grams, substring = true)).assertExists()
            compose.onNode(hasText("Буран") and label and hasText("Не указан", substring = true)).assertExists()
            compose.onNodeWithText("Варя").performScrollTo().assertIsDisplayed()
            pick("Ася")
            screen("K3-recipient-details")
            tap("Далее")
            compose.onNodeWithText("Ася").assertHasNoClickAction()
            compose.onNodeWithText("Зааненская", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Расход корма", substring = true).assertIsDisplayed()
            compose.onNodeWithText("750", substring = true).assertIsDisplayed()
            tap("Назад")
            compose.onNode(isToggleable() and (hasText("Ася") or hasAnyDescendant(hasText("Ася")))).assertIsOn()
            pick("Ася")
            pick("Варя")
            tap("Далее")
            compose.onNodeWithText("Пекинская", substring = true).assertIsDisplayed()
            screen("K7-photo")
            tap("Назад")
            pick("Ася")
            tap("Распределить")
            pick("Рассчитать по суточным нормам")
            compose.onNodeWithText("Рассчитано по суточным нормам").assertExists()
            compose.onNodeWithContentDescription("Количество за одну выдачу").assertTextContains("0.9", substring = true)
            compose.onNodeWithText("Варя").performScrollTo().assertIsDisplayed()
            screen("K3-photo-norm")
            enter("Количество за одну выдачу", "1")
            compose.onNodeWithText("Рассчитано по суточным нормам").assertDoesNotExist()
            compose.onNodeWithText("Рассчитать по суточным нормам").assertExists()
        } finally {
            photo.delete()
        }
    }

    private suspend fun addCalves(heads: Int): Long {
        val id = db.animalDao().insertAnimalTable(AnimalTable(name = "Телята", type = "КРС",
            date = "2026-01-01", dateFactory = null, isGroup = true, sex = false, note = "",
            archive = false, foodDay = 2.0, foodDaySuffix = Suffix.KILOGRAM_DAY, idPT = 1))
        db.animalCountDao().insertAnimalCountTable(AnimalCountTable(count = heads.toString(), suffix = Suffix.HEADS,
            date = "2026-01-01", note = "", version = AnimalCountVersion.ADD, animalId = id))
        return id
    }

    private fun stockTextLayout(label: String, card: String = label): TextLayoutResult {
        val inCard = hasAnyAncestor(hasClickAction() and hasAnyDescendant(hasText(card)))
        return textLayout(hasText(label) and inCard)
    }

    private fun textLayout(matcher: SemanticsMatcher): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(matcher, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun assertStockCaption(label: String, card: String) {
        val style = stockTextLayout(label, card).layoutInput.style
        assertEquals(label, Typography.bodySmall.fontSize, style.fontSize)
        assertEquals(label, Typography.bodySmall.fontWeight, style.fontWeight)
        assertEquals(label, Color(0xFF616873), style.color)
    }

    private fun assertManualStockRow(portions: String) {
        val manual = compose.onNodeWithText("Вручную", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val count = compose.onNode(text(portions), useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("Порции должны быть справа от ручной выдачи", manual.right <= count.left)
        assertTrue("Порции должны быть рядом с ручной выдачей", count.left - manual.right <= 40.dp)
        assertTrue("Режим и порции должны быть в одной строке", manual.top < count.bottom && count.top < manual.bottom)
    }

    @Test fun stockCardsShowRecipientsAndUseOneStyleExceptForPause() {
        val first = LocalDate.now().plusDays(2)
        val last = first.plusDays(2).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        runBlocking {
            val calves = addCalves(12)
            val state = repo.observe(1).first()
            val cow = state.animals.single { it.name == "Милка" }
            val cows = state.animals.filter { it.herdId == cow.herdId }.map { FeedPortion(it.id, 1.0) }
            db.animalPregnancyDao().insertPregnancy(AnimalPregnancyTable(
                animalId = cow.id, species = AnimalSpecies.COW, matingDate = "01.12.2026",
                status = PregnancyStatus.ACTIVE, idPT = 1))
            suspend fun prepare(name: String, product: String, plan: FeedPlan, used: Double) {
                val key = state.stock.single { it.key.title == product }.key
                val id = repo.prepare(1, name, listOf(FeedInput(key, 20.0)), Suffix.RUBLE, plan)
                if (used > 0) repo.give(1, id, listOf(FeedPortion(cow.id, used)), "card-$id")
            }
            prepare("Сухой корм", "Сено луговое", FeedPlan(cows), 10.0)
            prepare("Вечерний корм", "Ячмень", FeedPlan(
                listOf(FeedPortion(calves, 1.0), FeedPortion(cow.id, 1.0)),
                automatic = true, paused = true, start = first.toString(), weekdays = setOf(1, 3),
                slots = listOf(FeedSlot("18:00", 2.0))), 0.0)
            prepare("Утренний корм", "Овёс", FeedPlan(listOf(FeedPortion(cow.id, 1.0)),
                automatic = true, start = first.toString(), slots = listOf(FeedSlot("08:00", 1.0))), 17.0)
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.count() == 3 &&
            vm.ui.value?.state?.batches?.any { it.name == "Утренний корм" && it.remaining == 3.0 } == true }
        val list = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
        val daily = compose.onNodeWithText("Утренний корм").assertIsDisplayed()
        val pregnancyIcon = hasContentDescription("Беременна") and !hasText("Беременна", substring = true)
        daily.assert(hasText("Милка") and pregnancyIcon and !hasText("1 голова", substring = true))
            .assert(hasText("Каждый день") and hasText("08:00"))
            .assert(hasText("3 кг") and hasText("из 20 кг"))
            .assert(hasText("3 порции") and hasText("До $last"))
        compose.onNodeWithText("Без даты").assertDoesNotExist()
        screen("stock-cards")
        val style = stockTextLayout("Утренний корм").layoutInput.style
        fun assertCardStyle(label: String, card: String) {
            val actual = stockTextLayout(label, card).layoutInput.style
            assertEquals(label, style.fontSize, actual.fontSize)
            assertEquals(label, style.fontWeight, actual.fontWeight)
            assertEquals(label, style.fontFamily, actual.fontFamily)
            assertEquals(label, style.color, actual.color)
        }
        listOf("3 кг", "Милка", "Каждый день", "08:00", "До $last", "3 порции")
            .forEach { assertCardStyle(it, "Утренний корм") }
        assertStockCaption("Овёс", "Утренний корм")
        assertStockCaption("из 20 кг", "Утренний корм")
        list.performScrollToNode(hasText("Вечерний корм"))
        compose.onNodeWithText("Вечерний корм").assert(hasText("Телята - 12 голов") and hasText("Милка")
            and pregnancyIcon and hasText("Еженедельно · Пн, Ср") and hasText("18:00") and hasText("На паузе"))
        assertCardStyle("Телята - 12 голов", "Вечерний корм")
        assertTrue(stockTextLayout("На паузе").layoutInput.style.color != style.color)
        list.performScrollToNode(hasText("5 порций"))
        compose.onNodeWithText("Сухой корм").assert(hasText("Дойные коровы - 2 головы")
            and hasText("Вручную") and hasText("5 порций"))
        assertCardStyle("Вручную", "Сухой корм")
        assertCardStyle("5 порций", "Сухой корм")
        assertManualStockRow("5 порций")
        compose.onNodeWithText("Без даты").assertDoesNotExist()
    }

    @Test fun stockCardSeparatesScheduleEndFromDepletionAndSortsTimes() {
        val first = LocalDate.now().plusDays(2)
        val end = first.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        runBlocking {
            val calves = addCalves(4)
            val barley = repo.observe(1).first().stock.single { it.key.title == "Ячмень" }
            val plan = FeedPlan(listOf(FeedPortion(calves, 2.0)), automatic = true,
                start = first.toString(), end = first.toString(),
                slots = listOf(FeedSlot("18:00", 1.0), FeedSlot("08:00", 2.0)))
            repo.prepare(1, "Ячмень", listOf(FeedInput(barley.key, 12.0)), Suffix.RUBLE, plan)
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.size == 1 }
        compose.onNodeWithText("Ячмень").assert(hasText("Телята - 4 головы")
            and hasText("Каждый день") and hasText("08:00, 18:00"))
        compose.onNodeWithText("План до $end").assert(hasText("8 порций") and hasText("Ячмень"))
        compose.onNodeWithText("Без даты").assertDoesNotExist()
        screen("stock-plan-end")
        compose.onNodeWithText("8 порций", useUnmergedTree = true).assertHasNoClickAction()
            .performScrollTo().performTouchInput { click(center) }
        compose.onNodeWithText("Прогноз запаса").assertDoesNotExist()
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
    }

    @Test fun stockMixListsAllIngredientsAndGroupsLargeQuantities() {
        val title = "Зерновая смесь для молодняка с кукурузой, горохом, соей и отрубями на весь зимний период"
        runBlocking {
            val names = listOf("Кукуруза", "Горох", "Соя", "Отруби")
            for (name in names) addProduct(name, 250.0)
            val calves = addCalves(1200)
            val stock = repo.observe(1).first().stock.associateBy { it.key.title }
            val inputs = names.map { FeedInput(stock.getValue(it).key, 250.0) }
            repo.prepare(1, title, inputs, Suffix.RUBLE, FeedPlan(listOf(FeedPortion(calves, 0.1))))
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.size == 1 }
        compose.onNodeWithText(title).assert(text("1 000 кг") and text("Телята - 1 200 голов"))
            .assert(hasText("Кукуруза, Горох, Соя, Отруби") and text("10 000 порций"))
        assertStockCaption("Кукуруза, Горох, Соя, Отруби", title)
        assertManualStockRow("10 000 порций")
        val layout = stockTextLayout(title)
        assertEquals(2, layout.lineCount)
        assertTrue(layout.isLineEllipsized(1))
        compose.onNodeWithText("Без даты").assertDoesNotExist()
        screen("stock-mix")
    }

    private fun assertRecipientCard(first: String, second: String) =
        compose.onNode(hasTestTag("feedRecipientCard") and hasAnyAncestor(isDialog()))
            .assert(hasAnyDescendant(hasText(first)) and hasAnyDescendant(hasText(second)))
            .assert(!hasAnyDescendant(isToggleable()))

    @Test fun groupShowsPerHeadAmountAndShareOfWholeServing() {
        runBlocking { addCalves(2) }
        compose.waitUntil(10000) { vm.ui.value?.state?.animals?.any { it.name == "Телята" && it.heads == 2 } == true }
        fillMix()
        tap("К животным")
        pick("Телята")
        pick("Зорька")
        compose.onNodeWithTag("feedRecipientCard").assertDoesNotExist()
        for (name in listOf("Телята", "Зорька")) {
            compose.onNode(isToggleable() and (hasText(name) or hasAnyDescendant(hasText(name)))).assertIsOn()
        }
        tap("Распределить")
        pick("Рассчитать по суточным нормам")
        compose.onNodeWithContentDescription("Количество за одну выдачу").assertTextContains("8")
        compose.onAllNodesWithContentDescription("Значение, %").assertCountEquals(2).assertAll(hasText("50"))
        assertRecipientCard("Телята", "Зорька").performScrollTo().assertIsDisplayed()
        screen("K3-recipient-card")
        tap("К выдаче")
        compose.onNodeWithText("Списание корма").assertIsDisplayed()
        val perHead = hasText("на голову", substring = true, ignoreCase = true)
        compose.onNode(perHead and hasText("2 кг", substring = true)).performScrollTo().assertIsDisplayed()
        compose.onAllNodesWithText("50\u00a0% порции", substring = true).assertCountEquals(2)
        assertRecipientCard("Телята", "Зорька").performScrollTo().assertIsDisplayed()
        screen("K4-group-share")

        pick("Автоматически")
        compose.onNodeWithContentDescription("Раз в день").performScrollTo().performClick()
        compose.onNode(hasText("2") and hasAnyAncestor(isPopup())).performClick()
        pick("Разные размеры порций")
        compose.onNodeWithText("4 кг").assertExists()
        enter("Порция в 18:00", "6")
        compose.onNodeWithContentDescription("Порция в 18:00").performImeAction()
        tap("Назад")
        compose.onNodeWithText("Распределение").assertIsDisplayed()
        compose.onAllNodesWithText("5 кг за 2 выдачи").assertCountEquals(2)
        compose.onNodeWithText("Рассчитано по суточным нормам").assertDoesNotExist()
        compose.onNodeWithText("2,5 кг на голову в день кормления").performScrollTo().assertIsDisplayed()
        screen("K3-different")
    }

    private fun assertReviewRow(label: String, value: String) {
        val labelNode = compose.onNodeWithText(label)
        val valueNode = compose.onNode(text(value) and !hasClickAction())
        labelNode.performScrollTo()
        val caption = labelNode.assertIsDisplayed().getUnclippedBoundsInRoot()
        val amount = valueNode.assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue("$label — $value", caption.right <= amount.left &&
            caption.top < amount.bottom && amount.top < caption.bottom)
    }

    private fun assertReviewPortions(count: String, weight: String) {
        val subtitle = inHeader and text("Сверьте состав и получателей")
        compose.onNode(subtitle).assertIsDisplayed()
        val layout = textLayout(subtitle)
        assertTrue("Подзаголовок проверки партии обрезан", !layout.isLineEllipsized(layout.lineCount - 1))
        compose.onNodeWithText("При создании партии сырьё спишется", substring = true).assertDoesNotExist()
        assertReviewRow("Количество порций", count)
        assertReviewRow("Одна порция", weight)
    }

    @Test fun createAndGiveOnlyAfterConfirming() {
        allocateMix(capture = true)
        assertProgress(83)
        listOf("Одна порция", "В партии", "40 кг", "Запас", "10 порций",
            "Выдача только по кнопке «Покормить».").forEach { compose.onNodeWithText(it).assertExists() }
        screen("K4-manual")
        tap("Проверить")
        assertProgress(100)
        compose.onNode(text("40 кг")).assertIsDisplayed()
        assertReviewPortions("10 порций", "4 кг")
        assertReviewRow("Стоимость партии", "400 ₽")
        assertReviewRow("Цена за единицу", "10 ₽/кг")
        assertReviewRow("Цена за порцию", "40 ₽")
        screen("K4-review")
        assertRecipientCard("Зорька", "Милка").performScrollTo().assertIsDisplayed()
        screen("K4-review-recipients")
        compose.onAllNodesWithText("Изменить")[0].performScrollTo().performClick()
        tap("К животным")
        tap("Распределить")
        compose.onNodeWithContentDescription("Количество за одну выдачу").assertTextContains("4")
        tap("К выдаче")
        tap("Проверить")
        assertEquals(0, runBlocking { repo.observe(1).first().batches.size })
        tap("Создать корм")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.size == 1 && !vm.busy }
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
        compose.onNodeWithText("История").assertIsDisplayed()
        screen("K5-before")
        assertRecipientCard("Зорька", "Милка").performScrollTo().assertIsDisplayed()
        screen("K5-detail-recipients")
        tap("Покормить")
        compose.onNode(headerBar).assertDoesNotExist()
        assertRecipientCard("Зорька", "Милка").performScrollTo().assertIsDisplayed()
        screen("K9-give")
        assertEquals(40.0, runBlocking { repo.observe(1).first().batches.single().remaining }, 0.0)
        tap("Покормить 4 кг")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 36.0 && !vm.busy }
        val state = runBlocking { repo.observe(1).first() }
        assertEquals(110.0, state.stock.sumOf { it.available }, 0.0)
        assertEquals(400.0, state.batches.single().cost, 0.0)
        assertEquals(360.0, state.batches.single().remainingCost, 0.0)
        assertEquals(listOf(2.0, 2.0), state.batches.single().events.single().shares.map { it.quantity })
        assertEquals(listOf(20.0, 20.0), state.batches.single().events.single().shares.map { it.cost })
        compose.onNodeWithText("90 %").assertIsDisplayed()
        compose.onNodeWithText("Выдано ", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Покормить").assertIsDisplayed()
        screen("K5-after")
        tap("История")
        compose.onNodeWithText("−4 кг").assertIsDisplayed()
        screen("K5-history")
        pick("Доска продукции")
        compose.onNodeWithText("Последняя выдача").assertIsDisplayed()
        screen("K6-board")
        compose.onNodeWithText("Зерносмесь  ·  ", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Зарезервировано при создании").assertIsDisplayed()
        screen("K6-stock")
        compose.onNodeWithText("Зорька, Милка").performScrollTo().performClick()
        compose.onNode(hasScrollToIndexAction() and hasAnyAncestor(isDialog()))
            .performScrollToNode(hasTestTag("feedRecipientCard"))
        assertRecipientCard("Зорька", "Милка").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Начислено за выдачу").performScrollTo().assertIsDisplayed()
        screen("K6-cost")
        tap("На доску")
        tap("История выдач")
        compose.onNodeWithText("−4 кг").assertIsDisplayed()
        compose.onNodeWithContentDescription("Вернуться").performClick()
        compose.onNodeWithContentDescription("Вернуться").performClick()
        compose.onNodeWithText("Зерносмесь").assertIsDisplayed()
        screen("Journal")
        compose.onNodeWithContentDescription("Фильтры").performClick()
        pick("История корма")
        val search = compose.onNodeWithContentDescription("Поиск по корму или животному")
        search.performTextReplacement("Милка")
        search.performImeAction()
        pick("−4 кг")
        compose.onNodeWithText("Редактирование выдачи").assertIsDisplayed()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        search.assertTextContains("Милка")
        pick("−4 кг")
        tap("Отмена")
        compose.onNodeWithContentDescription("Вернуться").performClick()
        compose.onNodeWithContentDescription("Фильтры").assertIsDisplayed()
    }

    @Test fun historyEditsExhaustedManualServingAndKeepsCreationInactive() {
        val id = runBlocking {
            val state = repo.observe(1).first()
            val oats = state.stock.single { it.key.title == "Овёс" }.key
            val hay = state.stock.single { it.key.title == "Сено луговое" }.key
            val id = repo.prepare(1, "Овёс + Сено луговое", listOf(FeedInput(oats, 2.0), FeedInput(hay, 2.0)), Suffix.RUBLE)
            repo.give(1, id, listOf(FeedPortion(state.animals.first().id, 1.0),
                FeedPortion(state.animals.last().id, 3.0)), "manual")
            id
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 0.0 }
        tap("История корма")
        val manual = compose.onNodeWithContentDescription("Ручная выдача").assertHasClickAction()
        manual.assert(hasText("25 %") and hasText("75 %") and hasText("Милка") and hasText("Зорька"))
        compose.onNodeWithText("Создана партия", substring = true).assertHasNoClickAction()
        compose.onNode(hasAnyAncestor(isDialog()) and (hasText("₽", substring = true)
            or hasText("Вручную", substring = true))).assertDoesNotExist()
        screen("history-manual")
        manual.performClick()
        compose.onNodeWithContentDescription("Выдано").assertTextContains("4")
        val norm = compose.onNodeWithText("Норма выдачи").assertIsDisplayed().getUnclippedBoundsInRoot()
        compose.onNodeWithText("Не задана").assertIsDisplayed()
        assertTrue(norm.bottom <= compose.onNodeWithText("Можно указать до").getUnclippedBoundsInRoot().top)
        compose.onNodeWithText("Изменить получателей").assertDoesNotExist()
        compose.onNodeWithText("Изменить распределение").assertDoesNotExist()
        enter("Выдано", "4,1")
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        enter("Выдано", "2")
        compose.onNodeWithContentDescription("Выдано").performImeAction()
        screen("history-edit")
        val heading = compose.onNodeWithText("Получатели").performScrollTo().getUnclippedBoundsInRoot()
        val edit = compose.onNodeWithText("Изменить").assertHasClickAction().getUnclippedBoundsInRoot()
        assertTrue(heading.right <= edit.left && heading.top < edit.bottom && heading.bottom > edit.top)
        val editor = compose.onNodeWithText("Редактирование выдачи")
        val picker = compose.onNodeWithText("Получатели выдачи")
        val start = editor.getUnclippedBoundsInRoot().left
        compose.mainClock.autoAdvance = false
        try {
            tap("Изменить")
            compose.mainClock.advanceTimeBy(128)
            assertTrue(editor.getUnclippedBoundsInRoot().left < start)
            assertTrue(picker.getUnclippedBoundsInRoot().left > start)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        picker.assertIsDisplayed()
        screen("history-edit-picker")
        pick("Милка")
        tap("Назад")
        editor.assertIsDisplayed()
        compose.onNodeWithContentDescription("Выдано").assertTextContains("2")
        tap("Сохранить")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 2.0 && !vm.busy }
        compose.onNodeWithText("−2 кг").assertIsDisplayed()
        val after = runBlocking { repo.observe(1).first().batches.single() }
        assertEquals(id, after.id)
        assertEquals(listOf(0.5, 1.5), after.events.single().shares.map { it.quantity })
        manual.performClick()
        pick("Изменить")
        tap("Распределить")
        tap("Назад")
        picker.assertIsDisplayed()
        tap("Распределить")
        pick("Поровну")
        tap("Далее")
        tap("Сохранить")
        compose.waitUntil(10000) {
            !vm.busy && vm.ui.value?.state?.batches?.singleOrNull()?.events?.singleOrNull()?.shares
                ?.map { it.quantity } == listOf(1.0, 1.0)
        }
        manual.assert(hasText("50 %") and hasText("−2 кг"))
    }

    @Test fun historyEditsAutomaticRecipientsWithoutChangingSchedule() {
        val yesterday = LocalDate.now().minusDays(1)
        val before = runBlocking {
            val state = repo.observe(1).first()
            val oats = state.stock.single { it.key.title == "Овёс" }.key
            val cow = state.animals.single { it.name == "Милка" }
            val plan = FeedPlan(listOf(FeedPortion(cow.id, 2.0)), automatic = true, start = yesterday.toString(),
                everyDays = 3, slots = listOf(FeedSlot("08:00", 2.0)))
            val id = repo.prepare(1, "Овёс", listOf(FeedInput(oats, 10.0)), Suffix.RUBLE, plan)
            // Simulate reopening an existing batch after missing yesterday's scheduled time.
            db.openHelper.writableDatabase.execSQL("UPDATE feed_batch SET created=? WHERE id=?",
                arrayOf<Any>(yesterday.atTime(7, 0).toString(), id))
            val saved = checkNotNull(db.feedDao().plan(id))
            db.feedDao().savePlan(saved.copy(next = yesterday.atTime(8, 0).toString()))
            repo.refresh()
            repo.observe(1).first().batches.single()
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull() == before }
        openBatchDetails(before.id)
        tap("История выдач")
        val automatic = compose.onNodeWithContentDescription("Автоматическая выдача")
        automatic.assertHasClickAction().assert(hasText("08:00") and hasText("Милка") and !hasText("%", substring = true))
        compose.onNode(hasAnyAncestor(isDialog()) and (hasText("По плану", substring = true)
            or hasText("По расписанию", substring = true) or hasText("₽", substring = true))).assertDoesNotExist()
        screen("history-auto")
        compose.onNodeWithContentDescription("Редактировать выдачу").performClick()
        pick("Изменить")
        compose.onNodeWithText("Получатели выдачи").assertIsDisplayed()
        val milka = compose.onNode(hasAnyAncestor(isDialog()) and hasText("Милка"))
        milka.performScrollTo().assertIsEnabled().performClick()
        androidx.test.espresso.Espresso.pressBack()
        compose.onNodeWithText("Редактирование выдачи").assertIsDisplayed()
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        compose.onNodeWithText("Отмена").assertIsDisplayed()
        pick("Изменить")
        pick("Зорька")
        tap("Распределить")
        compose.onNodeWithText("Распределение").assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            tap("Назад")
            compose.mainClock.advanceTimeBy(96)
            compose.onNode(hasText("Назад") and hasAnySibling(hasText("Распределить")))
                .performSemanticsAction(SemanticsActions.OnClick)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.onNodeWithText("Редактирование выдачи").assertIsDisplayed()
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        pick("Изменить")
        milka.performScrollTo().assertIsEnabled().performClick()
        pick("Зорька")
        tap("Далее")
        enter("Выдано", "1,25")
        compose.onNodeWithContentDescription("Выдано").performImeAction()
        compose.onNodeWithText("Норма выдачи").assertIsDisplayed()
        compose.onNode(text("2 кг")).assertIsDisplayed()
        screen("history-edit-auto")
        tap("Сохранить")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 8.75 && !vm.busy }
        automatic.assert(hasText("Зорька") and hasText("08:00") and hasText("−1,25 кг"))
        val after = runBlocking { repo.observe(1).first().batches.single() }
        assertEquals(before.plan, after.plan)
        assertEquals(before.next, after.next)
        assertEquals(before.events.single().actual, after.events.single().actual)
        compose.onNodeWithContentDescription("Вернуться").performClick()
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
    }

    private fun sourceCardHeight(title: String, expanded: Boolean) = compose.onNodeWithTag("feedBatchSourceCard")
        .assertHasNoClickAction()
        .assert(hasAnyDescendant(hasText(title) and hasClickAction() and
            hasContentDescription(if (expanded) "Свернуть" else "Развернуть")))
        .apply {
            for (label in listOf("Стоимость партии", "Приготовлено", "Осталось")) {
                val detail = hasAnyDescendant(hasText(label) and !hasClickAction())
                assert(if (expanded) detail else !detail)
            }
        }.fetchSemanticsNode().size.height

    @Test fun mixDetailsExpandWithProductSourceIcons() {
        allocateMix()
        tap("Проверить")
        tap("Создать корм")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.size == 1 && !vm.busy }
        val composition = compose.onNodeWithText("Состав кормосмеси").performScrollTo()
        val collapsedHeight = sourceCardHeight("Состав кормосмеси", expanded = false)
        assertEquals(400.0, checkNotNull(vm.ui.value).state.batches.single().remainingCost, 0.0)
        compose.onNode(hasAnyAncestor(isDialog()) and (hasText("400 ₽", substring = true)
            or hasText("₽/кг", substring = true))).assertDoesNotExist()
        val recipients = compose.onNodeWithText("Получатели - 2 головы")
        val schedule = compose.onNode(hasText("Вручную") and hasAnyAncestor(isDialog()))
        assertTrue(schedule.getUnclippedBoundsInRoot().bottom <= composition.getUnclippedBoundsInRoot().top)
        composition.assert(!hasText("Ячмень", substring = true) and !hasText("Овёс", substring = true)
            and !hasText("₽", substring = true))
        compose.onNodeWithText("Осталось").assertDoesNotExist()
        fun gap() = recipients.getUnclippedBoundsInRoot().top - composition.getUnclippedBoundsInRoot().bottom
        val collapsedGap = gap()
        assertTrue(collapsedGap > 0.dp)
        screen("K5-mix-collapsed")
        compose.mainClock.autoAdvance = false
        val expandingGap = try {
            composition.performClick()
            compose.mainClock.advanceTimeBy(80)
            gap()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertTrue(collapsedGap < expandingGap && expandingGap < gap())
        assertTrue(sourceCardHeight("Состав кормосмеси", expanded = true) > collapsedHeight)
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("№", substring = true)).assertDoesNotExist()
        assertReviewRow("Стоимость партии", "400 ₽")
        val created = compose.onNodeWithText("Приготовлено").assertIsDisplayed()
        val left = compose.onNodeWithText("Осталось")
        assertTrue(created.getUnclippedBoundsInRoot().bottom <= left.getUnclippedBoundsInRoot().top)
        compose.onNode(hasText("10 порций") and hasAnyAncestor(isDialog())).assertExists()
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("₽", substring = true)
            and hasAnySibling(hasText("Приготовлено"))).assert(text("400 ₽"))
        for (percent in listOf("60", "40")) {
            compose.onNode(text("$percent %") or text("$percent%")).assertIsDisplayed()
        }
        for (source in listOf("Покупка", "Своя продукция")) {
            compose.onNodeWithContentDescription(source).assertIsDisplayed()
            compose.onNodeWithText(source, substring = true).assertDoesNotExist()
        }
        screen("K5-mix-expanded")
        pick("Состав кормосмеси")
        assertEquals(collapsedHeight, sourceCardHeight("Состав кормосмеси", expanded = false))
        compose.onNodeWithText("Приготовлено").assertDoesNotExist()
        compose.onNodeWithText("Осталось").assertDoesNotExist()
    }

    private fun openBatchDetails(id: Long) {
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.id == id }
        compose.runOnIdle { vm.open(FeedAction.DETAILS, checkNotNull(vm.ui.value).state.batches.single()) }
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
    }

    private fun openFeedForActions(automatic: Boolean) {
        val id = runBlocking {
            val state = repo.observe(1).first()
            val cow = state.animals.single { it.name == "Милка" }
            val portions = listOf(FeedPortion(cow.id, 4.0))
            val plan = if (automatic) FeedPlan(portions, automatic = true,
                start = LocalDate.now().plusDays(2).toString(), slots = listOf(FeedSlot("08:00", 4.0)))
            else FeedPlan(portions)
            val inputs = listOf("Овёс", "Ячмень").map { name ->
                FeedInput(state.stock.single { it.key.title == name }.key, 18.0)
            }
            repo.prepare(1, "Зерносмесь", inputs, Suffix.RUBLE, plan)
        }
        openBatchDetails(id)
    }

    private fun openFeedActions() {
        compose.onNodeWithContentDescription("Действия с кормом").assertIsDisplayed().performClick()
        compose.onNodeWithText("Действия с кормом").assertIsDisplayed()
        compose.onNodeWithText("Зерносмесь  ·  ", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Состав, вес, животные и выдача").assertDoesNotExist()
    }

    private fun openRecipeEditor() {
        pick("Изменить корм")
        compose.waitUntil(10000) { compose.onNodeWithText("Сохранить").isDisplayed() }
        compose.onNodeWithText("К животным").assertDoesNotExist()
        compose.onNode(headerBar).assertDoesNotExist()
    }

    private fun saveRecipe() {
        // The footer moves while Android dismisses the keyboard.
        compose.onNodeWithText("Сохранить").assertIsDisplayed().assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
    }

    @Test fun manualFeedActionsRequireConfirmation() {
        openFeedForActions(automatic = false)
        screen("K32-gear")
        openFeedActions()
        compose.onNodeWithText("Приостановить выдачу").assertIsNotEnabled()
        compose.onNodeWithText("Установлен ручной режим").assertExists()
        screen("K32-manual")
        tap("Закрыть")
        compose.onNodeWithText("Действия с кормом").assertDoesNotExist()
        openFeedActions()
        pick("Утилизировать")
        compose.onNodeWithText("Утилизировать корм?").assertIsDisplayed()
        compose.onNodeWithText("Количество").assertDoesNotExist()
        tap("Отмена")
        openFeedActions()
        pick("Удалить")
        compose.onNodeWithText("Удалить корм?").assertIsDisplayed()
        tap("Отмена")
        val batch = runBlocking { repo.observe(1).first().batches.single() }
        assertTrue(batch.events.isEmpty())
        assertEquals(36.0, batch.remaining, 0.0)

        runBlocking { repo.give(1, batch.id, checkNotNull(batch.plan).portions, "k32") }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.single()?.remaining == 32.0 }
        openFeedActions()
        compose.onNodeWithText("Удалить").assertIsEnabled()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        compose.onNodeWithText("Действия с кормом").assertDoesNotExist()
    }

    private val inConfirmation = hasAnyAncestor(isDialog()) and
        hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))

    private fun confirmationSummary(question: String, name: String, remaining: String) {
        compose.onNode(inHeader and text(question)).assertIsDisplayed()
        compose.onNode(inHeader and hasText(name, substring = true)).assertDoesNotExist()
        compose.onNode(inConfirmation and text(name)).assertIsDisplayed()
        compose.onNode(inConfirmation and text(remaining)).assertIsDisplayed()
    }

    @Test fun closingMilkDeletionShowsOneReturnInLitersAndKeepsBatch() {
        val id = runBlocking {
            addProduct("Молоко", 2.0, Suffix.LITERS)
            addProduct("Молоко", 3.0, Suffix.LITERS)
            val milk = repo.observe(1).first().stock.single { it.key.title == "Молоко" }
            repo.prepare(1, "Молочная порция", listOf(FeedInput(milk.key, 4.0, 1.1)), Suffix.RUBLE)
        }
        openBatchDetails(id)
        val before = runBlocking { repo.observe(1).first() }
        assertEquals(2, before.batches.single().ingredients.size)
        openFeedActions()
        pick("Удалить")
        confirmationSummary("Удалить корм?", "Молочная порция", "4,4 кг")
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("+", substring = true))
            .assert(text("+4 л")).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Отменятся выдачи", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Останутся без корма").assertDoesNotExist()
        screen("K32-delete-milk")
        compose.onNodeWithContentDescription("Закрыть").performClick()
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
        assertEquals(before, runBlocking { repo.observe(1).first() })
    }

    @Test fun deletingFeedWarnsOnlyForRecipientsWithoutAnotherAssignedBatch() {
        runBlocking {
            val calves = addCalves(3)
            val state = repo.observe(1).first()
            val cow = state.animals.single { it.name == "Милка" }
            val stock = state.stock.associateBy { it.key.title }
            val cowPortion = FeedPortion(cow.id, 2.0)
            repo.prepare(1, "Запас Милки", listOf(FeedInput(stock.getValue("Сено луговое").key, 10.0)),
                Suffix.RUBLE, FeedPlan(listOf(cowPortion)))
            repo.prepare(1, "Общая партия", listOf(FeedInput(stock.getValue("Ячмень").key, 20.0)),
                Suffix.RUBLE, FeedPlan(listOf(cowPortion, FeedPortion(calves, 3.0))))
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.size == 2 }
        tap("Общая партия")
        openFeedActions()
        pick("Удалить")
        compose.onNode(inConfirmation and text("Останутся без корма")).performScrollTo().assertIsDisplayed()
        compose.onNode(inConfirmation and hasText("Телята", substring = true)).performScrollTo().assertIsDisplayed()
        compose.onNode(inConfirmation and hasText("Милка", substring = true)).assertDoesNotExist()
        screen("K32-delete-recipients")
        tap("Отмена")
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
    }

    @Test fun cancelMilkMixDisposalShowsRemainingLitersAndMassWithoutChangingBatch() {
        val id = runBlocking {
            addProduct("Молоко", 2.0, Suffix.LITERS)
            addProduct("Молоко", 3.0, Suffix.LITERS)
            val state = repo.observe(1).first()
            val stock = state.stock.associateBy { it.key.title }
            val inputs = listOf(FeedInput(stock.getValue("Молоко").key, 4.0, 1.5),
                FeedInput(stock.getValue("Ячмень").key, 2.0))
            val batchId = repo.prepare(1, "Молочная смесь", inputs, Suffix.RUBLE)
            repo.give(1, batchId, listOf(FeedPortion(state.animals.first().id, 2.0)), "k32-milk")
            batchId
        }
        openBatchDetails(id)
        val before = runBlocking { repo.observe(1).first() }
        openFeedActions()
        pick("Утилизировать")
        confirmationSummary("Утилизировать корм?", "Молочная смесь", "6 кг")
        for (value in listOf("Молоко", "3 л", "4,5 кг", "Ячмень", "1,5 кг")) {
            compose.onNode(inConfirmation and text(value)).performScrollTo().assertIsDisplayed()
        }
        compose.onNode(inConfirmation and hasText("%", substring = true)).assertDoesNotExist()
        screen("K32-dispose-milk")
        tap("Отмена")
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
        assertEquals(before, runBlocking { repo.observe(1).first() })
    }

    @Test fun disposingRemainingFeedPreservesServingsAndIngredientDeductions() {
        val id = runBlocking {
            val state = repo.observe(1).first()
            val portions = listOf(FeedPortion(state.animals.single { it.name == "Милка" }.id, 4.0))
            val plan = FeedPlan(portions, automatic = true, start = LocalDate.now().plusDays(2).toString(),
                slots = listOf(FeedSlot("08:00", 4.0)))
            val inputs = listOf(
                FeedInput(state.stock.single { it.key.title == "Ячмень" }.key, 24.0),
                FeedInput(state.stock.single { it.key.title == "Овёс" }.key, 16.0)
            )
            val batchId = repo.prepare(1, "Зерносмесь", inputs, Suffix.RUBLE, plan)
            repo.give(1, batchId, portions, "k32-serving")
            batchId
        }
        openBatchDetails(id)
        val before = runBlocking { repo.observe(1).first() }
        openFeedActions()
        pick("Удалить")
        confirmationSummary("Удалить корм?", "Зерносмесь", "36 кг")
        compose.onNodeWithText("Вернётся на склад").performScrollTo().assertIsDisplayed()
        compose.onNode(text("+24 кг")).performScrollTo().assertIsDisplayed()
        compose.onNode(text("+16 кг")).performScrollTo().assertIsDisplayed()
        compose.onNode(inConfirmation and text("Останутся без корма")).performScrollTo().assertIsDisplayed()
        compose.onNode(inConfirmation and hasText("Милка", substring = true)).performScrollTo().assertIsDisplayed()
        compose.onNode(text("Отменятся выдачи на 4 кг и расходы на 40 ₽.")).performScrollTo().assertIsDisplayed()
        screen("K32-delete")
        tap("Отмена")
        assertEquals(before, runBlocking { repo.observe(1).first() })

        openFeedActions()
        pick("Утилизировать")
        confirmationSummary("Утилизировать корм?", "Зерносмесь", "36 кг")
        for (absent in listOf("Весь остаток в утиль", "Останется", "0 кг", "Останутся без корма", "Милка")) {
            compose.onNode(inConfirmation and text(absent)).assertDoesNotExist()
        }
        compose.onNode(inConfirmation and hasText("%", substring = true)).assertDoesNotExist()
        for (value in listOf("360 ₽", "Что будет списано", "Ячмень", "21,6 кг", "Овёс", "14,4 кг")) {
            compose.onNode(inConfirmation and text(value)).performScrollTo().assertIsDisplayed()
        }
        fun bounds(label: String) = compose.onNode(inConfirmation and text(label)).getUnclippedBoundsInRoot()
        val heading = bounds("Что будет списано")
        assertTrue(bounds("360 ₽").bottom <= heading.top)
        assertTrue(heading.bottom <= bounds("Ячмень").top && heading.bottom <= bounds("Овёс").top)
        compose.onNode(text("Выдачи на 4 кг и расходы на 40 ₽ сохранятся.")).performScrollTo().assertIsDisplayed()
        screen("K32-dispose")
        tap("Утилизировать")
        compose.waitUntil(10000) {
            !vm.busy && vm.editor == null && vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 0.0
        }
        compose.onNodeWithText("Утилизировать корм?").assertDoesNotExist()
        compose.onNodeWithText("Остаток корма").assertDoesNotExist()
        compose.onNodeWithText("Зерносмесь").assertDoesNotExist()
        compose.onNodeWithText("Нет готового корма").assertIsDisplayed()
        compose.onNodeWithContentDescription("Добавить корм").assertIsDisplayed()
        val after = runBlocking { repo.observe(1).first() }
        val batch = after.batches.single()
        assertEquals(before.stock, after.stock)
        assertEquals(before.batches.single().events, batch.events.filterNot { it.disposal })
        val disposal = batch.events.single { it.disposal }
        assertEquals(36.0, disposal.quantity, 0.0)
        assertEquals(360.0, disposal.cost, 0.0)
        assertEquals(null, batch.next)
    }

    @Test fun deletingUsedFeedRequiresConfirmationAndReturnsAllIngredients() {
        val initial = runBlocking { repo.observe(1).first().stock }
        openFeedForActions(automatic = true)
        val batch = checkNotNull(vm.ui.value).state.batches.single()
        runBlocking {
            repo.give(1, batch.id, checkNotNull(batch.plan).portions, "k32-used")
            repo.dispose(1, batch.id, 32.0)
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 0.0 }
        openFeedActions()
        pick("Удалить")
        compose.onNodeWithText("Удалить корм?").assertIsDisplayed()
        compose.onNodeWithText("Вернётся на склад").performScrollTo().assertIsDisplayed()
        compose.onAllNodes(text("+18 кг")).assertCountEquals(2)
        compose.onNodeWithText("Останутся без корма").assertDoesNotExist()
        compose.onNode(text("Отменятся выдачи на 4 кг и расходы на 50 ₽.")).assertExists()
        screen("K32-confirm")
        tap("Отмена")
        assertEquals(2, runBlocking { repo.observe(1).first().batches.single().events.size })
        openFeedActions()
        pick("Удалить")
        tap("Удалить корм")
        compose.waitUntil(10000) { !vm.busy && vm.ui.value?.state?.batches?.isEmpty() == true }
        compose.onNodeWithText("Удалить корм?").assertDoesNotExist()
        val restored = runBlocking { repo.observe(1).first().stock }
        for (row in initial) {
            val parts = restored.filter { it.key.copy(sourceId = null) == row.key.copy(sourceId = null) }
            assertEquals(row.available, parts.sumOf { it.available }, 1e-10)
            assertEquals(row.lots.sumOf { it.cost }, parts.flatMap { it.lots }.sumOf { it.cost }, 1e-10)
        }
    }

    @Test fun manualServingEditsRecipientsAndShowsTotalAboveStock() {
        openFeedForActions(automatic = false)
        val before = runBlocking { repo.observe(1).first() }
        openFeedActions()
        pick("Выдать корм сейчас")
        compose.onNode(inHeader and hasText("Вручную", substring = true)).assertDoesNotExist()
        val total = compose.onNodeWithText("Всего к выдаче").getUnclippedBoundsInRoot()
        assertTrue(total.bottom <= compose.onNodeWithText("В наличии").getUnclippedBoundsInRoot().top)
        compose.onNode(text("4 кг  ·  50 ₽")).assertExists()
        compose.onNode(text("На 1 голову\n50 ₽")).assertExists()
        compose.onNodeWithText("Изменить распределение").assertDoesNotExist()
        enter("Количество за один раз", "37")
        compose.onNodeWithText("Покормить 37 кг").assertIsNotEnabled()
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("₽", substring = true)).assertDoesNotExist()
        enter("Количество за один раз", "6")
        compose.onNodeWithContentDescription("Количество за один раз").performImeAction()
        compose.onNode(text("6 кг  ·  75 ₽")).assertExists()
        val heading = compose.onNodeWithText("Получатели - 1 голова").performScrollTo().getUnclippedBoundsInRoot()
        val edit = compose.onNodeWithText("Изменить").assertHasClickAction().getUnclippedBoundsInRoot()
        assertTrue(heading.right <= edit.left && heading.top < edit.bottom && heading.bottom > edit.top)
        pick("Изменить")
        compose.onNodeWithText("Кому выдать корм").assertIsDisplayed()
        pick("Зорька")
        tap("Назад")
        compose.onNodeWithText("Выдача корма").assertIsDisplayed()
        compose.onNodeWithText("Зорька").assertDoesNotExist()
        compose.onNodeWithContentDescription("Количество за один раз").assertTextContains("6")
        pick("Изменить")
        pick("Зорька")
        tap("Распределить")
        tap("К выдаче")
        compose.onNode(text("6 кг  ·  75 ₽")).assertExists()
        compose.onNodeWithText("Получатели - 2 головы").assertExists()
        compose.onAllNodesWithText("3 кг").assertCountEquals(2)
        compose.onNodeWithText("Покормить 6 кг").assertIsEnabled()
        compose.onNodeWithText("Отмена").assertIsDisplayed()
        screen("K9-give-edited")
        compose.onNodeWithText("Изменить распределение").assertDoesNotExist()
        compose.onNodeWithText("Со склада уже списано сырьё", substring = true).assertDoesNotExist()
        val after = runBlocking { repo.observe(1).first() }
        assertEquals(before.stock, after.stock)
        assertEquals(before.batches, after.batches)
    }

    @Test fun feedActionsOpenEditors() {
        openFeedForActions(automatic = false)
        val original = runBlocking { repo.observe(1).first().batches }
        openFeedActions()
        pick("Выдать корм сейчас")
        compose.onNodeWithText("Выдача корма").assertIsDisplayed()
        tap("Отмена")
        openFeedActions()
        compose.onNodeWithText("Состав и вес кормосмеси").assertExists()
        openRecipeEditor()
        compose.onNode(inHeader and text("Состав кормосмеси")).assertIsDisplayed()
        compose.onNodeWithText("Сохранить").assertIsEnabled()
        tap("Назад")
        openFeedActions()
        pick("Приготовить повторно")
        compose.onNode(hasText("Овёс") and hasText("Нет на складе"))
            .assert(!hasText("№", substring = true))
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("Овёс") and !hasText("Нет на складе"))
            .performScrollTo().assertIsEnabled().performClick()
        tap("Далее")
        compose.onNodeWithText("Состав кормосмеси").assertIsDisplayed()
        assertEquals(original, runBlocking { repo.observe(1).first().batches })
    }

    @Test fun editingMixChangesSameBatchAndKeepsFeeding() {
        openFeedForActions(automatic = true)
        val before = checkNotNull(vm.ui.value).state.batches.single()
        runBlocking { repo.give(1, before.id, checkNotNull(before.plan).portions, "edit-mix") }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.events?.size == 1 }
        openFeedActions()
        openRecipeEditor()
        // The reserved 18 kg and the free 32 kg are now separate purchase rows.
        compose.onNodeWithText("Партий: 2", substring = true).assertDoesNotExist()
        compose.onNodeWithText("25\u00a0₽/кг", substring = true).assertExists()
        screen("K32-edit-mix")
        pick("Изменить состав")
        pick("Сено луговое")
        tap("Далее")
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        enter("Название смеси", "Обновлённая смесь")
        val amounts = compose.onAllNodesWithContentDescription("Значение, кг")
        amounts[0].performScrollTo().assertTextContains("18")
        amounts[1].performScrollTo().assertTextContains("18").performTextReplacement("20")
        amounts[2].performScrollTo().performTextReplacement("3")
        amounts[2].performImeAction()
        saveRecipe()
        compose.waitUntil(10000) { !vm.busy && vm.ui.value?.state?.batches?.singleOrNull()?.quantity == 41.0 }
        val after = runBlocking { repo.observe(1).first().batches.single() }
        assertEquals(before.id, after.id)
        assertEquals("Обновлённая смесь", after.name)
        assertEquals(37.0, after.remaining, 0.0)
        assertEquals(3.0, after.ingredients.single { it.input.key.title == "Сено луговое" }.quantity, 0.0)
        assertEquals(before.plan, after.plan)
        assertEquals(before.next, after.next)
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
    }

    @Test fun editingSingleFeedReusesStockAndSavesWithoutRecipients() {
        val id = runBlocking {
            val hay = repo.observe(1).first().stock.single { it.key.title == "Сено луговое" }
            repo.prepare(1, "Старое название", listOf(FeedInput(hay.key, 50.0)), Suffix.RUBLE)
        }
        openBatchDetails(id)
        openFeedActions()
        compose.onNodeWithText("Продукт и вес").assertExists()
        openRecipeEditor()
        compose.onNode(inHeader and text("Корм из продукта")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Название корма").assertDoesNotExist()
        screen("K32-edit-single")
        enter("Количество на корм", "42")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        saveRecipe()
        compose.waitUntil(10000) { !vm.busy && vm.ui.value?.state?.batches?.singleOrNull()?.quantity == 42.0 }
        val state = runBlocking { repo.observe(1).first() }
        assertEquals(id, state.batches.single().id)
        assertEquals("Старое название", state.batches.single().name)
        assertEquals(null, state.batches.single().plan)
        assertEquals(8.0, state.stock.single { it.key.title == "Сено луговое" }.available, 0.0)

        openFeedActions()
        openRecipeEditor()
        pick("Изменить продукт")
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("Сено луговое"))
            .performScrollTo().assertIsEnabled().performClick()
        pick("Овёс")
        tap("Далее")
        enter("Количество на корм", "12")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        saveRecipe()
        compose.waitUntil(10000) { !vm.busy && vm.ui.value?.state?.batches?.singleOrNull()?.quantity == 12.0 }
        val replaced = runBlocking { repo.observe(1).first() }
        assertEquals(id, replaced.batches.single().id)
        assertEquals("Овёс", replaced.batches.single().name)
        assertEquals("Овёс", replaced.batches.single().ingredients.single().input.key.title)
        assertEquals(50.0, replaced.stock.single { it.key.title == "Сено луговое" }.available, 0.0)
        assertEquals(38.0, replaced.stock.single { it.key.title == "Овёс" }.available, 0.0)
    }

    @Test fun scheduledFeedActionsPauseAndResume() {
        openFeedForActions(automatic = true)
        val original = checkNotNull(vm.ui.value?.state?.batches?.single()?.plan)
        openFeedActions()
        compose.onNodeWithText("Остановить выдачу по расписанию").assertExists()
        screen("K32-scheduled")
        pick("Приостановить выдачу")
        compose.waitUntil(10000) { !vm.busy && vm.ui.value?.state?.batches?.single()?.plan?.paused == true }
        compose.onNodeWithText("Действия с кормом").assertDoesNotExist()
        openFeedActions()
        compose.onNodeWithText("Вернуть прежнее расписание").assertExists()
        screen("K32-paused")
        pick("Возобновить выдачу")
        compose.waitUntil(10000) { !vm.busy && vm.ui.value?.state?.batches?.single()?.plan == original }
        compose.onNodeWithText("Действия с кормом").assertDoesNotExist()
    }

    private val literAmount = SemanticsMatcher("Количество в литрах") { node ->
        node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
            .any { Regex("""\d[ \u00a0]*л\b""").containsMatchIn(it.text) }
    }

    @Test fun singleProductDetailsShowNameAboveQuantityAndMass() {
        val id = runBlocking {
            addProduct("3333", 1.0, Suffix.PIECES)
            val key = repo.observe(1).first().stock.single { it.key.title == "3333" }.key
            repo.prepare(1, "Разовая порция", listOf(FeedInput(key, 1.0, 11.0)), Suffix.RUBLE)
        }
        openBatchDetails(id)
        val details = hasAnyAncestor(isDialog())
        compose.onNode(details and hasText("Источник")).assertDoesNotExist()
        val name = compose.onNode(details and text("3333"), useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed()
        val amount = compose.onNode(details and text("1 шт. → 11 кг"), useUnmergedTree = true)
            .assertIsDisplayed()
        assertTrue(name.getUnclippedBoundsInRoot().bottom <= amount.getUnclippedBoundsInRoot().top)
        screen("K5-single-product")
    }

    @Test fun purchasedFeedDetailsKeepFullBatchCostAfterFeeding() {
        val id = runBlocking {
            val state = repo.observe(1).first()
            val oats = state.stock.single { it.key.title == "Овёс" }.key
            val portions = listOf(FeedPortion(state.animals.first().id, 2.0))
            val id = repo.prepare(1, "Зерновой корм", listOf(FeedInput(oats, 10.0)), Suffix.RUBLE, FeedPlan(portions))
            repo.give(1, id, portions, "oats")
            id
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remainingCost == 200.0 }
        openBatchDetails(id)
        val details = hasAnyAncestor(isDialog())
        val header = compose.onNode(details and hasText("Овёс")).performScrollTo()
        val collapsedHeight = sourceCardHeight("Овёс", expanded = false)
        header.performClick()
        assertTrue(sourceCardHeight("Овёс", expanded = true) > collapsedHeight)
        compose.onNode(details and hasText("№", substring = true)).assertDoesNotExist()
        assertReviewRow("Стоимость партии", "250 ₽")
        screen("K5-purchased-after-feeding")
        header.performScrollTo().performClick()
        assertEquals(collapsedHeight, sourceCardHeight("Овёс", expanded = false))
    }

    @Test fun milkDetailsShowMassAfterFeedingWithoutPricesOrReceipt() {
        val id = runBlocking {
            addProduct("Молоко", 2.0, Suffix.LITERS)
            addProduct("Молоко", 3.0, Suffix.LITERS)
            val state = repo.observe(1).first()
            val milk = state.stock.single { it.key.title == "Молоко" }
            assertEquals(2, milk.lots.size)
            val cow = state.animals.single { it.name == "Милка" }
            val plan = FeedPlan(listOf(FeedPortion(cow.id, 6.0)))
            val id = repo.prepare(1, "Молочная порция", listOf(FeedInput(milk.key, 5.0, 1.2)), Suffix.RUBLE, plan)
            repo.give(1, id, listOf(FeedPortion(cow.id, 2.4)), "milk")
            id
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 3.6 }
        openBatchDetails(id)
        val details = hasAnyAncestor(isDialog())
        compose.onNode(details and text("3,6 кг")).assertIsDisplayed()
        compose.onNode(details and text("из 6 кг")).assertIsDisplayed()
        compose.onNodeWithText("Осталось 3,6 кг. На полную порцию нужно 6 кг.").assertIsDisplayed()
        compose.onAllNodes(details and text("6 кг")).assertCountEquals(2)
        compose.onNodeWithText("Получатели - 1 голова").assertExists()
        val source = compose.onNode(details and hasText("Молоко")).assertIsDisplayed()
        source.assert(hasContentDescription("Своя продукция"))
        source.assert(text("5 л → 6 кг"))
        screen("K5-milk")
        source.performClick()
        for (absent in listOf("Выдано ", "Из своего хозяйства", "Ориентировочно до", "Склад", "₽")) {
            compose.onNode(hasAnyAncestor(isDialog()) and hasText(absent, substring = true)).assertDoesNotExist()
        }
        compose.onNode(details and hasText("0 порций")).performScrollTo().assertIsDisplayed()
        compose.onNode(details and literAmount).assert(hasText("Молоко"))
        screen("K5-milk-expanded")
    }

    @Test fun automaticMilkShowsLitersOnlyAtSourceAndFeedsInKilograms() {
        val id = runBlocking {
            addProduct("Молоко", 1.0, Suffix.LITERS)
            val state = repo.observe(1).first()
            val milk = state.stock.single { it.key.title == "Молоко" }
            val plan = FeedPlan(listOf(FeedPortion(state.animals.first().id, 0.005)), automatic = true,
                start = LocalDate.now().plusDays(1).toString(), slots = listOf(FeedSlot("08:00", 0.005)))
            repo.prepare(1, "Молоко", listOf(FeedInput(milk.key, 1.0, 1.0)), Suffix.RUBLE, plan)
        }
        openBatchDetails(id)
        val details = hasAnyAncestor(isDialog())
        compose.onNode(details and text("1 кг")).assertIsDisplayed()
        compose.onNode(details and text("из 1 кг")).assertIsDisplayed()
        compose.onNode(details and hasText("Ежедневно в 08:00")).assert(text("0,005 кг"))
        compose.onNodeWithText("Получатели - 1 голова").assertExists()
        compose.onAllNodes(details and text("0,005 кг")).assertCountEquals(2)
        compose.onNode(details and literAmount).assert(hasText("Молоко")).performScrollTo().performClick()
        compose.onNode(details and text("200 порций")).assertIsDisplayed()
        compose.onNode(details and literAmount).assert(hasText("Молоко")).assert(text("1 л → 1 кг"))
        screen("K5-liter-auto")
    }

    @Test fun expandedMixtureShowsDebitedUnitsAndMass() {
        val id = runBlocking {
            addProduct("Молоко", 2.0, Suffix.LITERS)
            addProduct("Молоко", 3.0, Suffix.LITERS)
            addProduct("Тыква", 2.0, Suffix.PIECES)
            addProduct("Кукуруза")
            addProduct("Отруби")
            val stock = repo.observe(1).first().stock.associateBy { it.key.title }
            assertEquals(2, stock.getValue("Молоко").lots.size)
            fun input(name: String, amount: Double, kgPerUnit: Double? = null) =
                FeedInput(stock.getValue(name).key, amount, kgPerUnit)
            repo.prepare(1, "Смесь", listOf(
                input("Молоко", 5.0, 1.2), input("Ячмень", 4.0), input("Тыква", 2.0, 0.5),
                input("Овёс", 3.0), input("Сено луговое", 2.0), input("Кукуруза", 2.5), input("Отруби", 1.5)
            ), Suffix.RUBLE)
        }
        openBatchDetails(id)
        assertEquals(75.0, checkNotNull(vm.ui.value).state.batches.single().remainingCost, 0.0)
        pick("Состав кормосмеси")
        val details = hasAnyAncestor(isDialog())
        compose.onNode(details and hasText("₽", substring = true)).assert(text("75 ₽"))
        assertReviewRow("Стоимость партии", "75 ₽")
        compose.onNode(details and hasText("№", substring = true)).assertDoesNotExist()
        compose.onNode(details and hasText("Списано", substring = true)).assertDoesNotExist()
        val ingredients = listOf(
            Triple("Молоко", "5 л → 6 кг", "30 %"),
            Triple("Ячмень", "4 кг", "20 %"),
            Triple("Тыква", "2 шт. → 1 кг", "5 %"),
            Triple("Овёс", "3 кг", "15 %"),
            Triple("Сено луговое", "2 кг", "10 %"),
            Triple("Кукуруза", "2,5 кг", "12,5 %"),
            Triple("Отруби", "1,5 кг", "7,5 %")
        )
        for ((title, amount, share) in ingredients) {
            compose.onNode(details and text(amount) and hasAnySibling(hasText(title))).assertExists()
            compose.onNode(details and text(share)).assertExists()
        }
        compose.onNode(details and text("5 л → 6 кг")).performScrollTo().assertIsDisplayed()
        compose.onNode(details and text("4 кг")).assertIsDisplayed()
        compose.onNode(details and text("2 шт. → 1 кг")).assertIsDisplayed()
        screen("K5-milk-mix")
    }

    @Test fun litersWithoutRecordedWeightDoNotImplyKilogramsOrShowZeroPurchasePrice() {
        val id = runBlocking {
            ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
                title = "Сыворотка", count = 5.0, countSuffix = Suffix.LITERS, price = 0.0, priceAll = 0.0,
                day = 15, month = 12, year = 2026, category = null, idPT = 1))
            val state = repo.observe(1).first()
            val key = state.stock.single { it.key.title == "Сыворотка" }.key
            val plan = FeedPlan(listOf(FeedPortion(state.animals.first().id, 1.0)))
            repo.prepare(1, "Запас сыворотки", listOf(FeedInput(key, 5.0)), Suffix.RUBLE, plan)
        }
        openBatchDetails(id)
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("Сыворотка")).assert(hasContentDescription("Покупка"))
            .assert(text("5 л · масса не указана")).performClick()
        compose.onNode(hasAnyAncestor(isDialog()) and hasText("5 порций")).performScrollTo().assertIsDisplayed()
        for (absent in listOf("кг", "₽", "Склад")) {
            compose.onNode(hasAnyAncestor(isDialog()) and hasText(absent, substring = true)).assertDoesNotExist()
        }
        screen("K5-legacy-liters")
    }

    @Test fun automaticDetailsCountHeadsAndForecastLastScheduledServing() {
        val first = LocalDate.now().plusDays(2)
        val id = runBlocking {
            val calves = addCalves(12)
            val state = repo.observe(1).first()
            val barley = state.stock.single { it.key.title == "Ячмень" }
            val cow = state.animals.single { it.name == "Милка" }
            val plan = FeedPlan(listOf(FeedPortion(calves, 3.0), FeedPortion(cow.id, 1.0)),
                automatic = true, start = first.toString(), everyDays = 2, slots = listOf(FeedSlot("08:00", 4.0)))
            repo.prepare(1, "Утренний корм", listOf(FeedInput(barley.key, 12.0)), Suffix.RUBLE, plan)
        }
        openBatchDetails(id)
        val last = first.plusDays(4).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        compose.onNodeWithText("Ориентировочно до $last").assertIsDisplayed()
        compose.onNodeWithText("Получатели - 13 голов").assertExists()
        compose.onNodeWithText("На 12 голов").performScrollTo().assertIsDisplayed()
        screen("K5-auto-group")
        openFeedActions()
        pick("Выдать корм сейчас")
        compose.onNodeWithText("Выдача корма").assertIsDisplayed()
        compose.onNode(inHeader and hasText("Вручную", substring = true)).assertDoesNotExist()
        compose.onNodeWithText("Получатели - 13 голов").assertExists()
        compose.onNodeWithText("На 12 голов", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("На 1 голову", substring = true).performScrollTo().assertIsDisplayed()
        screen("K9-give-group")
    }

    @Test fun editScheduleAndRecipientsDirectlyFromDetails() {
        allocateMix()
        tap("Проверить")
        tap("Создать корм")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.size == 1 && !vm.busy }
        compose.onNode(hasText("Вручную") and hasAnyAncestor(isDialog())).performScrollTo().performClick()
        compose.onNodeWithText("Кому выдать корм").assertDoesNotExist()
        compose.onNodeWithText("Проверить").assertDoesNotExist()
        pick("Автоматически")
        screen("K5-edit-time")
        tap("Сохранить")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.single()?.plan?.automatic == true && !vm.busy }
        val before = checkNotNull(runBlocking { repo.observe(1).first().batches.single().plan })
        assertEquals(4.0, before.slots.single().quantity, 0.0)
        assertEquals(2, before.portions.size)

        pick("Изменить")
        compose.onNodeWithText("Кому выдать корм").assertIsDisplayed()
        pick("Дойные коровы")
        compose.onNodeWithText("Сохранить").assertIsNotEnabled()
        pick("Дойные коровы")
        pick("Милка")
        screen("K5-edit-recipients")
        tap("Сохранить")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.single()?.plan?.portions?.size == 1 && !vm.busy }
        compose.onNodeWithText("Остаток корма").assertIsDisplayed()
        val state = runBlocking { repo.observe(1).first() }
        val after = checkNotNull(state.batches.single().plan)
        assertEquals(before.copy(portions = after.portions), after)
        assertEquals(state.animals.single { it.name == "Зорька" }.id, after.portions.single().animalId)
        assertEquals(4.0, after.portions.single().quantity, 0.0)
        assertEquals(40.0, state.batches.single().remaining, 0.0)
        screen("K5-changed")
        pick("Ежедневно в 08:00")
        compose.onNodeWithText("Кому выдать корм").assertDoesNotExist()
        compose.onNodeWithContentDescription("Количество за одну выдачу").assertTextContains("4")
        pick("Вручную")
        tap("Назад")
        compose.onNodeWithText("История выдач").assertIsDisplayed()
        assertEquals(after, runBlocking { repo.observe(1).first().batches.single().plan })
    }

    private fun mixTop() {
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("Вручную")))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -10000f) }
        val name = compose.onNodeWithContentDescription("Название смеси").assertIsDisplayed()
        val toggle = compose.onNodeWithText("Вручную").assertIsDisplayed()
        val heading = compose.onNodeWithText("Состав").assertIsDisplayed()
        assertTrue(name.getUnclippedBoundsInRoot().bottom <= toggle.getUnclippedBoundsInRoot().top)
        assertTrue(toggle.getUnclippedBoundsInRoot().bottom <= heading.getUnclippedBoundsInRoot().top)
    }

    private fun assertPurchaseDetails(date: String, price: String) {
        compose.onNodeWithText(date, substring = true).assert(hasText("$price\u00a0₽/кг", substring = true))
        compose.onNode(hasText("Покупка", substring = true) or hasText("№", substring = true)).assertDoesNotExist()
    }

    @Test fun mixIngredientDetailsStayCenteredInBothModesWithoutReceiptNumbers() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Овёс")
        pick("Ячмень")
        tap("Далее")
        fun checkRows(unit: String) {
            assertPurchaseDetails("15.12.2026", "25")
            val amounts = compose.onAllNodesWithContentDescription("Значение, $unit").assertCountEquals(2)
            val subtitles = compose.onAllNodesWithText("Остаток ", substring = true).assertCountEquals(2)
            listOf("Овёс", "Ячмень").forEachIndexed { index, title ->
                val top = compose.onNodeWithText(title).getUnclippedBoundsInRoot().top
                val bottom = subtitles[index].getUnclippedBoundsInRoot().bottom
                val field = amounts[index].getUnclippedBoundsInRoot()
                val offset = (top + bottom - field.top - field.bottom) / 2f
                assertTrue("$title ($unit): $offset", offset in (-1).dp..1.dp)
            }
        }
        checkRows("%")
        screen("K2-ingredients-percent")
        pick("Вручную")
        checkRows("кг")
        screen("K2-ingredients-manual")
    }

    @Test fun switchingFromOneProductDoesNotReuseQuantityTextAsAPercent() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Ячмень")
        tap("Далее")
        enter("Количество на корм", "0,000")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        tap("Назад")
        pick("Овёс")
        tap("Далее")
        compose.onAllNodesWithContentDescription("Значение, %").assertCountEquals(2).assertAll(hasText(""))
    }

    @Test fun addingSecondProductPreservesEnteredQuantityInManualMix() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Ячмень")
        tap("Далее")
        enter("Количество на корм", "12")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        tap("Назад")
        pick("Овёс")
        tap("Далее")
        val amounts = compose.onAllNodesWithContentDescription("Значение, кг").assertCountEquals(2)
        amounts[0].assertTextContains("12")
        amounts[1].assertTextContains("")
    }

    @Test fun removingProductFromPercentMixKeepsRemainingQuantityInKilograms() {
        fillMix()
        tap("Назад")
        pick("Ячмень")
        tap("Далее")
        compose.onNode(inHeader and text("Корм из продукта")).assertIsDisplayed()
        compose.onNodeWithContentDescription("Количество на корм").assertTextContains("16")
        compose.onNodeWithContentDescription("Название корма").assertDoesNotExist()
        tap("К животным")
        pick("Без получателей")
        compose.onNodeWithText("Овёс").assertIsDisplayed()
        compose.onNodeWithText("Зерносмесь").assertDoesNotExist()
    }

    @Test fun removingTwoProductsFromEqualThirdsKeepsExactlyOneKilogram() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Сено луговое")
        pick("Ячмень")
        pick("Овёс")
        tap("Далее")
        enter("Общий вес партии", "3")
        compose.onNodeWithContentDescription("Общий вес партии").performImeAction()
        pick("Поровну")
        tap("Назад")
        pick("Сено луговое")
        pick("Овёс")
        tap("Далее")
        compose.onNodeWithContentDescription("Количество на корм").assertTextContains("1", substring = false)
    }

    @Test fun equalMixSharesKeepBatchWeightAndAreOnlyOfferedInPercentMode() {
        fillMix()
        assertPurchaseDetails("15.12.2026", "25")
        compose.onNodeWithText("60% - 24\u00a0кг", substring = true).assertExists()
        compose.onNodeWithText("40% - 16\u00a0кг", substring = true).assertExists()
        val shares = compose.onAllNodesWithContentDescription("Значение, %")
        compose.onNodeWithText("Изменить").assertDoesNotExist()
        pick("Поровну")
        shares.assertCountEquals(2).assertAll(hasText("50"))
        compose.onNodeWithContentDescription("Общий вес партии").assertTextContains("40")
        compose.onNodeWithText("К животным").assertIsEnabled()
        val equalParts = compose.onAllNodesWithText("50% - 20\u00a0кг", substring = true)
        equalParts.assertCountEquals(2)
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("Вручную")))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 10000f) }
        val total = compose.onNode(text("40 кг")).assertIsDisplayed().getUnclippedBoundsInRoot()
        for (index in 0..1) {
            assertTrue(total.bottom <= equalParts[index].assertIsDisplayed().getUnclippedBoundsInRoot().top)
        }
        screen("K2-mix-summary")
        mixTop()
        screen("K2-equal-percent")

        pick("Вручную")
        compose.onNodeWithText("Поровну").assertDoesNotExist()
        compose.onNodeWithText("Изменить").assertDoesNotExist()
        compose.onAllNodesWithContentDescription("Значение, кг").assertCountEquals(2).assertAll(hasText("20"))
        equalParts.assertCountEquals(2)
        compose.onNodeWithText("К животным").assertIsEnabled()
        mixTop()
        screen("K2-equal-manual")
    }

    private fun text(value: String) = SemanticsMatcher(value) { node ->
        node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
            .any { it.text.replace('\u00a0', ' ') == value }
    }

    private fun assertSingleHeader(title: String, stock: String, total: String? = null) {
        compose.onNodeWithContentDescription("Переименовать корм").assertDoesNotExist()
        compose.onNodeWithContentDescription("Название корма").assertDoesNotExist()
        val name = compose.onNodeWithText(title).assertHasNoClickAction().getUnclippedBoundsInRoot()
        val amount = compose.onNode(text(stock)).getUnclippedBoundsInRoot()
        assertTrue(name.right <= amount.left)
        if (total != null) {
            val cost = compose.onNode(text(total)).getUnclippedBoundsInRoot()
            assertTrue(name.right <= cost.left)
        }
    }

    private val portionsInKg = "Порции для животных будут указаны в кг."

    private fun assertSingleSummary(
        quantity: String, cost: String? = null, calculation: String? = null, converted: Boolean = false
    ) {
        if (converted) {
            compose.onNodeWithText("На корм").assertExists()
            compose.onNode(text(quantity)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(portionsInKg).assertExists()
            assertEquals(Color(0xFF00765B), textLayout(text(portionsInKg)).layoutInput.style.color)
        } else {
            compose.onNodeWithText("На корм").assertDoesNotExist()
            compose.onNode(text(quantity)).assertDoesNotExist()
            compose.onNodeWithText(portionsInKg).assertDoesNotExist()
        }
        compose.onNode(text("−$quantity")).assertDoesNotExist()
        compose.onNodeWithText("Доступно").assertDoesNotExist()
        compose.onNodeWithText("Останется").assertDoesNotExist()
        if (cost == null) {
            compose.onNodeWithText("Стоимость корма").assertDoesNotExist()
        } else {
            compose.onNodeWithText("Стоимость корма").assertExists()
            compose.onNode(text(cost)).assertExists()
            compose.onNode(text(checkNotNull(calculation))).performScrollTo().assertIsDisplayed()
        }
    }

    private fun assertSameSummaryStyle(first: String, second: String) {
        val expected = textLayout(text(first)).layoutInput.style
        val actual = textLayout(text(second)).layoutInput.style
        assertEquals(second, expected.fontSize, actual.fontSize)
        assertEquals(second, expected.fontWeight, actual.fontWeight)
        assertEquals(second, expected.fontFamily, actual.fontFamily)
        assertEquals(second, expected.color, actual.color)
    }

    @Test fun purchasedPiecesShowOneConvertedQuantityAndItsCost() {
        runBlocking {
            ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
                title = "Тыква", count = 22.0, countSuffix = Suffix.PIECES, price = 22.0, priceAll = 484.0,
                day = 28, month = 12, year = 2026, category = null, idPT = 1))
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 4 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Тыква")
        tap("Далее")
        assertSingleHeader("Тыква", "22 шт.", "484 ₽")
        enter("Количество на корм", "12")
        enter("Масса 1 шт.", "22")
        compose.onNodeWithContentDescription("Масса 1 шт.").performImeAction()
        compose.onNodeWithText("К животным").assertIsEnabled()
        compose.onNode(text("12 шт. × 22 кг = 264 кг")).assertExists()
        assertSingleSummary("264 кг", "264 ₽", "264 кг × 1 ₽/кг", converted = true)
        assertSameSummaryStyle("На корм", "Стоимость корма")
        assertSameSummaryStyle("264 кг", "264 ₽")
        screen("K27-purchase-pieces")

        enter("Количество на корм", "22")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        compose.onNodeWithText("К животным").assertIsEnabled()
        compose.onNodeWithText("На корм").assertExists()
        compose.onNode(text("484 кг")).assertExists()
        compose.onNode(text("22 шт. × 22 кг = 484 кг")).assertExists()
        compose.onNodeWithText("Стоимость корма").assertExists()
        compose.onAllNodes(text("484 ₽")).assertCountEquals(2)
        compose.onNode(text("484 кг × 1 ₽/кг")).performScrollTo().assertIsDisplayed()
        screen("K27-purchase-full")
    }

    @Test fun purchasedPiecesReviewPricesOnlyTheFullServingWeight() {
        runBlocking {
            ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
                title = "Тыква", count = 5.0, countSuffix = Suffix.PIECES, price = 30.0, priceAll = 150.0,
                day = 28, month = 12, year = 2026, category = null, idPT = 1))
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 4 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Тыква")
        tap("Далее")
        enter("Количество на корм", "3")
        enter("Масса 1 шт.", "1,5")
        compose.onNodeWithContentDescription("Масса 1 шт.").performImeAction()
        tap("К животным")
        pick("Зорька")
        tap("Далее")
        enter("Количество за одну выдачу", "1")
        compose.onNodeWithContentDescription("Количество за одну выдачу").performImeAction()
        tap("Проверить")
        compose.onAllNodesWithText("Тыква").assertCountEquals(1)
        assertReviewRow("Пересчёт", "−3 шт. → 4,5 кг")
        assertReviewPortions("4 порции", "1 кг")
        assertReviewRow("Стоимость партии", "90 ₽")
        // The extra half kilogram belongs to the batch, not to the four full servings.
        assertReviewRow("Цена за порцию", "20 ₽")
        screen("K7-review-pieces")
    }

    @Test fun freePurchaseShowsQuantityWithoutFeedCost() {
        runBlocking {
            ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
                title = "Отруби", count = 10.0, countSuffix = Suffix.KILOGRAM, price = 0.0, priceAll = 0.0,
                day = 28, month = 12, year = 2026, category = null, idPT = 1))
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 4 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Отруби")
        tap("Далее")
        enter("Количество на корм", "3")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        compose.onNodeWithText("К животным").assertIsEnabled()
        assertSingleSummary("3 кг")
        compose.onNode(text("3 кг × 0 ₽/кг")).assertDoesNotExist()
    }

    @Test fun singleProductLitersRequireMassAndConvertEnteredQuantity() {
        runBlocking { addProduct("Молоко", 9.0, Suffix.LITERS) }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 4 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Молоко")
        tap("Далее")
        val next = compose.onNodeWithText("К животным")
        fun fill(label: String, value: String) {
            enter(label, value)
            compose.onNodeWithContentDescription(label).performImeAction()
            compose.onNodeWithText("Корм из продукта").performTouchInput { click() }
        }
        fill("Количество на корм", "4")
        next.assertIsNotEnabled()
        compose.onNodeWithText("Укажите массу в килограммах.").assertIsDisplayed()
        compose.onNodeWithText("Вес появится после ввода массы.").assertIsDisplayed()
        compose.onNodeWithText(portionsInKg).assertDoesNotExist()
        compose.onNode(text("— кг")).assertExists()
        compose.onNodeWithText("Без массы в кг продолжить нельзя.").assertIsDisplayed()
        screen("K27-missing")

        fill("Масса 1 л", "0")
        next.assertIsNotEnabled()
        fill("Масса 1 л", "1,03")
        next.assertIsEnabled()
        assertSingleHeader("Молоко", "9 л")
        assertSingleSummary("4,12 кг", converted = true)
        compose.onNode(text("4 л × 1,03 кг = 4,12 кг")).assertIsDisplayed()
        compose.onNodeWithText(portionsInKg).performScrollTo().assertIsDisplayed()
        screen("K27-valid")

        fill("Масса 1 л", "")
        next.assertIsNotEnabled()
        compose.onNodeWithText(portionsInKg).assertDoesNotExist()
        compose.onNode(text("— кг")).assertExists()
        fill("Масса 1 л", "1,03")
        fill("Количество на корм", "10")
        next.assertIsNotEnabled()
        fill("Количество на корм", "4")
        tap("К животным")
        pick("Без получателей")
        compose.onNode(text("−4 л → 4,12 кг")).assertIsDisplayed()
        screen("K27-liter-review")
    }

    @Test fun kilogramCardDoesNotReopenProductSelection() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Ячмень")
        tap("Далее")
        compose.onNodeWithText("Ячмень").assertHasNoClickAction().performTouchInput { click() }
        compose.onNodeWithText("Корм из продукта").assertIsDisplayed()
        assertSingleHeader("Ячмень", "50 кг")
        assertSingleSummary("— кг")
        screen("K27-kg")
        tap("Назад")
        compose.onNodeWithText("Добавить корм").assertIsDisplayed()
    }

    @Test fun singleProductRequiresMassForPiecesButNotGramsOrTons() {
        runBlocking {
            addProduct("Тыква", 5.0, Suffix.PIECES)
            addProduct("Отруби", 2000.0, Suffix.GRAM)
            addProduct("Силос", 3.0, Suffix.TONS)
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 6 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        fun select(title: String, quantity: String) {
            pick(title)
            tap("Далее")
            enter("Количество на корм", quantity)
            compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        }
        val next = compose.onNodeWithText("К животным")
        fun checkMass(title: String, quantity: String, expected: String) {
            select(title, quantity)
            compose.onNodeWithContentDescription("Масса 1", substring = true).assertDoesNotExist()
            assertSingleSummary(expected)
            compose.onNodeWithText(" × ", substring = true).assertDoesNotExist()
            next.assertIsEnabled()
            tap("Назад")
            pick(title)
        }
        checkMass("Отруби", "500", "0,5 кг")
        checkMass("Силос", "1", "1000 кг")
        select("Тыква", "1")
        next.assertIsNotEnabled()
        enter("Масса 1 шт.", "0,000001")
        compose.onNodeWithContentDescription("Масса 1 шт.").performImeAction()
        next.assertIsEnabled()
        assertSingleSummary("0,000001 кг", converted = true)
        compose.onNode(text("1 шт. × 0,000001 кг = 0,000001 кг")).assertExists()
        enter("Масса 1 шт.", "2")
        compose.onNodeWithContentDescription("Масса 1 шт.").performImeAction()
        next.assertIsEnabled()
        compose.onNode(text("1 шт. × 2 кг = 2 кг")).performScrollTo().assertIsDisplayed()
        screen("K27-pieces")
        assertSingleHeader("Тыква", "5 шт.")
        assertSingleSummary("2 кг", converted = true)
        next.assertIsEnabled()
    }

    private fun assertIngredientFields(first: DpRect, second: DpRect) {
        // FermaFieldPair учитывает доступную ширину внутри карточки с её отступами.
        val available = second.right - first.left
        if (available < 290.dp * compose.density.fontScale.coerceAtLeast(1f)) {
            assertEquals(first.left, second.left)
            assertEquals(first.right, second.right)
            assertEquals(10f, (second.top - first.bottom).value, 1f)
        } else {
            assertEquals(first.top, second.top)
            assertEquals(12f, (second.left - first.right).value, 1f)
        }
    }

    @Test fun manualMixRequiresMassForPiecesAndLiters() {
        runBlocking {
            addProduct("Тыква", 222.0, Suffix.PIECES)
            addProduct("Молоко", 9.0, Suffix.LITERS)
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 5 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        listOf("Тыква", "Молоко", "Ячмень", "Овёс").forEach { pick(it) }
        tap("Далее")
        val mixName = "Тыква + Молоко + Ячмень + Овёс"
        compose.onNode(inHeader and text(mixName)).assertIsDisplayed()
        assertProgress(33)
        pick("Вручную")
        assertProgress(33)
        val quantity = compose.onNodeWithContentDescription("Значение, шт.").getUnclippedBoundsInRoot()
        val weight = compose.onNodeWithContentDescription("Масса 1 шт.").getUnclippedBoundsInRoot()
        assertIngredientFields(quantity, weight)
        enter("Значение, шт.", "2")
        enter("Значение, л", "4")
        val kilograms = compose.onAllNodesWithContentDescription("Значение, кг")
        kilograms[0].performScrollTo().performTextReplacement("3,88")
        kilograms[1].performScrollTo().performTextReplacement("8")

        val next = compose.onNodeWithText("К животным")
        fun mass(unit: String, value: String) {
            enter("Масса 1 $unit", value)
            compose.onNodeWithContentDescription("Масса 1 $unit").performImeAction()
        }
        fun checkMissing(unit: String, otherMass: String, screenshot: String) {
            mixTop()
            compose.onNodeWithText(otherMass).assertIsDisplayed()
            compose.onNodeWithText("—\u00a0кг").assertIsDisplayed()
            val warning = compose.onNodeWithText("Укажите массу 1 $unit", substring = true)
            warning.assertIsDisplayed()
            next.assertIsNotEnabled()
            compose.onNodeWithText("Проценты").assertIsNotEnabled()
            assertTrue(warning.getUnclippedBoundsInRoot().bottom <= next.getUnclippedBoundsInRoot().top)
            screen(screenshot)
            kilograms[1].performScrollTo().assertIsDisplayed()
            warning.assertIsDisplayed()
        }

        mass("шт.", "2")
        checkMissing("л", "4\u00a0кг", "K28-missing-liter")
        mass("л", "1,03")
        mass("шт.", "")
        checkMissing("шт.", "4,12\u00a0кг", "K28-missing-piece")
        mass("шт.", "2")
        mixTop()
        compose.onNodeWithText("Укажите массу 1", substring = true).assertDoesNotExist()
        compose.onNodeWithText("—\u00a0кг").assertDoesNotExist()
        next.assertIsEnabled()
        screen("K28-valid")

        next.performClick()
        pick("Без получателей")
        assertProgress(100)
        compose.onNodeWithText("−2 шт. → 4 кг").assertIsDisplayed()
        compose.onNodeWithText("−4 л → 4,12 кг").assertIsDisplayed()
        compose.onNodeWithText("кг →", substring = true).assertDoesNotExist()
        compose.onAllNodesWithContentDescription("Своя продукция").assertCountEquals(3)
        compose.onNodeWithContentDescription("Покупка").assertExists()
        screen("K28-review")
    }

    @Test fun switchingMixModeDoesNotAssumeOneKilogramPerPiece() {
        runBlocking { addProduct("Тыква", 20.0, Suffix.PIECES) }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.size == 4 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Тыква")
        pick("Ячмень")
        tap("Далее")
        pick("Поровну")
        enter("Общий вес партии", "10")
        compose.onNodeWithText("Вручную").assertIsNotEnabled()
        compose.onNodeWithText("К животным").assertIsNotEnabled()
        enter("Масса 1 шт.", "2")
        pick("Вручную")
        compose.onNodeWithContentDescription("Значение, шт.").assertTextContains("2.5")
        compose.onNodeWithContentDescription("Значение, кг").assertTextContains("5")
        enter("Масса 1 шт.", "")
        compose.onNodeWithText("Проценты").assertIsNotEnabled()
        enter("Масса 1 шт.", "2")
        pick("Проценты")
        compose.onNodeWithContentDescription("Общий вес партии").assertTextContains("10")
        compose.onAllNodesWithContentDescription("Значение, %").assertCountEquals(2).assertAll(hasText("50"))
        compose.onNodeWithText("К животным").assertIsEnabled()

        val weight = compose.onNodeWithContentDescription("Масса 1 шт.")
        enter("Масса 1 шт.", "2,125")
        weight.assertTextContains("2,125")
        val shares = compose.onAllNodesWithContentDescription("Значение, %")
        shares[0].performScrollTo().performTextReplacement("33,33")
        shares[0].assertTextContains("33,33").performTextReplacement("33,333")
        shares[0].assertTextContains("33,33")
        shares[1].performScrollTo().performTextReplacement("66.67")
        val accepted = hasText("66.67") or hasText("66,67")
        shares[1].assert(accepted).performTextReplacement("66.678")
        shares[1].assert(accepted).performImeAction()
        compose.onNodeWithText("К животным").assertIsEnabled()
        mixTop()
        val mass = weight.getUnclippedBoundsInRoot()
        val share = shares[0].getUnclippedBoundsInRoot()
        val nextShare = shares[1].getUnclippedBoundsInRoot()
        assertIngredientFields(mass, share)
        assertTrue(share.bottom <= nextShare.top)
        if (mass.top == share.top) assertTrue(mass.right <= nextShare.left)
        compose.onNodeWithText("Доля").assertIsDisplayed()
        screen("K28-percent")
    }

    @Test fun manualMixRestoresPreviousQuantityAfterShortage() {
        fillMix()
        pick("Вручную")
        val first = compose.onAllNodesWithContentDescription("Значение, кг")[0]
        first.assertTextContains("24").performScrollTo().performTextReplacement("52")
        first.performImeAction()
        compose.onNodeWithText("К животным").assertIsNotEnabled()
        compose.onNodeWithText("Не хватает 2", substring = true).performScrollTo().assertIsDisplayed()
        screen("K2-shortage")
        pick("Вернуть 24 кг")
        first.assertTextContains("24")
        compose.onNodeWithText("К животным").assertIsEnabled()
        screen("K2-restored")
        assertEquals(150.0, runBlocking { repo.observe(1).first().stock.sumOf { it.available } }, 0.0)
    }

    @Test fun groupNormTracksFrequencyUntilSharesAreEdited() {
        fillMix()
        tap("К животным")
        pick("Дойные коровы")
        tap("Распределить")
        pick("Рассчитать по суточным нормам")
        val amount = compose.onNodeWithContentDescription("Количество за одну выдачу")
        val calculated = compose.onNodeWithText("Рассчитано по суточным нормам")
        amount.assertTextContains("8")
        calculated.assertExists()
        tap("К выдаче")
        pick("Автоматически")
        compose.onNodeWithContentDescription("Раз в день").performScrollTo().performClick()
        compose.onNode(hasText("2") and hasAnyAncestor(isPopup())).performClick()
        compose.onNodeWithText("8 кг/день").performScrollTo().assertIsDisplayed()
        tap("Назад")
        compose.onNodeWithText("Списание корма").assertDoesNotExist()
        compose.onNodeWithText("Распределение").assertIsDisplayed()
        amount.assertTextContains("4")
        calculated.assertExists()
        compose.onAllNodesWithText("2 кг × 2 выдачи", substring = true).assertCountEquals(2)
        val shares = compose.onAllNodesWithContentDescription("Значение, %")
        shares[0].performScrollTo().performTextReplacement("70")
        calculated.assertDoesNotExist()
        shares[1].performScrollTo().performTextReplacement("30")
        shares[1].performImeAction()
        compose.onNodeWithText("Рассчитать по суточным нормам").assertExists()
        compose.onNodeWithText("К выдаче").assertIsEnabled()
        compose.onNodeWithText("Милка").performScrollTo().assertIsDisplayed()
        screen("K3-deviation")

        pick("Вручную")
        val kilograms = compose.onAllNodesWithContentDescription("Значение, кг").assertCountEquals(2)
        kilograms[0].performScrollTo().performTextReplacement("12")
        kilograms[1].performScrollTo().performTextReplacement("1")
        kilograms[1].performImeAction()
        compose.onNodeWithText("92,31% порций × 2 выдачи").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("7,69% порций × 2 выдачи").performScrollTo().assertIsDisplayed()
        screen("K3-manual-count")
    }

    @Test fun mixReviewRoundsHalfKopeckEquallyForKilogramAndServing() {
        fillMix()
        pick("Вручную")
        val amounts = compose.onAllNodesWithContentDescription("Значение, кг")
        amounts[0].performScrollTo().performTextReplacement("5,9196")
        amounts[1].performScrollTo().performTextReplacement("0,0804")
        amounts[1].performImeAction()
        tap("К животным")
        pick("Зорька")
        tap("Далее")
        enter("Количество за одну выдачу", "1")
        compose.onNodeWithContentDescription("Количество за одну выдачу").performImeAction()
        tap("Проверить")
        assertReviewRow("Стоимость партии", "2,01 ₽")
        assertReviewRow("Цена за единицу", "0,34 ₽/кг")
        assertReviewRow("Цена за порцию", "0,34 ₽")
    }

    @Test fun variableServingReviewShowsCountWeightAndPriceRanges() {
        allocateMix(byHerd = true)
        pick("Автоматически")
        compose.onNodeWithContentDescription("Раз в день").performScrollTo().performClick()
        compose.onNode(hasText("2") and hasAnyAncestor(isPopup())).performClick()
        pick("Разные размеры порций")
        enter("Порция в 18:00", "6")
        compose.onNodeWithContentDescription("Порция в 18:00").performImeAction()
        tap("Проверить")
        assertReviewPortions("8 порций", "4–6 кг")
        assertReviewRow("Стоимость партии", "400 ₽")
        assertReviewRow("Цена за порцию", "40–60 ₽")
        screen("K17-variable-review")
        compose.onNode(text("08:00 — 4 кг, 18:00 — 6 кг")).performScrollTo().assertIsDisplayed()
    }

    @Test fun automaticTwoServingsShowDailyUsageBeforeSaving() {
        allocateMix(byHerd = true)
        pick("Автоматически")
        compose.onNodeWithContentDescription("Раз в день").performScrollTo().performClick()
        compose.onNode(hasText("2") and hasAnyAncestor(isPopup())).performClick()
        compose.onNodeWithText("8 кг/день").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("По 4 кг за раз", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Дата окончания").assertIsDisplayed()
        compose.onNodeWithContentDescription("Дополнительные настройки").assertDoesNotExist()
        compose.onNodeWithText("Указать дату окончания").assertDoesNotExist()
        // Between the two slots, ten full servings span six calendar dates instead of five.
        compose.onNode(hasText("5 дней") or hasText("6 дней")).assertIsDisplayed()
        screen("K17-schedule")
        tap("Назад")
        compose.onNodeWithText("8 кг").assertIsDisplayed()
        compose.onAllNodesWithText("2 кг × 2 выдачи", substring = true).assertCountEquals(2)
        screen("K16-herd")
        compose.onNodeWithContentDescription("Изменить режим выдачи").performClick()
        tap("Проверить")
        compose.onNode(hasText("40 кг", substring = true) and
            (hasText("5 дней", substring = true) or hasText("6 дней", substring = true))).assertIsDisplayed()
        assertReviewPortions("10 порций", "4 кг")
        screen("K17-review")
        tap("Создать корм")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.size == 1 && !vm.busy }
        val batch = runBlocking { repo.observe(1).first().batches.single() }
        assertEquals(listOf(4.0, 4.0), checkNotNull(batch.plan).slots.map { it.quantity })
        assertEquals(40.0, batch.remaining, 0.0)
        compose.onNodeWithText("Первая выдача").assertDoesNotExist()
        val history = compose.onNodeWithText("История выдач").assertIsDisplayed()
        val row = compose.onNodeWithText("Состав кормосмеси").getUnclippedBoundsInRoot()
        val button = history.getUnclippedBoundsInRoot()
        assertTrue(button.left <= row.left + 1.dp && button.right >= row.right - 1.dp)
        compose.onNodeWithText("Покормить").assertDoesNotExist()
        screen("K17-details")
        compose.onNodeWithContentDescription("Вернуться").performClick()
        pick("Зерносмесь")
        history.assertIsDisplayed()
        compose.onNodeWithText("Первая выдача").assertDoesNotExist()
    }

    @Test fun sameNamePurchasesStaySeparateAndReserveTheSelectedPrice() {
        val later = runBlocking {
            ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
                title = "Овёс", count = 10.0, countSuffix = Suffix.KILOGRAM, price = 40.0, priceAll = 400.0,
                day = 19, month = 12, year = 2026, category = null, idPT = 1))
        }
        compose.waitUntil(10000) { vm.ui.value?.state?.stock?.count { it.key.title == "Овёс" } == 2 }
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        compose.onAllNodesWithText("Овёс").assertCountEquals(2)
        compose.onNodeWithText("№", substring = true).assertDoesNotExist()
        val selected = compose.onNode(hasText("Овёс") and hasText("19.12.2026", substring = true))
        selected.performScrollTo().assert(hasText("40\u00a0₽/кг", substring = true) and text("400 ₽")).performClick()
        tap("Далее")
        assertSingleHeader("Овёс", "10 кг", "400 ₽")
        assertSingleSummary("— кг")
        compose.onNodeWithText("19.12.2026", substring = true).assertExists()
        enter("Количество на корм", "8")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        assertSingleSummary("8 кг", "320 ₽", "8 кг × 40 ₽/кг")
        screen("K27-purchase-kg")
        tap("К животным")
        pick("Без получателей")
        compose.onNode(text("320 ₽")).assertExists()
        tap("Создать корм")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.cost == 320.0 }
        runBlocking {
            val saved = repo.observe(1).first()
            val rows = saved.stock.filter { it.key.title == "Овёс" }
            assertEquals(2.0, rows.single { it.key.sourceId == later }.available, 0.0)
            assertEquals(50.0, rows.single { it.key.sourceId != later }.available, 0.0)
            assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
        }
    }

    @Test fun singleProductReviewShowsCostAndDaysAndEditsRecipe() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Овёс")
        tap("Далее")
        enter("Количество на корм", "12")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        tap("К животным")
        pick("Зорька")
        tap("Далее")
        pick("Рассчитать по суточной норме")
        pick("Автоматически")
        tap("Проверить")
        val title = compose.onNodeWithText("Овёс").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertReviewPortions("3 порции", "4 кг")
        assertReviewRow("Стоимость партии", "300 ₽")
        assertReviewRow("Цена за порцию", "100 ₽")
        val edit = compose.onNodeWithContentDescription("Изменить состав").assertIsDisplayed()
        val bounds = edit.getUnclippedBoundsInRoot()
        assertTrue((bounds.top + bounds.bottom) / 2f <= (title.top + title.bottom) / 2f + 4.dp)
        assertTrue(bounds.left >= title.right)
        compose.onNode(hasText("12 кг", substring = true) and hasText("3 дня", substring = true)).assertIsDisplayed()
        compose.onNodeWithText("Изменить состав").assertDoesNotExist()
        compose.onNodeWithText("Остаток на складе уменьшится", substring = true).assertDoesNotExist()
        screen("K7-review-auto")
        edit.performClick()
        compose.onNodeWithContentDescription("Количество на корм").assertTextContains("12")
        assertSingleHeader("Овёс", "50 кг", "1250 ₽")
        enter("Количество на корм", "10")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        assertSingleSummary("10 кг", "250 ₽", "10 кг × 25 ₽/кг")
        tap("К животным")
        pick("Без получателей")
        compose.onNodeWithText("Овёс").assertIsDisplayed()
        compose.onNodeWithText("10 кг").assertIsDisplayed()
        compose.onNode(text("250 ₽")).assertIsDisplayed()
        for (label in listOf("Количество порций", "Одна порция", "Цена за порцию")) {
            compose.onNodeWithText(label).assertDoesNotExist()
        }
        compose.onNodeWithText("3 дня", substring = true).assertDoesNotExist()
        screen("K7-review-edited")
    }

    @Test fun oneProductOneAnimalManualServingOnlyReducesPreparedStock() {
        compose.onNodeWithContentDescription("Добавить корм").performClick()
        pick("Сено луговое")
        tap("Далее")
        enter("Количество на корм", "12")
        compose.onNodeWithContentDescription("Количество на корм").performImeAction()
        assertSingleSummary("12 кг")
        screen("K1-hay")
        tap("К животным")
        pick("Зорька")
        tap("Далее")
        compose.onNodeWithText("Кормление").assertIsDisplayed()
        assertProgress(83)
        compose.onNodeWithText("Порция за одну выдачу").assertIsDisplayed()
        compose.onNodeWithText("Зорька").assertHasNoClickAction()
        compose.onNodeWithText("Выдача только по кнопке «Покормить»", substring = true).assertExists()
        compose.onNodeWithText("100", substring = true).assertDoesNotExist()
        pick("Рассчитать по суточной норме")
        compose.onNodeWithText("Рассчитано по суточной норме").assertIsDisplayed()
        compose.onNodeWithContentDescription("Количество за одну выдачу").assertTextContains("4")
        screen("K7-norm")
        enter("Количество за одну выдачу", "2")
        compose.onNodeWithContentDescription("Количество за одну выдачу").performImeAction()
        compose.onNodeWithText("Рассчитано по суточной норме").assertDoesNotExist()
        compose.onNodeWithText("Рассчитать по суточной норме").assertExists()
        compose.onNodeWithText("6 порций").performScrollTo().assertIsDisplayed()
        screen("K7-serving")
        tap("Проверить")
        compose.onNode(text("12 кг")).assertIsDisplayed()
        assertReviewPortions("6 порций", "2 кг")
        compose.onNodeWithText("Стоимость партии").assertDoesNotExist()
        compose.onNodeWithText("Цена за порцию").assertDoesNotExist()
        compose.onNodeWithContentDescription("Изменить состав").assertHasClickAction()
        screen("K7-review")
        tap("Создать корм")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 12.0 && !vm.busy }
        screen("K8-details")
        tap("Покормить")
        compose.onNodeWithText("10 кг").performScrollTo().assertIsDisplayed()
        screen("K8-confirm")
        tap("Покормить 2 кг")
        compose.waitUntil(10000) { vm.ui.value?.state?.batches?.singleOrNull()?.remaining == 10.0 && !vm.busy }
        val state = runBlocking { repo.observe(1).first() }
        assertEquals(38.0, state.stock.single { it.key.title == "Сено луговое" }.available, 0.0)
        assertEquals("Зорька", state.batches.single().events.single().shares.single().name)
        screen("K8-after")
    }

    @Test fun searchAndScheduleFiltersCanBeCleared() {
        compose.onNodeWithContentDescription("Фильтры").performClick()
        pick("Автоматически")
        compose.onNodeWithText("Автоматически").assertIsSelected()
        compose.onNodeWithText("Сбросить").assertIsEnabled()
        screen("K12-filters")
        tap("Показать")
        tap("Сбросить фильтры")
        compose.onNodeWithText("Корм").assertIsDisplayed()
        compose.onNodeWithContentDescription("Поиск").performClick()
        compose.onNodeWithContentDescription("Поиск корма…").performTextReplacement("Сено")
        compose.onNodeWithText("Ничего не найдено").assertIsDisplayed()
        compose.onNodeWithContentDescription("Очистить поиск").performClick()
        compose.onNodeWithText("Нет готового корма").assertIsDisplayed()
    }
}
