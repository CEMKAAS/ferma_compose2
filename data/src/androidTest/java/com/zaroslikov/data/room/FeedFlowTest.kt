package com.zaroslikov.data.room

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.ExpensesRepositoryImpl
import com.zaroslikov.data.room.repository.FeedRepositoryImpl
import com.zaroslikov.data.room.table.animal.AnimalCountTable
import com.zaroslikov.data.room.table.animal.AnimalPregnancyTable
import com.zaroslikov.data.room.table.animal.AnimalTable
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.ferma.ExpensesAnimalTable
import com.zaroslikov.data.room.table.ferma.FeedBatchTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.data.room.table.ferma.WriteOffTable
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.models.enums.PregnancyStatus
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class FeedFlowTest {
    private lateinit var db: AppDatabase
    private lateinit var feed: FeedRepositoryImpl
    private val kg = Suffix.KILOGRAM
    private val rub = Suffix.RUBLE
    private val own = FeedKey("Овёс", ProductOrigin.ADD, kg)
    private val bought = FeedKey("Зерно", ProductOrigin.EXPENSES, kg)
    private val day = LocalDate.now()

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java
        ).build()
        feed = FeedRepositoryImpl(db)
        runBlocking {
            for (project in 1L..2L) db.projectDao().insertProject(
                ProjectTable(id = project, title = "Ферма $project", date = "", dateEnd = "", mode = true,
                    archive = false, imagePath = null, currentIcon = null)
            )
        }
    }

    @After
    fun close() = db.close()

    private suspend fun purchase(legacy: Boolean = false, unit: Suffix = kg): Long {
        val date = day.minusDays(2)
        return ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(
            DomainExpensesTable(
                title = bought.title, count = 10.0, countSuffix = unit, price = 20.0, priceAll = 200.0,
                day = date.dayOfMonth, month = date.monthValue, year = date.year, category = null,
                isFood = legacy, isShowFood = legacy, idPT = 1,
                feedFood = if (legacy) 1.5 else null, feedFoodSuffix = if (legacy) Suffix.KILOGRAM_DAY else null
            )
        )
    }

    private suspend fun animal(name: String): Long {
        val id = db.animalDao().insertAnimalTable(
            AnimalTable(name = name, type = "Коза", date = day.toString(), dateFactory = null,
                isGroup = false, sex = false, note = "", archive = false, foodDay = 1.0,
                foodDaySuffix = Suffix.KILOGRAM_DAY, idPT = 1)
        )
        db.animalCountDao().insertAnimalCountTable(
            AnimalCountTable(count = "1", suffix = Suffix.HEADS, date = day.toString(),
                note = "", version = AnimalCountVersion.ADD, animalId = id)
        )
        return id
    }

    private suspend fun mix(): Long {
        db.addDao().insert(
            AddTable(title = own.title, count = 8.0, day = day.dayOfMonth, month = day.monthValue,
                year = day.year, price = 0.0, countSuffix = kg, priceSuffix = rub,
                category = null, animalId = null, note = "", idPT = 1)
        )
        purchase()
        return feed.prepare(1, "Смесь", listOf(FeedInput(own, 6.0), FeedInput(bought, 4.0)), rub)
    }

    private suspend fun state(): FeedState = withTimeout(5_000) { feed.observe(1).first() }

    private suspend fun remainingStock() = state().stock.groupBy { it.key.copy(sourceId = null) }
        .mapValues { (_, rows) -> rows.sumOf { it.available } }

    @Test
    fun recipientsTrackActivePregnancyWithoutReopeningFeed() = runBlocking {
        val goat = animal("Белка")
        animal("Марта")
        val pregnancies = db.animalPregnancyDao()
        var pregnancyId = 0L
        val updates = mutableListOf<List<Long>>()
        withTimeout(5_000) {
            feed.observe(1).take(3).collect { state ->
                updates.add(state.animals.filter { it.pregnant }.map { it.id })
                when (updates.size) {
                    1 -> pregnancyId = pregnancies.insertPregnancy(AnimalPregnancyTable(
                        animalId = goat, species = AnimalSpecies.GOAT, matingDate = "01.01.2025",
                        status = PregnancyStatus.ACTIVE, idPT = 1))
                    2 -> pregnancies.closeAsBirth(pregnancyId, "01.06.2025", 1, 0, 0, "")
                }
            }
        }
        assertEquals(listOf(emptyList(), listOf(goat), emptyList()), updates)
    }

    @Test
    fun convertsEarlyWriteOffsAndUnlocksOnlyTheCancelledShareOfAnOldReceipt() = runBlocking {
        val source = purchase()
        suspend fun oldBatch(name: String): Long {
            val id = db.feedDao().insert(FeedBatchTable(projectId = 1, name = name, quantity = 3.0,
                suffix = kg, cost = 60.0, currency = rub, created = day.atStartOfDay().toString()))
            val movement = db.feedDao().writeOff(WriteOffTable(
                title = bought.title, count = 3.0, countSuffix = kg, price = null, priceAll = null,
                priceSuffix = rub, productOrigin = bought.origin, category = "На корм",
                day = day.dayOfMonth, month = day.monthValue, year = day.year,
                status = false, note = "Приготовлено — $name", idPT = 1))
            db.feedDao().insert(FeedIngredientTable(batchId = id, writeOffId = movement, sourceId = source,
                title = bought.title, origin = bought.origin, suffix = kg, amount = 3.0, quantity = 3.0,
                cost = 60.0, allocated = 0.0))
            return id
        }
        val first = oldBatch("Ранний")
        val second = oldBatch("Поздний")
        repeat(2) { feed.refresh() }
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
        assertEquals(4.0, remainingStock().getValue(bought), 0.0)
        feed.cancel(1, first)
        val locked = db.feedDao().linkedPurchases(1).single()
        assertEquals(3.0, locked.count, 0.0)
        assertEquals(60.0, locked.priceAll!!, 0.0)
        assertEquals(locked.id, db.feedDao().components(second).single().sourceId)
        assertEquals(7.0, remainingStock().getValue(bought), 0.0)
        for (row in state().stock) assertFalse(db.expensesDao().isFeedLinked(checkNotNull(row.key.sourceId)))
        feed.give(1, second, listOf(FeedPortion(animal("Марта"), 3.0)), "finish")
        assertEquals(3.0, db.writeOffDao().getAllWriteOffItems(1).first().single().count, 0.0)
        assertEquals(7.0, db.warehouseDao().getCurrentExpensesWarehouse(1).first().sumOf { it.count }, 0.0)
    }

    @Test
    fun splitsOnlyTheChosenPurchaseAndProtectsItsExactCost() = runBlocking {
        val first = purchase()
        val other = ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
            title = bought.title, count = 10.0, countSuffix = kg, price = 301.01, priceAll = null,
            day = day.dayOfMonth, month = day.monthValue, year = day.year, category = null, idPT = 1))
        val stock = state().stock
        assertEquals(setOf(first, other), stock.map { it.key.sourceId }.toSet())
        val selected = stock.single { it.key.sourceId == other }
        val goat = animal("Белка")
        db.expensesAnimalDao().insertExpensesAnimal(ExpensesAnimalTable(
            idExpenses = other, idAnimal = goat, percentExpenses = 25.0, idPT = 1))
        val id = feed.prepare(1, "Дорогое зерно", listOf(FeedInput(selected.key, 3.0)), rub)
        val locked = checkNotNull(db.feedDao().components(id).single().sourceId)
        val purchases = db.expensesDao().getAllExpensesItems(1).first().associateBy { it.id }
        assertEquals(3, purchases.size)
        assertEquals(90.30, purchases.getValue(locked).price, 1e-10)
        assertEquals(210.71, purchases.getValue(other).price, 1e-10)
        assertEquals(200.0, purchases.getValue(first).priceAll!!, 1e-10)
        assertEquals(3.0, purchases.getValue(locked).count, 0.0)
        assertEquals(7.0, purchases.getValue(other).count, 0.0)
        assertEquals(25.0, db.feedDao().legacyShares(locked, 1).single().percentExpenses, 0.0)
        assertEquals(90.30, state().batches.single().cost, 1e-10)
        assertTrue(runCatching { db.expensesDao().deleteExpensesById(locked) }.exceptionOrNull() is FeedSourceLocked)
        assertFalse(db.expensesDao().isFeedLinked(other))
        db.expensesDao().deleteExpensesById(other)
        assertEquals(10.0, state().stock.single().available, 0.0)
        feed.give(1, id, listOf(FeedPortion(goat, 3.0)), "finish")
        assertEquals(67.72, db.feedDao().exportShares().single().charged, 1e-10)
        assertTrue(db.expensesDao().isFeedLinked(locked))
        assertEquals(10.0, db.warehouseDao().getCurrentExpensesWarehouse(1).first().sumOf { it.count }, 0.0)
    }

    @Test
    fun entirelyDiscardedBatchHasOnlyScrapAndDoesNotChargeRecipients() = runBlocking {
        val id = mix()
        val stock = remainingStock()
        feed.dispose(1, id, 10.0)
        val row = db.writeOffDao().getAllWriteOffItems(1).first().single()
        assertFalse(row.status)
        assertEquals("Утилизация корма", row.category)
        assertEquals(10.0, row.count, 0.0)
        assertTrue(db.feedDao().exportShares().isEmpty())
        assertEquals(stock, remainingStock())
        assertEquals(2.0, db.warehouseDao().getCurrentBalanceWarehouse(1).first().sumOf { it.count }, 0.0)
        assertEquals(6.0, db.warehouseDao().getCurrentExpensesWarehouse(1).first().sumOf { it.count }, 0.0)
    }

    @Test
    fun recipientsKeepAppearanceAndPerHeadUnitsAlongsideTotalDailyKg() = runBlocking {
        val goat = AnimalTable(name = "Марта", type = "Коза", date = day.toString(), dateFactory = null,
            isGroup = false, sex = false, note = "", archive = false, foodDay = 250.0,
            foodDaySuffix = Suffix.GRAM_DAY, idPT = 1, breed = "Зааненская",
            imagePath = "marta.jpg", currentIcon = AppIcon.GOAT)
        db.animalDao().insertAnimalTable(goat)
        val groupId = db.animalDao().insertAnimalTable(
            goat.copy(name = "Козы", isGroup = true, breed = " ", imagePath = "")
        )
        db.animalCountDao().insertAnimalCountTable(
            AnimalCountTable(count = "3", suffix = Suffix.HEADS, date = day.toString(),
                note = "", version = AnimalCountVersion.ADD, animalId = groupId)
        )

        val recipients = state().animals
        val individual = recipients.single { !it.isGroup }
        assertEquals(false, individual.sex)
        assertEquals("Зааненская", individual.breed)
        assertEquals("marta.jpg", individual.imagePath)
        val group = recipients.single { it.isGroup }
        assertNull(group.sex)
        assertNull(group.breed)
        assertNull(group.imagePath)
        assertEquals(AppIcon.GOAT, group.currentIcon)
        assertEquals(250.0, group.foodDay, 0.0)
        assertEquals(Suffix.GRAM_DAY, group.foodDaySuffix)
        assertEquals(0.75, group.dailyKg, 0.0)
    }

    @Test
    fun reservesUntilClosedThenWritesOffOnlyServedShare() = runBlocking {
        val id = mix()
        val goat = animal("Белка")
        val movements = db.writeOffDao().getAllWriteOffItems(1)
        assertTrue("При создании нужен только резерв", movements.first().isEmpty())
        feed.give(1, id, listOf(FeedPortion(goat, 6.0)), "one")
        assertTrue(movements.first().isEmpty())
        feed.dispose(1, id, 4.0)
        val rows = movements.first()
        val served = rows.filter { it.category == "На корм" }
        assertEquals(2, served.size)
        assertEquals(3.6, served.single { it.productOrigin == own.origin }.count, 1e-10)
        assertEquals(2.4, served.single { it.productOrigin == bought.origin }.count, 1e-10)
        val scrap = rows.single { it.category == "Утилизация корма" }
        assertFalse(scrap.status)
        assertEquals(4.0, scrap.count, 0.0)
        assertEquals(0.0, state().batches.single().remaining, 0.0)
        assertEquals(48.0, db.feedDao().exportShares().sumOf { it.charged }, 0.0)
        for (row in rows) {
            assertTrue(db.writeOffDao().isFeedLinked(row.id))
            assertTrue(runCatching { db.writeOffDao().deleteWriteOff(row.id) }.exceptionOrNull() is FeedSourceLocked)
        }
        feed.refresh()
        assertEquals(rows, movements.first())
    }

    @Test
    fun preparationWithScheduleReservesStockOnceBeforeFirstDelivery() = runBlocking {
        purchase()
        val tomorrow = day.plusDays(1)
        val plan = FeedPlan(
            portions = listOf(FeedPortion(animal("Марта"), 2.0)), automatic = true,
            start = tomorrow.toString(), slots = listOf(FeedSlot("08:00", 2.0))
        )
        val id = feed.prepare(1, "Зерно", listOf(FeedInput(bought, 6.0)), rub, plan)
        val batch = state().batches.single()
        assertEquals(id, batch.id)
        assertEquals(plan, batch.plan)
        assertEquals(tomorrow.atTime(8, 0).toString(), batch.next)
        assertEquals(6.0, batch.remaining, 0.0)
        assertTrue(batch.events.isEmpty())
        assertEquals(mapOf(bought to 4.0), remainingStock())
        feed.refreshAt(tomorrow.atTime(8, 0))
        assertEquals(4.0, state().batches.single().remaining, 0.0)
        assertEquals(mapOf(bought to 4.0), remainingStock())
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
        feed.refreshAt(tomorrow.plusDays(2).atTime(9, 0))
        val closed = db.writeOffDao().getAllWriteOffItems(1).first().single()
        assertEquals(6.0, closed.count, 0.0)
        assertEquals("На корм", closed.category)
        assertEquals(tomorrow.plusDays(2), LocalDate.of(closed.year, closed.month, closed.day))
        assertEquals(4.0, db.warehouseDao().getCurrentExpensesWarehouse(1).first().sumOf { it.count }, 0.0)
        feed.refreshAt(tomorrow.plusDays(3).atTime(9, 0))
        assertEquals(listOf(closed), db.writeOffDao().getAllWriteOffItems(1).first())
    }

    @Test
    fun invalidRecipientRollsBackPreparationAndWriteOff() = runBlocking {
        purchase()
        val before = state()
        val invalid = FeedPlan(listOf(FeedPortion(999L, 2.0)))
        val failure = runCatching {
            feed.prepare(1, "Зерно", listOf(FeedInput(bought, 6.0)), rub, invalid)
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertEquals(before, state())
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
        assertTrue(db.feedDao().exportIngredients().isEmpty())
        assertTrue(db.feedDao().exportPlans().isEmpty())
    }

    @Test
    fun legacyBagsWithoutMassAreNeverReducedByKilograms() = runBlocking {
        purchase(legacy = true, unit = Suffix.PIECES)
        feed.refreshAt(day.atTime(12, 0))
        val batch = state().batches.single()
        assertEquals(10.0, batch.remaining, 0.0)
        assertEquals(Suffix.PIECES, batch.suffix)
        assertNull(batch.next)
    }

    @Test
    fun gramsAlreadyWrittenOffReduceKilogramLotBeforeMixing() = runBlocking {
        purchase()
        db.feedDao().writeOff(com.zaroslikov.data.room.table.ferma.WriteOffTable(
            title = bought.title, count = 500.0, countSuffix = Suffix.GRAM, price = null,
            priceAll = null, priceSuffix = rub, category = null, productOrigin = bought.origin,
            day = 1, month = 1, year = 2026, status = false, note = "", idPT = 1
        ))
        assertEquals(9.5, remainingStock().getValue(bought), 0.0)
        assertTrue(runCatching { feed.prepare(1, "Лишнее", listOf(FeedInput(bought, 10.0)), rub) }.isFailure)
        feed.prepare(1, "Зерно", listOf(FeedInput(bought, 9.5)), rub)
        assertTrue(remainingStock().isEmpty())
        assertEquals(190.0, state().batches.single().cost, 0.0)
    }

    @Test
    fun mixedBatchAndPartialManualDeliveryAreProjectScopedAndIdempotent() = runBlocking {
        val first = animal("Зорька")
        val second = animal("Белка")
        val id = mix()
        val parts = listOf(FeedPortion(first, 1.5), FeedPortion(second, 0.5))
        val stock = mapOf(own to 2.0, bought to 6.0)
        assertEquals(stock, remainingStock())
        assertEquals(80.0, state().batches.single().cost, 0.0)
        assertTrue(runCatching { feed.give(2, id, parts, "wrong-project") }.isFailure)
        feed.assign(1, id, FeedPlan(parts))
        feed.refreshAt(day.plusDays(5).atTime(12, 0))
        assertTrue(state().batches.single().events.isEmpty())
        feed.give(1, id, parts, "manual-1")
        feed.give(1, id, parts, "manual-1")
        val batch = state().batches.single()
        assertEquals(8.0, batch.remaining, 0.0)
        assertEquals(64.0, batch.remainingCost, 0.0)
        val event = batch.events.single()
        assertNull(event.planned)
        assertEquals(mapOf(first to 12.0, second to 4.0), event.shares.associate { it.animalId to it.charged })
        assertEquals(stock, remainingStock())
        assertTrue(runCatching { feed.give(1, id, listOf(FeedPortion(first, 9.0)), "too-much") }.isFailure)
        assertEquals(8.0, state().batches.single().remaining, 0.0)
        assertTrue(runCatching { feed.cancel(2, id) }.isFailure)
        val project = db.projectDao().getProject(1).first()
        db.projectDao().updateProject(project.copy(archive = true))
        assertTrue(runCatching { feed.cancel(1, id) }.isFailure)
        assertEquals(batch, state().batches.single())
        db.projectDao().updateProject(project)
        feed.cancel(1, id)
        assertTrue(state().batches.isEmpty())
        assertEquals(mapOf(own to 8.0, bought to 10.0), remainingStock())
        assertTrue(db.feedDao().exportShares().isEmpty())
    }

    @Test
    fun cancelExhaustedBatchReversesOnlyItsScheduleChargesAndWriteOffs() = runBlocking {
        val id = mix()
        val other = feed.prepare(1, "Отдельная партия", listOf(FeedInput(bought, 2.0)), rub)
        val keep = state().batches.single { it.id == other }
        val otherIngredients = db.feedDao().components(other)
        val tomorrow = day.plusDays(1)
        val portions = listOf(FeedPortion(animal("Марта"), 2.0))
        feed.assign(1, id, FeedPlan(portions, automatic = true, start = tomorrow.toString(),
            slots = listOf(FeedSlot("08:00", 2.0))))
        feed.refreshAt(tomorrow.atTime(8, 0))
        feed.give(1, id, portions, "manual")
        feed.dispose(1, id, 6.0)
        val batch = state().batches.single { it.id == id }
        assertEquals(0.0, batch.remaining, 0.0)
        assertEquals(3, batch.events.size)
        assertEquals(32.0, db.feedDao().exportShares().sumOf { it.charged }, 0.0)
        assertEquals(3, db.writeOffDao().getAllWriteOffItems(1).first().size)

        feed.cancel(1, id)
        feed.refreshAt(tomorrow.plusDays(1).atTime(9, 0))
        assertEquals(listOf(keep), state().batches)
        assertEquals(mapOf(own to 8.0, bought to 8.0), remainingStock())
        assertEquals(otherIngredients, db.feedDao().exportIngredients())
        assertNull(otherIngredients.single().writeOffId)
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
        assertTrue(db.feedDao().exportPlans().isEmpty())
        assertTrue(db.feedDao().exportConsumptions().isEmpty())
        assertTrue(db.feedDao().exportShares().isEmpty())
    }

    @Test
    fun cancelLegacyFeedRestoresPurchaseWithoutRemigration() = runBlocking {
        val original = purchase(legacy = true)
        feed.refreshAt(day.atTime(12, 0))
        val batch = state().batches.single()
        assertEquals(original, batch.legacyId)
        feed.dispose(1, batch.id, 1.0)
        feed.cancel(1, batch.id)
        feed.refreshAt(day.plusDays(1).atTime(12, 0))
        assertTrue(state().batches.isEmpty())
        assertFalse(db.expensesDao().isFeedLinked(original))
        assertEquals(mapOf(bought to 10.0), remainingStock())
        assertEquals(original, state().stock.single().lots.single().id)
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
    }

    @Test
    fun editingFeedKeepsOriginalLotAfterLaterUsage() = runBlocking {
        val source = purchase()
        val inputs = listOf(FeedInput(bought.copy(sourceId = source), 10.0))
        val id = feed.prepare(1, "Корм", inputs, rub)
        feed.give(1, id, listOf(FeedPortion(animal("Марта"), 2.0)), "first")
        val original = db.feedDao().components(id)
        val before = state().batches.single()
        ExpensesRepositoryImpl(db.expensesDao()).insertExpenses(DomainExpensesTable(
            title = bought.title, count = 10.0, countSuffix = kg, price = 30.0, priceAll = 300.0,
            day = day.dayOfMonth, month = day.monthValue, year = day.year, category = null, idPT = 1))
        db.feedDao().writeOff(com.zaroslikov.data.room.table.ferma.WriteOffTable(
            title = bought.title, count = 10.0, countSuffix = kg, price = null, priceAll = null,
            priceSuffix = rub, category = null, productOrigin = bought.origin, day = day.dayOfMonth,
            month = day.monthValue, year = day.year, status = false, note = "", idPT = 1))
        assertEquals(source, feed.recipeStock(1, id).single().lots.single().id)
        feed.editRecipe(1, id, "Новый корм", inputs)
        assertEquals(before.copy(name = "Новый корм"), state().batches.single())
        assertEquals(original, db.feedDao().components(id))
        assertNull(original.single().writeOffId)
        assertNull(db.writeOffDao().getAllWriteOffItems(1).first().single().category)
        feed.editRecipe(1, id, "Новый корм", listOf(FeedInput(bought, 8.0)))
        val reserved = checkNotNull(db.feedDao().components(id).single().sourceId)
        assertEquals(8.0, db.expensesDao().getItemExpenses(reserved).first().count, 0.0)
        assertTrue(db.expensesDao().isFeedLinked(reserved))
        assertEquals(2.0, db.expensesDao().getItemExpenses(source).first().count, 0.0)
        assertEquals(160.0, state().batches.single().cost, 0.0)
        assertEquals(before.events, state().batches.single().events)
    }

    @Test
    fun editingFeedKeepsOriginalUnitsAfterKilogramReceipt() = runBlocking {
        purchase(unit = Suffix.GRAM)
        val grams = bought.copy(suffix = Suffix.GRAM)
        val id = feed.prepare(1, "Зерно", listOf(FeedInput(grams, 5.0)), rub)
        val kilos = purchase()
        val stock = feed.recipeStock(1, id)
        assertEquals(3, stock.size)
        val gramRows = stock.filter { it.key.suffix == Suffix.GRAM }
        assertEquals(10.0, gramRows.sumOf { it.available }, 1e-8)
        val inputs = gramRows.map { FeedInput(it.key, it.available) } +
            FeedInput(bought.copy(sourceId = kilos), 0.01)
        feed.editRecipe(1, id, "Зерно", inputs)
        assertEquals(3, db.feedDao().components(id).size)
        assertEquals(0.02, state().batches.single().quantity, 1e-9)
        assertEquals(9.99, remainingStock().getValue(bought), 1e-9)
    }

    @Test
    fun renamingImportedFeedPreservesItsBalanceAndLink() = runBlocking {
        purchase(legacy = true)
        feed.refreshAt(day.atTime(12, 0))
        val before = state()
        val batch = before.batches.single()
        feed.editRecipe(1, batch.id, "Старый корм", batch.ingredients.map { it.input })
        assertEquals(before.copy(batches = listOf(batch.copy(name = "Старый корм"))), state())
        feed.cancel(1, batch.id)
        assertEquals(mapOf(bought to 10.0), remainingStock())
    }

    @Test
    fun editingRecipeReusesReservedStockAndRollsBackInvalidChanges() = runBlocking {
        purchase()
        val id = feed.prepare(1, "Зерно", listOf(FeedInput(bought, 10.0)), rub)
        feed.give(1, id, listOf(FeedPortion(animal("Марта"), 3.0)), "one")
        feed.dispose(1, id, 1.0)
        val before = state()
        val receipts = db.writeOffDao().getAllWriteOffItems(1).first()
        assertTrue(before.stock.isEmpty())
        val editable = feed.recipeStock(1, id).single()
        assertEquals(10.0, editable.available, 0.0)
        assertEquals(200.0, editable.lots.single().cost, 0.0)
        assertTrue(runCatching { feed.recipeStock(2, id) }.isFailure)
        val changed = listOf(FeedInput(bought, 6.0))
        assertTrue(runCatching { feed.editRecipe(2, id, "Ошибка", changed) }.isFailure)
        for (invalid in listOf(3.5, 11.0)) {
            assertTrue(runCatching {
                feed.editRecipe(1, id, "Ошибка", listOf(FeedInput(bought, invalid)))
            }.isFailure)
        }
        assertEquals(before, state())
        assertEquals(receipts, db.writeOffDao().getAllWriteOffItems(1).first())

        feed.editRecipe(1, id, "Зерно для коз", changed)
        val after = state().batches.single()
        assertEquals(id, after.id)
        assertEquals("Зерно для коз", after.name)
        assertEquals(2.0, after.remaining, 0.0)
        assertEquals(40.0, after.remainingCost, 0.0)
        assertEquals(before.batches.single().events, after.events)
        assertEquals(mapOf(bought to 4.0), remainingStock())
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().single().category == "Утилизация корма")
        feed.cancel(1, id)
        assertEquals(mapOf(bought to 10.0), remainingStock())
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
    }

    @Test
    fun editingMixturePreservesScheduleAndHistoryAndRepricesServings() = runBlocking {
        val id = mix()
        val tomorrow = day.plusDays(1)
        val plan = FeedPlan(listOf(FeedPortion(animal("Марта"), 2.0)), automatic = true,
            start = tomorrow.toString(), slots = listOf(FeedSlot("08:00", 2.0)))
        feed.assign(1, id, plan)
        feed.refreshAt(tomorrow.atTime(8, 30))
        feed.dispose(1, id, 1.0)
        val before = state().batches.single()
        val reservedKey = before.ingredients.single { it.input.key.origin == bought.origin }.input.key
        val freeKey = state().stock.single { it.key.origin == bought.origin }.key
        val inputs = listOf(FeedInput(own, 6.0), FeedInput(reservedKey, 4.0), FeedInput(freeKey, 2.0))
        feed.editRecipe(1, id, "Новая смесь", inputs)
        feed.refreshAt(tomorrow.atTime(8, 30))
        val after = state().batches.single()
        assertEquals(id, after.id)
        assertEquals(before.created, after.created)
        assertEquals(before.next, after.next)
        assertEquals(plan, after.plan)
        assertEquals(2, after.ingredients.count { it.input.key.origin == bought.origin })
        assertEquals(6.0, after.ingredients.single { it.input.key == own }.input.amount, 0.0)
        assertEquals(12.0, after.quantity, 0.0)
        assertEquals(9.0, after.remaining, 0.0)
        assertEquals(90.0, after.remainingCost, 0.0)
        assertEquals(before.events.map { event ->
            event.copy(cost = event.quantity * 10.0, shares = event.shares.map { it.copy(cost = 20.0, charged = 20.0) })
        }, after.events)
        assertEquals(mapOf(own to 2.0, bought to 4.0), remainingStock())
        assertEquals("Утилизация корма", db.writeOffDao().getAllWriteOffItems(1).first().single().category)
        feed.cancel(1, id)
        assertEquals(mapOf(own to 8.0, bought to 10.0), remainingStock())
    }

    @Test
    fun editingManualServingPreservesReceiptsAndRebalancesLaterCosts() = runBlocking {
        val first = animal("Белка")
        val second = animal("Марта")
        val id = mix()
        val parts = listOf(FeedPortion(first, 1.0))
        feed.give(1, id, parts, "one")
        val original = state().batches.single().events.single()
        feed.give(1, id, parts, "two")
        feed.dispose(1, id, 2.0)
        val before = state()
        val disposal = before.batches.single().events.single { it.disposal }
        assertTrue(runCatching { feed.editServing(2, id, original.id, parts) }.isFailure)
        assertTrue(runCatching { feed.editServing(1, id, disposal.id, parts) }.isFailure)
        assertTrue(runCatching { feed.editServing(1, id, original.id, listOf(FeedPortion(first, 7.1))) }.isFailure)
        assertTrue(runCatching { feed.editServing(1, id, original.id, listOf(FeedPortion(999, 1.0))) }.isFailure)
        assertEquals(before, state())

        feed.editServing(1, id, original.id, listOf(FeedPortion(first, 2.0), FeedPortion(second, 5.0)))
        feed.give(1, id, parts, "one")
        val after = state().batches.single()
        assertEquals(3, after.events.size)
        assertEquals(0.0, after.remaining, 0.0)
        assertEquals(0.0, after.remainingCost, 0.0)
        val edited = after.events.single { it.id == original.id }
        assertEquals(original.actual, edited.actual)
        assertNull(edited.planned)
        assertEquals(mapOf(first to 16.0, second to 40.0), edited.shares.associate { it.animalId to it.charged })
        assertEquals(disposal, after.events.single { it.disposal })
        assertEquals(before.stock, state().stock)
        assertEquals(3, db.writeOffDao().getAllWriteOffItems(1).first().size)
    }

    @Test
    fun editingBatchWeightKeepsRoundingForUnchangedServingPrices() = runBlocking {
        val first = animal("Белка")
        val second = animal("Марта")
        db.expensesAnimalDao().insertExpensesAnimal(
            ExpensesAnimalTable(idExpenses = purchase(), idAnimal = first, percentExpenses = 50.0, idPT = 1)
        )
        val id = feed.prepare(1, "Зерно", listOf(FeedInput(bought, 10.0)), rub)
        feed.give(1, id, listOf(FeedPortion(first, 1.0)), "one")
        feed.give(1, id, listOf(FeedPortion(second, 0.0005), FeedPortion(first, 0.0005)), "two")
        val events = state().batches.single().events
        assertEquals(0.01, events.first().shares.single { it.animalId == second }.charged, 0.0)
        feed.editRecipe(1, id, "Зерно", listOf(FeedInput(bought, 9.0)))
        assertEquals(events, state().batches.single().events)
    }

    @Test
    fun changingOnlyRecipientsKeepsRoundingOfLaterServingsInOriginalOrder() = runBlocking {
        val first = animal("Белка")
        val second = animal("Марта")
        db.expensesAnimalDao().insertExpensesAnimal(
            ExpensesAnimalTable(idExpenses = purchase(), idAnimal = first, percentExpenses = 50.0, idPT = 1)
        )
        val id = feed.prepare(1, "Зерно", listOf(FeedInput(bought, 10.0)), rub)
        feed.give(1, id, listOf(FeedPortion(first, 1.0)), "one")
        val original = state().batches.single().events.single()
        feed.give(1, id, listOf(FeedPortion(second, 0.0005), FeedPortion(first, 0.0005)), "two")
        val later = state().batches.single().events.first()
        assertEquals(0.01, later.shares.single { it.animalId == second }.charged, 0.0)
        feed.editServing(1, id, original.id, listOf(FeedPortion(second, 1.0)))
        assertEquals(later, state().batches.single().events.first())
    }

    @Test
    fun earlierCorrectionRecomputesLaterRoundingAndArchiveBlocksChanges() = runBlocking {
        val goat = animal("Белка")
        db.expensesAnimalDao().insertExpensesAnimal(
            ExpensesAnimalTable(idExpenses = purchase(), idAnimal = goat, percentExpenses = 50.0, idPT = 1)
        )
        val id = feed.prepare(1, "Зерно", listOf(FeedInput(bought, 10.0)), rub)
        val parts = listOf(FeedPortion(goat, 1.0003))
        feed.give(1, id, listOf(FeedPortion(goat, 1.0)), "one")
        val event = state().batches.single().events.single()
        feed.give(1, id, parts, "two")
        val later = state().batches.single().events.first()
        assertEquals(10.01, later.shares.single().charged, 0.0)
        feed.editServing(1, id, event.id, parts)
        val after = state()
        val updated = after.batches.single().events.single { it.id == later.id }
        assertEquals(10.0, updated.shares.single().charged, 0.0)
        assertEquals(later.actual, updated.actual)
        val project = db.projectDao().getProject(1).first()
        db.projectDao().updateProject(project.copy(archive = true))
        assertTrue(runCatching { feed.editServing(1, id, event.id, listOf(FeedPortion(goat, 2.0))) }.isFailure)
        assertEquals(after, state())
    }

    @Test
    fun editedAutomaticServingKeepsItsSlotAndCanReopenExhaustedBatch() = runBlocking {
        val first = animal("Белка")
        val second = animal("Марта")
        val id = mix()
        val tomorrow = day.plusDays(1)
        val plan = FeedPlan(listOf(FeedPortion(first, 5.0)), automatic = true,
            start = tomorrow.toString(), slots = listOf(FeedSlot("08:00", 5.0)))
        feed.assign(1, id, plan)
        val late = tomorrow.atTime(8, 39)
        feed.refreshAt(late)
        val before = state().batches.single()
        val event = before.events.single()
        feed.editServing(1, id, event.id, listOf(FeedPortion(second, 10.0)))
        assertNull(state().batches.single().next)
        assertEquals(2, db.writeOffDao().getAllWriteOffItems(1).first().size)
        feed.editServing(1, id, event.id, listOf(FeedPortion(second, 2.0)))
        assertTrue(db.writeOffDao().getAllWriteOffItems(1).first().isEmpty())
        feed.refreshAt(late)
        val after = state().batches.single()
        assertEquals(before.next, after.next)
        assertEquals(plan, after.plan)
        assertEquals(8.0, after.remaining, 0.0)
        val edited = after.events.single()
        assertEquals(event.id, edited.id)
        assertEquals(event.actual, edited.actual)
        assertEquals(event.planned, edited.planned)
        assertEquals(second, edited.shares.single().animalId)
        feed.refreshAt(tomorrow.plusDays(1).atTime(8, 0))
        assertEquals(3.0, state().batches.single().remaining, 0.0)
    }

    @Test
    fun changingRecipientsKeepsTheNextDeliveryAndPastShares() = runBlocking {
        val first = animal("Зорька")
        val second = animal("Белка")
        val id = mix()
        val tomorrow = day.plusDays(1)
        val plan = FeedPlan(listOf(FeedPortion(first, 2.0)), automatic = true,
            start = tomorrow.toString(), slots = listOf(FeedSlot("08:00", 2.0)))
        feed.assign(1, id, plan)
        feed.refreshAt(tomorrow.atTime(8, 0))
        val before = state().batches.single()
        assertEquals(tomorrow.plusDays(1).atTime(8, 0).toString(), before.next)
        assertEquals(first, before.events.single().shares.single().animalId)

        val updated = plan.copy(portions = listOf(FeedPortion(second, 2.0)))
        feed.assign(1, id, updated)
        val after = state().batches.single()
        assertEquals(before.next, after.next)
        assertEquals(updated, after.plan)
        assertEquals(8.0, after.remaining, 0.0)
        assertEquals(before.events, after.events)
    }

    @Test
    fun changingRecipientsDoesNotRestartAFinishedSchedule() = runBlocking {
        val first = animal("Зорька")
        val second = animal("Белка")
        val id = mix()
        val tomorrow = day.plusDays(1)
        val plan = FeedPlan(listOf(FeedPortion(first, 2.0)), automatic = true,
            start = tomorrow.toString(), end = tomorrow.toString(), slots = listOf(FeedSlot("08:00", 2.0)))
        feed.assign(1, id, plan)
        feed.refreshAt(tomorrow.atTime(8, 0))
        val before = state().batches.single()
        assertNull(before.next)
        assertEquals(8.0, before.remaining, 0.0)

        val updated = plan.copy(portions = listOf(FeedPortion(second, 2.0)))
        feed.assign(1, id, updated)
        val after = state().batches.single()
        assertNull(after.next)
        assertEquals(before.copy(plan = updated), after)
    }

    @Test
    fun scheduleCatchesUpInOrderOnceThenPausesAtShortage() = runBlocking {
        val goat = animal("Белка")
        val id = mix()
        val tomorrow = day.plusDays(1)
        val plan = FeedPlan(
            portions = listOf(FeedPortion(goat, 6.0)), automatic = true, start = tomorrow.toString(),
            slots = listOf(FeedSlot("08:00", 3.0), FeedSlot("18:00", 3.0))
        )
        feed.assign(1, id, plan)
        val later = tomorrow.plusDays(1).atTime(19, 0)
        feed.refreshAt(later)
        feed.refreshAt(later)
        val batch = state().batches.single()
        assertEquals(3, batch.events.size)
        assertEquals(3, batch.events.mapNotNull { it.planned }.distinct().size)
        assertEquals(1.0, batch.remaining, 0.0)
        assertEquals(8.0, batch.remainingCost, 0.0)
        assertNotNull(batch.warning)
        assertNull(batch.next)
    }

    @Test
    fun legacyStockMigratesOnlyRemainingAmountOnceWithoutInventingRecipients() = runBlocking {
        val purchaseId = purchase(legacy = true)
        repeat(2) { feed.refreshAt(day.atTime(12, 0)) }
        val batch = state().batches.single()
        assertEquals(purchaseId, batch.legacyId)
        assertEquals(7.0, batch.remaining, 0.0)
        assertEquals(140.0, batch.remainingCost, 0.0)
        assertTrue(batch.events.isEmpty())
        assertNull(batch.next)
        assertTrue(state().stock.isEmpty())
    }

    @Test
    fun failedPreparationIsAtomicAndCancellationReturnsBothSources() = runBlocking {
        val id = mix()
        val before = remainingStock()
        val invalid = listOf(FeedInput(own, 1.0), FeedInput(bought, 7.0))
        assertTrue(runCatching { feed.prepare(1, "Лишняя смесь", invalid, rub) }.isFailure)
        assertEquals(before, remainingStock())
        assertEquals(id, state().batches.single().id)
        feed.cancel(1, id)
        assertTrue(state().batches.isEmpty())
        assertEquals(mapOf(own to 8.0, bought to 10.0), remainingStock())
    }
}
