package ai.voxa.compass.repository

import ai.voxa.compass.domain.insights.Category
import ai.voxa.compass.domain.insights.Outcome
import ai.voxa.compass.domain.insights.Situation
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/** Situations of a company; Insights only reads them. */
@Repository
class SituationRepository(private val jdbc: JdbcClient) {
    /** Situations created at or after [from], in one country or (null) all of them. */
    fun find(companyId: String, country: String?, from: Instant): List<Situation> = jdbc
        .sql(
            """
            SELECT country, category, outcome, manager_hash, created_at FROM situation
            WHERE company_id = :companyId AND created_at >= :from AND (CAST(:country AS text) IS NULL OR country = :country)
            """.trimIndent(),
        )
        .param("companyId", companyId)
        .param("from", Timestamp.from(from))
        .param("country", country)
        .query { rs, _ ->
            Situation(
                country = rs.getString("country"),
                category = Category.valueOf(rs.getString("category")),
                outcome = Outcome.valueOf(rs.getString("outcome")),
                managerHash = rs.getString("manager_hash"),
                createdAt = rs.getTimestamp("created_at").toInstant(),
            )
        }
        .list()

    fun hasAny(companyId: String): Boolean =
        jdbc.sql("SELECT EXISTS (SELECT 1 FROM situation WHERE company_id = :companyId)")
            .param("companyId", companyId)
            .query(Boolean::class.java)
            .single()

    /** Records or updates the Insights entry of a manager situation (same id); deleting the conversation keeps it. */
    fun record(id: UUID, companyId: String, situation: Situation) {
        jdbc.sql(
            """
            INSERT INTO situation (id, company_id, country, category, outcome, manager_hash, created_at)
            VALUES (:id, :companyId, :country, :category, :outcome, :managerHash, :createdAt)
            ON CONFLICT (id) DO UPDATE SET country = EXCLUDED.country, category = EXCLUDED.category, outcome = EXCLUDED.outcome
            """.trimIndent(),
        )
            .param("id", id)
            .param("companyId", companyId)
            .param("country", situation.country)
            .param("category", situation.category.name)
            .param("outcome", situation.outcome.name)
            .param("managerHash", situation.managerHash)
            .param("createdAt", Timestamp.from(situation.createdAt))
            .update()
    }

    fun saveAll(companyId: String, situations: List<Situation>) {
        situations.forEach { situation ->
            jdbc.sql(
                """
                INSERT INTO situation (id, company_id, country, category, outcome, manager_hash, created_at)
                VALUES (:id, :companyId, :country, :category, :outcome, :managerHash, :createdAt)
                """.trimIndent(),
            )
                .param("id", UUID.randomUUID())
                .param("companyId", companyId)
                .param("country", situation.country)
                .param("category", situation.category.name)
                .param("outcome", situation.outcome.name)
                .param("managerHash", situation.managerHash)
                .param("createdAt", Timestamp.from(situation.createdAt))
                .update()
        }
    }
}
