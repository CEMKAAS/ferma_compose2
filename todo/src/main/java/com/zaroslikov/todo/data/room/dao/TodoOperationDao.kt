package com.zaroslikov.todo.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.zaroslikov.todo.data.room.table.TodoListTable
import com.zaroslikov.todo.data.room.table.TodoOperationTable
import com.zaroslikov.todo.data.room.table.TodoGeneration

@Dao
interface TodoOperationDao {
    @Query("SELECT token FROM todo_generation WHERE projectId IN (0, :project) ORDER BY projectId DESC LIMIT 1")
    suspend fun generation(project: Long): String?

    @Query("DELETE FROM todo_generation WHERE projectId = :project")
    suspend fun deleteGeneration(project: Long)

    @Query("DELETE FROM todo_generation")
    suspend fun clearGenerations()

    @Insert
    suspend fun insertGeneration(row: TodoGeneration)

    @Insert
    suspend fun record(row: TodoOperationTable): Long

    @Query("SELECT * FROM todo_operation WHERE operationId = :id")
    suspend fun find(id: String): TodoOperationTable?

    @Query("SELECT EXISTS(SELECT 1 FROM todo_operation WHERE originalId = :id)")
    suspend fun undone(id: String): Boolean

    @Query("SELECT * FROM todo_operation WHERE projectId = :project AND reported = 0 ORDER BY rowid")
    suspend fun unreported(project: Long): List<TodoOperationTable>

    @Query("UPDATE todo_operation SET reported = 1 WHERE projectId = :project AND operationId = :id")
    suspend fun acknowledge(project: Long, id: String): Int

    @Query("DELETE FROM todo_operation WHERE projectId = :project")
    suspend fun deleteForProject(project: Long)

    @Query("DELETE FROM todo_operation")
    suspend fun clear()

    @Query("SELECT * FROM todo_list_table WHERE idPT = :project AND id = :id")
    suspend fun listForProject(project: Long, id: Long): TodoListTable?

    @Query("SELECT id FROM todo_list_table WHERE idPT = :project AND is_last_task_destination = 1")
    suspend fun destination(project: Long): Long?

    @Query("""SELECT EXISTS(SELECT 1 FROM todo_task_table t JOIN todo_list_table l ON t.list_id = l.id
              WHERE l.idPT = :project AND t.id > :id)""")
    suspend fun hasNewerTask(project: Long, id: Long): Boolean

    @Query("""SELECT EXISTS(SELECT 1 FROM todo_task_link_table WHERE task_id = :id OR linked_task_id = :id)""")
    suspend fun linked(id: Long): Boolean

    @Query("""SELECT EXISTS(SELECT 1 FROM todo_comment_table WHERE task_id = :id)
                OR EXISTS(SELECT 1 FROM todo_task_tag_table WHERE task_id = :id)
                OR EXISTS(SELECT 1 FROM todo_task_table WHERE parent_id = :id)""")
    suspend fun hasDependents(id: Long): Boolean

    @Query("UPDATE todo_task_table SET due_date = :due WHERE id = :id")
    suspend fun setDue(id: Long, due: String?): Int

    @Query("UPDATE todo_task_table SET status_id = :status, completed_at = :completed WHERE id = :id")
    suspend fun setStatus(id: Long, status: Long, completed: String?): Int

    @Query("DELETE FROM todo_task_table WHERE id = :id")
    suspend fun deleteTask(id: Long): Int
}
