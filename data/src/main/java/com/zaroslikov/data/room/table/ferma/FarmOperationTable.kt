package com.zaroslikov.data.room.table.ferma

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.zaroslikov.data.room.table.project.ProjectTable

/** Локальный журнал. Не переносим право отмены на строки из резервной копии. */
@Entity(
    tableName = "farm_operation_table",
    foreignKeys = [ForeignKey(
        entity = ProjectTable::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("projectId", "reported"), Index("originalId", unique = true)]
)
data class FarmOperationTable(
    @PrimaryKey val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val addId: Long?,
    val saleId: Long?,
    val expenseId: Long?,
    val animalId: Long?,
    val countId: Long?,
    val originalId: String?,
    val rowHash: String,
    val reported: Boolean = false,
    val noteId: Long? = null,
    val previousNoteHash: String? = null
)
