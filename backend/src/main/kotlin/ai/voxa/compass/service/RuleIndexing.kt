package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.Rule
import org.springframework.stereotype.Service

/**
 * Indexes rule texts for retrieval while a file is processed and when a draft is published, so answering only embeds
 * the manager's question. Rules that already have an embedding are skipped, so a retry resumes where it stopped.
 */
@Service
class RuleIndexing(private val embeddings: Embeddings, private val index: RuleIndex) {
    /**
     * Embeds the rules without an embedding, one batch at a time; after each batch, [afterBatch] gets how many of the
     * rules have an embedding and how many rules there are. Returns how many were indexed.
     */
    fun index(rules: List<Rule>, afterBatch: (indexed: Int, total: Int) -> Unit = { _, _ -> }): Int {
        val distinct = rules.distinctBy { it.id }
        val missing = index.missing(distinct.map { it.id })
        val pending = distinct.filter { it.id in missing }
        var indexed = distinct.size - pending.size
        pending.chunked(BATCH).forEach { batch ->
            val vectors = embeddings.documents(batch.map(Companion::document))
            index.store(batch.map { it.id }.zip(vectors).toMap())
            indexed += batch.size
            afterBatch(indexed, distinct.size)
        }
        return pending.size
    }

    companion object {
        private const val BATCH = 32

        /** The text embedded for a rule: subject, contract and section give the short rule text its context. */
        fun document(rule: Rule) = listOfNotNull(rule.subject, rule.scope.contractType, rule.section, rule.text).joinToString("\n")
    }
}
