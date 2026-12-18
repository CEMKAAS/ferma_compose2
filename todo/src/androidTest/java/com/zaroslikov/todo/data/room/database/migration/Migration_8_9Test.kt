package com.zaroslikov.todo.data.room.database.migration

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.zaroslikov.todo.data.room.database.TodoDatabase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class Migration_8_9Test {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), TodoDatabase::class.java)

    @Test fun existingTasksSurviveWithoutSyntheticReceipts() {
        val name = "todo-operation-migration"
        helper.createDatabase(name, 8).use { db ->
            db.execSQL("INSERT INTO todo_list_table (id,idPT,title,created_at) VALUES (1,7,'Сад','2026-01-01T10:00')")
            db.execSQL("INSERT INTO todo_status_table (id,idPT,title) VALUES (1,7,'В планах')")
            db.execSQL("INSERT INTO todo_task_table (id,list_id,title,status_id,created_at,repeat_period) VALUES (5,1,'Полив',1,'2026-01-01T10:00','day')")
        }
        helper.runMigrationsAndValidate(name, 9, true, MIGRATION_8_9).use { db ->
            db.query("SELECT title,repeat_period FROM todo_task_table WHERE id=5").use {
                assertTrue(it.moveToFirst())
                assertEquals("Полив", it.getString(0))
                assertEquals("day", it.getString(1))
            }
            db.query("SELECT * FROM todo_operation").use { assertFalse(it.moveToFirst()) }
        }
    }
}
