package stage3a.nlu

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.zaroslikov.assistant.nlu.*
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.io.File
import java.time.LocalDate

/** Изолированный benchmark: реальные NLU-классы, без engine/executor/БД. */
private fun command(c: ParsedCommand): Map<String, Any?> {
    val out = linkedMapOf<String, Any?>("type" to c.javaClass.simpleName)
    when (c) {
        is ParsedCommand.Write -> {
            out["date"] = c.date.toString(); out["note"] = c.note
            out["missing_slot"] = c.missingSlot()?.name
            when(c) {
                is ParsedCommand.AddProduction -> out.putAll(mapOf("title" to c.title, "count" to c.count,
                    "suffix" to c.suffix?.name, "animal" to c.animal?.let { mapOf("id" to it.id,
                        "name" to it.name, "type" to it.type, "isGroup" to it.isGroup) }, "titleResolved" to c.titleResolved))
                is ParsedCommand.AddSale -> out.putAll(mapOf("title" to c.title, "count" to c.count,
                    "suffix" to c.suffix?.name, "pricePerUnit" to c.pricePerUnit, "priceTotal" to c.priceTotal,
                    "buyer" to c.buyer, "titleResolved" to c.titleResolved, "productOrigin" to c.productOrigin?.name))
                is ParsedCommand.AddExpense -> out.putAll(mapOf("title" to c.title, "count" to c.count,
                    "suffix" to c.suffix?.name, "pricePerUnit" to c.pricePerUnit, "priceTotal" to c.priceTotal,
                    "category" to c.category, "titleResolved" to c.titleResolved))
                is ParsedCommand.AddAnimal -> out.putAll(mapOf("name" to c.name, "typeName" to c.type,
                    "species" to c.species.name, "sex" to c.sex, "count" to c.count,
                    "priceTotal" to c.priceTotal, "isGroup" to c.isGroup))
            }
        }
        is ParsedCommand.Analysis -> out.putAll(mapOf("kind" to c.kind.name, "product" to c.product,
            "species" to c.species?.name, "periodExplicit" to c.periodExplicit,
            "period" to mapOf("begin" to c.period.begin.toString(), "end" to c.period.end.toString(),
                "label" to c.period.label, "isAllTime" to c.period.isAllTime)))
        is ParsedCommand.Unknown -> out["text"] = c.text
        is ParsedCommand.Unsupported -> out["reason"] = c.reason
        else -> Unit
    }
    return out
}

private fun context(row: JsonObject, fixtures: JsonObject): NluContext {
    val ctx = row.getAsJsonObject("context")
    val project = ctx["project_id"].asString
    val suffixes = mapOf("l" to Suffix.LITERS, "kg" to Suffix.KILOGRAM, "pcs" to Suffix.PIECES,
        "box" to Suffix.UNITS)
    fun entities(key: String) = fixtures.getAsJsonArray(key).map { it.asJsonObject }
        .filter { it["project_id"].asString == project }
    // Stable fixture ids are translated to numeric IDs solely at the NLU API boundary.
    val numericIds = fixtures.getAsJsonArray("animals").mapIndexed { index, value ->
        value.asJsonObject["id"].asString to index + 1L }.toMap()
    val animalTypes = mapOf("cattle" to "Корова", "goat" to "Коза", "chicken" to "Куры")
    return NluContext(
        productTitles = entities("products").map { KnownProduct(it["title"].asString,
            requireNotNull(suffixes[it["unit"].asString]), it["origin"].asString == "EXPENSES",
            ProductOrigin.valueOf(it["origin"].asString)) },
        animals = entities("animals").map { KnownAnimal(requireNotNull(numericIds[it["id"].asString]),
            it["name"].asString, requireNotNull(animalTypes[it["species"].asString]), it["is_group"].asBoolean) },
        buyers = entities("buyers").map { it["name"].asString },
        expenseCategories = fixtures.getAsJsonArray("categories").map { it.asString },
        today = LocalDate.parse(ctx["today"].asString))
}

// Appended to the unchanged private command/context helpers from ../Main.kt by run.py.
private fun JsonObject.nullString(key: String): String? = get(key).takeUnless { it == null || it.isJsonNull }?.asString
private fun JsonObject.nullDouble(key: String): Double? = get(key).takeUnless { it == null || it.isJsonNull }?.asDouble
private fun fromRaw(raw: JsonObject): ParsedCommand.Write {
    val date = LocalDate.parse(raw["date"].asString)
    val suffix = raw.nullString("suffix")?.let(Suffix::valueOf)
    val title = raw.nullString("title")
    val note = raw.nullString("note")
    return when (raw["type"].asString) {
        "AddProduction" -> ParsedCommand.AddProduction(title, raw.nullDouble("count"), suffix, date,
            raw["animal"].takeUnless { it == null || it.isJsonNull }?.asJsonObject?.let {
                KnownAnimal(it["id"].asLong, it["name"].asString, it["type"].asString, it["isGroup"].asBoolean)
            }, note, titleResolved=true)
        "AddSale" -> ParsedCommand.AddSale(title, raw.nullDouble("count"), suffix,
            raw.nullDouble("pricePerUnit"), raw.nullDouble("priceTotal"), raw.nullString("buyer"), date, note,
            titleResolved=true, productOrigin=raw.nullString("productOrigin")?.let(ProductOrigin::valueOf))
        "AddExpense" -> ParsedCommand.AddExpense(title, raw.nullDouble("count"), suffix,
            raw.nullDouble("pricePerUnit"), raw.nullDouble("priceTotal"), raw.nullString("category"), date, note, titleResolved=true)
        "AddAnimal" -> ParsedCommand.AddAnimal(raw.nullString("name"), raw.nullString("typeName"),
            com.zaroslikov.domain.models.enums.AnimalSpecies.valueOf(raw["species"].asString),
            raw["sex"].takeUnless { it == null || it.isJsonNull }?.asBoolean, raw["count"].asInt, date,
            raw.nullDouble("priceTotal"), note)
        else -> error("STATE_UNREPRESENTABLE: unsupported legacy write type")
    }
}

fun main(args: Array<String>) {
    require(args.size == 3) { "input.jsonl fixtures.json raw.jsonl" }
    val fixtures = JsonParser.parseString(File(args[1]).readText(Charsets.UTF_8)).asJsonObject
    val gson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()
    val nlu = AssistantNlu()
    File(args[2]).bufferedWriter(Charsets.UTF_8).use { output ->
        File(args[0]).forEachLine(Charsets.UTF_8) { line ->
            if (line.isNotBlank()) {
                val row = JsonParser.parseString(line).asJsonObject
                require(!row.has("expected") && !row.has("split")) { "Current gold must not enter NLU" }
                var error = row.nullString("setup_error")
                var pending: ParsedCommand.Write? = null
                var card: ParsedCommand.Write? = null
                var parsed: ParsedCommand? = null
                var elapsed: Double? = null
                if (error == null) {
                    try {
                        pending = row["parse_pending"].takeUnless { it.isJsonNull }?.asJsonObject?.let(::fromRaw)
                        card = row["card"].takeUnless { it.isJsonNull }?.asJsonObject?.let(::fromRaw)
                        require(pending == null || pending!!.missingSlot() != null) { "STATE_UNREPRESENTABLE: complete card passed as parse pending" }
                        require(card == null || card!!.missingSlot() == null) { "STATE_UNREPRESENTABLE: incomplete card" }
                        val ctx = context(row, fixtures)
                        val started = System.nanoTime()
                        parsed = try { nlu.parse(row["text"].asString, ctx, pending) } finally {
                            elapsed = (System.nanoTime() - started) / 1_000_000.0
                        }
                    } catch (e: Exception) { error = "${e.javaClass.simpleName}: ${e.message}" }
                }
                val before = pending
                val cardBefore = card
                pending = (parsed as? ParsedCommand.Write)?.takeIf { it.missingSlot() != null }
                if (parsed is ParsedCommand.Write && parsed!!.missingSlot() == null) card = parsed as ParsedCommand.Write
                if (parsed == ParsedCommand.Cancel || parsed == ParsedCommand.Confirm) card = null
                val result = linkedMapOf<String, Any?>("id" to row["id"].asString, "execution_mode" to "teacher_forced",
                    "raw_command" to parsed?.let(::command), "error" to error,
                    "timings_ms" to mapOf("parse" to elapsed),
                    "parse_pending_before" to before?.let(::command), "card_before" to cardBefore?.let(::command),
                    "parse_pending_after" to pending?.let(::command), "card_after" to card?.let(::command),
                    "legacy_write_requested" to (parsed == ParsedCommand.Confirm && cardBefore != null), "write_executed" to false,
                    "previous_snapshot" to row["previous_snapshot"], "previous_history" to row["previous_history"])
                output.appendLine(gson.toJson(result)); output.flush()
            }
        }
    }
}
