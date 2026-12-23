package com.zaroslikov.assistant.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Локальная диагностика маршрута без текста, имён объектов, параметров и идентификаторов. */
enum class Route { LOCAL, NO_PROFILE, ALTERNATIVE, UNAVAILABLE, TIMEOUT, FAILED, STALE, INCOMPATIBLE }

data class Decision(val proposal: Proposal, val reason: String?, val route: Route)

class Router(
    private val primary: Recognizer,
    private val alternative: Recognizer? = null,
    private val timeoutMillis: Long = 5_000,
    private val accepts: (Command) -> Boolean
) {
    internal suspend fun route(request: Request): Decision {
        val first = invoke(primary, request, Route.LOCAL)
        // Неподдерживаемую операцию, защитный отказ и ожидаемое уточнение не обходим.
        if (first.route != Route.LOCAL || first.proposal != Proposal.Refuse()) return first
        return alternative?.let { invoke(it, request, Route.ALTERNATIVE) }
            ?: first.copy(route = Route.NO_PROFILE)
    }

    private suspend fun invoke(engine: Recognizer, request: Request, route: Route): Decision {
        fun rejected(why: Route) = Decision(Proposal.Refuse(), null, why)
        return try {
            withTimeoutOrNull(timeoutMillis) {
                val answer = engine.recognize(request) ?: return@withTimeoutOrNull rejected(Route.UNAVAILABLE)
                if (answer.request !== request) return@withTimeoutOrNull rejected(Route.STALE)
                val result = answer.proposal
                val compatible = when (result) {
                    is Proposal.Suggest -> result.command.arguments !is Options && accepts(result.command) && (!result.correction ||
                        result.command.access == Access.WRITE && request.state.draft?.name == result.command.name)
                    is Proposal.Ask -> result.clarification.subject?.let {
                        it.access == Access.READ && accepts(it)
                    } ?: true
                    else -> true
                }
                if (compatible) Decision(result, answer.reason, route) else rejected(Route.INCOMPATIBLE)
            } ?: rejected(Route.TIMEOUT)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            rejected(Route.FAILED)
        }
    }
}
