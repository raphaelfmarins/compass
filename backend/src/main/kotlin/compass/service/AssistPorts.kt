package compass.service

import compass.domain.access.HomeLocation
import compass.domain.access.Language
import compass.domain.assist.AnswerDraft
import compass.domain.assist.Candidate
import compass.domain.assist.Reading
import compass.domain.insights.Category
import compass.domain.insights.Gaps
import compass.domain.situation.SituationContext
import java.time.LocalDate
import java.util.UUID

/** Text embeddings from the self-hosted voyage-4-nano service (1024 dimensions, normalised). */
interface Embeddings {
    fun documents(texts: List<String>): List<FloatArray>

    fun query(text: String): FloatArray
}

/** Rule embeddings, stored with the rules (pgvector). */
interface RuleIndex {
    /** The rules among [ruleIds] that have no embedding yet. */
    fun missing(ruleIds: Collection<UUID>): Set<UUID>

    fun store(embeddings: Map<UUID, FloatArray>)

    /** [ruleIds] most similar to [query] first, at most [limit]; rules without an embedding come last. */
    fun rank(ruleIds: Collection<UUID>, query: FloatArray?, limit: Int): List<UUID>
}

enum class Speaker { MANAGER, ASSISTANT }

/** One turn of a conversation as the models read it. */
data class Turn(val speaker: Speaker, val text: String)

/** First model step: reads who, where, what kind of situation and whether it is sensitive. */
fun interface SituationReader {
    fun read(conversation: List<Turn>, language: Language, home: HomeLocation?): Reading
}

data class AnswerRequest(
    val language: Language,
    /** The manager's first name, to sign the message to HR; null in Admin preview. */
    val managerName: String?,
    val context: SituationContext,
    val candidates: List<Candidate>,
    val conversation: List<Turn>,
    val sensitive: Boolean,
    val today: LocalDate,
)

/** Second model step: routes the situation and composes the answer from the candidate rules. */
fun interface AnswerComposer {
    fun compose(request: AnswerRequest): AnswerDraft
}

/**
 * Machine translation of a text for a manager into [Language]: a policy excerpt or rule (for reference only, the
 * original stays available) or a reply text the answer model wrote in another language.
 */
fun interface Translator {
    fun translate(text: String, language: Language): String
}

/**
 * Names the generic topic (3 to 6 words, e.g. "Leave for blood donation") of a question no policy covers, from the
 * manager's messages with names already replaced; the topic holds no names, dates or case details.
 */
fun interface GapTopicNamer {
    fun name(questions: List<String>, category: Category): String
}

/** A gap topic's texts in one language. */
data class GapText(val title: String, val diagnosis: String, val impact: String, val suggestedAction: String) {
    val complete: Boolean get() = listOf(title, diagnosis, impact, suggestedAction).none { it.isBlank() }
}

/** A new gap topic's texts in every UI language; a translation the model left out is shown in English. */
data class GapAdvice(val enUs: GapText, val ptBr: GapText? = null, val frFr: GapText? = null) {
    /**
     * The texts to store: English with [englishTitle] (the topic that was embedded), and each complete translation with
     * its title cleaned like the English one.
     */
    fun texts(englishTitle: String): Map<Language, GapText> {
        check(enUs.copy(title = englishTitle).complete) { "The model returned incomplete English texts" }
        val translations = mapOf(Language.PT_BR to ptBr, Language.FR_FR to frFr)
            .mapNotNull { (language, text) -> text?.copy(title = Gaps.topicTitle(text.title))?.takeIf { it.complete }?.let { language to it } }
        return mapOf(Language.EN_US to enUs.copy(title = englishTitle)) + translations
    }
}

/**
 * Writes a new gap topic's title, diagnosis, impact and suggested action for HR in every UI language (en-US, pt-BR,
 * fr-FR), from the English topic alone, in one model call.
 */
fun interface GapAdvisor {
    fun advise(topic: String, category: Category): GapAdvice
}
