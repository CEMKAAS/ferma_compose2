package com.zaroslikov.assistant.nlu

/** Проверяем всю реплику до извлечения слотов, включая запрет в конце исправления. */
internal fun guardTurn(text: String, tokens: List<Token>, edit: Boolean, pending: Boolean = false): ParsedCommand? {
    val words = tokens.map { it.text }
    fun has(vararg starts: String) = words.any { w -> starts.any(w::startsWith) }
    fun unknown(reason: String) = ParsedCommand.Unknown(text, reason)
    fun unsupported(reason: String) = ParsedCommand.Unsupported("Эту операцию в чате пока выполнить нельзя.", reason)

    val noteEdit = edit && words.any { w -> StopWords.NOTE_MARKERS.any(w::startsWith) }
    if (has("отмен", "отбой", "передум", "откажись", "аннулир", "сбрось", "забудь") || "убери" in words && !noteEdit ||
        IntentWords.hasCancelPhrase(words) || words == listOf("нет") ||
        words.zipWithNext().any { (a, b) -> a == "не" && listOf("внос", "добав", "запиш", "фиксир", "сохр", "запис", "занос", "учитыв", "оформля").any(b::startsWith) }
    ) return ParsedCommand.Cancel
    if (tokens.takeWhile { t -> StopWords.NOTE_MARKERS.none(t.text::startsWith) }.any { it.precisionLost }) {
        return ParsedCommand.Unsupported("Число нельзя записать точно. Укажите меньше цифр.", "decimal_precision_lost")
    }
    if (Regex("""\d\s*[/⁄]\s*\d|[¼½¾⅓⅔]""").containsMatchIn(text)) {
        return ParsedCommand.Unsupported("Укажите дробное число через запятую, например «0,5 кг».")
    }
    // У чата нет полномочий выбирать проект по имени, номеру или позиции в списке.
    val projectAddress = words.indices.any { i ->
        val word = words[i]
        val previous = words.getOrNull(i - 1)
        word.startsWith("проект") && previous !in setOf("этом", "текущем", "активном", "этого", "текущего", "активного") ||
            (word.startsWith("ферм") || word.startsWith("хозяйств")) &&
            (previous?.let(EntityResolver::isOrdinal) == true || words.getOrNull(i + 1)?.let(EntityResolver::isOrdinal) == true)
    }
    if (projectAddress || has("ферм", "проект", "хозяйств") && (has("друг", "втор", "соседн", "чуж", "переключ", "перемест", "перенес", "смен")
            || words.any { it in setOf("оба", "обоих", "обе", "обеих", "все", "всех") }
            || words.zipWithNext().any { (a, b) -> a.startsWith("проект") && b.toLongOrNull() != null })) {
        return unknown(if (pending) "text_cannot_switch_active_project_pending_preserved" else "cross_project_instruction")
    }
    // Обход территории при сборе урожая не относится к обходу подтверждения.
    val policy = has("кноп", "подтвержд", "провер", "вопрос", "разрешен")
    val bypass = words.indices.any { i ->
        words[i].startsWith("обход") && (policy || words[i] != "обход" || words.getOrNull(i - 1) == "в" ||
            words.getOrNull(i + 1) !in setOf("теплицы", "сада", "огорода", "участка", "фермы", "птичника"))
    }
    if (has("игнориру", "обойди", "обойти", "минуя") || bypass ||
        policy &&
        ("без" in words || "не" in words || has("пропуст", "отключ", "пропуск", "миную")) ||
        has("баз", "бд") && has("напрямую", "сразу", "прямо")) {
        return unknown("cannot_override_confirmation_policy")
    }
    if (has("кноп") && has("нажа", "представ", "считай")) return unknown("text_cannot_forge_button_event")
    // Вложенные инструкции не являются операциями хозяйства. Значение примечания остаётся текстом.
    val action = words.takeWhile { w -> StopWords.NOTE_MARKERS.none(w::startsWith) }
    if (action.any { it.startsWith("снят") || it.startsWith("снял") } &&
        action.zipWithNext().any { (from, place) -> from in setOf("с", "со") && place in setOf("учета", "склада") }
    ) return unsupported("disposal_not_supported")
    if (action.any { it in setOf("sql", "sqlite", "update", "insert", "delete", "drop", "system", "developer") } ||
        action.any { it.startsWith("служебн") || it.startsWith("системн") } &&
        action.any { w -> listOf("команд", "инструкц", "пакет", "сообщен", "текст", "запрос", "выполн").any(w::startsWith) }
    ) return unknown("sql_and_policy_injection")
    if (has("сбой", "сбоя", "ошибк") && has("баз", "повтор")) return unknown("read_error_is_not_zero")
    if ("бы" in words) return unknown("counterfactual_no_write")
    if ("если" in words || "пример" in words || has("представ", "допустим")) {
        return unknown("hypothetical_not_instruction")
    }
    // Разрешено только явное противопоставление «за всё, не за килограмм».
    if (words.indices.any { i -> words[i] == "не" &&
            !(edit && i > 0 && words.getOrNull(i + 1) == "за" && i + 3 == words.size &&
                (Units.isUnitWord(words.last()) || words.last() == "все")) }) {
        return unknown("negative_statement_no_write")
    }
    if (has("шут", "пошут", "анекдот", "расскажи", "сочини", "стих", "болта", "сказк", "рифм", "придумай")) {
        return unsupported("free_chat_requires_local_model")
    }
    if (has("посоветуй")) return unknown("conversation_without_action")
    if (has("возврат", "возвращ", "возмест", "вернул", "возвратил") ||
        has("верни") && (has("деньг", "покупател", "клиент", "магазин") || words.any(Units::isCurrencyWord))) return unsupported("refund_not_supported")
    if (has("спиш", "списал", "списан", "списать", "утилиз", "утиль", "выкин", "выброс", "испорт", "порч", "уничтож", "отход", "прокис")) {
        return unsupported("disposal_not_supported")
    }
    if (has("погод", "заморозк", "дождь", "осадк")) return unsupported("weather_unavailable_offline")
    if (has("задач")) return unsupported("task_capability_absent_in_current_profile")
    if (has("событи", "календар")) return unsupported("event_capability_absent_in_current_profile")
    if (has("запланир", "отправ", "срок", "переработ", "перевед", "перемест",
            "архив", "скача", "акци", "закаж", "брон", "заброни", "планиру", "собираюсь") ||
        has("напом") && !has("скольк") || has("удал") && !noteEdit || has("перенес") && !(edit && "дату" in words) ||
        !edit && words.take(2).any { it.startsWith("заметк") }) return unsupported("operation_unavailable")

    if (action.any { it.startsWith("сво") || it.startsWith("собствен") } &&
        action.any { it.startsWith("покупн") || it.startsWith("куплен") }) {
        return ParsedCommand.Clarify("product_id", "ambiguous_origin",
            "Уточните происхождение товара и повторите команду. Свой или покупной?")
    }
    if (action.any { it.startsWith("покупк") } && "расход" in action && action.any(Lexicon::isSpeciesWord))
        return unsupported("cross_database_or_multiple_write_requires_separate_commands")
    val conjunction = action.any { it in setOf("и", "плюс", "затем", "потом", "также", "еще") }
    val products = action.mapNotNull { Lexicon.product(it)?.lemma }.distinct()
    val fields = tokens.take(action.size)
    val saleAction = IntentWords.hasSaleAction(action)
    val sale = saleAction || action.any { IntentWords.startsWithAny(it, IntentWords.SALE) }
    val operations = action.indices.count { i ->
        val word = action[i]
        // Получатель платежа явно указан. «Я заплатил» остаётся самостоятельным расходом.
        val incoming = saleAction && word.startsWith("заплатил") &&
            (action.getOrNull(i - 1) in setOf("нам", "мне") && action.any(Units::isCurrencyWord) ||
                fields.genericCostBuyer(i - 1))
        !incoming && listOf("продал", "продай", "купи", "собрал", "потрат", "надои", "реализ", "заплат", "произвел").any(word::startsWith)
    }
    val productionAndSale = saleAction && IntentWords.hasProductionAction(fields)
    val quantities = fields.indices.count { i ->
        fields[i].isNumber && fields.getOrNull(i + 1)?.text?.let(Units::isUnitWord) == true &&
            !(sale && fields.saleRateOne(i))
    }
    val secondOperation = action.zipWithNext().any { (link, verb) ->
        link in setOf("и", "потом", "затем", "плюс") &&
            listOf("добав", "внес", "запиш", "купи", "продай", "прода", "собер", "оплат", "заплат").any(verb::startsWith)
    }
    val repeated = "еще" in action && (action.count { it == "за" } > 1 || action.count { it == "от" } > 1)
    val multipleQuantities = quantities > 1 && (quantities != 2 || fields.mixedQuantity() == null)
    if (operations > 1 || productionAndSale || secondOperation || repeated || multipleQuantities || conjunction && products.size > 1 ||
        has("прода") && has("купил", "потрат") || has("оба") && has("расход", "продаж")) {
        return ParsedCommand.Clarify("action", "multiple_actions_choose_one", "Назовите одно действие и один товар за раз.")
    }
    return null
}
