package com.zaroslikov.domain.operations

import com.zaroslikov.domain.models.DomainNoteTable
import com.zaroslikov.domain.models.enums.AnimalSpecies
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.math.BigDecimal
import java.math.MathContext
import java.security.MessageDigest
import java.time.LocalDate

data class FarmScope(val projectId: Long, val currency: Suffix)

data class AnimalLink(val id: Long, val name: String, val type: String, val isGroup: Boolean)

/** Утверждаемые параметры. Только приложение назначает область, сессию и идентификаторы. */
sealed interface FarmChange {
    val tool: String
    val version: Int get() = 1

    data class Production(
        val title: String, val count: BigDecimal, val suffix: Suffix, val date: LocalDate,
        val animal: AnimalLink? = null, val note: String = ""
    ) : FarmChange {
        override val tool get() = "farm.production.add"
    }

    data class Sale(
        val title: String, val count: BigDecimal, val suffix: Suffix, val date: LocalDate,
        val price: BigDecimal, val total: BigDecimal, val origin: ProductOrigin,
        val buyer: String? = null, val note: String = "", val perUnit: Boolean = false
    ) : FarmChange {
        override val tool get() = "farm.sale.add"
    }

    data class Expense(
        val title: String, val count: BigDecimal, val suffix: Suffix, val date: LocalDate,
        val price: BigDecimal, val total: BigDecimal, val category: String? = null,
        val note: String = "", val perUnit: Boolean = false
    ) : FarmChange {
        override val tool get() = "farm.expense.add"
    }

    data class Animal(
        val name: String, val type: String, val species: AnimalSpecies, val sex: Boolean?,
        val count: Int, val date: LocalDate, val total: BigDecimal? = null,
        val note: String = "", val perUnit: Boolean = false
    ) : FarmChange {
        override val tool get() = "farm.animal.add"
        val price: BigDecimal? get() = total?.divide(count.toBigDecimal(), MathContext.DECIMAL64)
    }

    val previousNote: DomainNoteTable? get() = null

    data class NoteAdd(val title: String, val note: String, val date: LocalDate) : FarmChange {
        override val tool get() = "farm.note.add"
    }

    data class NoteEdit(
        val before: DomainNoteTable, val title: String, val note: String, val date: LocalDate
    ) : FarmChange {
        override val tool get() = "farm.note.edit"
        override val previousNote get() = before
    }

    data class NoteDelete(val before: DomainNoteTable) : FarmChange {
        override val tool get() = "farm.note.delete"
        override val previousNote get() = before
    }

    data class Undo(val originalId: String, override val previousNote: DomainNoteTable? = null) : FarmChange {
        override val tool get() = "farm.undo"
    }
}

data class FarmOperation(
    val operationId: String,
    val sessionId: String,
    val scope: FarmScope,
    val change: FarmChange,
    val snapshot: String,
    val startedAtMs: Long
) {
    fun validate() {
        require(operationId.isNotBlank() && operationId.length <= 128)
        require(sessionId.isNotBlank() && sessionId.length <= 128)
        require(snapshot.isNotBlank() && snapshot.length <= 4096)
        require(startedAtMs >= 0)
        require(change !is FarmChange.Undo || change.originalId != operationId)
    }

    /** Порядок полей фиксирован версией. У строк есть длина, null отличается от строки "null". */
    fun payloadHash(): String {
        validate()
        val bytes = ByteArrayOutputStream()
        val output = DataOutputStream(bytes)
        fun fields(vararg values: Any?) {
            for (value in values) {
                output.writeBoolean(value != null)
                if (value != null) output.writeUTF(
                    if (value is BigDecimal) value.stripTrailingZeros().toString() else value.toString()
                )
            }
        }
        fields(operationId, sessionId, scope.projectId, scope.currency.code, change.tool, change.version,
            snapshot, startedAtMs)
        change.previousNote?.let { fields(it.id, it.idPT, it.title, it.note, it.date) }
        when (change) {
            is FarmChange.NoteAdd -> fields(change.title, change.note, change.date)
            is FarmChange.NoteEdit -> fields(change.title, change.note, change.date)
            is FarmChange.NoteDelete -> Unit
            is FarmChange.Production -> with(change) {
                fields(title, count, suffix.code, date, animal?.id, animal?.name, animal?.type, animal?.isGroup, note)
            }
            is FarmChange.Sale -> with(change) {
                fields(title, count, suffix.code, date, price, total, origin.code, buyer, note, perUnit)
            }
            is FarmChange.Expense -> with(change) {
                fields(title, count, suffix.code, date, price, total, category, note, perUnit)
            }
            is FarmChange.Animal -> with(change) {
                fields(name, type, species.code, sex, count, date, total, note, perUnit)
            }
            is FarmChange.Undo -> fields(change.originalId)
        }
        return MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()).joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2, '0')
        }
    }
}

data class FarmReceipt(
    val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val addId: Long? = null,
    val saleId: Long? = null,
    val expenseId: Long? = null,
    val animalId: Long? = null,
    val countId: Long? = null,
    val originalId: String? = null,
    val noteId: Long? = null
)

class FarmConflict : IllegalStateException()

interface FarmOperationRepository {
    suspend fun snapshot(scope: FarmScope, change: FarmChange): String
    suspend fun commit(operation: FarmOperation): FarmReceipt
    suspend fun receipt(projectId: Long, operationId: String): FarmReceipt?
    suspend fun unreported(projectId: Long): List<FarmReceipt>
    suspend fun acknowledge(projectId: Long, operationId: String)
}
