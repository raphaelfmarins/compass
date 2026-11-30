package ai.voxa.compass.service

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.assist.AnswerUnavailableException
import ai.voxa.compass.domain.assist.Candidate
import ai.voxa.compass.domain.assist.LocationResolution
import ai.voxa.compass.domain.assist.Reading
import ai.voxa.compass.domain.assist.ReplyAssembly
import ai.voxa.compass.domain.assist.ReplyLanguage
import ai.voxa.compass.domain.assist.SituationLocation
import ai.voxa.compass.domain.assist.VersionInForce
import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyVersion
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.situation.LinkSafety
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.Original
import ai.voxa.compass.domain.situation.SituationContext
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.Executors

/** Pipeline steps, reported while a reply is being prepared. */
enum class AssistStep { CONTEXT, RETRIEVAL, ROUTE, COMPOSE }

/** The policy version that answers in each country: the live one for managers, a chosen one in Admin preview. */
interface RuleSource {
    val countries: Set<String>

    fun version(country: String): PolicyVersion?

    fun effectiveAt(country: String): Instant?

    /** The live version per country, rollout-aware (computed on read). */
    class Live(private val policy: Policy) : RuleSource {
        override val countries: Set<String> get() = policy.activations.map { it.country }.filter { policy.liveVersion(it) != null }.toSet()

        override fun version(country: String) = policy.liveVersion(country)

        override fun effectiveAt(country: String): Instant? {
            val live = policy.liveVersion(country) ?: return null
            return policy.rolloutOf(live).firstOrNull { it.country == country }?.activatesAt
        }
    }

    /** One version for every country it covers, as Admin previews it. */
    class Fixed(private val version: PolicyVersion) : RuleSource {
        override val countries: Set<String> get() = version.countries

        override fun version(country: String) = version.takeIf { country in it.countries }

        override fun effectiveAt(country: String): Instant? = null
    }
}

data class AssistRequest(
    val language: Language,
    val managerName: String?,
    val home: HomeLocation?,
    val known: SituationContext,
    val history: List<Turn>,
    val text: String,
    val rules: RuleSource,
    /** What the manager set by hand (contract, location); it wins over what the conversation says. */
    val override: SituationContext = SituationContext(),
)

/** The reply and what the pipeline learnt: who and where ([context]) and the reading (category, people). */
data class AssistResult(val reply: Reply, val reading: Reading, val context: SituationContext)

/**
 * The manager answer pipeline, one synchronous request: context, location, retrieval (live version for the country,
 * ranked by vector similarity), route and answer (Claude Haiku), then the pipeline's own checks (ReplyAssembly) and the answer language (ReplyLanguage).
 * With no rule to answer from, it skips the answer model and replies that the policy does not cover it yet.
 */
@Service
class AssistService(
    private val reader: SituationReader,
    private val composer: AnswerComposer,
    private val embeddings: Embeddings,
    private val index: RuleIndex,
    private val clock: Clock,
    private val translator: Translator,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** The reply, every manager-facing text in the request's language (ReplyLanguage). */
    fun reply(request: AssistRequest, progress: (AssistStep) -> Unit = {}): AssistResult {
        val result = answer(request, progress)
        return result.copy(reply = ReplyLanguage.inLanguage(result.reply, request.language) { texts -> translated(texts, request.language) })
    }

    /**
     * The texts the model wrote in another language, translated in parallel (one model call each, so the reply waits
     * for the slowest only); null for a text whose translation failed, which is then kept as written. Each one is
     * logged without its text as `reply_field_foreign_language` (a failure at WARN), to track how often it happens.
     */
    private fun translated(texts: List<Original>, language: Language): List<String?> =
        Executors.newVirtualThreadPerTaskExecutor().use { pool ->
            texts.map { text -> pool.submit<String?> { translated(text, language) } }.map { it.get() }
        }

    private fun translated(text: Original, language: Language): String? {
        val translation = try {
            translator.translate(text.text, language)
        } catch (e: RuntimeException) {
            log.warn("reply_field_foreign_language field={} index={} from={} to={} outcome=kept error={}", text.field, text.index, text.from, language.tag, e.javaClass.simpleName)
            return null
        }
        log.info("reply_field_foreign_language field={} index={} from={} to={} outcome=translated", text.field, text.index, text.from, language.tag)
        return translation
    }

    private fun answer(request: AssistRequest, progress: (AssistStep) -> Unit): AssistResult {
        progress(AssistStep.CONTEXT)
        val conversation = request.history + Turn(Speaker.MANAGER, request.text)
        val managerText = conversation.filter { it.speaker == Speaker.MANAGER }.joinToString("\n") { it.text }
        val reading = model { reader.read(conversation, request.language, request.home) }.checkedAgainst(managerText)
        val said = reading.context.updatedWith(request.override)
        val location = request.override.country?.let { LocationResolution.Known(it, request.override.location) }
            ?: SituationLocation.resolve(reading, request.known, request.home, request.rules.countries, request.language)
        if (location is LocationResolution.Ask) {
            return AssistResult(Reply.clarifying(location.clarify), reading, request.known.updatedWith(said))
        }
        location as LocationResolution.Known
        val context = request.known.updatedWith(said).updatedWith(SituationContext(country = location.country, location = location.location))

        progress(AssistStep.RETRIEVAL)
        val version = request.rules.version(location.country)
        val candidates = version?.let { candidates(it, location.country, conversation, reading.summary) }.orEmpty()
        if (candidates.isEmpty()) return AssistResult(ReplyAssembly.nothingToAnswerFrom(request.language), reading, context)

        progress(AssistStep.ROUTE)
        progress(AssistStep.COMPOSE)
        val today = LocalDate.now(clock.withZone(ZoneOffset.UTC))
        val draft = model {
            composer.compose(AnswerRequest(request.language, request.managerName, context, candidates, conversation, reading.sensitive, today))
        }
        val links = LinkSafety(version?.files?.flatMap { it.unsafeLinks }.orEmpty())
        val inForce = version?.let { VersionInForce(it.number, request.rules.effectiveAt(location.country)) }
        val reply = ReplyAssembly.assemble(draft, candidates, context, reading.sensitive, links, inForce, request.language)
        return AssistResult(reply, reading, context)
    }

    /** A model call; its failure is logged without content and reported as a retryable unavailability. */
    private fun <T> model(call: () -> T): T = try {
        call()
    } catch (e: RuntimeException) {
        log.warn("Answer model call failed: {}", e.javaClass.simpleName)
        throw AnswerUnavailableException("The answer model is unavailable")
    }

    /** The country's rules ranked by similarity to the manager's words, plus the HR contact for sensitive cases. */
    private fun candidates(version: PolicyVersion, country: String, conversation: List<Turn>, summary: String?): List<Candidate> {
        val rules = version.rules.active.filter { it.scope.appliesIn(country) }
        val ranked = index.rank(rules.map { it.id }, queryEmbedding(conversation, summary), MAX_CANDIDATES)
        val byId = rules.associateBy { it.id }
        val top = ranked.mapNotNull(byId::get)
        val siblings = top.take(SIBLING_SOURCES).flatMap { hit -> rules.filter { it.isSiblingOf(hit) } }
        val retrieved = (top + siblings).distinct().take(MAX_RETRIEVED)
        val contact = rules.filter { it.isHrContact && it !in retrieved }
        return Candidate.of(retrieved + contact, version)
    }

    /**
     * Another clause of the same numbered section of the same document (3.1 for 3.2): exceptions and conditions
     * often sit next to the clause the question matches.
     */
    private fun Rule.isSiblingOf(other: Rule): Boolean {
        val section = section?.substringBefore('.')?.takeIf { it.isNotBlank() && it != section } ?: return false
        return this != other && sourceFile == other.sourceFile && other.section?.substringBefore('.') == section
    }

    /**
     * Embeds the reading's policy-language summary with the manager's recent words; without the embeddings service,
     * retrieval falls back to unranked rules.
     */
    private fun queryEmbedding(conversation: List<Turn>, summary: String?): FloatArray? {
        val recent = conversation.filter { it.speaker == Speaker.MANAGER }.takeLast(QUERY_TURNS).map { it.text }
        val words = (listOfNotNull(summary?.takeIf { it.isNotBlank() }) + recent).joinToString("\n")
        return try {
            embeddings.query(words)
        } catch (e: RuntimeException) {
            log.warn("Embeddings unavailable, ranking rules without similarity: {}", e.javaClass.simpleName)
            null
        }
    }

    private companion object {
        const val MAX_CANDIDATES = 30
        const val SIBLING_SOURCES = 10
        const val MAX_RETRIEVED = 45
        const val QUERY_TURNS = 3
    }
}
