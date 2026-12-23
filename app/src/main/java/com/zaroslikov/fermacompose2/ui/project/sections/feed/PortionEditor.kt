package com.zaroslikov.fermacompose2.ui.project.sections.feed

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zaroslikov.domain.models.enums.Suffix
import com.zaroslikov.domain.repository.*
import java.util.UUID

private enum class Step { Choose, Split, Schedule, Review, Give }

private data class ServingSnapshot(val split: FeedSplit<Long>, val dailyNorm: Map<Long, Double>?)

// Keep the feeding choices when moving back to the recipe. A change of unit invalidates quantities.
internal class PortionDraft(batch: FeedBatch? = null, manual: Boolean = false, event: FeedEvent? = null) {
    private val plan = batch?.plan
    val split = mutableStateOf(
        if (event == null) initialServing(plan, if (manual) batch?.servingSize() else null)
        else FeedSplit.from(event.shares.associate { it.animalId to it.quantity }).toggle()
            .copy(total = event.quantity.exact())
    )
    val dailyNorm = mutableStateOf<Map<Long, Double>?>(null)
    val auto = mutableStateOf(!manual && plan?.automatic == true)
    val schedule = mutableStateOf(FeedScheduleDraft.from(plan))
    private var unit: Suffix? = null

    fun useUnit(value: Suffix) {
        if (unit != null && value != unit) {
            split.value = FeedSplit<Long>(split.value.fields.mapValues { "" }, percent = true)
            dailyNorm.value = null
            schedule.value = schedule.value.copy(otherAmounts = null)
        }
        unit = value
    }
}

@Composable
internal fun PortionEditor(
    ui: FeedUi, vm: FeedViewModel, batch: FeedBatch, action: FeedAction,
    onBack: () -> Unit, event: FeedEvent? = null
) {
    val page = portionPage(ui, vm, batch, action == FeedAction.GIVE || event != null, onBack,
        action = action, event = event)
    if (action == FeedAction.SCHEDULE || action == FeedAction.RECIPIENTS) {
        FeedWizard(vm, page, onClose = onBack)
    } else FeedWizard(vm, page)
}

@Composable
internal fun portionPage(
    ui: FeedUi, vm: FeedViewModel, batch: FeedBatch, manual: Boolean,
    onBack: () -> Unit, onCreate: ((FeedPlan?) -> Unit)? = null,
    event: FeedEvent? = null,
    draft: PortionDraft = remember { PortionDraft(batch, manual, event) },
    action: FeedAction? = null
): FeedFormPage {
    val plan = batch.plan
    val editSchedule = action == FeedAction.SCHEDULE
    val editRecipients = action == FeedAction.RECIPIENTS
    val token = remember { UUID.randomUUID().toString() }
    val animals = remember(ui.state.animals, event) {
        val active = ui.state.animals.filter { it.heads > 0 }
        if (event == null) active else event.servingRecipients(active)
    }
    val available = batch.remaining + (event?.quantity ?: 0.0)
    val unit = batch.suffix.unitText()
    val currency = batch.currency.unitText()
    var split by draft.split
    var dailyNorm by draft.dailyNorm
    var auto by draft.auto
    var schedule by draft.schedule
    // Keep outgoing rows and their fields in sync while the next page slides in.
    val fields = split.fields
    val selected = animals.filter { it.id in fields }
    val unavailable = fields.keys - selected.map { it.id }.toSet()
    var directGive by remember { mutableStateOf(manual && selected.isNotEmpty() && unavailable.isEmpty()) }
    var step by remember {
        mutableStateOf(when {
            editSchedule -> Step.Schedule
            directGive -> Step.Give
            else -> Step.Choose
        })
    }
    var skip by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var beforeRecipients by remember { mutableStateOf<ServingSnapshot?>(null) }
    val amounts = split.amounts()
    val portions = amounts.map { FeedPortion(it.key, it.value) }
    val sum = if (amounts.values.all { it.isFinite() }) amounts.values.sumOf { it.toBigDecimal() }.toDouble()
        else Double.POSITIVE_INFINITY
    val valid = split.valid() && unavailable.isEmpty() && sum.isFinite() &&
        portions.all { it.quantity.isFinite() && it.quantity > 0 } && sum <= available + 1e-10
    val showCost = event == null && batch.remainingCost > 0
    val cost = if (showCost && valid && batch.remaining > 0) FeedMath.proportion(batch.remainingCost, sum, batch.remaining) else 0.0
    val charges = if (valid && showCost) amounts.keys.zip(FeedMath.split(cost, portions, 2)).toMap() else emptyMap()
    val issue = if (!auto) null else schedule.problem(sum) ?:
        if (schedule.slotsFor(sum).any { it.quantity > batch.remaining + 1e-10 }) "Не хватает корма на полную порцию" else null
    val ready = !ui.archived && !vm.busy
    val total = "${sum.pretty()} $unit" + if (showCost) "  ·  ${cost.cash()} $currency" else ""
    val single = selected.singleOrNull()
    val count = if (auto) schedule.times.size else 1
    val different = auto && schedule.otherAmounts != null
    val daily = if (different) schedule.slotsFor(sum).sumOf { it.quantity } else sum * count
    val kg = FeedMath.kg(batch.suffix)
    val title = selected.recipientTitle()
    val singleProduct = batch.ingredients.map { it.input.key }.distinct().singleOrNull()

    fun editSplit(value: FeedSplit<Long>) {
        dailyNorm = null
        split = value
    }

    fun applyNorm(count: Int) {
        dailyNorm?.let { split = servingByNorm(it, count, split.percent) }
    }

    fun choose(members: List<FeedAnimal>) {
        dailyNorm = null
        val remove = members.all { it.id in split.fields }
        members.forEach { a ->
            if (remove) split = split.edit(a.id, null)
            else if (a.id !in split.fields) split = split.edit(a.id, "")
        }
    }

    @Composable
    fun recipients() {
        selected.forEach { a ->
            ServingRecipient(a, amounts.getValue(a.id), sum, unit,
                charges[a.id]?.takeIf { showCost }?.let { "${it.cash()} $currency" }, single != null)
        }
    }

    @Composable
    fun normControl() {
        if (kg == null || selected.isEmpty()) return
        val label = if (single != null) "по суточной норме" else "по суточным нормам"
        when {
            different -> Text("Для расчёта по нормам отключите разные размеры порций в расписании.",
                color = FeedMuted, style = MaterialTheme.typography.bodySmall)
            dailyNorm != null -> FeedNote("Рассчитано $label", icon = Icons.Outlined.Check)
            selected.all { it.dailyKg > 0 && (it.dailyKg / kg).isFinite() } ->
                FeedLink("Рассчитать $label") {
                    dailyNorm = selected.associate { it.id to it.dailyKg / kg }
                    applyNorm(count)
                }
            else -> Text("Для расчёта по нормам задайте их в карточках получателей.",
                color = FeedMuted, style = MaterialTheme.typography.bodySmall)
        }
    }

    fun currentPlan() = if (auto) schedule.plan(portions, sum, plan?.paused == true) else FeedPlan(portions)

    fun finishRecipients() {
        if (beforeRecipients == null) directGive = event != null
        beforeRecipients = null
        step = if (manual) Step.Give else Step.Schedule
    }

    fun cancelRecipients() {
        val saved = beforeRecipients ?: return onBack()
        split = saved.split
        dailyNorm = saved.dailyNorm
        beforeRecipients = null
        step = Step.Give
    }

    if (!editSchedule && unavailable.isNotEmpty() && step != Step.Choose && !skip) {
        LaunchedEffect(Unit) { step = Step.Choose }
    }
    // The product picker and recipe precede the portion steps in the creation flow.
    // History starts at the serving, then opens the picker and distribution.
    val order = if (event != null && step == Step.Give) 1 else 2 + step.ordinal
    return key(step) {
        when (step) {
            Step.Choose -> FeedFormPage(order, if (event == null) "Кому выдать корм" else "Получатели выдачи",
                batch.name, "Назад", when {
                editRecipients -> "Сохранить"
                single != null -> "Далее"
                else -> "Распределить"
            }, ready && selected.isNotEmpty() && unavailable.isEmpty() && (!editRecipients || plan != null),
                ::cancelRecipients, {
                    if (editRecipients) {
                        val updated = checkNotNull(plan).withRecipients(selected)
                        if (updated == plan) onBack() else vm.savePlan(batch.id, updated)
                        return@FeedFormPage
                    }
                    if (split.fields.values.any { it.isBlank() } ||
                        split.percent && !split.resize("1").valid()) {
                        split = equalPortions(selected, if (split.percent) split.total else sum.exact())
                    }
                    skip = false
                    if (single != null) {
                        if (!split.percent) split = equalPortions(selected, sum.exact())
                        finishRecipients()
                    } else step = Step.Split
                }) {
                FeedSearch(query, "Кличка, вид или группа") { query = it }
                if (editRecipients) FeedNote("При изменении списка корм распределится поровну на каждую голову. Общая порция останется прежней.")
                if (unavailable.isNotEmpty()) {
                    ErrorText("Недоступных получателей — ${unavailable.size}")
                    FeedLink("Убрать недоступных") { unavailable.forEach { editSplit(split.edit(it, null)) } }
                }
                val groups = animals.filter { it.herdId != null }.groupBy { it.herdId }.values
                val inGroup = groups.filter { group -> group.all { it.id in split.fields } }
                    .flatten().mapTo(mutableSetOf()) { it.id }
                val search = query.trim()
                fun matches(a: FeedAnimal) = a.name.contains(search, true) ||
                    a.type.contains(search, true) || a.herdName.orEmpty().contains(search, true)
                val (groupCards, individuals) = animals.filter(::matches).partition { it.isGroup }
                if (groupCards.isEmpty() && individuals.isEmpty()) FeedNote(if (animals.isEmpty())
                    "Нет доступных животных. Добавьте животное или группу в разделе «Животные»."
                    else "Ничего не найдено")
                val herds = groups.filter { it.any(::matches) }
                if (herds.isNotEmpty() || groupCards.isNotEmpty()) {
                    Heading("Группы")
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        herds.forEach { members ->
                            FeedRow(FeedKind.Animal, members.first().herdName ?: "Группа",
                                members.joinToString(limit = 4) { it.name }, headLabel(members.sumOf { it.heads.toLong() }),
                                checked = members.all { it.id in split.fields }) { choose(members) }
                        }
                        groupCards.forEach { group ->
                            FeedRecipientRow(group, checked = group.id in split.fields) { choose(listOf(group)) }
                        }
                    }
                }
                if (individuals.isNotEmpty()) {
                    Heading("Животные")
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        individuals.forEach { a ->
                            FeedRecipientRow(a, checked = a.id in split.fields, grouped = a.id in inGroup) {
                                choose(listOf(a))
                            }
                        }
                    }
                }
                if (onCreate != null) FeedLink("Без получателей") { skip = true; step = Step.Review }
            }
            Step.Split -> FeedFormPage(order, "Распределение",
                if (onCreate != null) "Порция на всю группу" else batch.name, "Назад",
                if (event == null) "К выдаче" else "Далее", ready && valid,
                { step = Step.Choose }, {
                    if (manual && !split.percent) split = split.toggle()
                    finishRecipients()
                }, gap = 9.dp) {
                PortionRecipientsHeader(selected)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (split.percent) {
                        FeedField("За одну выдачу", split.total, Modifier.weight(1f), suffix = unit, numeric = true,
                            inputDescription = "Количество за одну выдачу") { editSplit(split.resize(it)) }
                    } else {
                        PortionValue("За одну выдачу", "${sum.pretty()} $unit", Modifier.weight(1f))
                    }
                    val period = if (auto && (schedule.byWeekday || schedule.interval != "1"))
                        "В день кормления" else "В сутки на группу"
                    PortionValue(period, "${daily.pretty()} $unit",
                        Modifier.weight(1f), edit = if (!manual && ready && valid) { { step = Step.Schedule } } else null)
                }
                normControl()
                if (selected.size > 1) {
                    var previous by remember(split.percent) { mutableStateOf<FeedSplit<Long>?>(null) }
                    var previousNorm by remember(split.percent) { mutableStateOf<Map<Long, Double>?>(null) }
                    FeedSegments("Проценты", "Вручную", !split.percent) { if (it == split.percent) split = split.toggle() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Heading("Доли животных") }
                        FeedLink(if (previous == null) "Поровну" else "Вернуть доли") {
                            val saved = previous
                            if (saved == null) {
                                previous = split
                                previousNorm = dailyNorm
                                val equal = equalPortions(selected, if (split.percent) split.total else sum.exact())
                                editSplit(if (split.percent) equal else equal.toggle())
                            } else {
                                val resized = saved.percent && saved.total != split.total
                                split = if (resized) saved.resize(split.total) else saved
                                dailyNorm = if (resized) null else previousNorm
                                previous = null
                                previousNorm = null
                            }
                        }
                    }
                }
                selected.forEachIndexed { index, a ->
                    val amount = amounts.getValue(a.id)
                    val share = portionRatio(amount, sum)
                    val dailyAmount = if (different) daily * share else amount * count
                    val value = fields.getValue(a.id)
                    val deviation = if (value.isBlank() || split.percent && split.total.isBlank() ||
                        different && schedule.otherAmounts.orEmpty().any { it.isBlank() }) 0f
                        else normDeviation(dailyAmount, batch.suffix, a.dailyKg)
                    val color = if (deviation <= .15f) lerp(FeedGreen, FeedOrange, deviation / .15f)
                        else lerp(FeedOrange, FeedKind.Error.tint, (deviation - .15f) / .85f)
                    FeedCard(padding = 10.dp, gap = 6.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecipientTile(a)
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                if (a.dailyKg > 0) Text("Норма ${a.dailyKg.pretty()} кг/сутки",
                                    color = FeedMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            if (!split.percent || selected.size > 1) FeedField("", value,
                                Modifier.weight(.8f), suffix = if (split.percent) "%" else unit, numeric = true,
                                textColor = if (split.percent) FeedInk else color) {
                                editSplit(split.edit(a.id, it))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val times = "$count " + count.toLong().plural("выдача", "выдачи", "выдач")
                            val other = when {
                                !split.percent -> "${(share * 100).percentText()}% порций × $times"
                                different -> "${dailyAmount.pretty()} $unit за $count " +
                                    count.toLong().plural("выдачу", "выдачи", "выдач")
                                else -> "${amount.pretty()} $unit × $times"
                            }
                            Text(other, Modifier.weight(1f), color = if (split.percent) color else FeedGreen,
                                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            charges[a.id]?.takeIf { showCost }?.let {
                                val price = "${it.cash()} $currency"
                                Text(if (different) "$price\nза 1-ю выдачу" else price,
                                    modifier = if (different) Modifier.weight(.8f) else Modifier, textAlign = TextAlign.End,
                                    color = FeedMuted, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (a.heads > 1) {
                            val perHead = when {
                                different && split.percent -> "${(dailyAmount / a.heads).pretty()} $unit на голову в день кормления"
                                different -> "${(amount / a.heads).pretty()} $unit на голову за первую выдачу"
                                else -> "${(amount / a.heads).pretty()} $unit на голову"
                            }
                            Text(perHead, style = MaterialTheme.typography.bodySmall)
                        }
                        FeedBar(share.toFloat(), if (index % 2 == 0) FeedGreen else Color(0xFFD98B34))
                    }
                }
                if (split.percent && !split.resize("1").valid()) ErrorText("Сумма долей — ${split.fields.values.sumOf { it.number() }.percentText()} %. Распределите 100 %.")
                if (!sum.isFinite()) ErrorText("Слишком большое количество корма")
                else if (sum > available + 1e-10) ErrorText("Не хватает ${(sum - available).pretty()} $unit")
            }
            Step.Schedule -> FeedFormPage(order, when {
                single != null -> "Кормление"
                onCreate != null -> "Списание корма"
                else -> "Выдача корма"
            }, if (onCreate != null && single == null) title else batch.name,
                "Назад", if (editSchedule) "Сохранить" else "Проверить", ready && valid && issue == null,
                { if (editSchedule) onBack() else step = if (single != null) Step.Choose else Step.Split },
                { if (editSchedule) vm.savePlan(batch.id, currentPlan()) else step = Step.Review }) {
                if (editSchedule && unavailable.isNotEmpty()) {
                    ErrorText("Есть недоступные животные. Измените получателей в карточке корма.")
                }
                if (single != null) FeedRecipientRow(single)
                if (single != null || editSchedule) {
                    FeedField("Порция за одну выдачу", split.total, suffix = unit, numeric = true,
                        error = sum > batch.remaining + 1e-10, inputDescription = "Количество за одну выдачу") {
                        editSplit(split.resize(it))
                    }
                    if (sum > batch.remaining + 1e-10) ErrorText("Не хватает ${(sum - batch.remaining).pretty()} $unit")
                }
                if (single != null || dailyNorm != null) normControl()
                FeedSegments("Автоматически", "Вручную", !auto) {
                    auto = !it
                    if (auto && schedule.otherAmounts != null) dailyNorm = null
                    applyNorm(if (auto) schedule.times.size else 1)
                }
                if (auto) {
                    FeedScheduleFields(schedule, sum, batch.remaining, unit, selected.sumOf { it.heads }) {
                        if (it.otherAmounts != null) dailyNorm = null
                        if (it.times.size != schedule.times.size) applyNorm(it.times.size)
                        schedule = it
                    }
                    issue?.let { ErrorText(it) }
                    if (plan?.paused == true) FeedNote("Расписание останется на паузе. Возобновить его можно в карточке корма.")
                } else if (single != null) {
                    FeedNote("Выдача только по кнопке «Покормить».", FeedKind.Mix)
                    ManualServingSummary(total, "${batch.remaining.pretty()} $unit", servingCount(batch.remaining, sum),
                        single = true, perHead = if (single.heads > 1) "${(sum / single.heads).pretty()} $unit на голову" else null)
                } else {
                    ManualServingSummary(total, "${batch.remaining.pretty()} $unit", servingCount(batch.remaining, sum),
                        single = false)
                    FeedNote("Выдача только по кнопке «Покормить».", FeedKind.Mix)
                    Heading("За одну выдачу")
                    recipients()
                }
            }
            Step.Review -> FeedFormPage(order, if (onCreate != null) "Проверка партии" else "Проверка кормления",
                if (singleProduct != null && onCreate != null) "Один продукт  ·  ${singleProduct.source()}"
                else "Сверьте состав и получателей", "Назад", if (onCreate != null) "Создать корм" else "Сохранить",
                ready && (skip || valid && issue == null),
                { step = if (skip) Step.Choose else Step.Schedule }, {
                    val result = if (skip) null else currentPlan()
                    if (onCreate != null) onCreate(result) else vm.savePlan(batch.id, checkNotNull(result))
                }) {
                PortionReview(batch, onCreate != null, if (skip) emptyList() else selected,
                    amounts, charges, sum, if (auto && !skip) schedule else null, onBack,
                    { step = Step.Choose }, { step = Step.Schedule })
            }
            Step.Give -> FeedFormPage(order,
                if (event != null) "Редактирование выдачи" else "Выдача корма",
                if (event != null) "${(event.planned ?: event.actual).displayDate()}  ·  ${batch.name}" else "${batch.name}  ·  Вручную",
                if (directGive) "Отмена" else "Назад", if (event != null) "Сохранить" else "Покормить ${sum.pretty()} $unit",
                ready && valid && (event == null || amounts != event.shares.associate { it.animalId to it.quantity }),
                { if (directGive) onBack() else step = if (single != null) Step.Choose else Step.Split },
                {
                    if (event != null) vm.saveServing(batch.id, event.id, portions)
                    else vm.feedNow(batch.id, portions, token)
                }) {
                FeedField(if (event != null) "Выдано" else "Количество за один раз",
                    split.total, suffix = unit, numeric = true, error = sum > available + 1e-10) {
                    editSplit(split.resize(it))
                }
                if (event != null) {
                    val norm = batch.servingNorm(event)
                    FeedPair("Норма выдачи", norm?.let { "${it.pretty()} $unit" } ?: "Не задана")
                } else {
                    FeedPair("Всего к выдаче", when {
                        valid -> total
                        sum.isFinite() && sum > 0 -> "${sum.pretty()} $unit"
                        else -> "—"
                    })
                }
                FeedPair(if (event != null) "Можно указать до" else "В наличии", "${available.pretty()} $unit")
                if (sum > available + 1e-10) ErrorText("Не хватает ${(sum - available).pretty()} $unit")
                else FeedPair(if (event != null) "Остаток после правки" else "После выдачи",
                    "${(available - sum).coerceAtLeast(0.0).pretty()} $unit", FeedGreen)
                HorizontalDivider(color = FeedLine)
                EditableHeading("Получатели") {
                    beforeRecipients = ServingSnapshot(split, dailyNorm)
                    query = ""
                    step = Step.Choose
                }
                recipients()
                if (event != null) {
                    FeedNote("Изменится только эта выдача. Нового списания со склада не будет.")
                } else {
                    if (selected.size > 1) FeedLink("Изменить распределение") { step = Step.Split }
                    FeedNote("Со склада уже списано сырьё. Уменьшится только остаток готового корма." +
                        if (plan?.automatic == true) " Разовая выдача не отменяет расписание." else "")
                }
            }
        }
    }
}
