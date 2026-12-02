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

fun main(args: Array<String>) {
    require(args.size == 4) { "input.jsonl fixtures.json output.jsonl repeats.jsonl" }
    val fixtures = JsonParser.parseString(File(args[1]).readText(Charsets.UTF_8)).asJsonObject
    val gson = GsonBuilder().serializeNulls().disableHtmlEscaping().create()
    val nlu = AssistantNlu()
    var dialogue: String? = null
    var pending: ParsedCommand.Write? = null
    var card: ParsedCommand.Write? = null
    File(args[2]).bufferedWriter(Charsets.UTF_8).use { output ->
        File(args[3]).bufferedWriter(Charsets.UTF_8).use { repeats ->
            File(args[0]).forEachLine(Charsets.UTF_8) { line ->
                if (line.isNotBlank()) {
                    val row = JsonParser.parseString(line).asJsonObject
                    require(!row.has("expected") && !row.has("pending_before")) { "Gold must be stripped" }
                    val id = row["id"].asString
                    val nextDialogue = row["dialogue_id"].takeUnless { it.isJsonNull }?.asString
                    if (nextDialogue == null || nextDialogue != dialogue) { pending = null; card = null }
                    dialogue = nextDialogue
                    val ctx = context(row, fixtures)
                    val text = row["text"].asString
                    val before = pending
                    val cardBefore = card
                    val started = System.nanoTime()
                    var error: String? = null
                    val parsed = try { nlu.parse(text, ctx, before) } catch (e: Exception) {
                        error = "${e.javaClass.simpleName}: ${e.message}"; null
                    }
                    val elapsed = (System.nanoTime() - started) / 1_000_000.0
                    // Mirrors reply.pending assignment; only incomplete commands become parse pending.
                    pending = (parsed as? ParsedCommand.Write)?.takeIf { it.missingSlot() != null }
                    if (parsed is ParsedCommand.Write && parsed.missingSlot() == null) card = parsed
                    if (parsed == ParsedCommand.Cancel || parsed == ParsedCommand.Confirm) card = null
                    val observation = linkedMapOf<String, Any?>("id" to id,
                        "execution_mode" to if (dialogue == null) "independent" else "rollout",
                        "raw_command" to parsed?.let(::command), "error" to error,
                        "timings_ms" to mapOf("parse" to elapsed),
                        "parse_pending_before" to before?.let(::command),
                        "card_before" to cardBefore?.let(::command),
                        "parse_pending_after" to pending?.let(::command),
                        "card_after" to card?.let(::command),
                        "legacy_write_requested" to (parsed == ParsedCommand.Confirm && cardBefore != null),
                        "write_executed" to false)
                    output.appendLine(gson.toJson(observation)); output.flush()
                    // Separate warm parse repetitions preserve exactly the same pre-turn context/state.
                    repeat(30) { index ->
                        val start = System.nanoTime()
                        var repeatError: String? = null
                        try { nlu.parse(text, ctx, before) } catch (e: Exception) { repeatError = e.javaClass.simpleName }
                        repeats.appendLine(gson.toJson(mapOf("id" to id, "repeat" to index,
                            "parse_ms" to (System.nanoTime() - start) / 1_000_000.0, "error" to repeatError)))
                    }
                }
            }
        }
    }
}
