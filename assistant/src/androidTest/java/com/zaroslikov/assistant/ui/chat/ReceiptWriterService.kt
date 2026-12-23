package com.zaroslikov.assistant.ui.chat

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.Messenger
import android.os.Process
import android.os.SystemClock
import androidx.room.Room
import com.zaroslikov.assistant.data.history.HistoryDatabase
import com.zaroslikov.data.room.database.AppDatabase
import com.zaroslikov.data.room.repository.FarmOperationRepositoryImpl
import com.zaroslikov.data.room.table.project.ProjectTable
import com.zaroslikov.data.room.table.project.SettingsTable
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.operations.FarmChange
import com.zaroslikov.domain.operations.FarmOperation
import com.zaroslikov.domain.operations.FarmScope
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Только тестовый APK. Процесс писателя завершается после commit, без close и доставки результата. */
class ReceiptWriterService : Service() {
    override fun onBind(intent: Intent) = Messenger(Handler(mainLooper) {
        val name = requireNotNull(intent.getStringExtra("database"))
        check(name.startsWith("receipt-test-") && intent.getIntExtra("readerPid", -1) != Process.myPid())
        CoroutineScope(Dispatchers.IO).launch {
            val db = Room.databaseBuilder(applicationContext, AppDatabase::class.java, name).build()
            db.projectDao().insertProject(ProjectTable(42, "Ферма", "", "", true, false, null, null))
            db.settingsDao().insertSettings(SettingsTable(1, Suffix.RUBLE, Suffix.KILOGRAM, Suffix.LITERS, Suffix.METERS, 42))
            val repo = FarmOperationRepositoryImpl(db)
            val scope = FarmScope(42, Suffix.RUBLE)
            val withHistory = intent.getBooleanExtra("history", false)
            val change = if (withHistory) FarmChange.Production("Яйца", 20.toBigDecimal(), Suffix.PIECES, LocalDate.now())
                else FarmChange.Production("Молоко", 4.toBigDecimal(), Suffix.LITERS, LocalDate.now())
            repo.commit(FarmOperation("before-death", "writer", scope, change,
                repo.snapshot(scope, change), SystemClock.elapsedRealtime()))
            if (withHistory) {
                val history = Room.databaseBuilder(applicationContext, HistoryDatabase::class.java, "$name.history").build()
                withContext(Dispatchers.Main) {
                    val vm = historyChat(db, history)
                    vm.state.first { !it.isLoading }
                    vm.onIntent(AssistantChatIntent.Send("Продал 10 яиц"))
                    vm.state.first { !it.isThinking && it.messages.last().text.contains("цене") }
                    check(vm.awaitHistory())
                }
            }
            Process.killProcess(Process.myPid())
        }
        true
    }).binder
}
