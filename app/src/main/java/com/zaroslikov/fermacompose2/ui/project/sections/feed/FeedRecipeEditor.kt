package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.*
import java.time.format.DateTimeFormatter

internal fun FeedKey.source() = if (origin == ProductOrigin.ADD) "Своя продукция" else "Покупка"

internal fun FeedKey.kind() = if (origin == ProductOrigin.ADD) FeedKind.Own else FeedKind.Buy

private val receiptDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
private fun FeedStock.stockSubtitle(ui: FeedUi): String {
    val unit = key.suffix.unitText()
    val amount = "${available.pretty()} $unit"
    if (key.origin == ProductOrigin.ADD || lots.isEmpty() || available <= 0) return amount
    val lot = lots.first()
    val currency = lot.currency ?: ui.currency
    val unitPrice = lots.sumOf { it.cost } / available
    val date = lot.date?.let { "  ·  ${it.format(receiptDate)}" }.orEmpty()
    return "$amount  ·  ${unitPrice.cash()} ${currency.unitText()}/$unit\nПокупка №${lot.id}$date"
}

@Composable
internal fun RecipeEditor(ui: FeedUi, vm: FeedViewModel, repeat: FeedBatch?) {
    FeedWizard(vm, recipePage(ui, vm, repeat), showCreationProgress = true)
}

@Composable
internal fun EditRecipe(ui: FeedUi, vm: FeedViewModel, batch: FeedBatch, back: () -> Unit) {
    val stock by produceState<List<FeedStock>?>(null, batch.id, ui.state.stock) {
        vm.recipeStock(batch.id)?.let { value = it }
    }
    val current = stock
    if (current == null) {
        FeedPage("Изменить корм", back) {
            androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        return
    }
    val editing = ui.copy(state = ui.state.copy(stock = current), currency = batch.currency)
    FeedWizard(vm, recipePage(editing, vm, batch, back), onClose = back)
}

@Composable
private fun MixSelectionHint() {
    val host = remember { SnackbarHostState() }
    LaunchedEffect(host) {
        host.showSnackbar("Для смеси выберите ещё один продукт.", duration = SnackbarDuration.Short)
    }
    SnackbarHost(host, Modifier.padding(16.dp)) { data ->
        Surface(shape = FeedShape, color = FeedKind.Mix.surface, shadowElevation = 4.dp) {
            FeedNote(data.visuals.message, FeedKind.Mix)
        }
    }
}

@Composable
private fun recipePage(
    ui: FeedUi, vm: FeedViewModel, source: FeedBatch?, onCancelEdit: (() -> Unit)? = null
): FeedFormPage {
    val editing = onCancelEdit != null
    val stock = ui.state.stock
    val byKey = remember(stock) { stock.associateBy { it.key } }
    val previous = remember { source?.ingredients.orEmpty().groupBy { it.input.key } }
    var name by remember { mutableStateOf(source?.name.orEmpty()) }
    var rename by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var mix by remember { mutableStateOf(previous.size > 1) }
    var selecting by remember { mutableStateOf(previous.isEmpty() || previous.keys.any { it !in byKey }) }
    var review by remember { mutableStateOf<FeedBatch?>(null) }
    val feeding = remember { PortionDraft() }
    var changed by remember { mutableStateOf(false) }
    var split by remember {
        mutableStateOf(FeedSplit.from(previous.mapValues { (_, rows) -> rows.sumOf { it.input.amount } }))
    }
    var weights by remember {
        mutableStateOf(previous.mapValues { it.value.first().input.kgPerUnit?.exact().orEmpty() })
    }
    val keys = split.fields.keys
    val factor: (FeedKey) -> Double = { FeedMath.kg(it.suffix) ?: weights[it].orEmpty().number() }

    fun select(next: FeedSplit<FeedKey>) {
        if (name.isBlank() || name == keys.joinToString(" + ") { it.title }) {
            name = next.fields.keys.joinToString(" + ") { it.title }
        }
        split = next
    }

    if (selecting) {
        val missing = keys - byKey.keys
        val valid = missing.isEmpty() && if (mix) keys.size >= 2 else keys.size == 1
        return FeedFormPage(0, if (editing) "Изменить корм" else "Добавить корм", "Выбор продукции", "Отмена", "Далее",
            valid && !ui.archived, onCancelEdit ?: { vm.open() }, { selecting = false },
            snackbarHost = { if (mix && keys.size == 1) MixSelectionHint() }) {
            FeedSegments("Один продукт", "Кормосмесь", mix) { multiple ->
                if (multiple != mix) {
                    mix = multiple
                    val amounts = split.amounts(factor)
                    if (!multiple) select(FeedSplit.from(amounts.entries.take(1).associate { it.toPair() }))
                    else if (amounts.values.none { it > 0 }) split = split.toggle(factor)
                }
            }
            FeedSearch(search, "Поиск по остаткам") { search = it }
            if (missing.isNotEmpty()) FeedNote("Выберите замену для недоступных ингредиентов или снимите их с выбора.")
            missing.forEach { key ->
                FeedRow(key.kind(), key.receiptTitle(), "Нет на складе", checked = true) { select(split.edit(key, null)) }
            }
            val visible = stock.filter { it.key.title.contains(search.trim(), ignoreCase = true) }
            if (stock.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FeedTile(FeedKind.Own)
                    Heading("Нет доступных продуктов")
                    Text("Добавьте продукцию на склад или внесите покупку. Здесь появятся партии с остатком.",
                        color = FeedMuted, style = MaterialTheme.typography.bodyMedium)
                }
            } else if (visible.isEmpty()) Text("Ничего не найдено", color = FeedMuted)
            for (origin in listOf(ProductOrigin.ADD, ProductOrigin.EXPENSES)) {
                val rows = visible.filter { it.key.origin == origin }
                if (rows.isEmpty()) continue
                Heading(if (origin == ProductOrigin.ADD) "Своя продукция" else "Покупки")
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        val key = row.key
                        FeedRow(key.kind(), key.title, "Остаток ${row.stockSubtitle(ui)}", checked = key in keys,
                            tile = { ProductTile(key.kind()) }) {
                            val replace = missing.singleOrNull { it.copy(sourceId = key.sourceId) == key }
                            select(when {
                                key in keys -> split.edit(key, null)
                                replace != null -> {
                                    weights = weights + (key to weights[replace].orEmpty())
                                    FeedSplit(split.fields.mapKeys { if (it.key == replace) key else it.key },
                                        split.percent, split.total)
                                }
                                mix -> split.edit(key, "")
                                else -> FeedSplit(mapOf(key to ""))
                            })
                        }
                    }
                }
            }
        }
    }

    val amounts = split.amounts(factor)
    val inputs = amounts.map { (key, amount) ->
        FeedInput(key, amount, weights[key]?.takeIf { it.isNotBlank() }?.number())
    }
    val preview = remember(inputs, stock, ui.currency) {
        runCatching { FeedMath.recipe(stock, inputs, ui.currency) }
    }
    val keepUnit = editing && !mix && source != null && source.suffix == keys.single().suffix && FeedMath.kg(source.suffix) == null
    val convertSingle = !mix && !keepUnit && FeedMath.kg(keys.single().suffix) == null
    // Empty rows can switch modes. Converting a filled row requires its actual unit mass.
    val missingWeights = keys.filter { !keepUnit && factor(it) <= 0.0 }
    val needsConversion = missingWeights.firstOrNull(split::hasValue)
    val missingWeight = needsConversion ?: missingWeights.firstOrNull()
    val recipe = preview.getOrNull()?.takeIf { split.valid() && missingWeight == null }
    val batch = remember(recipe, name, inputs, ui.currency) { recipe?.previewBatch(name, inputs, ui.currency) }
    val pending = review
    if (pending != null && (pending == batch || vm.busy)) {
        return portionPage(ui = ui, vm = vm, batch = pending, manual = false, draft = feeding, onBack = { review = null },
            onCreate = { plan -> vm.make(name, inputs, pending.currency, plan) })
    }
    if (pending != null) {
        LaunchedEffect(pending) {
            changed = true
            review = null
        }
    }
    val currency = ui.currency.unitText()
    val selectProducts = { changed = false; selecting = true }
    val used = if (editing) source?.events.orEmpty().sumOf { it.quantity } else 0.0
    val belowUsed = recipe != null && used > recipe.quantity + 1e-10
    val count = keys.size.toLong()
    return FeedFormPage(1, if (mix) "Состав кормосмеси" else "Корм из продукта",
        if (mix) name.ifBlank { "$count ${count.plural("продукт", "продукта", "продуктов")}" }
        else "Без смешивания",
        "Назад", if (editing) "Сохранить" else "К животным",
        !ui.archived && name.isNotBlank() && batch != null && !belowUsed, onCancelEdit ?: selectProducts,
        {
            if (editing) vm.saveRecipe(checkNotNull(source).id, name, inputs)
            else {
                changed = false
                batch?.let { feeding.useUnit(it.suffix) }
                review = batch
            }
        },
        warning = missingWeight?.takeIf { mix }?.let { "Укажите массу 1 ${it.suffix.unitText()} «${it.title}» в кг." }
    ) {
        if (editing) FeedLink(if (mix) "Изменить состав" else "Изменить продукт", selectProducts)
        if (belowUsed) ErrorText("Уже израсходовано ${used.pretty()} ${checkNotNull(source).suffix.unitText()}. Увеличьте количество.")
        if (mix) FeedField("Название смеси", name) { name = it }
        if (changed) ErrorText("Остатки или стоимость изменились. Проверьте состав ещё раз.")
        if (mix) {
            FeedSegments("Проценты", "Вручную", !split.percent, canChange = needsConversion == null) { manual ->
                if (manual == split.percent) split = split.toggle(factor)
            }
            if (split.percent) {
                FeedField("Общий вес партии", split.total, suffix = "кг", numeric = true) { split = split.resize(it) }
            }
        }
        val gap = when {
            mix -> 10.dp
            convertSingle -> 14.dp
            else -> 24.dp
        }
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            if (mix) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Heading("Состав")
                if (split.percent) FeedLink("Поровну") { split = split.equalShares() }
            }
            inputs.forEach { input ->
                val key = input.key
                val row = byKey[key]
                val suffix = key.suffix.unitText()
                val value = input.amount
                val shortage = value - (row?.available ?: 0.0)
                val available = row?.let { "${it.available.pretty()} $suffix" } ?: "Нет на складе"
                val field = split.fields.getValue(key)
                if (mix) {
                    val cost = remember(recipe, row, input, ui.currency) {
                        if (key.origin == ProductOrigin.ADD || row == null) null
                        else recipe?.parts?.filter { it.key == key }?.sumOf { it.cost }
                            ?: runCatching { FeedMath.recipe(listOf(row), listOf(input), ui.currency).cost }.getOrNull()
                    }
                    androidx.compose.runtime.key(key, split.percent) {
                        MixIngredientCard(
                            input, row, cost, currency,
                            stockLabel = row?.let { "Остаток ${it.stockSubtitle(ui)}" } ?: available,
                            field = field, percent = split.percent, weight = weights[key].orEmpty(),
                            onWeightChange = {
                                weights = weights + (key to it)
                                split = split.resize(split.total)
                            }
                        ) { split = split.edit(key, it) }
                    }
                } else if (convertSingle) {
                    SingleProductConversion(
                        input, row?.available, row?.stockSubtitle(ui) ?: available, recipe?.quantity,
                        field, weights[key].orEmpty(),
                        onAmountChange = { split = split.edit(key, it) },
                        onWeightChange = { weights = weights + (key to it) },
                        onRename = if (name == key.title) ({ rename = !rename }) else null,
                        editing = editing
                    ) {
                        if (rename || name != key.title) FeedField("Название корма", name) { name = it }
                    }
                } else {
                    val allowSelection = editing || FeedMath.kg(key.suffix) != 1.0
                    FeedCard(onClick = selectProducts.takeIf { allowSelection }, padding = 10.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FeedTile(key.kind())
                            Column(Modifier.weight(1f)) {
                                Text(key.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(row?.stockSubtitle(ui) ?: available, style = MaterialTheme.typography.bodySmall, color = FeedMuted)
                            }
                            if (name == key.title) IconButton(onClick = { rename = !rename }) {
                                Icon(Icons.Outlined.Edit, "Переименовать корм", Modifier.size(17.dp), tint = FeedGreen)
                            }
                            if (allowSelection) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                null, Modifier.size(17.dp), tint = FeedMuted)
                        }
                    }
                    if (rename || name != key.title) FeedField("Название корма", name) { name = it }
                    FeedField("Количество на корм", field, suffix = suffix, numeric = true, error = shortage > 1e-10) {
                        split = split.edit(key, it)
                    }
                    if (row == null) return@forEach
                    if (recipe != null && recipe.suffix != key.suffix) {
                        FeedPair("Общий вес", "${recipe.quantity.pretty()} ${recipe.suffix.unitText()}")
                    }
                    RecipePanel {
                        FeedPair("Доступно", available)
                        FeedPair("На корм", "${value.pretty()} $suffix")
                        HorizontalDivider(color = FeedLine)
                        FeedPair("Останется", "${(-shortage).coerceAtLeast(0.0).pretty()} $suffix", FeedGreen)
                    }
                }
            }
        }
        if (split.percent && !split.valid() && split.fields.values.any { it.isNotBlank() }) {
            val percent = split.fields.values.sumOf { it.number() }
            if (kotlin.math.abs(percent - 100.0) > 1e-8) {
                val difference = 100.0 - percent
                val hint = if (difference > 0) "Добавьте ещё ${difference.percentText()}" else "Уменьшите на ${(-difference).percentText()}"
                ErrorText("Сумма долей — ${percent.percentText()} %. $hint % или измените состав.")
                split.completeShares()?.let { corrected ->
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        FeedLink("Исправить до 100 %") { split = corrected }
                    }
                }
            } else if (split.total.number() <= 0) ErrorText("Укажите общий вес партии.")
            else ErrorText("Укажите положительную долю каждого продукта.")
        }
        if (recipe != null) {
            val unit = recipe.suffix.unitText()
            val price = "${(recipe.cost / recipe.quantity).cash()} $currency/$unit"
            when {
                mix -> MixSummary(recipe, currency, price, split.fields.takeIf { split.percent })
                keys.single().origin == ProductOrigin.ADD -> if (!convertSingle && !editing) {
                    FeedNote("Корм из своего хозяйства. На животных распределится только количество.")
                }
                else -> {
                    FeedPair("Стоимость корма", "${recipe.cost.cash()} $currency", FeedGreen)
                    Text("${recipe.quantity.pretty()} $unit × $price", color = FeedMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else if (split.valid() && missingWeight == null) {
            val short = inputs.firstOrNull { it.amount > (byKey[it.key]?.available ?: 0.0) + 1e-10 }
            val row = short?.let { byKey[it.key] }
            if (short == null || row == null || !short.amount.isFinite()) {
                ErrorText(preview.exceptionOrNull()?.message ?: "Проверьте состав")
            } else if (!mix) {
                val unit = short.key.suffix.unitText()
                ErrorText("На складе «${short.key.title}» — ${row.available.pretty()} $unit. " +
                    "Уменьшите количество на ${(short.amount - row.available).pretty()} $unit или больше.")
            }
            if (mix) {
                val ratio = amounts.minOf { (key, value) -> (byKey[key]?.available ?: 0.0) / value }
                val total = amounts.entries.sumOf { it.value * factor(it.key) }
                if (ratio > 0 && ratio < 1 && total.isFinite()) {
                    FeedNote("При таких пропорциях хватит на ${(ratio * total).pretty()} кг", FeedKind.Mix)
                }
            }
        }
    }
}

@Composable
private fun RecipePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(FeedFieldBg, RoundedCornerShape(14.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

private val ingredientColors = listOf(Color(0xFF0BA878), Color(0xFF6495E5), Color(0xFFD98B35), Color(0xFF8864BB))

internal fun ingredientColor(index: Int) = ingredientColors.getOrElse(index) {
    // Space additional hues by the golden angle instead of repeating the palette.
    Color.hsl(hue = (350f + (index - ingredientColors.size) * 137.508f) % 360f,
        saturation = .60f, lightness = .65f)
}

@Composable
internal fun FeedCompositionBar(quantities: List<Double>) {
    val total = quantities.sum()
    if (!total.isFinite() || total <= 0.0) return
    Row(Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(9.dp))) {
        quantities.forEachIndexed { index, value ->
            val share = (value / total).toFloat().coerceIn(0f, 1f)
            if (share > 0f) Spacer(Modifier.weight(share).fillMaxHeight()
                .background(ingredientColor(index)))
        }
    }
}

@Composable
private fun MixSummary(recipe: FeedRecipe, currency: String, price: String, shares: Map<FeedKey, String>?) {
    val amounts = recipe.parts.groupBy { it.key }.mapValues { (_, parts) -> parts.sumOf { it.quantity } }
    val unit = recipe.suffix.unitText()
    RecipePanel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("${recipe.quantity.pretty()} $unit", Modifier.weight(.38f),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
            Text("${recipe.cost.cash()} $currency  ·  $price", Modifier.weight(.62f),
                color = FeedGreen, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.End)
        }
        FeedCompositionBar(amounts.values.toList())
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            amounts.entries.chunked(2).forEachIndexed { line, entries ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    entries.forEachIndexed { index, (key, value) ->
                        val color = ingredientColor(line * 2 + index)
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Spacer(Modifier.size(8.dp).background(color, RoundedCornerShape(8.dp)))
                            val percent = shares?.get(key)?.number() ?: (value / recipe.quantity * 100)
                            Text("${key.receiptTitle()}  ${percent.percentText()}% - ${value.pretty()} $unit",
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
