package com.zaroslikov.assistant.engine

import com.zaroslikov.assistant.core.Command
import com.zaroslikov.assistant.tools.RecordArgs
import com.zaroslikov.assistant.tools.RecordCommands
import com.zaroslikov.assistant.core.Access
import com.zaroslikov.assistant.core.Answer
import com.zaroslikov.assistant.core.Conversation
import com.zaroslikov.assistant.core.Decision
import com.zaroslikov.assistant.core.DialogueState
import com.zaroslikov.assistant.core.Input
import com.zaroslikov.assistant.core.HistoryTurn
import com.zaroslikov.assistant.core.Origin
import com.zaroslikov.assistant.core.Proposal
import com.zaroslikov.assistant.core.Recognizer
import com.zaroslikov.assistant.core.Request
import com.zaroslikov.assistant.core.Router
import com.zaroslikov.assistant.nlu.AssistantNlu
import com.zaroslikov.assistant.nlu.checkedFarmCommand
import com.zaroslikov.assistant.nlu.Dialogue
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.nlu.ParsedCommand
import com.zaroslikov.assistant.nlu.Turn
import com.zaroslikov.assistant.nlu.detailedTurn
import com.zaroslikov.assistant.tools.FarmCommands
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun DialogueState.toDialogue() = Dialogue(draft?.takeUnless { it.arguments is RecordArgs }?.toWrite(), question?.toParsed(), cancelled)

/** Справочники проекта доступны только локальному разбору. */
class NluAdapter(
    private val context: NluContext,
    private val records: Boolean = false,
    private val basicTrial: Boolean = false
) : Recognizer {
    override suspend fun recognize(request: Request): Answer = withContext(Dispatchers.Default) {
        if (records || basicTrial) {
            val proposal = RecordParser.parse(request.text, pendingSale = request.state.draft?.name == "farm.sale.add")
                ?: ScheduleParser.parse(request.text, request.today)
            if (proposal != null) return@withContext request.answer(if (basicTrial) Proposal.Help else proposal)
        }
        val ctx = if (context.today == request.today) context else context.copy(today = request.today)
        val prior = request.state.toDialogue()
        val details = AssistantNlu().detailedTurn(request.text, ctx, prior)
        val parsed = checkedFarmCommand(request.text, details.turn.command, ctx, prior, basicTrial)
        val origins = details.origins.mapValues { Origin.valueOf(it.value.name) }
        val proposal = when (parsed) {
            is ParsedCommand.Write -> Proposal.Suggest(parsed.toCommand().copy(origins = origins), details.correction)
            is ParsedCommand.Analysis -> Proposal.Suggest(parsed.toCommand().copy(origins = origins))
            is ParsedCommand.Clarify -> {
                val question = parsed.toClarification()
                Proposal.Ask(question.copy(subject = question.subject?.copy(origins = origins)))
            }
            is ParsedCommand.Unsupported -> Proposal.Refuse(parsed.reason)
            is ParsedCommand.Unknown -> Proposal.Refuse(unresolved = parsed.code == "uninterpretable_input")
            ParsedCommand.Confirm -> Proposal.Repeat
            ParsedCommand.Cancel -> Proposal.Cancel
            ParsedCommand.Help -> Proposal.Help
        }
        request.answer(proposal, details.turn.reason)
    }
}

private fun Decision.toParsed(text: String): ParsedCommand = when (val p = proposal) {
    is Proposal.Suggest -> when (p.command.access) {
        Access.READ -> p.command.toAnalysis()
        Access.WRITE -> p.command.toWrite()
    }
    is Proposal.Ask -> p.clarification.toParsed()
    is Proposal.Refuse -> p.explanation?.let { ParsedCommand.Unsupported(it, reason) }
        ?: ParsedCommand.Unknown(text, reason)
    Proposal.Repeat -> ParsedCommand.Confirm
    Proposal.Cancel -> ParsedCommand.Cancel
    Proposal.Help -> ParsedCommand.Help
}

/** Один путь преобразования как для чата, так и для автономной проверки на JVM. */
class FarmDialogue(
    val session: Conversation = Conversation(0),
    private val alternative: Recognizer? = null
) {
    suspend fun <T> submit(
        text: String,
        context: suspend (DialogueState) -> NluContext,
        onExpiry: () -> Unit = {},
        renderRecord: (suspend (Command, Boolean) -> T)? = null,
        history: () -> List<HistoryTurn> = { emptyList() },
        basicTrial: Boolean = false,
        render: suspend (Turn, Dialogue) -> T
    ): T? = session.submit(text, { state ->
        val ctx = context(state)
        val records = renderRecord != null && !basicTrial
        val fallback = alternative.takeUnless { basicTrial }
        Input(ctx.today, Router(NluAdapter(ctx, records, basicTrial), fallback) {
            FarmCommands.accepts(it) || records && RecordCommands.accepts(it)
        }, if (fallback != null) history() else emptyList())
    }, onExpiry) { result, next ->
        val proposal = result.proposal
        val command = when (proposal) {
            is Proposal.Suggest -> proposal.command
            Proposal.Repeat -> next.draft
            else -> null
        }
        if (command != null && command.arguments is RecordArgs) {
            requireNotNull(renderRecord)(command, proposal == Proposal.Repeat)
        } else {
            val turn = Turn(result.toParsed(text), next.toDialogue(), result.reason)
            render(turn, session.state.toDialogue())
        }
    }

    suspend fun turn(text: String, ctx: NluContext): Turn =
        checkNotNull(submit(text, { ctx }) { turn, _ -> turn })
}
