package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DetailedTurnTest {
    private val nlu = AssistantNlu()
    private val ctx = NluContext(
        today = LocalDate.of(2026, 12, 17),
        productTitles = listOf(KnownProduct("Молоко", Suffix.LITERS)),
        buyers = listOf("Иван Первый", "Иван Второй")
    )

    @Test fun tokenOffsetsSurviveNormalizationSplittingAndMerging() {
        val text = "  Продал «молоко», 10л за 1 500₽, −двадцать пять кг и 2 с половиной руб."
        val detailed = nlu.detailedTurn(text, ctx)
        assertEquals(listOf("Продал", "молоко", "10", "л", "за", "1 500", "₽", "−двадцать пять",
            "кг", "и", "2 с половиной", "руб."), detailed.spans.map(text::substring))
        assertEquals(tokenizeRu(text).size, detailed.spans.size)
    }

    @Test fun correctionPreservesOldValuesAndRecordsTheirSource() {
        val first = nlu.detailedTurn("Продал 10 л молока по 12 рублей", ctx)
        assertEquals(SlotOrigin.FUZZY_LOOKUP, first.origins["title"])
        assertEquals(SlotOrigin.DEFAULT, first.origins["date"])
        assertEquals(SlotOrigin.EXPLICIT, first.origins["count"])
        val text = "Нет, 12 за все"
        val updated = nlu.detailedTurn(text, ctx, first.turn.next)
        assertEquals(nlu.turn(text, ctx, first.turn.next), updated.turn)
        assertTrue(updated.correction)
        assertEquals(SlotOrigin.INHERITED, updated.origins["count"])
        assertEquals(SlotOrigin.EXPLICIT, updated.origins["price_basis"])
    }

    @Test fun rankingsExposeTiesWithoutChangingTheDecision() {
        val text = "Продал молоко 2 л по 100 покупатель Иван"
        val result = nlu.detailedTurn(text, ctx)
        assertEquals(nlu.turn(text, ctx, Dialogue()), result.turn)
        assertEquals(IntentType.ADD_SALE, result.intent?.selected)
        assertTrue(result.entities.any { it.tied && it.margin == 0.0 })
        assertTrue(nlu.detailedTurn("не надо", ctx).entities.isEmpty())
        val scored = nlu.detailedTurn("Надоил 3 литра молока", ctx)
        assertEquals(IntentType.ADD_PRODUCTION, scored.intent?.candidates?.first()?.first)
    }

    @Test fun diagnosticsDoNotSuppressReasonsOrChangeTheTurn() {
        for ((text, flag) in listOf(
            "Продал 5 л молока за 500 31.02.2026" to DiagnosticFlag.UNRESOLVED_DATE,
            "Продал 5 л молока за 500 евро" to DiagnosticFlag.UNRESOLVED_CURRENCY,
            "Продал 5 л молока за 2,,3 рубля" to DiagnosticFlag.UNRESOLVED_NUMBER,
            "Не записывай продажу" to DiagnosticFlag.NEGATION,
            "абракадабра" to DiagnosticFlag.UNHANDLED
        )) {
            val result = nlu.detailedTurn(text, ctx)
            assertEquals(nlu.turn(text, ctx, Dialogue()), result.turn)
            assertTrue(text, flag in result.flags)
        }
    }
}
