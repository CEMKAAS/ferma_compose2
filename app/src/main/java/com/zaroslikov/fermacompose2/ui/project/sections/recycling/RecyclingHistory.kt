package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import com.zaroslikov.desing.theme.orang_3
import com.zaroslikov.desing.theme.orang_6
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val historyDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("ru"))
private val historyTime = DateTimeFormatter.ofPattern("HH:mm")

internal fun RecyclingItem.receiptMoment(): LocalDateTime =
    products.filter { it.product.isCompleted }.mapNotNull { it.product.readyDateTime() }.maxOrNull()
        ?: startedAt()

internal fun RecyclingItem.historyMoment(): LocalDateTime? =
    if (isInterrupted) recycling.interruptedAt?.let(LocalDateTime::parse) else receiptMoment()

@Composable
internal fun RecyclingHistory(items: List<RecyclingItem>, onOpen: (Long) -> Unit, onBack: () -> Unit) {
    var interrupted by rememberSaveable { mutableStateOf(false) }
    val sections = remember(items, interrupted) {
        items.filter { batch ->
            if (interrupted) batch.isInterrupted
            else batch.matchesJournal("", completed = true)
        }.sortedByDescending { it.historyMoment() }.groupBy { it.historyMoment()?.toLocalDate() }
    }

    Column(Modifier.fillMaxSize().background(fermaColors.background)) {
        ProcessingHeader("История переработки", onBack)
        FermaSegmentedButtons(
            options = listOf("Завершённые", "Прерванные"),
            selectedIndex = if (interrupted) 1 else 0,
            onSelect = { interrupted = it == 1 },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            role = Role.Tab
        )
        if (sections.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(if (interrupted) "Нет прерванных партий" else "Нет завершённых партий", color = fermaColors.foreground(marengo))
            }
        } else {
            key(interrupted) {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    sections.forEach { (date, batches) ->
                        item(key = date.toString()) {
                            Text(
                                date?.format(historyDate)?.replaceFirstChar { it.titlecase() }
                                    ?: "Дата прерывания неизвестна",
                                Modifier.padding(top = 8.dp).semantics { heading() },
                                fontWeight = FontWeight.Bold, color = fermaColors.text, fontSize = 16.sp
                            )
                        }
                        items(batches, key = { it.recycling.id }) { batch ->
                            HistoryCard(batch, interrupted) { onOpen(batch.recycling.id) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryCard(batch: RecyclingItem, interrupted: Boolean, onOpen: () -> Unit) {
    val tint = if (interrupted) fermaColors.foreground(orang_6) else processingAccent
    ProcessingCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    if (interrupted) Icons.Outlined.DeleteOutline else Icons.Outlined.CheckCircle, null,
                    Modifier.size(36.dp).background(if (interrupted) fermaColors.container(orang_3) else ProcessingMint, RoundedCornerShape(12.dp))
                        .padding(8.dp), tint = tint
                )
                BatchProductRows(batch.products, Modifier.weight(1f), history = true)
                Icon(Icons.Outlined.ChevronRight, null, tint = fermaColors.foreground(marengo), modifier = Modifier.size(18.dp))
            }
            val status = if (interrupted) "Прервана" else "На складе"
            val label = batch.historyMoment()?.let { "$status · ${it.format(historyTime)}" } ?: status
            val number = "Партия № ${batch.recycling.id}"
            if (processingCompact()) {
                Text(number, color = fermaColors.foreground(marengo), fontSize = 12.sp)
                Text(label, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(number, Modifier.weight(1f), color = fermaColors.foreground(marengo), fontSize = 12.sp)
                Text(label, color = tint, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
        }
    }
}
