package com.zaroslikov.data.room.repository

import android.database.Cursor
import com.zaroslikov.data.room.dao.FarmOperationDao
import com.zaroslikov.data.room.mapper.table.toDomainMap
import com.zaroslikov.data.room.table.ferma.FarmOperationTable
import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmConflict
import com.zaroslikov.domain.operations.FarmOperation
import com.zaroslikov.domain.operations.FarmReceipt
import com.zaroslikov.domain.operations.FarmScope
import com.zaroslikov.domain.operations.validateFarmChange
import java.io.DataOutputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.LocalDate

internal fun verifyFarmState(matches: Boolean) {
    if (!matches) throw FarmConflict()
}

/** Снимок рассчитывается в транзакции чтения, затем заново в транзакции записи. */
internal suspend fun FarmOperationDao.capture(scope: FarmScope, change: FarmChange): String {
    validateFarmChange(scope, change, LocalDate.now())
    val projectId = scope.projectId
    val hash = RowDigest()
    // Привязка снимка к параметрам до назначения приложением operationId и sessionId.
    hash.add(FarmOperation("snapshot", "snapshot", scope, change, "v1", 0).payloadHash())
    hash.one(project(projectId)) {
        verifyFarmState(getInt(getColumnIndexOrThrow("currency_suffix")) == scope.currency.code)
    }

    suspend fun product(title: String, unit: Suffix, origin: ProductOrigin) {
        // Как в WarehouseDao, корм не является доступным для продажи покупным товаром.
        val catalog = products(projectId).filter {
            it.title.trim().equals(title, ignoreCase = true) && (change !is FarmChange.Sale || !it.feed)
        }
        val matching = catalog.filter { it.origin == origin.code }
        if (matching.isNotEmpty()) verifyFarmState(matching.any { it.title == title && it.unit == unit.code })
        if (change is FarmChange.Sale) {
            // Отдельная продажа нового товара не должна обходить выбор складского происхождения.
            if (origin == ProductOrigin.SALE) {
                verifyFarmState(catalog.none { it.origin != origin.code && it.unit == unit.code })
                verifyFarmState(catalog.isEmpty() || matching.isNotEmpty())
            } else verifyFarmState(matching.isNotEmpty())
        }
        hash.rows(movements(projectId, title))
    }

    when (change) {
        is FarmChange.NoteAdd -> Unit
        is FarmChange.NoteEdit, is FarmChange.NoteDelete -> {
            val before = requireNotNull(change.previousNote)
            verifyFarmState(note(projectId, before.id)?.toDomainMap() == before)
        }
        is FarmChange.Production -> {
            product(change.title, change.suffix, ProductOrigin.ADD)
            change.animal?.let { link ->
                hash.one(animalRow(projectId, link.id)) {
                    verifyFarmState(getString(getColumnIndexOrThrow("name")) == link.name &&
                        getString(getColumnIndexOrThrow("type")) == link.type &&
                        getInt(getColumnIndexOrThrow("is_group")) == if (link.isGroup) 1 else 0)
                }
            }
        }
        is FarmChange.Sale -> product(change.title, change.suffix, change.origin)
        is FarmChange.Expense -> product(change.title, change.suffix, ProductOrigin.EXPENSES)
        is FarmChange.Animal -> hash.rows(namesakes(projectId, change.name))
        is FarmChange.Undo -> {
            val original = find(change.originalId) ?: throw FarmConflict()
            verifyFarmState(original.projectId == projectId && original.originalId == null && !undone(change.originalId))
            verifyFarmState(original.previousNoteHash == change.previousNote?.noteHash())
            val current = createdRows(original.toReceipt(), scope.currency)
            verifyFarmState(original.rowHash == current)
            hash.add(original.payloadHash)
            hash.add(current)
        }
    }
    return hash.finish()
}

/** Храним отпечаток строк сразу после записи и запрещаем побочные CASCADE и SET NULL. */
internal suspend fun FarmOperationDao.createdRows(receipt: FarmReceipt, currency: Suffix): String {
    val hash = RowDigest()
    hash.add(currency.code.toString())
    val project = receipt.projectId
    receipt.noteId?.let { id ->
        hash.add(id.toString())
        if (receipt.tool == "farm.note.delete") {
            verifyFarmState(!noteExists(id))
        } else {
            hash.add(note(project, id)?.toDomainMap()?.noteHash() ?: throw FarmConflict())
        }
    }
    receipt.addId?.let {
        verifyFarmState(!productionInUse(it))
        hash.one(productionRow(project, it))
    }
    receipt.saleId?.let { hash.one(saleRow(project, it)) }
    receipt.expenseId?.let {
        verifyFarmState(!expenseInUse(it))
        hash.one(expenseRow(project, it))
    }
    receipt.animalId?.let {
        val count = receipt.countId ?: throw FarmConflict()
        verifyFarmState(!animalInUse(it, count, receipt.expenseId))
        hash.one(animalRow(project, it))
        hash.one(countRow(it, count))
    }
    return hash.finish()
}

internal fun FarmOperationTable.toReceipt() =
    FarmReceipt(operationId, projectId, tool, payloadHash, addId, saleId, expenseId, animalId, countId, originalId, noteId)

internal fun DomainNoteTable.noteHash(): String = RowDigest().apply {
    add(idPT.toString())
    add(id.toString())
    add(title)
    add(note)
    add(date)
}.finish()

/** Поля разделены длинами и типами. Не сериализуем строки через toString и не теряем биты REAL. */
private class RowDigest {
    private val digest = MessageDigest.getInstance("SHA-256")
    private val data = DataOutputStream(DigestOutputStream(object : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }, digest))

    fun add(text: String) {
        val bytes = text.toByteArray()
        data.writeInt(bytes.size)
        data.write(bytes)
    }

    fun one(cursor: Cursor, check: Cursor.() -> Unit = {}) = cursor.use {
        verifyFarmState(it.count == 1 && it.moveToFirst())
        it.check()
        row(it)
    }

    fun rows(cursor: Cursor) = cursor.use {
        data.writeInt(it.count)
        while (it.moveToNext()) row(it)
    }

    private fun row(cursor: Cursor) {
        data.writeInt(cursor.columnCount)
        for (index in 0 until cursor.columnCount) {
            val type = cursor.getType(index)
            data.writeInt(type)
            when (type) {
                Cursor.FIELD_TYPE_NULL -> Unit
                Cursor.FIELD_TYPE_INTEGER -> data.writeLong(cursor.getLong(index))
                Cursor.FIELD_TYPE_FLOAT -> data.writeDouble(cursor.getDouble(index))
                Cursor.FIELD_TYPE_STRING -> add(cursor.getString(index))
                else -> throw FarmConflict()
            }
        }
    }

    fun finish() = digest.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}
