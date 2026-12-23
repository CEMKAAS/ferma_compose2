package com.zaroslikov.assistant.core

import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class BudgetedRecognizerTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val unknown = Recognizer { it.answer(Proposal.Refuse()) }
    private val question = Clarification("unit", "choice", "В каких единицах?", listOf("л", "кг"))
    private val history = listOf(
        HistoryTurn(17, true, "ранний вопрос"),
        HistoryTurn(18, false, "первый ответ"),
        HistoryTurn(19, true, "новый вопрос"),
        HistoryTurn(20, false, "последний ответ")
    )
    private val request = Request("в литрах", DialogueState(question = question), today, history)

    @Test fun exactLimitCountsRenderedTemplateAndReservesOutputAndMargin() = runTest {
        var measured = ""
        var generated = false
        val engine = BudgetedRecognizer(
            2048, 384, "правила", "схема",
            tokenizer = { measured = it; 1536 },
            render = { "<start>${it.input} ${it.history}<end>" },
            generate = { prompt, output ->
                generated = true
                assertEquals(measured, prompt)
                assertTrue(prompt.contains("в литрах"))
                assertTrue(prompt.contains("первый ответ"))
                assertEquals(384, output)
                Proposal.Help
            }
        )
        val decision = Router(unknown, engine) { false }.route(request)
        assertTrue(generated)
        assertEquals(Route.ALTERNATIVE, decision.route)
        assertEquals(Proposal.Help, decision.proposal)
    }

    @Test fun oneTokenOverBudgetKeepsClarificationAndSkipsSearchAndGeneration() = runTest {
        val engine = BudgetedRecognizer(
            2048, 384, "правила", "схема",
            tokenizer = { 1537 },
            search = { error("Запрос уже не помещается") },
            render = { it.input.toString() },
            generate = { _, _ -> error("Обязательные поля нельзя обрезать") }
        )
        val router = Router(unknown, engine) { false }
        assertEquals(Proposal.Ask(question), router.route(request).proposal)
        val rejected = router.route(Request("вопрос", DialogueState(), today))
        assertEquals("context_limit", rejected.reason)
        assertFalse((rejected.proposal as Proposal.Refuse).unresolved)
    }

    @Test fun compactedHistoryKeepsRecentMessagesAndVerifiableSummary() = runTest {
        val rendered = mutableMapOf<String, PromptContext>()
        val engine = BudgetedRecognizer(
            512, 128, "правила", "схема",
            tokenizer = { prompt ->
                val context = rendered.getValue(prompt)
                100 + context.results.sumOf { it.length } + context.history.size * 60
            },
            search = { listOf("первый", "второй".repeat(100)) },
            render = { it.toString().also { prompt -> rendered[prompt] = it } },
            generate = { prompt, _ ->
                val context = rendered.getValue(prompt)
                assertEquals(PromptInput("правила", "схема", request.text, today, request.state), context.input)
                assertEquals(history.takeLast(2), context.history)
                assertEquals(HistorySummary(17, 18, 1, 1), context.summary)
                assertEquals(listOf("первый"), context.results)
                Proposal.Help
            }
        )
        assertEquals(Proposal.Help, engine.recognize(request)?.proposal)
    }

    @Test fun switchingEnginesRetainsQuestionAndUsesTheSameContractChecks() = runTest {
        val session = Conversation(72)
        val local = Recognizer { it.answer(Proposal.Ask(question)) }
        session.submit("добавь молоко", { Input(today, Router(local) { true }) }) { _, _ -> Unit }
        val pending = session.state
        val engine = BudgetedRecognizer(
            4096, 768, "правила", "схема",
            tokenizer = { 90 },
            render = {
                assertEquals(pending, it.input.state)
                assertEquals(today, it.input.state.interpretedOn)
                assertEquals(today.plusDays(1), it.input.today)
                it.input.toString()
            },
            generate = { _, _ ->
                Proposal.Suggest(Command("unknown", 1, Access.WRITE, object : Arguments {}))
            }
        )
        val result = session.submit("в литрах", {
            Input(today.plusDays(1), Router(unknown, engine) { false })
        }) { decision, _ -> decision }
        assertEquals(Route.INCOMPATIBLE, result?.route)
        assertEquals(pending, session.state)
        assertNull(session.preview)
    }

    @Test fun failedTokenizerCannotAuthorizeAnAlternativeProposal() = runTest {
        val engine = BudgetedRecognizer(
            2048, 384, "правила", "схема",
            tokenizer = { -1 },
            render = { it.input.toString() },
            generate = { _, _ -> error("Не должно быть генерации") }
        )
        assertEquals(Route.FAILED, Router(unknown, engine) { false }.route(request).route)
    }
}
