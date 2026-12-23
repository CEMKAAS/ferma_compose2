package com.zaroslikov.data.room.dao

import android.database.Cursor
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.zaroslikov.data.room.table.animal.AnimalCountTable
import com.zaroslikov.data.room.table.animal.AnimalTable
import com.zaroslikov.data.room.table.ferma.AddTable
import com.zaroslikov.data.room.table.ferma.ExpensesTable
import com.zaroslikov.data.room.table.ferma.FarmOperationTable
import com.zaroslikov.data.room.table.ferma.NoteTable
import com.zaroslikov.data.room.table.ferma.SaleTable

@Dao
interface FarmOperationDao {
    @Insert
    suspend fun record(row: FarmOperationTable): Long

    @Query("SELECT * FROM farm_operation_table WHERE operationId = :id")
    suspend fun find(id: String): FarmOperationTable?

    @Query("SELECT EXISTS(SELECT 1 FROM farm_operation_table WHERE originalId = :id)")
    suspend fun undone(id: String): Boolean

    @Query("SELECT * FROM farm_operation_table WHERE projectId = :project AND reported = 0 ORDER BY rowid")
    suspend fun unreported(project: Long): List<FarmOperationTable>

    @Query("UPDATE farm_operation_table SET reported = 1 WHERE projectId = :project AND operationId = :id")
    suspend fun acknowledge(project: Long, id: String): Int

    @Insert
    suspend fun insertNote(item: NoteTable): Long

    @Query("SELECT * FROM note_table WHERE idPT = :project AND _id = :id")
    suspend fun note(project: Long, id: Long): NoteTable?

    @Query("SELECT EXISTS(SELECT 1 FROM note_table WHERE _id = :id)")
    suspend fun noteExists(id: Long): Boolean

    @Query("UPDATE note_table SET title = :title, note = :note, date = :date WHERE idPT = :project AND _id = :id")
    suspend fun editNote(project: Long, id: Long, title: String, note: String, date: String): Int

    @Query("DELETE FROM note_table WHERE idPT = :project AND _id = :id")
    suspend fun deleteNote(project: Long, id: Long): Int

    @Insert
    suspend fun add(item: AddTable): Long

    @Insert
    suspend fun sale(item: SaleTable): Long

    @Insert
    suspend fun expense(item: ExpensesTable): Long

    @Insert
    suspend fun animal(item: AnimalTable): Long

    @Insert
    suspend fun count(item: AnimalCountTable): Long

    // Курсоры читаются целиком внутри транзакции. Для снимка нужны также поля,
    // не представленные в команде, без нормализации конвертерами Room.
    @Query("""
        SELECT p.id, p.title, p.date, s.id AS settingsId, s.currency_suffix
        FROM project_table p JOIN settings_table s ON s.idPT = p.id
        WHERE p.id = :project AND p.mode = 1 AND p.archive = 0
    """)
    fun project(project: Long): Cursor

    @Query("SELECT * FROM add_table WHERE idPT = :project AND _id = :id")
    fun productionRow(project: Long, id: Long): Cursor

    @Query("SELECT * FROM sale_table WHERE idPT = :project AND _id = :id")
    fun saleRow(project: Long, id: Long): Cursor

    @Query("SELECT * FROM expenses_table WHERE idPT = :project AND _id = :id")
    fun expenseRow(project: Long, id: Long): Cursor

    @Query("SELECT * FROM animal_table WHERE idPT = :project AND id = :id AND archive = 0")
    fun animalRow(project: Long, id: Long): Cursor

    @Query("SELECT * FROM animal_count_table WHERE animal_id = :animal AND id = :id")
    fun countRow(animal: Long, id: Long): Cursor

    @Query("SELECT * FROM animal_table WHERE idPT = :project AND name = :name ORDER BY id")
    fun namesakes(project: Long, name: String): Cursor

    @Query("""
        SELECT title, count_suffix AS unit, 0 AS origin, 0 AS feed FROM add_table WHERE idPT = :project
        UNION
        SELECT title, count_suffix, 1, is_food FROM expenses_table WHERE idPT = :project
            AND animalId IS NULL AND animal_vaccination_id IS NULL AND animal_count_id IS NULL
        UNION
        SELECT title, count_suffix, 2, 0 FROM sale_table WHERE idPT = :project
            AND animal_id IS NULL AND animal_count_id IS NULL
    """)
    suspend fun products(project: Long): List<FarmProduct>

    @Query("""
        SELECT title, count_suffix AS unit, 0 AS origin FROM add_table
            WHERE idPT = :project AND animal_count_id IS NULL
        UNION
        SELECT title, count_suffix, 1 FROM expenses_table
            WHERE idPT = :project AND animalId IS NULL AND animal_vaccination_id IS NULL AND animal_count_id IS NULL
        UNION
        SELECT title, count_suffix, COALESCE(product_origin, 2) FROM sale_table
            WHERE idPT = :project AND animal_id IS NULL AND animal_count_id IS NULL
        ORDER BY title, unit, origin
    """)
    suspend fun catalog(project: Long): List<FarmCatalogRow>

    @Query("""
        SELECT 0 AS source, _id, count, count_suffix, 0 AS origin, price, NULL AS price_all
            FROM add_table WHERE idPT = :project AND title = :title
        UNION ALL
        SELECT 1, _id, count, count_suffix, 1, price, price_all FROM expenses_table
            WHERE idPT = :project AND title = :title AND animalId IS NULL AND animal_vaccination_id IS NULL
            AND animal_count_id IS NULL AND is_food = 0
        UNION ALL
        SELECT 2, _id, count, count_suffix, product_origin, price, price_all FROM sale_table
            WHERE idPT = :project AND title = :title AND animal_id IS NULL AND animal_count_id IS NULL
        UNION ALL
        SELECT 3, _id, count, count_suffix, product_origin, price, price_all FROM write_off_table
            WHERE idPT = :project AND title = :title AND animal_count_id IS NULL
        ORDER BY source, _id
    """)
    fun movements(project: Long, title: String): Cursor

    // Проверяем даже ссылки из другого проекта: при нарушении владения каскад особенно опасен.
    @Query("""
        SELECT EXISTS(SELECT 1 FROM animal_count_table WHERE animal_id = :animal AND id != :counter)
            OR EXISTS(SELECT 1 FROM animal_table WHERE mother_id = :animal OR father_id = :animal)
            OR EXISTS(SELECT 1 FROM animal_pregnancy_table WHERE animal_id = :animal OR sire_id = :animal)
            OR EXISTS(SELECT 1 FROM animal_size_table WHERE animal_id = :animal)
            OR EXISTS(SELECT 1 FROM animal_weight_table WHERE animal_id = :animal)
            OR EXISTS(SELECT 1 FROM animal_vaccination_table WHERE animal_id = :animal)
            OR EXISTS(SELECT 1 FROM template_table WHERE animal_id = :animal)
            OR EXISTS(SELECT 1 FROM ExpensesAnimalTable WHERE idAnimal = :animal)
            OR EXISTS(SELECT 1 FROM add_table WHERE animal_id = :animal OR animal_count_id = :counter)
            OR EXISTS(SELECT 1 FROM sale_table WHERE animal_id = :animal OR animal_count_id = :counter)
            OR EXISTS(SELECT 1 FROM write_off_table WHERE animal_count_id = :counter)
            OR EXISTS(SELECT 1 FROM expenses_table WHERE (animalId = :animal OR animal_count_id = :counter)
                AND _id IS NOT :expense)
    """)
    suspend fun animalInUse(animal: Long, counter: Long, expense: Long?): Boolean

    @Query("""
        SELECT EXISTS(SELECT 1 FROM ExpensesAnimalTable WHERE idExpenses = :id)
            OR EXISTS(SELECT 1 FROM feed_ingredient WHERE origin = 1 AND sourceId = :id)
            OR EXISTS(SELECT 1 FROM feed_batch WHERE legacyId = :id)
            OR EXISTS(SELECT 1 FROM expenses_table WHERE _id = :id AND is_food = 1)
    """)
    suspend fun expenseInUse(id: Long): Boolean

    @Query("""
        SELECT EXISTS(SELECT 1 FROM recycling_product_table WHERE add_id = :id)
            OR EXISTS(SELECT 1 FROM feed_ingredient WHERE origin = 0 AND sourceId = :id)
    """)
    suspend fun productionInUse(id: Long): Boolean

    @Query("DELETE FROM add_table WHERE idPT = :project AND _id = :id")
    suspend fun deleteProduction(project: Long, id: Long): Int

    @Query("DELETE FROM sale_table WHERE idPT = :project AND _id = :id")
    suspend fun deleteSale(project: Long, id: Long): Int

    @Query("DELETE FROM expenses_table WHERE idPT = :project AND _id = :id")
    suspend fun deleteExpense(project: Long, id: Long): Int

    @Query("""
        DELETE FROM animal_count_table WHERE id = :id AND animal_id = :animal
        AND EXISTS(SELECT 1 FROM animal_table WHERE id = :animal AND idPT = :project)
    """)
    suspend fun deleteCounter(project: Long, animal: Long, id: Long): Int

    @Query("DELETE FROM animal_table WHERE idPT = :project AND id = :id")
    suspend fun deleteAnimal(project: Long, id: Long): Int
}

data class FarmCatalogRow(val title: String, val unit: Int, val origin: Int)

data class FarmProduct(val title: String, val unit: Int, val origin: Int, val feed: Boolean)
