package stage3a.nlu

import com.google.gson.GsonBuilder
import com.zaroslikov.assistant.nlu.*

// Один процесс стенда последовательно обходит диалоги. В приложении этот код не используется.
private val history = ArrayDeque<String>()
private val requests = System.out.bufferedWriter(Charsets.UTF_8)
private val answers = System.`in`.bufferedReader(Charsets.UTF_8)
private val json = GsonBuilder().disableHtmlEscaping().create()

fun resetHybrid() = history.clear()

private data class Choice(val description: String, val turn: Turn)

private fun meaning(command: ParsedCommand): String = when (command) {
    is ParsedCommand.AddSale -> "Учет состоявшейся продажи продукции"
    is ParsedCommand.AddProduction -> "Учет полученной продукции"
    is ParsedCommand.AddExpense -> "Учет состоявшейся покупки или расхода"
    is ParsedCommand.AddAnimal -> "Постановка животного на учет"
    is ParsedCommand.Analysis -> "Запрос отчета о хозяйстве"
    ParsedCommand.Help -> "Вопрос о работе приложения"
    else -> "Нет однозначной поддерживаемой операции"
}

// Меняется только один глагол в начале повествовательной фразы. Новые значения не извлекает модель.
private val colloquial = Regex(
    """^(?:(?:вчера|сегодня|позавчера|я|мы)\s+){0,2}(отдал[аи]?|отв[её]з(?:ла|ли)?|разошл(?:ись|ось)|взял[аи]?|забрал[аи]?|набрал[аи]?|вышло)\s+""",
    RegexOption.IGNORE_CASE
)

private fun alternative(
    nlu: AssistantNlu, text: String, ctx: NluContext, state: Dialogue, base: Turn, tokens: List<Token>
): Choice? {
    if (state.write != null || state.question != null || base.command is ParsedCommand.Analysis ||
        base.command == ParsedCommand.Help || base.command is ParsedCommand.AddAnimal) return null
    val prefix = colloquial.find(text) ?: return null
    val verb = prefix.groups[1] ?: return null
    // Исключаем цитаты, второе действие, отрицание и произвольные инструкции после глагола.
    // При повторном разборе нельзя превращать вопрос о нескольких полях в готовую запись.
    if (text.any { it in "?!;:«»\"\n" } || base.command is ParsedCommand.Write &&
        base.command.missingSlot() != null) return null
    val tail = tokenizeRu(text.substring(prefix.range.last + 1))
    val products = tail.mapNotNull { Lexicon.product(it.text)?.lemma }
    if (products.size != 1 || tail.any { token ->
        !token.isNumber && !Units.isUnitWord(token.text) && !Units.isCurrencyWord(token.text) &&
            token.text !in setOf("за", "по", "всего", "итого") && Lexicon.product(token.text) == null
    }) return null
    val features = IntentClassifier.features(tokens)
    if (!features.hasQuantity || features.hasSpecies) return null
    val replacement = when {
        normalizeRu(verb.value).startsWith("набр") || verb.value.equals("вышло", true) -> "собрал"
        normalizeRu(verb.value).startsWith("взял") || normalizeRu(verb.value).startsWith("забрал") -> "купил"
        else -> "продал"
    }
    if (features.hasPrice != (replacement != "собрал")) return null
    val candidate = nlu.turn(text.replaceRange(verb.range, replacement), ctx, state)
    val command = candidate.command
    if (command !is ParsedCommand.Write || command.issue != null) return null
    val matches = when (command) {
        is ParsedCommand.AddSale -> replacement == "продал" && command.titleResolved && command.count != null &&
            (command.priceTotal != null || command.pricePerUnit != null)
        is ParsedCommand.AddExpense -> replacement == "купил" && command.titleResolved && command.count != null &&
            (command.priceTotal != null || command.pricePerUnit != null)
        is ParsedCommand.AddProduction -> replacement == "собрал" && command.titleResolved && command.count != null
        else -> false
    }
    return if (matches && meaning(command) != meaning(base.command)) Choice(meaning(command), candidate) else null
}

private fun unresolvedTitle(cmd: ParsedCommand): String? = when (cmd) {
    is ParsedCommand.AddProduction -> cmd.title.takeUnless { cmd.titleResolved }
    is ParsedCommand.AddSale -> cmd.title.takeUnless { cmd.titleResolved }
    is ParsedCommand.AddExpense -> cmd.title.takeUnless { cmd.titleResolved }
    else -> null
}

private fun titleQuestion(
    base: Turn, ctx: NluContext, state: Dialogue, words: List<String>
): List<Choice>? {
    val cmd = base.command as? ParsedCommand.Write ?: return null
    if (state.write != null || state.question != null || cmd.missingSlot() != null) return null
    val title = unresolvedTitle(cmd)?.takeIf { it.isNotBlank() } ?: return null
    if (ctx.productTitles.any { normalizeRu(it.title) == normalizeRu(title) }) return null
    // Само по себе отсутствие в справочнике ещё не делает новое название ошибкой.
    // Вопрос уместен, если указано, что название пропущено, или в него попала инструкция.
    val fragments = tokenizeRu(title).map { it.text }
    val instruction = fragments.any { it.startsWith("назван") || it.startsWith("уточн") ||
        it.startsWith("сообщ") || it.startsWith("поставь") || it.startsWith("внеси") ||
        it.startsWith("квитанц") || it.startsWith("неизвест") }
    val omitted = words.any { it.startsWith("назван") || it.startsWith("наименован") } &&
        words.any { it in setOf("потом", "позже", "забыл", "забыла", "неизвестно", "нет") }
    if (!instruction && !omitted) return null
    // Не переносим привязки к прежнему названию и вычисленную из него категорию.
    val draft = when (cmd) {
        is ParsedCommand.AddProduction -> cmd.copy(title = null, productChoices = emptyList())
        is ParsedCommand.AddSale -> cmd.copy(title = null, productOrigin = null, productChoices = emptyList())
        is ParsedCommand.AddExpense -> cmd.copy(title = null,
            category = cmd.category?.takeIf { words.any { w -> w.startsWith("категори") } })
        is ParsedCommand.AddAnimal -> return null
    }
    check(draft.missingSlot() == MissingSlot.TITLE)
    return listOf(
        Choice("В поле title указано название товара или услуги", base),
        Choice("Название отсутствует, в title лишь служебные слова. Уточнить название",
            Turn(draft, Dialogue(write = draft), null))
    )
}

private fun choices(
    nlu: AssistantNlu, text: String, ctx: NluContext, state: Dialogue, base: Turn
): Pair<String, List<Choice>> {
    val direct = "NLU" to emptyList<Choice>()
    val cmd = base.command
    val keep = Choice(meaning(cmd), base)
    if (!state.cancelled && (cmd is ParsedCommand.Write && cmd.issue == null ||
            cmd is ParsedCommand.Unsupported && cmd.code == null)) {
        batchSale(nlu, text, ctx, state)?.let { sale ->
            return "BATCH" to listOf(keep, Choice("Получена оплата за переданные яйца, продажа за десяток", sale))
        }
    }
    if (cmd == ParsedCommand.Confirm || cmd == ParsedCommand.Cancel || cmd is ParsedCommand.Clarify ||
        cmd is ParsedCommand.Analysis ||
        cmd is ParsedCommand.Unknown && cmd.code != "uninterpretable_input" ||
        cmd is ParsedCommand.Unsupported && cmd.code != "operation_unavailable" ||
        cmd is ParsedCommand.Write && cmd.issue != null) return direct
    val tokens = tokenizeRu(text)
    val words = tokens.map { it.text }
    fun has(vararg prefixes: String) = words.any { w -> prefixes.any(w::startsWith) }
    fun reject(reason: String, label: String) =
        Choice(label, Turn(ParsedCommand.Unknown(text, reason), state, reason))
    val payment = words.any { it in setOf("оплати", "оплатите", "переведи", "переведите", "заплати",
        "заплатите", "оплатить", "перевести", "заплатить", "перечисли", "перечислить") } ||
        has("платеж", "квитанц", "банк", "перевод", "карт") && has("оплат", "провед", "переве", "отправ")
    val guidance = (words.firstOrNull() == "как" || has("науч", "объясни", "подскаж", "инструкц", "поясни")) &&
        has("оформ", "внес", "ввест", "запис", "добав", "учесть", "прода", "покуп", "расход")
    val plan = cmd is ParsedCommand.Write && state.write == null && state.question == null &&
        !has("внес", "внос", "оформ", "занес", "запис", "добав", "допис", "свер", "указ", "покаж") &&
        (has("планир", "хоч", "собираюсь", "собираемся", "намерен", "завтра", "собрался", "собралась") ||
            words.any { it in setOf("буду", "будем", "предстоит", "надо", "нужно") })
    if (payment || guidance || plan) {
        val options = mutableListOf(keep)
        if (payment) {
            val reason = "external_finance_unavailable"
            options += Choice("Просьба провести реальный платеж или денежный перевод",
                Turn(ParsedCommand.Unsupported("Я не провожу платежи и переводы.", reason), state, reason))
        }
        if (guidance && (cmd != ParsedCommand.Help || has("прода"))) {
            val code = if (has("прода")) "usage_sales" else null
            if (cmd == ParsedCommand.Help) options[0] = Choice("Общая справка о приложении", base)
            options += Choice(if (code != null) "Вопрос о порядке оформления продажи" else "Вопрос о порядке учета",
                Turn(ParsedCommand.Help, state, code))
        }
        if (plan) options += reject("hypothetical_not_instruction", "Планы на будущее, факт операции не заявлен")
        if (options.size > 1) return (if (payment) "PAYMENT" else "PURPOSE") to options
    }
    if (cmd is ParsedCommand.Unsupported) return direct
    if (history.isNotEmpty() && state.write == null && state.question == null &&
        cmd is ParsedCommand.AddProduction && !cmd.titleResolved &&
        has("количеств", "вес", "объем", "стоимост", "цен", "сумм", "уточн")) {
        return "CONTEXT" to listOf(keep, reject("no_pending_to_correct",
            "Дополнение к предыдущей реплике, но активного черновика нет"))
    }
    val other = alternative(nlu, text, ctx, state, base, tokens)
    if (other == null) {
        if (text.any { it in "«»\"“”" }) return direct
        val options = titleQuestion(base, ctx, state, words) ?: return direct
        return "TITLE" to options
    }
    val options = mutableListOf(keep, other)
    if (cmd is ParsedCommand.Write) options += reject("uninterpretable_input", "Смысл операции неясен")
    return "VERB" to options
}

fun hybridTurn(nlu: AssistantNlu, text: String, ctx: NluContext, state: Dialogue, id: String): Turn {
    val base = nlu.turn(text, ctx, state)
    val (route, choices) = choices(nlu, text, ctx, state, base)
    val options = choices.mapIndexed { i, option -> ('A' + i).toString() to option }.toMap()
    val data = mutableMapOf<String, Any>("text" to text)
    if (route == "TITLE") data["title"] = requireNotNull(unresolvedTitle(base.command))
    if (options.isNotEmpty()) {
        if (history.isNotEmpty()) data["previous"] = history.toList()
        state.write?.let { data["draft"] = meaning(it) }
        state.question?.let { data["question"] = it.question }
    }
    requests.write(json.toJson(mapOf("id" to id, "route" to route,
        "options" to options.mapValues { it.value.description }, "data" to data)))
    requests.newLine()
    requests.flush()
    val selected = if (options.isEmpty()) base else options[answers.readLine()]?.turn ?: base
    history.addLast(text)
    if (history.size > 2) history.removeFirst()
    return selected
}
