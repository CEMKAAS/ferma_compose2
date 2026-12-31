package com.zaroslikov.fermacompose2.ui.project.sections.recycling

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaSearchField
import com.zaroslikov.desing.theme.fermaColors
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.desing.theme.black_2
import com.zaroslikov.desing.theme.marengo
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.zaroslikov.domain.models.table.DomainRecyclingProduct
import com.zaroslikov.domain.models.table.DomainWriteOffTable

private val steps = listOf("Выбор продукции", "Количество сырья", "Готовая продукция", "Стоимость продукции", "Проверка")

@Composable
internal fun RecyclingWizard(
    stock: List<ProcessingStock>,
    suggestions: List<String>,
    currency: Suffix,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSave: (LocalDateTime, List<DomainWriteOffTable>, List<DomainRecyclingProduct>, String) -> Unit
) {
    var draft by rememberSaveable { mutableStateOf(WizardDraft()) }
    var step by rememberSaveable { mutableIntStateOf(1) }
    val selection = rememberSaveableStateHolder()
    val now by produceState(LocalDateTime.now(), draft.start) {
        value = LocalDateTime.now()
        while (draft.startsLaterThan(value)) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            value = LocalDateTime.now()
        }
    }
    val canContinue = !busy && draft.validFor(step, stock, now)
    fun back() {
        if (busy) return
        if (step > 1) step-- else onDismiss()
    }
    BackHandler { back() }
    val compact = processingCompact()
    val header: @Composable () -> Unit = { WizardHeader(step, busy, onDismiss) }
    Column(Modifier.fillMaxSize().background(fermaColors.background)) {
        if (!compact) Box(Modifier.padding(horizontal = 16.dp)) { header() }
        key(step) {
            if (step == 1) {
                selection.SaveableStateProvider("stock") {
                    StockSelection(stock, draft.raw, currency, header) { raw ->
                        draft = draft.copy(raw = raw, estimates = draft.estimates.filterKeys { it in raw })
                    }
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp).padding(top = if (compact) 0.dp else 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (compact) header()
                    when {
                        !draft.validFor(1, stock, now) -> {
                            ProcessingHint("Остатки изменились. Проверьте выбранное сырьё.", error = true)
                            ProcessingButton("К выбору сырья", { step = 1 })
                        }
                        step == 2 -> RawQuantities(stock, draft, now) { draft = it }
                        !draft.validFor(2, stock, now) -> {
                            ProcessingHint("Остатки изменились. Уточните количество сырья.", error = true)
                            ProcessingButton("К количеству сырья", { step = 2 })
                        }
                        step == 3 -> WizardOutputs(draft, stock, suggestions) { draft = it }
                        step == 4 -> WizardCosts(draft, stock, currency) { draft = it }
                        step == 5 -> WizardReview(draft, stock, currency, { draft = it }, { step = it })
                    }
                }
            }
        }
        ProcessingFooter(
            primary = if (step < 5) "Далее" else "Сохранить",
            onConfirm = {
                if (step < 5) step++ else if (canContinue) {
                    onSave(draft.start, draft.ingredients(stock, currency),
                        draft.outputs.map { it.product(draft.start) }, draft.note.trim())
                }
            }, enabled = canContinue, onCancel = ::back, cancelEnabled = !busy,
            cancelText = if (step == 1) "Отмена" else "Назад"
        )
    }
}

@Composable
private fun WizardHeader(step: Int, busy: Boolean, onDismiss: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 14.dp).align(Alignment.CenterHorizontally)
            .size(28.dp, 4.dp).background(fermaColors.foreground(Color.DarkGray), RoundedCornerShape(4.dp)))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Новая переработка", Modifier.weight(1f), color = fermaColors.text,
                fontSize = 19.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold)
            IconButton(onClick = onDismiss, enabled = !busy) {
                Icon(Icons.Outlined.Close, "Закрыть", Modifier.size(20.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Шаг $step из 5 · ${steps[step - 1]}", Modifier.weight(1f), color = fermaColors.foreground(marengo),
                fontSize = 13.sp, lineHeight = 17.sp)
            Text("${step * 20}%", color = processingAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        ProcessingProgress(step / 5f, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun WizardHeading(text: String, onEdit: (() -> Unit)? = null) {
    if (processingCompact() && onEdit != null) {
        Column(Modifier.fillMaxWidth()) {
            Text(text, Modifier.semantics { heading() }, fontSize = 16.sp,
                fontWeight = FontWeight.Bold, color = fermaColors.text)
            TextButton(onClick = onEdit, modifier = Modifier.align(Alignment.End)) {
                Text("Изменить", color = processingAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, fontSize = 16.sp,
            fontWeight = FontWeight.Bold, color = fermaColors.text)
        if (onEdit != null) {
            Text("Изменить", Modifier.clickable(onClick = onEdit).padding(vertical = 6.dp),
                color = processingAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun StockSectionHeading(origin: ProductOrigin, collapsed: Boolean, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(role = Role.Button, onClickLabel = if (collapsed) "Развернуть" else "Свернуть", onClick = onToggle)
        .semantics {
            heading()
            stateDescription = if (collapsed) "Свёрнуто" else "Развёрнуто"
        }, verticalAlignment = Alignment.CenterVertically) {
        Text(if (origin == ProductOrigin.ADD) "Своя продукция" else "Покупки", Modifier.weight(1f),
            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = fermaColors.text)
        Icon(if (collapsed) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
            null, tint = fermaColors.foreground(marengo))
    }
}

@Composable
private fun ColumnScope.StockSelection(
    stock: List<ProcessingStock>,
    raw: Map<String, String>,
    currency: Suffix,
    header: @Composable () -> Unit,
    onRaw: (Map<String, String>) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val stockCollapsed = rememberSaveable { mutableStateOf(emptySet<ProductOrigin>()) }
    val searchCollapsed = remember(query) { mutableStateOf(emptySet<ProductOrigin>()) }
    var collapsed by if (query.isBlank()) stockCollapsed else searchCollapsed
    val filtered = remember(query, stock) { stock.filter { it.title.contains(query.trim(), true) } }
    val missing = raw.keys - stock.map { it.key }.toSet()
    val compact = processingCompact()
    if (!compact) FermaSearchField(query, { query = it }, "Поиск по остаткам", Modifier.fillMaxWidth().padding(16.dp))
    // В прокручиваемом списке поле поиска не должно терять фокус при вводе.
    key(if (compact) null else query) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (compact) {
                item("header") { header() }
                item("search") { FermaSearchField(query, { query = it }, "Поиск по остаткам") }
                if (raw.isNotEmpty()) item("selection") { StockSummary(raw.size) { onRaw(emptyMap()) } }
            }
            if (missing.isNotEmpty()) item {
                ProcessingHint("Часть сырья закончилась. Сбросьте выбор и выберите сырьё снова.", error = true)
            }
            if (filtered.isEmpty()) item {
                ProcessingHint(if (stock.isEmpty()) "На складе нет сырья. Добавьте продукцию или покупку."
                    else "Ничего не найдено")
            }
            for (origin in listOf(ProductOrigin.ADD, ProductOrigin.EXPENSES)) {
                val group = filtered.filter { it.origin == origin }
                if (group.isEmpty()) continue
                val folded = origin in collapsed
                item("section:${origin.code}") {
                    StockSectionHeading(origin, folded) {
                        collapsed = if (folded) collapsed - origin else collapsed + origin
                    }
                }
                if (folded) continue
                items(group, key = { it.key }) { row ->
                    val checked = row.key in raw
                    ProcessingCard(interaction = Modifier.toggleable(checked, role = Role.Checkbox) {
                        onRaw(if (it) raw + (row.key to "") else raw - row.key)
                    }) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 74.dp).padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            ProcessingIcon(row.origin)
                            val price = row.unitPrice?.takeIf { origin == ProductOrigin.EXPENSES }
                            Column(Modifier.weight(1f)) {
                                Text(row.title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = fermaColors.text)
                                row.purchaseDateLabel?.let { Text(it, color = fermaColors.foreground(marengo), fontSize = 12.sp, lineHeight = 16.sp) }
                                if (price != null) Text("${price.moneyText()} ${currency.processingSymbol()}/${row.suffix.processingSymbol()}",
                                    color = fermaColors.foreground(marengo), fontSize = 12.sp)
                                if (compact) StockBalance(row, price, currency)
                            }
                            if (!compact) Column(horizontalAlignment = Alignment.End) {
                                StockBalance(row, price, currency)
                            }
                            Checkbox(checked, null, colors = CheckboxDefaults.colors(
                                checkedColor = fermaColors.pick(black_2, fermaColors.accent),
                                uncheckedColor = fermaColors.pick(Color.LightGray, fermaColors.inactive),
                                checkmarkColor = fermaColors.onAccent
                            ))
                        }
                    }
                }
            }
            if (compact && raw.isEmpty()) item("hint") { StockSummary(0) { onRaw(emptyMap()) } }
        }
    }
    if (!compact) Box(Modifier.padding(horizontal = 16.dp)) { StockSummary(raw.size) { onRaw(emptyMap()) } }
}

@Composable
private fun StockBalance(row: ProcessingStock, price: Double?, currency: Suffix) {
    Text("${row.count.processingNumber()} ${row.suffix.processingSymbol()}",
        fontSize = 14.sp, fontWeight = FontWeight.Bold, color = fermaColors.text)
    if (price != null) Text("${(price * row.count).moneyText()} ${currency.processingSymbol()}",
        color = fermaColors.foreground(marengo), fontSize = 12.sp)
}

@Composable
private fun StockSummary(n: Int, reset: () -> Unit) {
    val compact = processingCompact()
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (n == 0) Text("Выберите один или несколько продуктов", color = fermaColors.foreground(marengo), fontSize = 13.sp)
        else {
            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(19.dp), tint = processingAccent)
            val label = when {
                n % 100 in 11..14 -> "Выбрано $n продуктов"
                n % 10 == 1 -> "Выбран $n продукт"
                n % 10 in 2..4 -> "Выбрано $n продукта"
                else -> "Выбрано $n продуктов"
            }
            Text(label, Modifier.weight(1f), color = processingAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (!compact) TextButton(reset) { Text("Сбросить", color = fermaColors.foreground(marengo)) }
        }
    }
    if (compact && n > 0) TextButton(reset) { Text("Сбросить", color = fermaColors.foreground(marengo)) }
}

@Composable
private fun RawQuantities(
    stock: List<ProcessingStock>, draft: WizardDraft, now: LocalDateTime, update: (WizardDraft) -> Unit
) {
    WizardHeading("Начало переработки")
    ProcessingDateTime(draft.start) { update(draft.copy(start = it)) }
    if (draft.startsLaterThan(now)) ProcessingHint("Начало переработки не может быть в будущем.", error = true)
    WizardHeading("Сырьё")
    val available = stock.associateBy { it.key }
    draft.raw.forEach { (key, text) ->
        val item = available.getValue(key)
        val symbol = item.suffix.processingSymbol()
        ProcessingCard(Modifier.fillMaxWidth()) {
            val compact = processingCompact()
            val field: @Composable (Modifier) -> Unit = { modifier ->
                ProcessingField(text, { update(draft.withRawCount(key, it)) },
                    "", modifier, placeholder = "0", suffix = symbol,
                    description = "Количество сырья · ${item.title}")
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                ProcessingIcon(item.origin)
                Column(Modifier.weight(1f)) {
                    Text(item.title, fontSize = 15.sp, color = fermaColors.text, fontWeight = FontWeight.Bold)
                    Text("Остаток ${item.count.processingNumber()} $symbol", color = fermaColors.foreground(marengo), fontSize = 12.sp)
                }
                if (!compact) field(Modifier.weight(1.15f))
            }
            if (compact) field(Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp))
        }
        if (item.insufficient(text.processingValue() ?: 0.0)) ProcessingHint("Недостаточно сырья на складе", error = true)
    }
    ProcessingHint("Сырьё спишется после сохранения.")
}
