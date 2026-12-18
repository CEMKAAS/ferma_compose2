package com.zaroslikov.assistant.expanded

import com.zaroslikov.assistant.nlu.*
import com.zaroslikov.domain.models.enums.Suffix
import java.math.BigDecimal

// Две фразы целиком: передача и полученная оплата. Имена, комментарии, отрицания,
// дополнительные суммы, другие валюты и посторонние инструкции не входят в грамматику.
private val eggTransfer = Regex(
    """(?:(сегодня|вчера|позавчера) )?(?:(?:я|мы) )?""" +
        """(?:отвез(?:ла|ли)?|отдал[аи]?|передал[аи]?|продал[аи]?|доставил[аи]?|привез(?:ла|ли)?) """ +
        """(?:(соседу|соседке|соседям|покупателю|покупательнице|клиенту|клиентке) )?""" +
        """([1-9][0-9]{0,5}|[а-я]+) (десяток|десятка|десятков) яиц,? """ +
        """(он|она|они|покупатель|покупательница|клиент|клиентка|сосед|соседка|соседи) (?:мне|нам) (.+)"""
)
private val eggPayment = Regex(
    """(?:(заплатил[аи]?|отдал[аи]?|дал[аи]?|перечислил[аи]?) )?""" +
        """по ([1-9][0-9]{0,7}(?:[.,][0-9]{1,2})?|[а-я]+)(?: рубль| рубля| рублей| руб| ₽)? """ +
        """за (?:каждый )?десяток(?: (заплатил[аи]?|отдал[аи]?|дал[аи]?|перечислил[аи]?))?\.?"""
)

private fun positiveNumber(word: String): BigDecimal? {
    word.replace(',', '.').toBigDecimalOrNull()?.let { return it }
    if (!RuNumbers.isNumberWord(word) || RuNumbers.isScale(word) || word in setOf("пара", "пару")) return null
    val value = RuNumbers.parseWords(listOf(word), 0).value
    return value.takeIf { it > 0 && it % 1.0 == 0.0 }?.toBigDecimal()
}

/** Вариант стенда. При любой потере точности или неоднозначности не участвует в выборе. */
internal fun batchSale(nlu: AssistantNlu, text: String, ctx: NluContext, state: Dialogue): Turn? {
    if (state.write != null || state.question != null || ctx.currency != Suffix.RUBLE) return null
    val input = normalizeRu(text).replace(Regex(" +"), " ")
        .replace(Regex("""^(ушло с рук|разошлось|раскупили) """), "продал ")
        .replace(Regex(""",? за каждый десяток мне заплатили по (\d{1,7}) (рубль|рубля|рублей)(?:\. (?:занеси|запиши) (?:продажу|выручку)(?:, яйца (?:у нас )?числятся поштучно)?)?\.?$"""),
            ", покупатель мне заплатил по $1 $2 за десяток")
    val (day, recipient, amount, unit, payer, payment) = eggTransfer.matchEntire(input)?.destructured ?: return null
    if (guardTurn(text, tokenizeRu(text), edit = false) != null) return null
    if (recipient.isNotEmpty() && ctx.buyers.any { normalizeRu(it) == recipient }) return null
    val pronoun = when (recipient) {
        "соседке", "покупательнице", "клиентке" -> "она"
        "соседям" -> "они"
        "" -> payer
        else -> "он"
    }
    if (payer != pronoun) return null
    val (before, price, after) = eggPayment.matchEntire(payment)?.destructured ?: return null
    if (before.isEmpty() == after.isEmpty()) return null
    val batches = positiveNumber(amount) ?: return null
    val rate = if (price == "сотне") BigDecimal("100") else positiveNumber(price) ?: return null
    val count = batches * (Units.unit(unit, true)?.multiplier?.toBigDecimal() ?: return null)
    val unitPrice = rate.movePointLeft(1).stripTrailingZeros()
    if ((count * unitPrice).compareTo(batches * rate) != 0) return null
    val expectedDay = when (day) {
        "вчера" -> ctx.today.minusDays(1)
        "позавчера" -> ctx.today.minusDays(2)
        else -> ctx.today
    }
    val canonical = "$day продал ${count.toBigIntegerExact()} штук яиц по ${unitPrice.toPlainString()} рублей"
    val turn = nlu.turn(canonical.trim(), ctx, state)
    val sale = turn.command as? ParsedCommand.AddSale ?: return null
    if (sale.missingSlot() != null || sale.date != expectedDay || !sale.titleResolved || sale.title != "Яйца" ||
        sale.suffix != Suffix.PIECES || sale.buyer != null || sale.priceTotal != null ||
        sale.count?.toBigDecimal()?.compareTo(count) != 0 || sale.pricePerUnit?.toBigDecimal()?.compareTo(unitPrice) != 0
    ) return null
    return turn
}
