package com.zaroslikov.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.zaroslikov.data.room.table.ferma.ExpensesTable
import com.zaroslikov.data.room.table.ferma.ExpensesAnimalTable
import com.zaroslikov.data.room.table.ferma.WriteOffTable
import com.zaroslikov.domain.models.enums.AppIcon
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.models.enums.ProductOrigin
import kotlinx.coroutines.flow.Flow
import com.zaroslikov.data.room.table.ferma.FeedBatchTable
import com.zaroslikov.data.room.table.ferma.FeedConsumptionTable
import com.zaroslikov.data.room.table.ferma.FeedIngredientTable
import com.zaroslikov.data.room.table.ferma.FeedPlanTable
import com.zaroslikov.data.room.table.ferma.FeedShareTable

@Dao
interface FeedDao {
    @Query("SELECT EXISTS(SELECT 1 FROM project_table WHERE id=:projectId AND archive=0)")
    suspend fun active(projectId: Long): Boolean

    @Query("""
        SELECT _id AS id, title, count_suffix AS suffix, 0 AS origin, count AS amount,
               0.0 AS cost, NULL AS currency, 0.0 AS allocatedPercent, year, month, day
        FROM add_table WHERE idPT=:projectId
        UNION ALL
        SELECT _id, title, count_suffix, 1, count, COALESCE(price_all,price), price_suffix,
               COALESCE((SELECT SUM(percentExpenses) FROM ExpensesAnimalTable ea
                         WHERE ea.idExpenses=e._id AND ea.idPT=e.idPT),0), year, month, day
        FROM expenses_table e WHERE idPT=:projectId AND (is_food=0 OR _id=:legacyId) AND animalId IS NULL
            AND animal_vaccination_id IS NULL AND animal_count_id IS NULL
        ORDER BY year, month, day, id
    """)
    suspend fun receipts(projectId: Long, legacyId: Long?): List<FeedReceipt>

    @Query("""
        SELECT e.* FROM expenses_table e WHERE e.idPT=:project AND e.is_food=0
        AND EXISTS (SELECT 1 FROM feed_ingredient i JOIN feed_batch b ON i.batchId=b.id
                    WHERE i.origin=1 AND i.sourceId=e._id AND b.projectId=:project AND b.legacyId IS NULL)
    """)
    suspend fun linkedPurchases(project: Long): List<ExpensesTable>

    @Query("""
        UPDATE feed_ingredient SET sourceId=:reserved WHERE origin=1 AND sourceId=:source
          AND batchId IN (SELECT id FROM feed_batch WHERE projectId=:project AND legacyId IS NULL)
    """)
    suspend fun relinkPurchase(project: Long, source: Long, reserved: Long)

    @Query("""
        SELECT title, count_suffix AS suffix, product_origin AS origin, SUM(count) AS amount
        FROM (
            SELECT title,count_suffix,product_origin,count FROM sale_table
            WHERE idPT=:projectId AND animal_count_id IS NULL AND animal_id IS NULL
            UNION ALL
            SELECT title,count_suffix,product_origin,count FROM write_off_table w
            WHERE idPT=:projectId AND animal_count_id IS NULL
                AND NOT EXISTS(SELECT 1 FROM feed_ingredient i WHERE i.writeOffId=w._id)
        ) WHERE product_origin IN (0,1) GROUP BY title,count_suffix,product_origin
    """)
    suspend fun otherUsage(projectId: Long): List<FeedUsage>

    @Query("""
        WITH $ANIMAL_OWN_CTE_BY_PROJECT
        SELECT a.id, a.name, a.food_day AS daily, a.food_day_suffix AS suffix,
               a.herd_id AS herdId, h.name AS herdName, a.type, a.is_group AS isGroup,
               a.breed, a.sex, a.image_path AS imagePath, a.icon AS currentIcon,
               a.is_group=0 AND a.sex=0 AND EXISTS (
                   SELECT 1 FROM animal_pregnancy_table p
                   WHERE p.animal_id=a.id AND p.idPT=a.idPT AND p.status=0
               ) AS pregnant,
               CASE WHEN a.is_group=0 THEN 1 ELSE COALESCE(o.own_count,0) END AS heads
        FROM animal_table a LEFT JOIN own o ON o.animal_id=a.id
        LEFT JOIN animal_herd_table h ON h.id=a.herd_id AND h.idPT=a.idPT
        WHERE a.idPT=:idPT AND a.archive=0 ORDER BY a.name, a.id
    """)
    suspend fun recipients(idPT: Long): List<FeedRecipient>

    @Query("SELECT * FROM expenses_table WHERE is_food=1 AND is_show_food=1")
    suspend fun legacy(): List<ExpensesTable>

    @Query("SELECT * FROM ExpensesAnimalTable WHERE idExpenses=:id AND idPT=:projectId")
    suspend fun legacyShares(id: Long, projectId: Long): List<ExpensesAnimalTable>

    @Query("""
        UPDATE expenses_table SET is_food=0, is_show_food=0, feed_food=NULL, feed_food_suffix=NULL,
            count_animal=NULL, food_designed_day=NULL, last_day_food=NULL
        WHERE _id=:id AND idPT=:projectId AND is_food=1
    """)
    suspend fun releaseLegacyPurchase(projectId: Long, id: Long): Int

    @Insert
    suspend fun writeOff(row: WriteOffTable): Long

    @Update
    suspend fun updateFeedWriteOff(row: WriteOffTable): Int

    @Query("UPDATE feed_ingredient SET writeOffId=:movement WHERE id=:ingredient")
    suspend fun linkWriteOff(ingredient: Long, movement: Long?)

    // Older releases wrote a transfer at preparation. Only inspect rows explicitly
    // linked to an ingredient, including after import of a backup from that version.
    @Query("""
        SELECT DISTINCT b.* FROM feed_batch b JOIN feed_ingredient i ON i.batchId=b.id
        JOIN write_off_table w ON w._id=i.writeOffId AND w.idPT=b.projectId
        WHERE w.category='На корм' AND w.note='Приготовлено — ' || b.name
        UNION ALL
        SELECT b.* FROM feed_batch b
        WHERE b.legacyId IS NOT NULL AND NOT EXISTS (
            SELECT 1 FROM feed_ingredient i WHERE i.batchId=b.id AND i.writeOffId IS NOT NULL
        ) AND EXISTS (
            SELECT 1 FROM feed_consumption c WHERE c.batchId=b.id GROUP BY c.batchId
            HAVING SUM(c.quantity) >= b.quantity-1e-10 AND MIN(c.disposal)=0
        )
    """)
    suspend fun earlyTransfers(): List<FeedBatchTable>

    @Query("""
        UPDATE write_off_table SET status=0 WHERE status=1 AND _id IN
          (SELECT writeOffId FROM feed_consumption WHERE disposal=1 AND writeOffId IS NOT NULL)
    """)
    suspend fun correctDisposalStatus()

    @Query("SELECT * FROM feed_ingredient WHERE batchId=:batchId ORDER BY id")
    suspend fun components(batchId: Long): List<FeedIngredientTable>

    @Query("DELETE FROM feed_ingredient WHERE batchId=:batchId")
    suspend fun deleteComponents(batchId: Long)

    @Query("""
        DELETE FROM write_off_table WHERE idPT=:projectId AND _id=:id
            AND NOT EXISTS(SELECT 1 FROM feed_ingredient WHERE writeOffId=:id)
            AND NOT EXISTS(SELECT 1 FROM feed_consumption WHERE writeOffId=:id)
    """)
    suspend fun deleteDetachedWriteOff(projectId: Long, id: Long): Int

    @Query("""
        UPDATE write_off_table SET title=:name WHERE idPT=:projectId AND _id IN
            (SELECT writeOffId FROM feed_consumption WHERE batchId=:batchId AND disposal=1)
    """)
    suspend fun renameDisposals(projectId: Long, batchId: Long, name: String)

    @Query("SELECT EXISTS(SELECT 1 FROM feed_consumption WHERE batchId=:batchId AND token=:token)")
    suspend fun processed(batchId: Long, token: String): Boolean

    @Query("SELECT COALESCE(SUM(quantity),0.0) AS quantity,COALESCE(SUM(cost),0.0) AS cost FROM feed_consumption WHERE batchId=:batchId")
    suspend fun used(batchId: Long): FeedUsageTotal

    @Query("SELECT MIN(next) FROM feed_plan")
    fun upcoming(): Flow<String?>

    @Query("SELECT * FROM feed_batch WHERE projectId=:projectId ORDER BY id DESC")
    suspend fun batches(projectId: Long): List<FeedBatchTable>

    @Query("SELECT i.* FROM feed_ingredient i JOIN feed_batch b ON i.batchId=b.id WHERE b.projectId=:projectId ORDER BY i.id")
    suspend fun ingredients(projectId: Long): List<FeedIngredientTable>

    @Query("SELECT p.* FROM feed_plan p JOIN feed_batch b ON p.batchId=b.id WHERE b.projectId=:projectId")
    suspend fun plans(projectId: Long): List<FeedPlanTable>

    @Query("SELECT c.* FROM feed_consumption c JOIN feed_batch b ON c.batchId=b.id WHERE b.projectId=:projectId ORDER BY c.id DESC")
    suspend fun consumptions(projectId: Long): List<FeedConsumptionTable>

    @Query("""
        SELECT s.* FROM feed_share s JOIN feed_consumption c ON c.id=s.consumptionId
        JOIN feed_batch b ON c.batchId=b.id WHERE b.projectId=:projectId
        ORDER BY s.consumptionId, s.animalId
    """)
    suspend fun shares(projectId: Long): List<FeedShareTable>

    @Query("SELECT * FROM feed_consumption WHERE batchId=:batchId ORDER BY id")
    suspend fun batchEvents(batchId: Long): List<FeedConsumptionTable>

    @Query("""
        SELECT s.* FROM feed_share s JOIN feed_consumption c ON c.id=s.consumptionId
        WHERE c.batchId=:batchId AND c.id>=:eventId ORDER BY s.consumptionId, s.animalId
    """)
    suspend fun sharesFrom(batchId: Long, eventId: Long): List<FeedShareTable>

    @Update
    suspend fun updateEvent(row: FeedConsumptionTable)

    @Update
    suspend fun updateBatch(row: FeedBatchTable)

    @Query("DELETE FROM feed_share WHERE consumptionId=:eventId")
    suspend fun deleteShares(eventId: Long)

    @Insert
    suspend fun insert(row: FeedBatchTable): Long

    @Insert
    suspend fun insert(row: FeedIngredientTable): Long

    @Insert
    suspend fun insert(row: FeedConsumptionTable): Long

    @Insert
    suspend fun insert(row: FeedShareTable): Long

    @Upsert
    suspend fun savePlan(row: FeedPlanTable)

    @Query("SELECT * FROM feed_plan WHERE next<=:now ORDER BY next, batchId LIMIT 1")
    suspend fun due(now: String): List<FeedPlanTable>

    @Query("SELECT MIN(next) FROM feed_plan")
    suspend fun nextTime(): String?

    @Query("SELECT * FROM feed_batch WHERE id=:id")
    suspend fun batch(id: Long): FeedBatchTable?

    @Query("SELECT * FROM feed_plan WHERE batchId=:batchId")
    suspend fun plan(batchId: Long): FeedPlanTable?

    @Query("DELETE FROM feed_batch WHERE id=:id")
    suspend fun deleteBatch(id: Long)

    @Query("DELETE FROM feed_batch")
    suspend fun clearBatches()

    @Query("SELECT * FROM feed_batch ORDER BY id")
    suspend fun exportBatches(): List<FeedBatchTable>

    @Query("SELECT * FROM feed_ingredient ORDER BY id")
    suspend fun exportIngredients(): List<FeedIngredientTable>

    @Query("SELECT * FROM feed_plan ORDER BY batchId")
    suspend fun exportPlans(): List<FeedPlanTable>

    @Query("SELECT * FROM feed_consumption ORDER BY id")
    suspend fun exportConsumptions(): List<FeedConsumptionTable>

    @Query("SELECT * FROM feed_share ORDER BY consumptionId, animalId")
    suspend fun exportShares(): List<FeedShareTable>
}

data class FeedReceipt(
    val id: Long, val title: String, val suffix: Suffix, val origin: ProductOrigin,
    val amount: Double, val cost: Double, val currency: Suffix?, val allocatedPercent: Double,
    val year: Int, val month: Int, val day: Int
)
data class FeedUsage(val title: String, val suffix: Suffix, val origin: ProductOrigin, val amount: Double)
data class FeedRecipient(val id: Long, val name: String, val daily: Double, val suffix: Suffix,
                         val heads: Int, val herdId: Long?, val herdName: String?,
                         val type: String, val isGroup: Boolean, val breed: String?, val sex: Boolean,
                         val imagePath: String?, val currentIcon: AppIcon?, val pregnant: Boolean)
data class FeedUsageTotal(val quantity: Double, val cost: Double)
