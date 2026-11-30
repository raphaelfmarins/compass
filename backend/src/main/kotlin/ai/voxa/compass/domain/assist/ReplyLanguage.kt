package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.TextLanguage
import ai.voxa.compass.domain.situation.Original
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.ReplyField

/**
 * Keeps every manager-facing text of a reply in the answer language: verdict, why, each next step, wellbeing, HR
 * contact, HR draft, clarifying question, and the trace's assumptions and override reasons. A text long enough to tell
 * its language and clearly written in another one is translated, all of them in one batch, and its original kept in
 * [Reply.originals] so the manager can see it. A text that could not be translated is kept as written, never dropped.
 * Internal ids are stripped from translations too. Policy quotes (the trace's rule applied) stay in their language.
 */
object ReplyLanguage {
    private const val MIN_WORDS = 6
    private const val MIN_HITS = 2
    private const val DOMINANCE = 2
    private val WORD = Regex("\\p{L}+")
    private val QUOTED = Regex("\"[^\"]*\"|“[^”]*”|«[^»]*»|„[^“”]*[“”]")

    /**
     * The language (en, pt or fr) of [text] when, quotes aside, it is long enough to tell and another language clearly
     * dominates [language] (more than twice its common words, and more than any third language); else null.
     */
    fun foreignLanguage(text: String, language: Language): String? {
        val own = text.replace(QUOTED, " ")
        if (WORD.findAll(own).count() < MIN_WORDS) return null
        val scores = TextLanguage.scores(own)
        val ownScore = scores[language.tag.substringBefore('-')] ?: 0
        val foreign = scores.filterKeys { it != language.tag.substringBefore('-') }.entries.sortedByDescending { it.value }
        val best = foreign.first()
        val tied = foreign.getOrNull(1)?.value == best.value
        return best.key.takeIf { best.value >= MIN_HITS && best.value > DOMINANCE * ownScore && !tied }
    }

    /** [reply] with its foreign texts replaced by [translateAll]'s results, in the same order (null when one failed). */
    fun inLanguage(reply: Reply, language: Language, translateAll: (List<Original>) -> List<String?>): Reply {
        val foreign = texts(reply).mapNotNull { (field, index, text) -> foreignLanguage(text, language)?.let { Original(field, it, text, index) } }
        if (foreign.isEmpty()) return reply
        val translated = foreign.zip(translateAll(foreign))
            .mapNotNull { (original, translation) -> translation?.let { InternalRefs.strip(it, language) }?.takeIf { it.isNotBlank() }?.let { original to it } }
            .toMap()
        if (translated.isEmpty()) return reply
        val byField = translated.mapKeys { (original, _) -> original.field to original.index }
        fun local(field: ReplyField, text: String, index: Int? = null) = byField[field to index] ?: text
        return reply.copy(
            verdict = reply.verdict?.let { local(ReplyField.VERDICT, it) },
            why = reply.why?.let { local(ReplyField.WHY, it) },
            nextSteps = reply.nextSteps.mapIndexed { index, step -> local(ReplyField.NEXT_STEP, step, index) },
            wellbeing = reply.wellbeing?.let { local(ReplyField.WELLBEING, it) },
            hrContact = reply.hrContact?.let { it.copy(text = local(ReplyField.HR_CONTACT, it.text)) },
            hrMessage = reply.hrMessage?.let { local(ReplyField.HR_MESSAGE, it) },
            clarify = reply.clarify?.let { it.copy(question = local(ReplyField.CLARIFY_QUESTION, it.question)) },
            trace = reply.trace?.let { trace ->
                trace.copy(
                    assumptions = trace.assumptions.mapIndexed { index, assumption -> local(ReplyField.ASSUMPTION, assumption, index) },
                    policiesChecked = trace.policiesChecked.mapIndexed { index, check ->
                        check.copy(note = check.note?.let { local(ReplyField.OVERRIDDEN_BECAUSE, it, index) })
                    },
                )
            },
            originals = reply.originals + translated.keys,
        )
    }

    private fun texts(reply: Reply): List<Triple<ReplyField, Int?, String>> = buildList {
        reply.verdict?.let { add(Triple(ReplyField.VERDICT, null, it)) }
        reply.why?.let { add(Triple(ReplyField.WHY, null, it)) }
        reply.nextSteps.forEachIndexed { index, step -> add(Triple(ReplyField.NEXT_STEP, index, step)) }
        reply.wellbeing?.let { add(Triple(ReplyField.WELLBEING, null, it)) }
        reply.hrContact?.let { add(Triple(ReplyField.HR_CONTACT, null, it.text)) }
        reply.hrMessage?.let { add(Triple(ReplyField.HR_MESSAGE, null, it)) }
        reply.clarify?.let { add(Triple(ReplyField.CLARIFY_QUESTION, null, it.question)) }
        reply.trace?.assumptions?.forEachIndexed { index, assumption -> add(Triple(ReplyField.ASSUMPTION, index, assumption)) }
        reply.trace?.policiesChecked?.forEachIndexed { index, check -> check.note?.let { add(Triple(ReplyField.OVERRIDDEN_BECAUSE, index, it)) } }
    }
}
