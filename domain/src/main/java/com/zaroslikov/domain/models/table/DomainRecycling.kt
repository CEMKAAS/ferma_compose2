package com.zaroslikov.domain.models.table

import com.zaroslikov.domain.models.enums.Suffix
import kotlinx.serialization.Serializable
import java.time.LocalDateTime
import java.time.format.DateTimeParseException

/**
 * Партия переработки: сырьё списывается (строки write_off с [id] в `recyclingId`),
 * а из него получается одна или несколько позиций продукции ([DomainRecyclingProduct]).
 */
@Serializable
data class DomainRecycling(
    val id: Long = 0,
    val day: Int,
    val month: Int,
    val year: Int,
    /** Время начала переработки; null — начало дня (00:00, так у старых записей и бэкапов). */
    val startHour: Int? = null,
    val startMinute: Int? = null,
    val note: String = "",
    val idPT: Long,
    /** Снимок хранится с партией и попадает в резервную копию, не участвуя в остатках. */
    val interruptedAt: String? = null,
    val interruption: RecyclingInterruption? = null
) {
    init {
        // Проверяем при чтении файла, до замены таблиц хозяйства.
        require((interruptedAt == null) == (interruption == null)) {
            "Дата прерывания и снимок партии должны присутствовать вместе"
        }
        if (interruptedAt != null) {
            try {
                LocalDateTime.parse(interruptedAt)
            } catch (error: DateTimeParseException) {
                throw IllegalArgumentException("Некорректная дата прерывания партии", error)
            }
        }
    }
}

@Serializable
data class RecyclingInterruption(
    val products: List<DomainRecyclingProduct>,
    val ingredients: List<DomainWriteOffTable>
)

/**
 * Продукция партии переработки [recyclingId]. Пока она не завершена ([isCompleted] = false),
 * её нет ни на складе, ни в учёте — строка add_table появляется только при готовности, её id — [addId].
 * Дата готовности ([readyDay]/[readyMonth]/[readyYear]) задана, только если продукция «зреет»;
 * время ([readyHour]/[readyMinute]) — к этой дате, null — начало дня (00:00, так у старых бэкапов).
 */
@Serializable
data class DomainRecyclingProduct(
    val id: Long = 0,
    val recyclingId: Long = 0,
    val title: String,
    val count: Double,
    val countSuffix: Suffix,
    val category: String? = null,
    val readyDay: Int? = null,
    val readyMonth: Int? = null,
    val readyYear: Int? = null,
    val readyHour: Int? = null,
    val readyMinute: Int? = null,
    val isCompleted: Boolean = false,
    val addId: Long? = null,
    val idPT: Long,
    /** Срок — ориентир. До явной приёмки даже просроченный план не попадает на склад. */
    val manualReceipt: Boolean = false,
    /** Цена одной единицы [countSuffix], null при отсутствии оценки. */
    val unitPrice: Double? = null,
    val useRelativeTime: Boolean = false
)

/** Партия переработки целиком: продукция и списанное сырьё. */
data class DomainRecyclingWithProducts(
    val recycling: DomainRecycling,
    val products: List<DomainRecyclingProduct>,
    val ingredients: List<DomainWriteOffTable>,
    /** До появления снимков прерывание отмечали только в журнале событий склада. */
    val interruptedByEvent: Boolean = false
) {
    val isInterrupted: Boolean get() = interruptedByEvent || recycling.interruptedAt != null
}

/** Прерывание переработки с исторической ссылкой на партию, пока она существует. */
@Serializable
data class DomainRecyclingInterruption(
    val id: Long = 0,
    val idPT: Long,
    val recyclingId: Long? = null,
    val endedCurrentCycle: Boolean = false
)

data class DomainRecyclingSummary(
    val activeBatches: Int = 0,
    val activePositions: Int = 0,
    val completedBatches: Int = 0,
    val interruptedBatches: Int = 0
)
