package ai.voxa.compass.domain.situation

import java.time.Instant
import java.util.UUID

val T0: Instant = Instant.parse("2026-11-26T10:00:00Z")

fun answer(route: Route = Route.SELF_SERVICE, notCovered: Boolean = false) =
    Reply(ReplyKind.ANSWER, route = route, notCovered = notCovered, verdict = "You can approve it.")

fun clarifying() = Reply.clarifying(Clarify(ClarifyField.CONTRACT, "Is Marcos on CLT or temporary?", emptyList()))

fun situation(title: String = "Vacation in December") = ManagerSituation.start(UUID.randomUUID(), "acme", "owner", title, T0)

fun ManagerSituation.exchange(reply: Reply, at: Instant = T0, update: SituationUpdate = SituationUpdate()): AssistantMessage {
    val answer = AssistantMessage(UUID.randomUUID(), reply, at)
    addExchange(ManagerMessage(UUID.randomUUID(), "Marcos asked for 3 weeks off", at), answer, update)
    return answer
}
