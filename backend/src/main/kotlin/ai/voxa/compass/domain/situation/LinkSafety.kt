package ai.voxa.compass.domain.situation

import ai.voxa.compass.domain.policy.TextScreening

/** Answers never show a link whose domain failed the reputation check. */
class LinkSafety(unsafeLinks: Collection<String>) {
    private val unsafeHosts = unsafeLinks.mapNotNull(TextScreening::host).toSet()

    fun isSafe(link: String): Boolean = TextScreening.host(link).let { it == null || it !in unsafeHosts }

    /** [text] without its unsafe links. */
    fun clean(text: String): String = TextScreening.links(text)
        .filterNot(::isSafe)
        .fold(text) { result, link -> result.replace(link, REMOVED) }
        .replace(Regex("[ \\t]{2,}"), " ")
        .trim()

    private companion object {
        const val REMOVED = ""
    }
}
