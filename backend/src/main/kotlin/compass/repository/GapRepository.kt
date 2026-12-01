package compass.repository

import compass.domain.access.Language
import compass.domain.insights.Category
import compass.domain.insights.GapQuestion
import compass.domain.insights.GapTopic
import compass.service.GapText
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/** A company's closest gap topic to an embedding, with its cosine similarity. */
data class NearestTopic(val id: UUID, val similarity: Double)

/** Coverage gaps of a company: generic topics (pgvector embeddings) and one question row per situation. */
@Repository
class GapRepository(private val jdbc: JdbcClient) {
    /** The topic of [companyId] most similar to [embedding], or null when it has none with an embedding. */
    fun nearestTopic(companyId: String, embedding: FloatArray): NearestTopic? = jdbc
        .sql(
            """
            SELECT id, 1 - (embedding <=> CAST(:embedding AS vector)) AS similarity FROM gap_topic
            WHERE company_id = :companyId AND embedding IS NOT NULL
            ORDER BY embedding <=> CAST(:embedding AS vector) LIMIT 1
            """.trimIndent(),
        )
        .param("companyId", companyId)
        .param("embedding", literal(embedding))
        .query { rs, _ -> NearestTopic(rs.getObject("id", UUID::class.java), rs.getDouble("similarity")) }
        .optional().orElse(null)

    /** A new topic with its texts per language (en-US among them). */
    fun createTopic(companyId: String, id: UUID, texts: Map<Language, GapText>, embedding: FloatArray, createdAt: Instant) {
        jdbc.sql("INSERT INTO gap_topic (id, company_id, embedding, created_at) VALUES (:id, :companyId, CAST(:embedding AS vector), :createdAt)")
            .param("id", id)
            .param("companyId", companyId)
            .param("embedding", literal(embedding))
            .param("createdAt", Timestamp.from(createdAt))
            .update()
        texts.forEach { (language, text) ->
            jdbc.sql(
                """
                INSERT INTO gap_topic_text (topic_id, language, title, diagnosis, impact, suggested_action)
                VALUES (:id, :language, :title, :diagnosis, :impact, :suggestedAction)
                """.trimIndent(),
            )
                .param("id", id)
                .param("language", language.tag)
                .param("title", text.title)
                .param("diagnosis", text.diagnosis)
                .param("impact", text.impact)
                .param("suggestedAction", text.suggestedAction)
                .update()
        }
    }

    /** Records or updates the gap of a situation (same id as the situation). */
    fun record(id: UUID, companyId: String, question: GapQuestion) {
        jdbc.sql(
            """
            INSERT INTO gap_question (id, company_id, topic_id, country, category, manager_hash, created_at)
            VALUES (:id, :companyId, :topicId, :country, :category, :managerHash, :createdAt)
            ON CONFLICT (id) DO UPDATE SET topic_id = EXCLUDED.topic_id, country = EXCLUDED.country, category = EXCLUDED.category
            """.trimIndent(),
        )
            .param("id", id)
            .param("companyId", companyId)
            .param("topicId", question.topicId)
            .param("country", question.country)
            .param("category", question.category.name)
            .param("managerHash", question.managerHash)
            .param("createdAt", Timestamp.from(question.createdAt))
            .update()
    }

    fun hasQuestion(id: UUID): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM gap_question WHERE id = :id)").param("id", id).query(Boolean::class.java).single()

    fun delete(id: UUID) {
        jdbc.sql("DELETE FROM gap_question WHERE id = :id").param("id", id).update()
    }

    /** Questions created at or after [from], in one country or (null) all of them. */
    fun questions(companyId: String, country: String?, from: Instant): List<GapQuestion> = jdbc
        .sql(
            """
            SELECT topic_id, country, category, manager_hash, created_at FROM gap_question
            WHERE company_id = :companyId AND created_at >= :from AND (CAST(:country AS text) IS NULL OR country = :country)
            """.trimIndent(),
        )
        .param("companyId", companyId)
        .param("from", Timestamp.from(from))
        .param("country", country)
        .query { rs, _ ->
            GapQuestion(
                topicId = rs.getObject("topic_id", UUID::class.java),
                country = rs.getString("country"),
                category = Category.valueOf(rs.getString("category")),
                managerHash = rs.getString("manager_hash"),
                createdAt = rs.getTimestamp("created_at").toInstant(),
            )
        }
        .list()

    /** Topics with their texts in [language], else in English. */
    fun topics(companyId: String, ids: Collection<UUID>, language: Language): List<GapTopic> {
        if (ids.isEmpty()) return emptyList()
        return jdbc.sql(
            """
            SELECT t.id, COALESCE(l.title, e.title) AS title, COALESCE(l.diagnosis, e.diagnosis) AS diagnosis,
                   COALESCE(l.impact, e.impact) AS impact, COALESCE(l.suggested_action, e.suggested_action) AS suggested_action
            FROM gap_topic t
            JOIN gap_topic_text e ON e.topic_id = t.id AND e.language = 'en-US'
            LEFT JOIN gap_topic_text l ON l.topic_id = t.id AND l.language = :language
            WHERE t.company_id = :companyId AND t.id IN (:ids)
            """.trimIndent(),
        )
            .param("companyId", companyId)
            .param("ids", ids.distinct())
            .param("language", language.tag)
            .query { rs, _ ->
                GapTopic(
                    rs.getObject("id", UUID::class.java),
                    rs.getString("title"),
                    rs.getString("diagnosis"),
                    rs.getString("impact"),
                    rs.getString("suggested_action"),
                )
            }
            .list()
    }

    /**
     * Deletes questions created before [cutoff], then topics created before it that no question uses any more (a newer
     * topic may be about to get its first question); returns how many questions.
     */
    fun deleteBefore(cutoff: Instant): Int {
        val deleted = jdbc.sql("DELETE FROM gap_question WHERE created_at < :cutoff").param("cutoff", Timestamp.from(cutoff)).update()
        jdbc.sql("DELETE FROM gap_topic t WHERE created_at < :cutoff AND NOT EXISTS (SELECT 1 FROM gap_question q WHERE q.topic_id = t.id)")
            .param("cutoff", Timestamp.from(cutoff))
            .update()
        return deleted
    }

    private fun literal(vector: FloatArray) = vector.joinToString(",", "[", "]")
}
