package ai.voxa.compass.repository

import ai.voxa.compass.domain.insights.Category
import ai.voxa.compass.domain.situation.AssistantMessage
import ai.voxa.compass.domain.situation.ManagerMessage
import ai.voxa.compass.domain.situation.ManagerSituation
import ai.voxa.compass.domain.situation.Message
import ai.voxa.compass.domain.situation.Pseudonyms
import ai.voxa.compass.domain.situation.Rating
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.Route
import ai.voxa.compass.domain.situation.SituationContext
import ai.voxa.compass.domain.situation.SituationOutcome
import ai.voxa.compass.domain.situation.SituationStatus
import ai.voxa.compass.domain.situation.SituationSummary
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import tools.jackson.core.type.TypeReference
import tools.jackson.databind.json.JsonMapper
import java.sql.ResultSet
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/** A situation as its owner sees it, with the placeholders its stored form uses for names. */
data class StoredSituation(val situation: ManagerSituation, val pseudonyms: Pseudonyms)

/**
 * Manager situations. Titles, context and messages are stored with names replaced by placeholders and encrypted with
 * the company's data key; the placeholder map is encrypted on its own. Reads restore names for the owner only: every
 * query filters by company and owner.
 */
@Repository
class ManagerSituationRepository(
    private val jdbc: JdbcClient,
    private val cipher: HistoryCipher,
    private val json: JsonMapper,
) {
    fun save(situation: ManagerSituation, pseudonyms: Pseudonyms) {
        val company = situation.companyId
        val id = situation.id
        fun seal(field: String, value: String) = cipher.encrypt(company, "situation:$id:$field", pseudonyms.hide(value))
        jdbc.sql(
            """
            INSERT INTO manager_situation (id, company_id, owner_hash, title, context, names, pinned, status, outcome, route,
                category, created_at, last_activity_at)
            VALUES (:id, :company, :owner, :title, :context, :names, :pinned, :status, :outcome, :route, :category, :createdAt,
                :lastActivityAt)
            ON CONFLICT (id) DO UPDATE SET title = EXCLUDED.title, context = EXCLUDED.context, names = EXCLUDED.names,
                pinned = EXCLUDED.pinned, status = EXCLUDED.status, outcome = EXCLUDED.outcome, route = EXCLUDED.route,
                category = EXCLUDED.category, last_activity_at = EXCLUDED.last_activity_at
            """.trimIndent(),
        )
            .param("id", id)
            .param("company", company)
            .param("owner", situation.ownerHash)
            .param("title", seal("title", situation.title))
            .param("context", seal("context", json.writeValueAsString(situation.context)))
            .param("names", cipher.encrypt(company, "situation:$id:names", json.writeValueAsString(pseudonyms.entries)))
            .param("pinned", situation.pinned)
            .param("status", situation.status.name)
            .param("outcome", situation.outcome?.name)
            .param("route", situation.route?.name)
            .param("category", situation.category?.name)
            .param("createdAt", Timestamp.from(situation.createdAt))
            .param("lastActivityAt", Timestamp.from(situation.lastActivityAt))
            .update()
        situation.messages.forEachIndexed { position, message ->
            val (role, content) = when (message) {
                is ManagerMessage -> MANAGER to message.text
                is AssistantMessage -> ASSISTANT to json.writeValueAsString(message.reply)
            }
            val answer = message as? AssistantMessage
            jdbc.sql(
                """
                INSERT INTO situation_message (id, situation_id, company_id, position, role, content, rating, reported, created_at)
                VALUES (:id, :situation, :company, :position, :role, :content, :rating, :reported, :createdAt)
                ON CONFLICT (id) DO UPDATE SET content = EXCLUDED.content, rating = EXCLUDED.rating, reported = EXCLUDED.reported
                """.trimIndent(),
            )
                .param("id", message.id)
                .param("situation", id)
                .param("company", company)
                .param("position", position)
                .param("role", role)
                .param("content", seal("message:${message.id}", content))
                .param("rating", answer?.rating?.name)
                .param("reported", answer?.reported ?: false)
                .param("createdAt", Timestamp.from(message.createdAt))
                .update()
        }
    }

    fun find(companyId: String, ownerHash: String, id: UUID): StoredSituation? {
        val row = jdbc.sql("SELECT * FROM manager_situation WHERE id = :id AND company_id = :company AND owner_hash = :owner")
            .param("id", id)
            .param("company", companyId)
            .param("owner", ownerHash)
            .query { rs, _ -> read(rs) }
            .optional()
            .orElse(null) ?: return null
        val messages = jdbc.sql("SELECT * FROM situation_message WHERE situation_id = :id AND company_id = :company ORDER BY position")
            .param("id", id)
            .param("company", companyId)
            .query { rs, _ -> message(rs, companyId, row.pseudonyms) }
            .list()
        return StoredSituation(row.situation(messages), row.pseudonyms)
    }

    /** Summaries of the owner's situations, for lists and search (no messages). */
    fun summaries(companyId: String, ownerHash: String): List<SituationSummary> =
        jdbc.sql("SELECT * FROM manager_situation WHERE company_id = :company AND owner_hash = :owner")
            .param("company", companyId)
            .param("owner", ownerHash)
            .query { rs, _ -> read(rs) }
            .list()
            .map { it.situation(emptyList()).summary.copy(route = it.route) }

    fun delete(companyId: String, ownerHash: String, id: UUID): Boolean =
        jdbc.sql("DELETE FROM manager_situation WHERE id = :id AND company_id = :company AND owner_hash = :owner")
            .param("id", id)
            .param("company", companyId)
            .param("owner", ownerHash)
            .update() > 0

    /** Deletes situations (and their messages) with no activity since [cutoff]; returns how many. */
    fun deleteInactiveBefore(cutoff: Instant): Int =
        jdbc.sql("DELETE FROM manager_situation WHERE last_activity_at < :cutoff")
            .param("cutoff", Timestamp.from(cutoff))
            .update()

    private inner class Row(
        val id: UUID,
        val companyId: String,
        val ownerHash: String,
        val title: String,
        val context: SituationContext,
        val pseudonyms: Pseudonyms,
        val pinned: Boolean,
        val status: SituationStatus,
        val outcome: SituationOutcome?,
        val route: Route?,
        val category: Category?,
        val createdAt: Instant,
        val lastActivityAt: Instant,
    ) {
        fun situation(messages: List<Message>) = ManagerSituation(
            id, companyId, ownerHash, createdAt, title, messages, pinned, status, outcome, context, category, lastActivityAt,
        )
    }

    private fun read(rs: ResultSet): Row {
        val id = rs.getObject("id", UUID::class.java)
        val company = rs.getString("company_id")
        val names: Map<String, String> = json.readValue(
            cipher.decrypt(company, "situation:$id:names", rs.getBytes("names")),
            object : TypeReference<Map<String, String>>() {},
        )
        val pseudonyms = Pseudonyms(names)
        fun open(field: String) = pseudonyms.reveal(cipher.decrypt(company, "situation:$id:$field", rs.getBytes(field)))
        return Row(
            id = id,
            companyId = company,
            ownerHash = rs.getString("owner_hash"),
            title = open("title"),
            context = json.readValue(open("context"), SituationContext::class.java),
            pseudonyms = pseudonyms,
            pinned = rs.getBoolean("pinned"),
            status = SituationStatus.valueOf(rs.getString("status")),
            outcome = rs.getString("outcome")?.let(SituationOutcome::valueOf),
            route = rs.getString("route")?.let(Route::valueOf),
            category = rs.getString("category")?.let(Category::valueOf),
            createdAt = rs.getTimestamp("created_at").toInstant(),
            lastActivityAt = rs.getTimestamp("last_activity_at").toInstant(),
        )
    }

    private fun message(rs: ResultSet, companyId: String, pseudonyms: Pseudonyms): Message {
        val id = rs.getObject("id", UUID::class.java)
        val situation = rs.getObject("situation_id", UUID::class.java)
        val content = pseudonyms.reveal(cipher.decrypt(companyId, "situation:$situation:message:$id", rs.getBytes("content")))
        val createdAt = rs.getTimestamp("created_at").toInstant()
        return when (rs.getString("role")) {
            MANAGER -> ManagerMessage(id, content, createdAt)
            else -> AssistantMessage(
                id = id,
                reply = json.readValue(content.replace(LEGACY_OFF_TOPIC, AS_INTRODUCTION), Reply::class.java),
                createdAt = createdAt,
                rating = rs.getString("rating")?.let(Rating::valueOf) ?: Rating.NONE,
                reported = rs.getBoolean("reported"),
            )
        }
    }

    private companion object {
        const val MANAGER = "MANAGER"
        const val ASSISTANT = "ASSISTANT"

        /** Small talk stored before OFF_TOPIC was removed reads as the closest line left, what Compass helps with. */
        val LEGACY_OFF_TOPIC = Regex(""""smallTalk"\s*:\s*"OFF_TOPIC"""")
        const val AS_INTRODUCTION = """"smallTalk":"INTRODUCTION""""
    }
}
