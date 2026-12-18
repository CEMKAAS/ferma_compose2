package com.zaroslikov.data.room.repository

import android.os.SystemClock
import androidx.room.withTransaction
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.mapper.table.toNoteMap
import com.zaroslikov.data.room.mapper.table.toRoomMap
import com.zaroslikov.data.room.table.ferma.NoteTable
import com.zaroslikov.data.room.mapper.toExpensesRoomMap
import com.zaroslikov.data.room.table.animal.AnimalCountTable
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.ferma.FarmOperationTable
import com.zaroslikov.data.room.table.ferma.SaleTable
import com.zaroslikov.domain.models.DomainAnimalTable.DomainAnimalTable
import com.zaroslikov.domain.models.DomainExpensesTable
import com.zaroslikov.domain.models.enums.AnimalCountVersion
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmCatalogItem
import com.zaroslikov.domain.operations.FarmCatalogRepository
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmConflict
import com.zaroslikov.domain.operations.FarmOperation
import com.zaroslikov.domain.operations.FarmOperationRepository
import com.zaroslikov.domain.operations.FarmReceipt
import com.zaroslikov.domain.operations.FarmScope
import java.time.format.DateTimeFormatter
import javax.inject.Inject

class FarmOperationRepositoryImpl @Inject constructor(
    private val db: AppDatabase
) : FarmOperationRepository, FarmCatalogRepository {
    private val dao = db.farmOperationDao()

    override suspend fun catalog(projectId: Long): List<FarmCatalogItem> =
        dao.catalog(projectId).map {
            FarmCatalogItem(it.title, Suffix.fromCode(it.unit), ProductOrigin.fromCode(it.origin))
        }

    override suspend fun snapshot(scope: FarmScope, change: FarmChange): String =
        db.withTransaction { dao.capture(scope, change) }

    override suspend fun receipt(projectId: Long, operationId: String): FarmReceipt? =
        dao.find(operationId)?.takeIf { it.projectId == projectId }?.toReceipt()

    override suspend fun unreported(projectId: Long): List<FarmReceipt> =
        dao.unreported(projectId).map { it.toReceipt() }

    override suspend fun acknowledge(projectId: Long, operationId: String) {
        verifyFarmState(dao.acknowledge(projectId, operationId) == 1)
    }

    override suspend fun commit(operation: FarmOperation): FarmReceipt = db.withTransaction {
        val scope = operation.scope
        val change = operation.change
        val hash = operation.payloadHash()
        // Повтор после потери ответа не требует ещё действующей кнопки и исходного снимка.
        dao.find(operation.operationId)?.let {
            verifyFarmState(it.projectId == scope.projectId && it.payloadHash == hash)
            return@withTransaction it.toReceipt()
        }
        verifyFarmState(dao.capture(scope, change) == operation.snapshot)
        operation.checkTime()

        val base = FarmReceipt(operation.operationId, scope.projectId, change.tool, hash)
        val result = when (change) {
            is FarmChange.Production -> base.copy(addId = dao.add(AddTable(
                title = change.title, count = change.count.toDouble(), countSuffix = change.suffix,
                day = change.date.dayOfMonth, month = change.date.monthValue, year = change.date.year,
                price = 0.0, priceSuffix = scope.currency, category = null, animalId = change.animal?.id,
                note = change.note, idPT = scope.projectId
            )))
            is FarmChange.Sale -> base.copy(saleId = dao.sale(SaleTable(
                title = change.title, count = change.count.toDouble(), countSuffix = change.suffix,
                day = change.date.dayOfMonth, month = change.date.monthValue, year = change.date.year,
                price = change.price.toDouble(), priceAll = change.total.toDouble(), priceSuffix = scope.currency,
                productOrigin = change.origin, buyer = change.buyer, category = null, note = change.note,
                idPT = scope.projectId
            )))
            is FarmChange.Expense -> base.copy(expenseId = dao.expense(DomainExpensesTable(
                title = change.title, count = change.count.toDouble(), countSuffix = change.suffix,
                day = change.date.dayOfMonth, month = change.date.monthValue, year = change.date.year,
                price = change.price.toDouble(), priceAll = change.total.toDouble(), priceSuffix = scope.currency,
                category = change.category, note = change.note, idPT = scope.projectId
            ).toExpensesRoomMap()))
            is FarmChange.Animal -> insertAnimal(base, change, scope.currency)
            is FarmChange.NoteAdd -> {
                val row = NoteTable(title = change.title, note = change.note, date = change.date.format(noteDate),
                    idPT = scope.projectId)
                val id = dao.insertNote(row)
                verifyFarmState(dao.note(scope.projectId, id) == row.copy(id = id))
                base.copy(noteId = id)
            }
            is FarmChange.NoteEdit -> {
                updateNote(change.before.toNoteMap().copy(
                    title = change.title, note = change.note, date = change.date.format(noteDate)
                ))
                base.copy(noteId = change.before.id)
            }
            is FarmChange.NoteDelete -> {
                verifyFarmState(dao.deleteNote(scope.projectId, change.before.id) == 1)
                base.copy(noteId = change.before.id)
            }
            is FarmChange.Undo -> undo(base, change)
        }
        val ids = listOfNotNull(result.addId, result.saleId, result.expenseId, result.animalId, result.countId, result.noteId)
        verifyFarmState(ids.isNotEmpty() && ids.all { it > 0 })
        val rowHash = if (change is FarmChange.Undo) operation.snapshot else dao.createdRows(result, scope.currency)
        verifyFarmState(dao.record(FarmOperationTable(
            result.operationId, result.projectId, result.tool, result.payloadHash,
            result.addId, result.saleId, result.expenseId, result.animalId, result.countId,
            result.originalId, rowHash, noteId = result.noteId,
            previousNoteHash = change.previousNote?.noteHash()
        )) > 0)
        operation.checkTime()
        result
    }

    private val noteDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    private suspend fun updateNote(row: NoteTable) {
        verifyFarmState(dao.editNote(row.idPT, row.id, row.title, row.note, row.date) == 1)
        verifyFarmState(dao.note(row.idPT, row.id) == row)
    }

    private fun FarmOperation.checkTime() {
        verifyFarmState(SystemClock.elapsedRealtime() - startedAtMs in 0L until 300_000L)
    }

    private suspend fun insertAnimal(base: FarmReceipt, change: FarmChange.Animal, currency: Suffix): FarmReceipt {
        val group = change.count > 1
        val date = change.date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        val females = if (group && change.sex == false) change.count else 0
        val males = if (group && change.sex == true) change.count else 0
        val animalId = dao.animal(DomainAnimalTable(
            name = change.name, type = change.type, species = change.species, date = date,
            dateFactory = date.takeIf { change.total != null }, group = group, sex = change.sex ?: false,
            note = change.note, idPT = base.projectId, femalesCount = females, malesCount = males
        ).toRoomMap())
        val counter = dao.count(AnimalCountTable(
            count = change.count.toString(), suffix = Suffix.PIECES, date = date, note = "",
            version = if (change.total == null) AnimalCountVersion.ADD else AnimalCountVersion.EXPENSES,
            animalId = animalId, femalesCount = females, malesCount = males
        ))
        val expense = change.total?.let {
            dao.expense(DomainExpensesTable(
                title = change.name, count = change.count.toDouble(), countSuffix = Suffix.PIECES,
                day = change.date.dayOfMonth, month = change.date.monthValue, year = change.date.year,
                price = requireNotNull(change.price).toDouble(), priceAll = if (group) it.toDouble() else null,
                priceSuffix = currency, category = "Покупка животных", idPT = base.projectId,
                animalId = animalId, animalCountId = counter
            ).toExpensesRoomMap())
        }
        return base.copy(animalId = animalId, countId = counter, expenseId = expense)
    }

    /** Проверка отпечатка и связей уже выполнена в этой же транзакции. */
    private suspend fun undo(base: FarmReceipt, change: FarmChange.Undo): FarmReceipt {
        val originalId = change.originalId
        val project = base.projectId
        val original = receipt(project, originalId) ?: throw FarmConflict()
        original.noteId?.let { id ->
            when (original.tool) {
                "farm.note.add" -> {
                    verifyFarmState(dao.deleteNote(project, id) == 1)
                    verifyFarmState(!dao.noteExists(id))
                }
                "farm.note.edit" -> updateNote(requireNotNull(change.previousNote).toNoteMap())
                "farm.note.delete" -> {
                    val row = requireNotNull(change.previousNote).toNoteMap()
                    verifyFarmState(dao.insertNote(row) == id)
                    verifyFarmState(dao.note(project, id) == row)
                }
                else -> throw FarmConflict()
            }
        }
        original.addId?.let { verifyFarmState(dao.deleteProduction(project, it) == 1) }
        original.saleId?.let { verifyFarmState(dao.deleteSale(project, it) == 1) }
        original.expenseId?.let { verifyFarmState(dao.deleteExpense(project, it) == 1) }
        original.animalId?.let {
            verifyFarmState(dao.deleteCounter(project, it, requireNotNull(original.countId)) == 1)
            verifyFarmState(dao.deleteAnimal(project, it) == 1)
        }
        return base.copy(
            originalId = originalId, addId = original.addId, saleId = original.saleId,
            expenseId = original.expenseId, animalId = original.animalId, countId = original.countId, noteId = original.noteId
        )
    }
}
