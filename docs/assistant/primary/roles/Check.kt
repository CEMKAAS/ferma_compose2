package com.zaroslikov.assistant.nlu

import com.zaroslikov.domain.models.enums.Suffix
import java.math.MathContext

/** PREVIEW означает только достаточность числовой части для предложения на стенде. */
data class Checked(val status: String, val reason: String, val total: String?)

private val operations = setOf("SALE", "EXPENSE", "PRODUCTION", "WRITE_OFF", "ANIMAL")
private val beforeRate = Regex("""(?U)\bпо(?:\s+цене)?\s*$""")
private val beforeTotal = Regex("""(?U)\b(?:за|на|сумм[ау]|итого|всего|стоимость)\s*[:=]?\s*$""")
private val afterTotal = Regex("""(?U)^\s*(?:за\s+все|всего|итого)\b""")
private val beforeUnit = Regex("""(?U)\bза\s*$|/\s*$""")
private val milk = Regex("""(?U)\bмолок[а-я]*\b""")
private val origin = Regex("""(?U)\b(?:сво[а-я]*|собственн[а-я]*|покупн[а-я]*)\b""")
private val pieces = setOf(Suffix.PIECES, Suffix.HEADS, Suffix.UNITS)

/** Номера начинаются с 1. Даже X должен быть назначен явно. */
fun checkRoles(text: String, intent: String, fs: List<Frag>, links: List<Pair<Int, String>>): Checked {
    fun ask(reason: String, total: String? = null) = Checked("CLARIFY", reason, total)
    if (links.map { it.first }.sorted() != (1..fs.size).toList()) return ask("invalid_links")
    val fields = mutableMapOf<String, Frag>()
    for ((id, role) in links) {
        val f = fs[id - 1]
        if (f.start < 0 || f.end <= f.start || f.end > text.length) return ask("invalid_span")
        val valid = when (role) {
            "X" -> continue
            "?" -> return ask("unclear")
            "Q" -> f.kind == "NUM"
            "U", "R" -> f.kind == "UNIT"
            "P", "T" -> f.kind == "MONEY" || f.kind == "NUM"
            "D", "H" -> f.kind == "DATE"
            else -> false
        }
        if (!valid) return ask("invalid_role")
        if (fields.put(role, f) != null) return ask("repeated_role")
    }
    if (intent == "QUERY") {
        if (fields.keys.any { it != "H" && it != "U" } ||
            fs.any { it.kind == "DATE" && it != fields["H"] }) return ask("invalid_query")
        return Checked("READ", "query", null)
    }
    if (intent !in operations) return Checked("NONE", "outside_operations", null)
    if ("H" in fields) return ask("period_in_write")
    if (fs.any { it !in fields.values }) return ask("unused_fragment")

    fun surface(f: Frag) = text.substring(f.start, f.end).lowercase().trimEnd('.')
    fun prefix(f: Frag) = text.substring(0, f.start).lowercase()
    fun suffix(f: Frag) = text.substring(f.end).lowercase().replace('ё', 'е')
    fun number(role: String) = fields[role]?.value?.toBigDecimalOrNull()
    for (role in listOf("Q", "T", "P")) {
        if (role !in fields) continue
        val n = number(role) ?: return ask("invalid_number")
        if (n.signum() <= 0 || !n.toDouble().isFinite() || n.toDouble() == 0.0) return ask("invalid_number")
    }
    val q = number("Q")
    val p = number("P")
    val t = number("T")
    val unit = fields["U"]?.let { Units.unit(surface(it), true) ?: return ask("unknown_unit") }
    val rate = fields["R"]?.let {
        if (p == null || !beforeUnit.containsMatchIn(prefix(it))) return ask("invalid_rate_unit")
        Units.unit(surface(it), true) ?: return ask("unknown_unit")
    }
    if (q == null && (intent != "EXPENSE" || unit != null || p != null)) return ask("missing_quantity")
    if (intent == "ANIMAL" && unit != null && unit.suffix != Suffix.HEADS) return ask("invalid_heads")
    if (q != null && (intent == "ANIMAL" || unit?.suffix in pieces) &&
        (q * (unit?.multiplier ?: 1.0).toBigDecimal()).stripTrailingZeros().scale() > 0) {
        return ask("fractional_count")
    }
    if (intent in listOf("SALE", "EXPENSE") && t == null && p == null) return ask("missing_price")
    if (intent in listOf("PRODUCTION", "WRITE_OFF") && (t != null || p != null)) return ask("unexpected_price")
    fields["T"]?.let {
        if (beforeRate.containsMatchIn(prefix(it)) ||
            !(beforeTotal.containsMatchIn(prefix(it)) || afterTotal.containsMatchIn(suffix(it)) ||
                (q == null && it.kind == "MONEY"))) return ask("uncertain_total")
    }
    val computed = fields["P"]?.let {
        if (q == null || p == null || rate == null && !beforeRate.containsMatchIn(prefix(it)) ||
            afterTotal.containsMatchIn(suffix(it)) && t == null) return ask("uncertain_rate")
        // Если тариф не назван отдельно, «по» относится к исходной единице количества.
        val amount = if (rate == null || rate.suffix == Suffix.UNITS) q else {
            val from = unit ?: return ask("missing_unit")
            val factor = Units.convert(1.0, from.suffix, rate.suffix) ?: return ask("incompatible_units")
            q * from.multiplier.toBigDecimal() * factor.toBigDecimal()
        }
        val divisor = (rate?.multiplier ?: 1.0).toBigDecimal()
        val product = amount * p
        if (t != null && product.compareTo(t * divisor) != 0) return ask("conflicting_total")
        product.divide(divisor, MathContext.DECIMAL128)
    }
    val total = (t ?: computed)?.let {
        if (!it.toDouble().isFinite() || it.toDouble() == 0.0) return ask("invalid_total")
        it.stripTrailingZeros().toPlainString()
    }
    val normalized = text.lowercase().replace('ё', 'е')
    if (intent in listOf("SALE", "WRITE_OFF") && milk.containsMatchIn(normalized) &&
        !origin.containsMatchIn(normalized)) return ask("ambiguous_origin", total)
    return Checked("PREVIEW", "numeric_only", total)
}
