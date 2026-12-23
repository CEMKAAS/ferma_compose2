package com.zaroslikov.data.room.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import com.zaroslikov.domain.repository.FeedSourceLocked
import com.zaroslikov.data.room.dto.animal.AnimalCountPriceDto
import com.zaroslikov.data.room.table.animal.AnimalCountTable
import kotlinx.coroutines.flow.Flow

@Dao
interface AnimalCountDao {
    @Query("SELECT * from animal_count_table")
    fun getAllAnimalCountTableForExport(): Flow<List<AnimalCountTable>>

    @Upsert
    suspend fun insertAllAnimalCountTable(data: List<AnimalCountTable>)

    @Query("DELETE FROM animal_count_table")
    suspend fun deleteAllAnimalCountTable()

    @Transaction
    suspend fun clearAndInsertAnimalCountTableForImport(animalCountTable: List<AnimalCountTable>) {
        deleteAllAnimalCountTable()
        insertAllAnimalCountTable(animalCountTable)
    }

    @Insert
    suspend fun insertAnimalCountTable(animalCountTable: AnimalCountTable): Long

    @Update
    suspend fun updateAnimalCountTable(animalCountTable: AnimalCountTable)

    @Query("SELECT * FROM animal_count_table WHERE id = :id")
    suspend fun getCountRow(id: Long): AnimalCountTable?

    /** Самки и самцы обезличенной группы: прибавить (отрицательное — убавить, не ниже 0). */
    @Query(
        "UPDATE animal_table SET females_count = MAX(females_count + :females, 0), " +
                "males_count = MAX(males_count + :males, 0) WHERE id = :animalId AND is_group = 1"
    )
    suspend fun addGroupSexCounts(animalId: Long, females: Int, males: Int)

    /** Запись и пол группы — вместе: продажа самок убавляет самок группы. */
    @Transaction
    suspend fun insertCountWithSex(row: AnimalCountTable): Long {
        val id = insertAnimalCountTable(row)
        applyGroupSex(row, direction = 1)
        return id
    }

    /** Правка записи: пол старой версии возвращается в группу, новой — применяется. */
    @Transaction
    suspend fun updateCountWithSex(row: AnimalCountTable) {
        getCountRow(row.id)?.let { applyGroupSex(it, direction = -1) }
        updateAnimalCountTable(row)
        applyGroupSex(row, direction = 1)
    }

    /** Удаление записи: её пол возвращается в группу. */
    @Transaction
    suspend fun deleteCountWithSex(id: Long) {
        val old = getCountRow(id)
        deleteAnimalCountTable(id)
        old?.let { applyGroupSex(it, direction = -1) }
    }

    @Query("SELECT herd_id FROM animal_count_table WHERE id = :id")
    suspend fun getCountHerdId(id: Long): Long?

    @Query("""
        SELECT EXISTS(SELECT 1 FROM add_table a
            JOIN feed_ingredient i ON i.origin=0 AND i.sourceId=a._id
            WHERE a.animal_count_id=:id)
    """)
    suspend fun hasFeedProducts(id: Long): Boolean

    @Transaction
    suspend fun deleteAnimalCountTable(id: Long) {
        if (hasFeedProducts(id)) throw FeedSourceLocked()
        deleteAnimalCountRow(id)
    }

    @Query("DELETE FROM animal_count_table WHERE id =:id")
    suspend fun deleteAnimalCountRow(id: Long)

    @Query(
        """
    WITH FirstRow AS (
        SELECT *
        FROM animal_count_table
        WHERE animal_id = :id
        ORDER BY DATE(printf('%04d-%02d-%02d', substr(date, 7, 4), substr(date, 4, 2), substr(date, 1, 2))) DESC, id DESC
        LIMIT 1
    ),
    Calculation AS (
        SELECT
            CASE
                WHEN (SELECT version FROM FirstRow) IS NULL THEN
                    COALESCE( (SELECT count FROM FirstRow), 0)
                ELSE
                   COALESCE((SELECT SUM(
                        CASE
                            WHEN version IN ($ANIMAL_COUNT_PLUS) THEN count
                            WHEN version IN ($ANIMAL_COUNT_MINUS) THEN -count
                            ELSE 0
                        END
                    ) FROM animal_count_table WHERE animal_id = :id), 0)
        END AS calculatedCount
    )
    SELECT 
        id,
        (SELECT calculatedCount FROM Calculation) AS count,
        suffix,
        date,
        animal_id,
        note,
        version,
        females_count,
        males_count
    FROM FirstRow
"""
    )
    fun getCountAnimalLimit(id: Long): Flow<AnimalCountTable?>

    @Query(
        "SELECT id, count, suffix, date, animal_id, note, version, females_count, males_count," +
                "  CASE" +
                "        WHEN version = 0 THEN (SELECT PRICE FROM sale_table WHERE animal_count_id = id)" +
                "        WHEN version IN (1, 5) THEN (SELECT price FROM expenses_table WHERE animal_count_id = id)" +
                "        WHEN version IN (2, 3) THEN (SELECT price FROM write_off_table WHERE animal_count_id = id)" +
                "        ELSE NULL" +
                "    END AS price," +
                "  CASE" +
                "        WHEN version = 0 THEN (SELECT price_all FROM sale_table WHERE animal_count_id = id)" +
                "        WHEN version IN (1, 5) THEN (SELECT price_all FROM expenses_table WHERE animal_count_id = id)" +
                "        WHEN version IN (2, 3) THEN (SELECT price_all FROM write_off_table WHERE animal_count_id = id)" +
                "        ELSE NULL" +
                "    END AS price_all," +
                "  CASE" +
                "        WHEN version = 0 THEN (SELECT buyer FROM sale_table WHERE animal_count_id = id)" +
                "        ELSE NULL" +
                "    END AS buyer," +
                "  CASE" +
                "        WHEN version = 0 THEN (SELECT _id FROM sale_table WHERE animal_count_id = id)" +
                "        WHEN version IN (1, 5) THEN (SELECT _id FROM expenses_table WHERE animal_count_id = id)" +
                "        WHEN version IN (2, 3) THEN (SELECT _id FROM write_off_table WHERE animal_count_id = id)" +
                "        ELSE NULL" +
                "    END AS table_id," +
                "  CASE" +
                "        WHEN version = 0 THEN (SELECT idPT FROM sale_table WHERE animal_count_id = id)" +
                "        WHEN version IN (1, 5) THEN (SELECT idPT FROM expenses_table WHERE animal_count_id = id)" +
                "        WHEN version IN (2, 3) THEN (SELECT idPT FROM write_off_table WHERE animal_count_id = id)" +
                "        ELSE NULL" +
                "    END AS idPT," +
                "  CASE" +
                "        WHEN version IN (2, 3) THEN (SELECT status FROM write_off_table WHERE animal_count_id = id)" +
                "        ELSE NULL" +
                "    END AS status" +
                " FROM animal_count_table" +
                " WHERE animal_id=:id" +
                " ORDER BY DATE(printf('%04d-%02d-%02d', substr(date, 7, 4), substr(date, 4, 2), substr(date, 1, 2))) DESC, id DESC"
    )
    fun getCountAnimal(id: Long): Flow<List<AnimalCountPriceDto>>
}
/**
 * Пол записи [row] в счётчики самок и самцов группы: со знаком версии (продажа убавляет,
 * приход прибавляет); [direction] = -1 — отменить запись.
 */
private suspend fun AnimalCountDao.applyGroupSex(row: AnimalCountTable, direction: Int) {
    val sign = (row.version?.sign ?: 0) * direction
    if (sign == 0 || (row.femalesCount == 0 && row.malesCount == 0)) return
    addGroupSexCounts(row.animalId, sign * row.femalesCount, sign * row.malesCount)
}
