package ai.voxa.compass.domain.assist

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.policy.TextLanguage
import ai.voxa.compass.domain.situation.Original
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.ReplyField

/**
 * Keeps every manager-facing text of a reply (verdict, why, each next step, wellbeing, HR draft, clarifying question)
 * in the answer language. A text long enough to tell its language and written in another one is translated and its
 * original kept in [Reply.originals], so the manager can see it. A text that could not be translated is kept as
 * written, never dropped. Internal ids are stripped from translations too.
 */
object ReplyLanguage {
    private const val MIN_WORDS = 6
    private val WORD = Regex("\\p{L}+")

    /** The language (en, pt or fr) of [text] when it is long enough to tell and clearly not [language], else null. */
    fun foreignLanguage(text: String, language: Language): String? =
        text.takeIf { WORD.findAll(it).count() >= MIN_WORDS }?.let { TextLanguage.foreignTo(it, language) }

    /** [reply] with its foreign texts replaced by [translate] (null when it failed), which receives the field, the text's language and the text. */
    fun inLanguage(reply: Reply, language: Language, translate: (field: ReplyField, from: String, text: String) -> String?): Reply {
        val originals = mutableListOf<Original>()
        fun local(field: ReplyField, text: String, index: Int? = null): String {
            val from = foreignLanguage(text, language) ?: return text
            val translated = translate(field, from, text)?.let(InternalRefs::strip)?.takeIf { it.isNotBlank() } ?: return text
            originals += Original(field, from, text, index)
            return translated
        }
        return reply.copy(
            verdict = reply.verdict?.let { local(ReplyField.VERDICT, it) },
            why = reply.why?.let { local(ReplyField.WHY, it) },
            nextSteps = reply.nextSteps.mapIndexed { index, step -> local(ReplyField.NEXT_STEP, step, index) },
            wellbeing = reply.wellbeing?.let { local(ReplyField.WELLBEING, it) },
            hrMessage = reply.hrMessage?.let { local(ReplyField.HR_MESSAGE, it) },
            clarify = reply.clarify?.let { it.copy(question = local(ReplyField.CLARIFY_QUESTION, it.question)) },
            originals = reply.originals + originals,
        )
    }
}
