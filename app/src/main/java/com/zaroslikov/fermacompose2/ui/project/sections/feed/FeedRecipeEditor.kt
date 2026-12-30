package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaroslikov.desing.components.feature.FermaSearchField
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.repository.*
import java.time.format.DateTimeFormatter

internal fun FeedKey.source() = if (origin == ProductOrigin.ADD) "Своя продукция" else "Покупка"

internal fun FeedKey.kind() = if (origin == ProductOrigin.ADD) FeedKind.Own else FeedKind.Buy

private val receiptDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

@Composable
private fun FeedStock.stockSubtitle(ui: FeedUi): String {
    val amount = "${available.pretty()} ${key.suffix.unitText()}"
    val purchase = purchaseSubtitle(ui, dateSeparator = "\n")
    return if (purchase.isEmpty()) amount else "$amount  ·  $purchase"
}

@Composable
private fun FeedStock.purchaseSubtitle(ui: FeedUi, dateSeparator: String = "  ·  "): String {
    if (key.origin == ProductOrigin.ADD || lots.isEmpty() || available <= 0) return ""
    val lot = lots.first()
    val currency = lot.currency ?: ui.currency
    val unitPrice = lots.sumOf { it.cost } / available
    val date = lot.date?.let { "$dateSeparator${it.format(receiptDate)}" }.orEmpty()
    return "${unitPrice.cash()} ${currency.unitText()}/${key.suffix.unitText()}$date"
}

@Composable
private fun FeedStock.purchaseTotal(ui: FeedUi): String {
    if (key.origin != ProductOrigin.EXPENSES || lots.isEmpty() || available <= 0) return ""
    val total = lots.sumOf { it.cost }
    val currency = lots.first().currency ?: ui.currency
    return if (total > 0) "${total.cash()} ${currency.unitText()}" else ""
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
private fun StockSection(
    origin: ProductOrigin, expanded: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit
) = key(origin) {
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "Stock section arrow")
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Свернуть" else "Развернуть", onClick = onToggle)
                .semantics { stateDescription = if (expanded) "Развернуто" else "Свернуто" },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                Heading(if (origin == ProductOrigin.ADD) "Своя продукция" else "Покупки")
            }
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.padding(end = 10.dp).size(24.dp).rotate(angle),
                tint = FeedMuted)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
            exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
        ) {
            Column(Modifier.padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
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
    var mixName by remember { mutableStateOf(source?.name.takeIf { previous.size > 1 }.orEmpty()) }
    var search by remember { mutableStateOf("") }
    val stockSections = remember { mutableStateMapOf<ProductOrigin, Boolean>() }
    val searchSections = remember(search) { mutableStateMapOf<ProductOrigin, Boolean>() }
    val sections = if (search.isBlank()) stockSections else searchSections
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
    val mix = keys.size > 1
    val factor: (FeedKey) -> Double = { FeedMath.kg(it.suffix) ?: weights[it].orEmpty().number() }

    fun select(next: FeedSplit<FeedKey>) {
        if (mixName.isBlank() || mixName == keys.joinToString(" + ") { it.title }) {
            mixName = next.fields.keys.joinToString(" + ") { it.title }
        }
        split = when {
            next.percent && next.fields.size == 1 -> {
                val remaining = next.fields.keys.single()
                val amount = next.amounts(factor).getValue(remaining)
                FeedSplit(mapOf(remaining to if (amount > 0) amount.exact() else ""))
            }
            !mix && next.fields.size > 1 && next.fields.values.none { it.number() > 0 } -> next.toggle(factor)
            else -> next
        }
    }

    if (selecting) {
        val missing = keys - byKey.keys
        val valid = missing.isEmpty() && keys.isNotEmpty()
        return FeedFormPage(0, if (editing) "Изменить корм" else "Добавить корм", "Выбор продукции", "Отмена", "Далее",
            valid && !ui.archived, onCancelEdit ?: { vm.open() }, { selecting = false }, gap = 6.dp) {
            FermaSearchField(search, { search = it }, "Поиск по остаткам")
            if (missing.isNotEmpty()) FeedNote("Выберите замену для недоступных ингредиентов или снимите их с выбора.")
            missing.forEach { key ->
                FeedRow(key.kind(), key.title, "Нет на складе", checked = true) { select(split.without(key)) }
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
                val expanded = sections[origin] ?: true
                StockSection(origin, expanded, onToggle = { sections[origin] = !expanded }) {
                    rows.forEach { row ->
                        val key = row.key
                        FeedRow(key.kind(), key.title, row.purchaseSubtitle(ui),
                            value = "${row.available.stockAmount()} ${key.suffix.unitText()}",
                            detail = row.purchaseTotal(ui),
                            checked = key in keys,
                            tile = { ProductTile(key.kind()) }) {
                            val replace = missing.singleOrNull { it.copy(sourceId = key.sourceId) == key }
                            select(when {
                                key in keys -> split.without(key)
                                replace != null -> {
                                    weights = weights + (key to weights[replace].orEmpty())
                                    FeedSplit(split.fields.mapKeys { if (it.key == replace) key else it.key },
                                        split.percent, split.total)
                                }
                                else -> split.edit(key, "")
                            })
                        }
                    }
                }
            }
        }
    }

    val name = when {
        mix -> mixName
        editing && keys == previous.keys -> checkNotNull(source).name
        else -> keys.single().title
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
        if (mix) FeedField("Название смеси", name) { mixName = it }
        if (changed) ErrorText("Остатки или стоимость изменились. Проверьте состав ещё раз.")
        if (mix) {
            FeedSegments("Проценты", "Вручную", !split.percent, canChange = needsConversion == null) { manual ->
                if (manual == split.percent) split = split.toggle(factor)
            }
            if (split.percent) {
                FeedField("Общий вес партии", split.total, suffix = "кг", numeric = true) { split = split.resize(it) }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(if (mix) 10.dp else 14.dp)) {
            if (mix) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Heading("Состав")
                if (split.percent) FeedLink("Поровну") { split = split.equalShares() }
            }
            inputs.forEach { input ->
                val key = input.key
                val row = byKey[key]
                val suffix = key.suffix.unitText()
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
                            stockLabel = row?.let { "Остаток ${it.stockSubtitle(ui)}" } ?: "Нет на складе",
                            field = field, percent = split.percent, weight = weights[key].orEmpty(),
                            onWeightChange = {
                                weights = weights + (key to it)
                                split = split.resize(split.total)
                            }
                        ) { split = split.edit(key, it) }
                    }
                } else {
                    val allowSelection = !convertSingle && (editing || FeedMath.kg(key.suffix) != 1.0)
                    FeedRow(
                        key.kind(), key.title, row?.purchaseSubtitle(ui, dateSeparator = "\n").orEmpty(),
                        value = row?.let { "${it.available.stockAmount()} $suffix" } ?: "Нет на складе",
                        detail = row?.purchaseTotal(ui).orEmpty(),
                        tile = { ProductTile(key.kind()) }, onClick = selectProducts.takeIf { allowSelection }
                    )
                    FeedField("Количество на корм", field, suffix = suffix, numeric = true,
                        error = input.amount > (row?.available ?: 0.0) + 1e-10) {
                        split = split.edit(key, it)
                    }
                    if (convertSingle) SingleProductMass(suffix, weights[key].orEmpty(), missingWeight != null) {
                        weights = weights + (key to it)
                    }
                    SingleProductSummary(input, recipe, currency, convertSingle, editing)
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
            if (mix) MixSummary(recipe, currency, split.fields.takeIf { split.percent })
            else if (keys.single().origin == ProductOrigin.ADD && !convertSingle && !editing) {
                FeedNote("Корм из своего хозяйства. На животных распределится только количество.")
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
internal fun RecipePanel(content: @Composable ColumnScope.() -> Unit) {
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
private fun MixSummary(recipe: FeedRecipe, currency: String, shares: Map<FeedKey, String>?) {
    val amounts = recipe.parts.groupBy { it.key }.mapValues { (_, parts) -> parts.sumOf { it.quantity } }
    val unit = recipe.suffix.unitText()
    val price = "${(recipe.cost / recipe.quantity).cash()} $currency/$unit"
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
                            Text("${key.title}  ${percent.percentText()}% - ${value.pretty()} $unit",
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
