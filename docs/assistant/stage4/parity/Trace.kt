package stage3a.nlu

import com.zaroslikov.assistant.nlu.IntentType

/** Наблюдатель срабатывает на реальных вызовах в однопоточном JVM-прогоне. */
object Trace {
    val events = mutableListOf<Any>()

    fun rank(source: String, scores: List<Pair<String, Number>>, threshold: Double? = null) {
        val ordered = scores.sortedByDescending { it.second.toDouble() }
        val max = ordered.firstOrNull()?.second?.toDouble() ?: return
        val ties = ordered.takeWhile { it.second.toDouble() == max }.map { it.first }
        events.add(mapOf(
            "source" to source,
            "ranking" to ordered.map { listOf(it.first, it.second) },
            "ties" to ties.takeIf { it.size > 1 },
            "margin" to ordered.getOrNull(1)?.let { max - it.second.toDouble() },
            "threshold" to threshold
        ))
    }

    fun chosen(intent: IntentType) {
        events.add(mapOf("selected" to intent.name))
    }
}
