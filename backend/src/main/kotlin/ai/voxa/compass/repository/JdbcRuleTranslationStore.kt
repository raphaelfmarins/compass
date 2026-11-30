package ai.voxa.compass.repository

import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.service.RuleTranslationStore
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.Clock
import java.util.UUID

/** Rule translations in PostgreSQL; the first translation stored for a rule and language is kept. */
@Repository
class JdbcRuleTranslationStore(private val jdbc: JdbcClient, private val clock: Clock) : RuleTranslationStore {
    override fun find(ruleIds: Collection<UUID>, language: Language): Map<UUID, String> {
        if (ruleIds.isEmpty()) return emptyMap()
        return jdbc.sql("SELECT rule_id, text FROM rule_translation WHERE language = :language AND rule_id IN (:ids)")
            .param("language", language.tag)
            .param("ids", ruleIds.distinct())
            .query { rs, _ -> rs.getObject("rule_id", UUID::class.java) to rs.getString("text") }
            .list().toMap()
    }

    override fun save(ruleId: UUID, language: Language, text: String) {
        jdbc.sql(
            """
            INSERT INTO rule_translation (rule_id, language, text, created_at) VALUES (:id, :language, :text, :at)
            ON CONFLICT (rule_id, language) DO NOTHING
            """.trimIndent(),
        )
            .param("id", ruleId)
            .param("language", language.tag)
            .param("text", text)
            .param("at", Timestamp.from(clock.instant()))
            .update()
    }

    override fun copy(from: Collection<UUID>, to: UUID) {
        if (from.isEmpty()) return
        jdbc.sql(
            """
            INSERT INTO rule_translation (rule_id, language, text, created_at)
            SELECT DISTINCT ON (language) :to, language, text, :at FROM rule_translation
            WHERE rule_id IN (:from) ORDER BY language, created_at
            ON CONFLICT (rule_id, language) DO NOTHING
            """.trimIndent(),
        )
            .param("to", to)
            .param("from", from.distinct())
            .param("at", Timestamp.from(clock.instant()))
            .update()
    }
}
