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
