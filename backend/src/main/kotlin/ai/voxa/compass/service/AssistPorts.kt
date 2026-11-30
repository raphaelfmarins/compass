package ai.voxa.compass.service

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.assist.AnswerDraft
import ai.voxa.compass.domain.assist.Candidate
import ai.voxa.compass.domain.assist.Reading
import ai.voxa.compass.domain.situation.SituationContext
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
