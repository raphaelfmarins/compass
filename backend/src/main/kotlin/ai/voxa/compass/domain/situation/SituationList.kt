package ai.voxa.compass.domain.situation

import java.text.Normalizer
import java.time.Instant
import java.util.Base64
import java.util.UUID

/** Groups of All situations, in display order. */
enum class SituationGroup { PINNED, OPEN, DONE }

val SituationSummary.group: SituationGroup
    get() = when {
        pinned -> SituationGroup.PINNED
        status == SituationStatus.OPEN -> SituationGroup.OPEN
        else -> SituationGroup.DONE
    }

data class RouteCounts(val all: Int, val selfService: Int, val hrAlignment: Int, val hrEscalation: Int)

data class SituationListPage(
    val items: List<SituationSummary>,
    val nextCursor: String?,
    val total: Int,
    val counts: RouteCounts,
)

/** All situations: grouped (pinned, open, done), newest activity first in each group, paged with an opaque cursor. */
object SituationList {
    const val PAGE_SIZE = 20
    const val MAX_SEARCH_RESULTS = 20

    private val ORDER = compareBy<SituationSummary>({ it.group.ordinal }, { -it.lastActivityAt.toEpochMilli() }, { it.id })

    fun page(situations: List<SituationSummary>, route: Route?, cursor: String?, limit: Int = PAGE_SIZE): SituationListPage {
        require(limit in 1..PAGE_SIZE) { "Limit must be between 1 and $PAGE_SIZE" }
        val matching = situations.filter { route == null || it.route == route }.sortedWith(ORDER)
        val after = cursor?.let(::decode)
        val remaining = if (after == null) matching else matching.filter { ORDER.compare(it, after) > 0 }
        val items = remaining.take(limit)
        val next = items.lastOrNull()?.takeIf { remaining.size > limit }?.let(::encode)
        return SituationListPage(items, next, matching.size, counts(situations))
    }

    /** Matches every word of [query] in the title or the person, ignoring case and accents; recent first. */
    fun search(situations: List<SituationSummary>, query: String?): List<SituationSummary> {
        val words = normalize(query.orEmpty()).split(' ').filter { it.isNotBlank() }
        return situations
            .filter { situation ->
                val haystack = normalize(listOfNotNull(situation.title, situation.context.person).joinToString(" "))
                words.all { it in haystack }
            }
            .sortedByDescending { it.lastActivityAt }
            .take(MAX_SEARCH_RESULTS)
    }

    private fun counts(situations: List<SituationSummary>) = RouteCounts(
        all = situations.size,
        selfService = situations.count { it.route == Route.SELF_SERVICE },
        hrAlignment = situations.count { it.route == Route.HR_ALIGNMENT },
        hrEscalation = situations.count { it.route == Route.HR_ESCALATION },
    )

    private fun normalize(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")

    /** The cursor holds only the sort key of the last item: group, last activity and id. */
    private fun encode(last: SituationSummary): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString("${last.group.ordinal}:${last.lastActivityAt.toEpochMilli()}:${last.id}".toByteArray())

    private fun decode(cursor: String): SituationSummary {
        val parts = runCatching { String(Base64.getUrlDecoder().decode(cursor)).split(':') }.getOrNull()
        require(parts != null && parts.size == 3) { "Invalid cursor" }
        val group = requireNotNull(parts[0].toIntOrNull()?.let { SituationGroup.entries.getOrNull(it) }) { "Invalid cursor" }
        val at = requireNotNull(parts[1].toLongOrNull()) { "Invalid cursor" }
        val id = requireNotNull(runCatching { UUID.fromString(parts[2]) }.getOrNull()) { "Invalid cursor" }
        return SituationSummary(
            id = id,
            title = "",
            route = null,
            status = if (group == SituationGroup.DONE) SituationStatus.DONE else SituationStatus.OPEN,
            outcome = null,
            pinned = group == SituationGroup.PINNED,
            context = SituationContext(),
            createdAt = Instant.ofEpochMilli(at),
            lastActivityAt = Instant.ofEpochMilli(at),
        )
    }
}
