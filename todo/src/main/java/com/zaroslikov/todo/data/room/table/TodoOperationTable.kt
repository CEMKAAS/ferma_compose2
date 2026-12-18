package com.zaroslikov.todo.data.room.table

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Нулевой ключ меняется при восстановлении всей базы, остальные — при удалении проекта. */
@Entity(tableName = "todo_generation")
data class TodoGeneration(@PrimaryKey val projectId: Long, val token: String)

/** Журнал остаётся после удаления задачи. В копию хозяйства не включается. */
@Entity(tableName = "todo_operation", indices = [Index("projectId"), Index("originalId", unique = true)])
data class TodoOperationTable(
    @PrimaryKey val operationId: String,
    val projectId: Long,
    val tool: String,
    val payloadHash: String,
    val taskId: Long,
    val originalId: String?,
    val beforeHash: String,
    val afterHash: String,
    val previousDue: String?,
    val previousStatus: Long?,
    val previousCompleted: String?,
    val previousDestination: Long?,
    val reported: Boolean = false
)
