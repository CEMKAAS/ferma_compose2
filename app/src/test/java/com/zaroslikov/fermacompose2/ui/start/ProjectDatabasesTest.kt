package com.zaroslikov.fermacompose2.ui.start

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class ProjectDatabasesTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun failedImportClearsOnlyFailedSectionAndContinues() = runBlocking {
        val actions = mutableListOf<String>()
        val failed = updateSeparateDatabases(
            calendar = { replaceOrClear({ actions += "clear calendar" }) { actions += "calendar" } },
            crm = { replaceOrClear({ actions += "clear crm" }) { error("CRM") } },
            todo = { actions += "todo" },
        )
        assertEquals(listOf("CRM"), failed)
        assertEquals(listOf("calendar", "clear crm", "todo"), actions)
    }

    @Test
    fun failedCleanupBlocksReusedIdsUntilSuccessfulRetryEvenAfterRestart() = runBlocking {
        val file = folder.root.resolve("pending")
        val first = RestoreGuard(file)
        try {
            first.restore { mark ->
                mark()
                assertEquals(RestoreGuard.State.IMPORTING, first.state.value)
                updateSeparateDatabases(
                    calendar = { replaceOrClear({ error("clear") }) { error("import") } },
                    crm = {}, todo = {}
                )
            }
            org.junit.Assert.fail()
        } catch (error: StaleSection) {
            assertEquals("clear", error.cause?.suppressed?.single()?.message)
        }
        assertEquals(RestoreGuard.State.INTERRUPTED, first.state.value)
        val second = RestoreGuard(file)
        assertEquals(RestoreGuard.State.INTERRUPTED, second.state.value)
        second.restore { mark -> mark() }
        assertEquals(RestoreGuard.State.READY, RestoreGuard(file).state.value)
    }

    @Test
    fun rollbackBeforePublicationDoesNotLockOldData() = runBlocking {
        val guard = RestoreGuard(folder.root.resolve("pending"))
        runCatching { guard.restore { error("validation") } }
        assertEquals(RestoreGuard.State.READY, guard.state.value)
    }
}
