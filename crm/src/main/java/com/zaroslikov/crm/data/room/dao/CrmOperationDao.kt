package com.zaroslikov.crm.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.zaroslikov.crm.data.room.table.CrmClientTable
import com.zaroslikov.crm.data.room.table.CrmInteractionTable
import com.zaroslikov.crm.data.room.table.CrmOperationTable

@Dao
interface CrmOperationDao {
    @Query("SELECT * FROM crm_client_table WHERE idPT = :projectId AND id = :clientId AND is_archived = 0")
    suspend fun active(projectId: Long, clientId: Long): CrmClientTable?

    @Query("SELECT * FROM crm_interaction_table WHERE client_id = :clientId ORDER BY date DESC, id DESC LIMIT :limit")
    suspend fun recent(clientId: Long, limit: Int): List<CrmInteractionTable>

    @Query("SELECT * FROM crm_interaction_table WHERE id = :id AND client_id = :clientId AND type = 'note'")
    suspend fun note(clientId: Long, id: Long): CrmInteractionTable?

    @Query("""
        DELETE FROM crm_interaction_table WHERE id = :id AND client_id = :clientId AND type = 'note'
        AND EXISTS (SELECT 1 FROM crm_client_table WHERE id = :clientId AND idPT = :projectId AND is_archived = 0)
    """)
    suspend fun delete(projectId: Long, clientId: Long, id: Long): Int

    @Insert
    suspend fun record(row: CrmOperationTable): Long

    @Query("SELECT * FROM crm_operation_table WHERE operationId = :id")
    suspend fun find(id: String): CrmOperationTable?

    @Query("SELECT EXISTS(SELECT 1 FROM crm_operation_table WHERE originalId = :id)")
    suspend fun undone(id: String): Boolean

    @Query("SELECT * FROM crm_operation_table WHERE projectId = :projectId AND delivered = 0 ORDER BY rowid")
    suspend fun unreported(projectId: Long): List<CrmOperationTable>

    @Query("UPDATE crm_operation_table SET delivered = 1 WHERE projectId = :projectId AND operationId = :id")
    suspend fun acknowledge(projectId: Long, id: String): Int

    @Query("DELETE FROM crm_operation_table WHERE projectId = :projectId")
    suspend fun deleteForProject(projectId: Long)

    @Query("DELETE FROM crm_operation_table")
    suspend fun clear()
}
