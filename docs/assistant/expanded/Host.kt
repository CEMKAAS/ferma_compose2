package stage3a.nlu

import com.google.gson.GsonBuilder
import com.zaroslikov.assistant.expanded.planChoice
import com.zaroslikov.assistant.nlu.*

private val history = ArrayDeque<String>()
private val requests = System.out.bufferedWriter(Charsets.UTF_8)
private val answers = System.`in`.bufferedReader(Charsets.UTF_8)
private val json = GsonBuilder().disableHtmlEscaping().create()

fun resetHybrid() = history.clear()

fun hybridTurn(text: String, ctx: NluContext, state: Dialogue, id: String): Turn {
    val plan = planChoice(text, ctx, state, history.toList())
    requests.write(json.toJson(mapOf("id" to id, "route" to plan.route,
        "options" to plan.options, "data" to mapOf("text" to text), "prompt" to plan.prompt)))
    requests.newLine()
    requests.flush()
    val result = plan.select(if (plan.letters.isEmpty()) null else requireNotNull(answers.readLine()))
    history.addLast(text)
    if (history.size > 2) history.removeFirst()
    return result
}
