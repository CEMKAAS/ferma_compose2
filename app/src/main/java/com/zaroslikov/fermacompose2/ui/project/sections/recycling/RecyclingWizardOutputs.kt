package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.fermacompose2.black_2
import com.zaroslikov.fermacompose2.ghostly_white
import com.zaroslikov.fermacompose2.grey_2
import com.zaroslikov.fermacompose2.marengo
import java.time.LocalDateTime
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role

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
                    Icon(Icons.Outlined.Close, "Удалить продукт ${output.title}", Modifier.size(18.dp), tint = marengo)
                }
            }
            ProcessingPair(1.3f, first = { modifier ->
                ProcessingField(output.count, { update(output.withCount(it)) }, "Количество", modifier)
            }, second = { modifier ->
                ProcessingUnit(output.unit, { update(output.withUnit(it)) }, modifier, output.title)
            })
            if (output.delayed) Text("Количество и единицу можно не указывать", color = marengo, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth().toggleable(output.delayed, role = Role.Switch) {
                update(output.copy(delayed = it))
            }, verticalAlignment = Alignment.CenterVertically) {
                Text("Будет готово позже", Modifier.weight(1f), color = black_2,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Switch(output.delayed, null, colors = SwitchDefaults.colors(checkedTrackColor = black_2,
                    checkedThumbColor = Color.White, uncheckedTrackColor = grey_2, uncheckedBorderColor = grey_2))
            }
            if (output.delayed) {
                Box(Modifier.fillMaxWidth().selectableGroup().background(ghostly_white, RoundedCornerShape(14.dp))
                    .padding(4.dp)) {
                    val mode: @Composable (Modifier, Boolean, String) -> Unit = { modifier, relative, text ->
                        val chosen = output.relative == relative
                        Box(modifier.selectable(chosen, role = Role.RadioButton) {
                            update(output.copy(relative = relative, deadline = output.deadline ?: start.plusHours(1)))
                        }.background(if (chosen) Color.White else Color.Transparent, RoundedCornerShape(12.dp))
                            .heightIn(min = 40.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                            Text(text, color = if (chosen) black_2 else marengo, fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp)
                        }
                    }
                    if (processingCompact()) {
                        Column {
                            mode(Modifier.fillMaxWidth(), true, "Через время")
                            mode(Modifier.fillMaxWidth(), false, "Дата и время")
                        }
                    } else {
                        Row {
                            mode(Modifier.weight(1f), true, "Через время")
                            mode(Modifier.weight(1f), false, "Дата и время")
                        }
                    }
                }
                if (output.relative) {
                    ProcessingPair(first = { modifier ->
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
