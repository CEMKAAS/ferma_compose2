package slots.host

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.google.gson.JsonSerializer
import com.zaroslikov.assistant.core.*
import com.zaroslikov.assistant.engine.NluAdapter
import com.zaroslikov.assistant.engine.toWrite
import com.zaroslikov.assistant.nlu.KnownAnimal
import com.zaroslikov.assistant.nlu.KnownProduct
import com.zaroslikov.assistant.nlu.NluContext
import com.zaroslikov.assistant.tools.FarmCommands
import com.zaroslikov.assistant.tools.RecordCommands
import com.zaroslikov.assistant.tools.WriteArgs
import com.zaroslikov.domain.models.enums.ProductOrigin
import com.zaroslikov.domain.models.enums.Suffix
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking

private val fixed = ZonedDateTime.of(2026, 9, 16, 10, 0, 0, 0, ZoneId.of("Europe/Moscow"))
private val json = GsonBuilder().serializeNulls().disableHtmlEscaping()
    .registerTypeAdapter(LocalDate::class.java, JsonSerializer<LocalDate> { d, _, _ -> JsonPrimitive(d.toString()) })
    .registerTypeAdapter(LocalTime::class.java, JsonSerializer<LocalTime> { t, _, _ -> JsonPrimitive(t.toString()) })
    .create()

private fun context(data: JsonObject) = NluContext(
    productTitles = data.getAsJsonArray("products").map {
        val p = it.asJsonObject
        val origin = ProductOrigin.valueOf(p["origin"].asString)
        KnownProduct(p["title"].asString, Suffix.valueOf(p["suffix"].asString), origin == ProductOrigin.EXPENSES, origin)
    },
    animals = data.getAsJsonArray("animals").map { json.fromJson(it, KnownAnimal::class.java) },
    buyers = data.getAsJsonArray("buyers").map { it.asString },
    expenseCategories = data.getAsJsonArray("expenseCategories").map { it.asString },
    today = fixed.toLocalDate(),
    currency = Suffix.valueOf(data["currency"].asString)
)

private fun proposal(value: Proposal) = json.toJsonTree(value).asJsonObject.apply {
    addProperty("type", value.javaClass.simpleName)
    if (value is Proposal.Suggest) {
        val cmd = value.command
        val data = getAsJsonObject("command")
        data.addProperty("complete", cmd.complete)
        if (cmd.arguments is WriteArgs && FarmCommands.accepts(cmd)) {
            data.addProperty("firstMissing", cmd.toWrite().missingSlot()?.name)
        }
    }
}

fun main() = runBlocking {
    val input = System.`in`.bufferedReader(Charsets.UTF_8)
    val output = System.out.bufferedWriter(Charsets.UTF_8)
    val catalogs = JsonParser.parseString(input.readLine()).asJsonObject
    val contexts = listOf("P", "Q").associateWith { context(catalogs.getAsJsonObject(it)) }
    val session = Conversation(0) { fixed.toInstant().toEpochMilli() }
    while (true) {
        val item = JsonParser.parseString(input.readLine() ?: break).asJsonObject
        val project = item["project"].asString
        val id = when (project) {
            "P" -> 1L
            "Q" -> 2L
            else -> error("Неизвестный проект")
        }
        if (item["start"].asBoolean || session.projectId != id) session.reset(id)
        val prior = session.state
        val adapter = NluAdapter(contexts.getValue(project), records = true)
        // Сохраняем исходное предложение до проверки совместимости, не меняя Answer.
        var raw: Answer? = null
        val primary = Recognizer { request -> adapter.recognize(request).also { raw = it } }
        val router = Router(primary) { FarmCommands.accepts(it) || RecordCommands.accepts(it) }
        val result = checkNotNull(session.submit(item["text"].asString, {
            Input(fixed.toLocalDate(), router)
        }) { decision, _ -> decision })
        val row = linkedMapOf(
            "project" to project,
            "before" to prior,
            "answer" to raw?.let { mapOf("proposal" to proposal(it.proposal), "reason" to it.reason) },
            "route" to result.route,
            "proposal" to proposal(result.proposal),
            "reason" to result.reason,
            "after" to session.state,
            "preview" to (session.preview != null)
        )
        output.write(json.toJson(row))
        output.newLine()
        output.flush()
    }
}
