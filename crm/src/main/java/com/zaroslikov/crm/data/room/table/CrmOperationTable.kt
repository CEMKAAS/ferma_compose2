package com.zaroslikov.crm.data.room.table

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Удаление взаимодействия вручную не должно разрешать повтор исходной записи. */
@Entity(
    tableName = "crm_operation_table",
    indices = [Index("originalId", unique = true), Index("projectId")]
)
data class CrmOperationTable(
    @PrimaryKey val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val clientId: Long,
    val interactionId: Long,
    val originalId: String?,
    val rowHash: String,
    val delivered: Boolean = false
)
