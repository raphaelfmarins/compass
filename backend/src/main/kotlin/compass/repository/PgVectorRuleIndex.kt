package compass.repository

import compass.service.RuleIndex
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import java.util.UUID

/**
 * Rule embeddings in pgvector, on the rule rows themselves (file rules and rules kept or set at publish). A rule id
 * can appear in several rows (the same kept rule in later versions, or a restored version); they share one embedding,
 * so a rule with an embedding in any row is indexed.
 */
@Repository
class PgVectorRuleIndex(private val jdbc: JdbcClient) : RuleIndex {
    override fun missing(ruleIds: Collection<UUID>): Set<UUID> {
        if (ruleIds.isEmpty()) return emptySet()
        return jdbc.sql(
            """
            SELECT id FROM (
                SELECT id, embedding FROM policy_rule WHERE id IN (:ids)
                UNION ALL SELECT id, embedding FROM policy_version_rule WHERE id IN (:ids)
            ) rules
            GROUP BY id
            HAVING COUNT(embedding) = 0
            """.trimIndent(),
        )
            .param("ids", ruleIds.distinct())
            .query(UUID::class.java)
            .list().filterNotNull().toSet()
    }

    override fun store(embeddings: Map<UUID, FloatArray>) {
        embeddings.forEach { (id, vector) ->
            TABLES.forEach { table ->
                jdbc.sql("UPDATE $table SET embedding = CAST(:vector AS vector) WHERE id = :id")
                    .param("vector", literal(vector))
                    .param("id", id)
                    .update()
            }
        }
    }

    override fun rank(ruleIds: Collection<UUID>, query: FloatArray?, limit: Int): List<UUID> {
        if (ruleIds.isEmpty()) return emptyList()
        if (query == null) return ruleIds.distinct().take(limit)
        val ranked = jdbc.sql(
            """
            SELECT id, MIN(embedding <=> CAST(:query AS vector)) AS distance FROM (
                SELECT id, embedding FROM policy_rule WHERE id IN (:ids)
                UNION ALL SELECT id, embedding FROM policy_version_rule WHERE id IN (:ids)
            ) rules
            GROUP BY id
            ORDER BY distance NULLS LAST, id
            LIMIT :limit
            """.trimIndent(),
        )
            .param("query", literal(query))
            .param("ids", ruleIds.distinct())
            .param("limit", limit)
            .query { rs, _ -> rs.getObject("id", UUID::class.java) }
            .list()
        // Rules not stored yet (e.g. a preview of rules just extracted) still compete, after the stored ones.
        val unknown = ruleIds.distinct().filter { it !in ranked }
        return (ranked + unknown).take(limit)
    }

    private fun literal(vector: FloatArray) = vector.joinToString(",", "[", "]")

    private companion object {
        val TABLES = listOf("policy_rule", "policy_version_rule")
    }
}
