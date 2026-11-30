package ai.voxa.compass.service

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Manager
import ai.voxa.compass.domain.assist.countryName
import ai.voxa.compass.domain.insights.Situation
import ai.voxa.compass.domain.situation.AssistantMessage
import ai.voxa.compass.domain.situation.ManagerMessage
import ai.voxa.compass.domain.situation.ManagerSituation
import ai.voxa.compass.domain.situation.Message
import ai.voxa.compass.domain.situation.Pseudonyms
import ai.voxa.compass.domain.situation.Rating
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.ReplyKind
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationList
import ai.voxa.compass.domain.situation.SituationListPage
import ai.voxa.compass.domain.situation.SituationOutcome
import ai.voxa.compass.domain.situation.SituationContext
import ai.voxa.compass.domain.situation.SituationSummary
import ai.voxa.compass.domain.situation.SituationUpdate
import ai.voxa.compass.domain.situation.SmallTalk
import ai.voxa.compass.repository.ManagerSituationRepository
import ai.voxa.compass.repository.PolicyRepository
import ai.voxa.compass.repository.SituationRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.util.UUID

/** Who is asking: the company and the manager's email, both from the token. */
data class Caller(val companyId: String, val email: String) {
    val ownerHash: String get() = ManagerService.ownerHash(companyId, email)
}

/**
 * A manager's situations. Only the owner reaches a situation (others get not found). Model calls run outside any
 * transaction; each change is then stored in one.
 */
@Service
class SituationService(
    private val managers: ManagerService,
    private val assist: AssistService,
    private val situations: ManagerSituationRepository,
    private val insights: SituationRepository,
    private val policies: PolicyRepository,
    private val transaction: TransactionTemplate,
    private val clock: Clock,
) {
    fun list(caller: Caller, route: Route?, cursor: String?, limit: Int): SituationListPage {
        managers.me(caller.companyId, caller.email)
        return SituationList.page(summaries(caller), route, cursor, limit)
    }

    fun search(caller: Caller, query: String?): List<SituationSummary> {
        managers.me(caller.companyId, caller.email)
        return SituationList.search(summaries(caller), query)
    }

    fun get(caller: Caller, id: UUID): ManagerSituation {
        managers.me(caller.companyId, caller.email)
        return load(caller, id).situation
    }

    /** Starts a situation with its first message; [progress] reports the pipeline steps. */
    fun create(caller: Caller, text: String, progress: (AssistStep) -> Unit = {}): ManagerSituation {
        val manager = managers.onboarded(caller.companyId, caller.email)
        val result = reply(caller, manager, null, text, progress)
        val now = clock.instant()
        val situation = ManagerSituation.start(UUID.randomUUID(), caller.companyId, caller.ownerHash, result.reading.title ?: text, now)
        return store(caller, manager, situation, Pseudonyms(), text, result)
    }

    /** Adds a follow-up (or a chip's label) and returns the reply; a done situation is reopened. */
    fun post(
        caller: Caller,
        id: UUID,
        text: String,
        progress: (AssistStep) -> Unit = {},
        override: SituationContext = SituationContext(),
    ): AssistantMessage {
        val manager = managers.onboarded(caller.companyId, caller.email)
        val stored = load(caller, id)
        val result = reply(caller, manager, stored.situation, text, progress, override)
        val situation = store(caller, manager, stored.situation, stored.pseudonyms, text, result)
        return situation.messages.last() as AssistantMessage
    }

    /**
     * Sets or corrects the contract or location by hand and answers again with them. The change shows in the
     * conversation as a manager message, e.g. "CLT · São Paulo, Brasil".
     */
    fun updateContext(
        caller: Caller,
        id: UUID,
        contractType: String?,
        location: HomeLocation?,
        progress: (AssistStep) -> Unit = {},
    ): AssistantMessage {
        val contract = contractType?.trim()?.takeIf { it.isNotEmpty() }
        require(contract == null || contract.length <= MAX_CONTRACT_LENGTH) { "The contract type must have at most $MAX_CONTRACT_LENGTH characters" }
        require(contract != null || location != null) { "Set a contract type or a location" }
        val language = managers.onboarded(caller.companyId, caller.email).language!!
        val label = listOfNotNull(contract, location?.let { "${it.name}, ${countryName(it.country, language)}" }).joinToString(" · ")
        val override = SituationContext(country = location?.country, location = location?.code, contractType = contract)
        return post(caller, id, label, progress, override)
    }

    fun update(caller: Caller, id: UUID, title: String?, pinned: Boolean?): SituationSummary = change(caller, id) {
        title?.let(it::rename)
        pinned?.let(it::pin)
    }

    fun markDone(caller: Caller, id: UUID, outcome: SituationOutcome): SituationSummary =
        change(caller, id) { it.markDone(outcome, clock.instant()) }

    fun reopen(caller: Caller, id: UUID): SituationSummary = change(caller, id) { it.reopen(clock.instant()) }

    fun rate(caller: Caller, id: UUID, messageId: UUID, rating: Rating) {
        change(caller, id) { requireReply(it, messageId); it.rate(messageId, rating) }
    }

    fun report(caller: Caller, id: UUID, messageId: UUID) {
        change(caller, id) { requireReply(it, messageId); it.report(messageId) }
    }

    private fun requireReply(situation: ManagerSituation, messageId: UUID) {
        if (situation.messages.none { it.id == messageId && it is AssistantMessage }) throw NotFoundException("Reply not found")
    }

    fun delete(caller: Caller, id: UUID) {
        managers.me(caller.companyId, caller.email)
        val deleted = transaction.execute { situations.delete(caller.companyId, caller.ownerHash, id) }!!
        if (!deleted) throw NotFoundException("Situation not found")
    }

    private fun reply(
        caller: Caller,
        manager: Manager,
        situation: ManagerSituation?,
        text: String,
        progress: (AssistStep) -> Unit,
        override: SituationContext = SituationContext(),
    ): AssistResult {
        val policy = transaction.execute { policies.load(caller.companyId) }!!
        val request = AssistRequest(
            language = manager.language!!,
            managerName = manager.name.substringBefore(' '),
            home = manager.homeLocation,
            known = situation?.context ?: SituationContext(),
            history = situation?.messages.orEmpty().map(::turn),
            text = text,
            rules = RuleSource.Live(policy),
            override = override,
            situationId = situation?.id,
        )
        return assist.reply(request, progress)
    }

    /** Stores the exchange with names replaced (the reading's people, the manager, contact details) and feeds Insights. */
    private fun store(
        caller: Caller,
        manager: Manager,
        situation: ManagerSituation,
        pseudonyms: Pseudonyms,
        text: String,
        result: AssistResult,
    ): ManagerSituation {
        val now = clock.instant()
        situation.addExchange(
            ManagerMessage(UUID.randomUUID(), text.trim(), now),
            AssistantMessage(UUID.randomUUID(), result.reply, now),
            SituationUpdate(result.context, result.reading.category, result.reading.title),
        )
        val names = result.reading.people + manager.name + manager.name.substringBefore(' ')
        transaction.execute {
            situations.save(situation, pseudonyms.with(names, text))
            recordInsights(caller, situation)
        }
        return situation
    }

    private fun change(caller: Caller, id: UUID, block: (ManagerSituation) -> Unit): SituationSummary {
        managers.me(caller.companyId, caller.email)
        return transaction.execute {
            val stored = load(caller, id)
            block(stored.situation)
            situations.save(stored.situation, stored.pseudonyms)
            recordInsights(caller, stored.situation)
            stored.situation.summary
        }!!
    }

    /** Insights count the situation once it has an answer: country, category and outcome only. */
    private fun recordInsights(caller: Caller, situation: ManagerSituation) {
        val outcome = situation.insightsOutcome ?: return
        val country = situation.context.country ?: return
        val category = situation.category ?: return
        insights.record(situation.id, caller.companyId, Situation(country, category, outcome, caller.ownerHash, situation.createdAt))
    }

    private fun load(caller: Caller, id: UUID) = transaction.execute {
        situations.find(caller.companyId, caller.ownerHash, id)
    } ?: throw NotFoundException("Situation not found")

    private fun summaries(caller: Caller) = transaction.execute { situations.summaries(caller.companyId, caller.ownerHash) }!!

    companion object {
        private const val MAX_CONTRACT_LENGTH = 60

        /** What a small-talk reply said, for the models: the web's en-US line (frontend/messages, manager.smallTalk). */
        private val SMALL_TALK_TEXT = mapOf(
            SmallTalk.ACKNOWLEDGEMENT to "You're welcome! If anything new comes up, just tell me.",
            SmallTalk.INTRODUCTION to "Hi! I help you handle people situations on your team, like time off, schedules or sick leave, " +
                "under your company's policies. Tell me what's going on.",
            SmallTalk.OFF_TOPIC to "I can only help with people situations on your team, under your company's policies. " +
                "Tell me what's going on with your team.",
        )

        /** How a stored message reads to the models in later turns. */
        fun turn(message: Message): Turn = when (message) {
            is ManagerMessage -> Turn(Speaker.MANAGER, message.text)
            is AssistantMessage -> Turn(Speaker.ASSISTANT, message.reply.asText())
        }

        fun Reply.asText(): String = when (kind) {
            ReplyKind.CLARIFY -> clarify!!.question
            ReplyKind.SMALL_TALK -> SMALL_TALK_TEXT.getValue(smallTalk!!)
            ReplyKind.ANSWER -> listOfNotNull(
                verdict,
                why?.let { "Why: $it" },
                sources.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Sources: ") { it.label },
                nextSteps.takeIf { it.isNotEmpty() }?.joinToString("\n", prefix = "Next steps:\n") { "- $it" },
                wellbeing,
                hrMessage?.let { "Message to HR: $it" },
            ).joinToString("\n")
        }
    }
}
