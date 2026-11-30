package ai.voxa.compass.service

import ai.voxa.compass.domain.policy.Rule
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Indexes rule texts for retrieval when rules are stored (file processing) or published, so answering only embeds
 * the manager's question. Rules that already have an embedding are skipped.
 */
@Service
class RuleIndexing(private val embeddings: Embeddings, private val index: RuleIndex) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Embeds the rules without an embedding; returns how many were indexed. */
    fun index(rules: List<Rule>): Int {
        val missing = index.missing(rules.map { it.id })
        val pending = rules.filter { it.id in missing }.distinctBy { it.id }
        pending.chunked(BATCH).forEach { batch ->
            val vectors = embeddings.documents(batch.map(Companion::document))
            index.store(batch.map { it.id }.zip(vectors).toMap())
        }
        return pending.size
    }

    /** Like [index], but a failure is only logged: retrieval still works, ranking those rules last. */
    fun indexQuietly(rules: List<Rule>) {
        try {
            index(rules)
        } catch (e: RuntimeException) {
            log.warn("Could not index {} rules: {}", rules.size, e.javaClass.simpleName)
        }
    }

    companion object {
        private const val BATCH = 32

        /** The text embedded for a rule: subject, contract and section give the short rule text its context. */
        fun document(rule: Rule) = listOfNotNull(rule.subject, rule.scope.contractType, rule.section, rule.text).joinToString("\n")
    }
}
