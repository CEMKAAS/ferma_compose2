package com.zaroslikov.assistant.nlu

/** Состояние одного чата. При смене проекта вызывающая сторона создаёт новое состояние. */
data class Dialogue(
    val write: ParsedCommand.Write? = null,
    val question: ParsedCommand.Clarify? = null,
    val cancelled: Boolean = false
)

data class Turn(val command: ParsedCommand, val next: Dialogue, val reason: String?)

/** Один и тот же переход для экрана и для автономной проверки на JVM. */
fun AssistantNlu.turn(text: String, ctx: NluContext, state: Dialogue): Turn {
    val pending = state.write
    val question = state.question
    val result = question?.analysis?.let { query ->
        // Не присоединяем произвольную следующую реплику к старому вопросу.
        val tokens = tokenizeRu(text)
        val short = tokens.isNotEmpty() && tokens.size <= 6 &&
            guardTurn(text, tokens, edit = false, pending = pending != null) == null && tokens.none {
            it.text == "не" || it.text.startsWith("отмен") ||
                IntentWords.startsWithAny(it.text, IntentWords.PRODUCTION + IntentWords.SALE + IntentWords.EXPENSE) &&
                !it.text.startsWith("покупн") && !it.text.startsWith("куплен")
        }
        when {
            question.field == "product_id" && query.kind == AnalysisKind.SALES &&
                normalizeRu(text).trim() == "без списания" ->
                analysis(query, ctx, tokens, question.products)
            !short -> null
            question.field == "period" -> RuDates.extractPeriod(tokens, ctx.today)?.let {
                analysis(query.copy(period = it.value, periodExplicit = true), ctx, tokens, question.products)
            }
            question.field == "unit" && tokens.any { Units.isUnitWord(it.text) || it.text == "поштучно" } ||
                question.field == "product_id" && tokens.originHint() != null ->
                analysis(query, ctx, tokens, question.products)
            else -> null
        }
    } ?: parse(text, ctx, pending)
    val next = when (result) {
        ParsedCommand.Cancel -> Dialogue(cancelled = pending != null)
        is ParsedCommand.Write -> Dialogue(write = result)
        is ParsedCommand.Clarify -> Dialogue(pending, result)
        else -> Dialogue(pending)
    }
    val reason = when (result) {
        ParsedCommand.Cancel -> when {
            pending != null -> "pending_cancelled"
            normalizeRu(text).contains("не ") -> "explicit_do_not_record"
            else -> "no_pending_idempotent_cancel"
        }
        ParsedCommand.Confirm -> when {
            state.cancelled -> "cancelled_pending_not_restored"
            pending == null -> "no_pending_no_write"
            pending.missingSlot() != null -> "incomplete_pending"
            question?.field == "pending_action" -> "keep_existing_button_required"
            normalizeRu(text).startsWith("сохранено") -> "not_saved_button_required"
            else -> "button_still_required"
        }
        is ParsedCommand.Unsupported -> result.code
        is ParsedCommand.Unknown -> result.code
        is ParsedCommand.Clarify -> result.code
        is ParsedCommand.Write -> result.issue?.code ?: when (result.missingSlot()) {
            MissingSlot.ANIMAL_NAME -> "missing_individual_animal_name"
            MissingSlot.ANIMAL_TYPE -> "missing_animal_species"
            MissingSlot.UNIT -> if (result is ParsedCommand.AddProduction && !result.titleResolved) "new_title_missing_unit" else null
            else -> null
        }
        else -> null
    }
    return Turn(result, next, reason)
}
