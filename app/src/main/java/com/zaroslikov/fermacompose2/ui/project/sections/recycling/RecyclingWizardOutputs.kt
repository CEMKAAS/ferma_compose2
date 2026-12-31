package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import com.zaroslikov.desing.components.feature.FermaSwitch
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaFieldPair
import com.zaroslikov.desing.components.feature.FermaSegmentedButtons
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.desing.theme.marengo
import java.time.LocalDateTime

@Composable
internal fun WizardOutputs(
    draft: WizardDraft,
    stock: List<ProcessingStock>,
    suggestions: List<String>,
    update: (WizardDraft) -> Unit
) {
    WizardHeading("Что получится?")
    val rawNames = draft.rawNames(stock)
    val products = suggestions.filter { it.trim().lowercase() !in rawNames }
    draft.outputs.forEach { output ->
        key(output.key) {
            OutputCard(output, draft.start, products, draft.outputs.size > 1, {
                update(draft.copy(outputs = draft.outputs - output))
            }) { edited ->
                update(draft.copy(outputs = draft.outputs.map { if (it.key == output.key) edited else it }))
            }
            val error = output.error(draft.start, rawNames)
            if (error != null && output.title.isNotBlank() &&
                (output.count.isNotEmpty() || output.delayed || output.title.trim().lowercase() in rawNames ||
                    output.title.any { it == '/' || it == '\\' })) ProcessingHint(error, error = true)
        }
    }
    ProcessingButton("＋ Добавить продукт", {
        update(draft.copy(outputs = draft.outputs + WizardOutput(key = draft.outputs.maxOf { it.key } + 1)))
    }, Modifier.fillMaxWidth(), outlined = true)
    val unknown = draft.outputs.filter { it.delayed && it.count.isBlank() && it.title.isNotBlank() }
    if (unknown.isNotEmpty()) {
        ProcessingHint(if (unknown.size == 1) "Укажите фактическое количество при приёмке продукта «${unknown.first().title.trim()}»."
            else "Укажите фактический выход каждого продукта при приёмке.")
    }
}

@Composable
private fun OutputCard(
    output: WizardOutput,
    start: LocalDateTime,
    suggestions: List<String>,
    removable: Boolean,
    onRemove: () -> Unit,
    update: (WizardOutput) -> Unit
) {
    ProcessingCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    ProcessingName(output.title, { update(output.copy(title = it)) }, suggestions)
                }
                if (removable) IconButton(onRemove) {
                    Icon(Icons.Outlined.Close, "Удалить продукт ${output.title}", Modifier.size(18.dp), tint = fermaColors.foreground(marengo))
                }
            }
            FermaFieldPair(1.3f, first = { modifier ->
                ProcessingField(output.count, { update(output.withCount(it)) }, "Количество", modifier)
            }, second = { modifier ->
                ProcessingUnit(output.unit, { update(output.withUnit(it)) }, modifier, output.title)
            })
            if (output.delayed) Text("Количество и единицу можно не указывать", color = fermaColors.foreground(marengo), fontSize = 12.sp)
            Row(Modifier.fillMaxWidth().toggleable(output.delayed, role = Role.Switch) {
                update(output.copy(delayed = it))
            }, verticalAlignment = Alignment.CenterVertically) {
                Text("Будет готово позже", Modifier.weight(1f), color = fermaColors.text,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                FermaSwitch(output.delayed, null, accent = fermaColors.text)
            }
            if (output.delayed) {
                FermaSegmentedButtons(
                    options = listOf("Через время", "Дата и время"),
                    selectedIndex = if (output.relative) 0 else 1,
                    onSelect = { index ->
                        update(output.copy(relative = index == 0, deadline = output.deadline ?: start.plusHours(1)))
                    }
                )
                if (output.relative) {
                    FermaFieldPair(first = { modifier ->
                        ProcessingField(output.hours, { if (it.all(Char::isDigit)) update(output.copy(hours = it)) },
                            "Часы", modifier, placeholder = "0")
                    }, second = { modifier ->
                        ProcessingField(output.minutes, { if (it.all(Char::isDigit)) update(output.copy(minutes = it)) },
                            "Минуты", modifier, placeholder = "00")
                    })
                } else {
                    ProcessingDateTime(output.deadline ?: start.plusHours(1)) { update(output.copy(deadline = it)) }
                }
            }
        }
    }
}
