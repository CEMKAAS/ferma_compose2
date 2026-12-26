package com.zaroslikov.fermacompose2.ui.project.sections.baseComposable

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zaroslikov.domain.repository.FeedStockReserved
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Present a reservation conflict above the current sheet, keeping its draft open for correction. */
internal class StockEntryGuard(private val scope: CoroutineScope) {
    var warning by mutableStateOf<String?>(null)
        private set

    fun dismiss() { warning = null }

    fun save(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (reserved: FeedStockReserved) {
                warning = reserved.message ?: "Часть «${reserved.title}» зарезервирована на корм. Уменьшите количество."
            }
        }
    }
}

@Composable
internal fun StockReservationWarning(guard: StockEntryGuard) {
    val message = guard.warning ?: return
    AlertDialog(
        onDismissRequest = guard::dismiss,
        title = { Text("Недостаточно свободного остатка") },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = guard::dismiss) { Text("Исправить") } }
    )
}
