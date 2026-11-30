package ai.voxa.compass.eval

import ai.voxa.compass.service.ExtractedRule
import org.yaml.snakeyaml.Yaml
import tools.jackson.databind.json.JsonMapper
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * The rule-topic cases (evals/cases/extraction/rule_topics.yaml): every current fixture document is processed twice,
 * as re-processing a file would, and the cases check that topics stay the same, that a global rule is returned once
 * with every country, and where given clauses and documents are filed. Prints the agreement between the two runs.
 */
object RuleTopicsEval {
    private const val PARALLELISM = 3

    /** One document's rules: as the model returned them and as the pipeline stores them, per run. */
    private class Document(val id: String, val name: String, val global: Boolean, val raw: List<List<ExtractedRule>>) {
        val stored: List<List<ExtractedRule>> = raw.map(ExtractedRule::accepted)
    }

    fun run(root: File, files: List<File>, json: JsonMapper, extract: (File, Int) -> List<ExtractedRule>): Int {
        val pool = Executors.newFixedThreadPool(PARALLELISM)
        val documents = pool.invokeAll(files.map { file ->
            Callable {
                val front = frontMatter(file.readText())
                val global = (front["scope_countries"] as? List<*>)?.contains("global") == true
                Document(front["id"].toString(), file.name, global, listOf(extract(file, 1), extract(file, 2)))
            }
        }).map { it.get() }
        pool.shutdown()

        report(documents)
        @Suppress("UNCHECKED_CAST")
        val cases = Yaml().load<List<Map<String, Any?>>>(File(root, "evals/cases/extraction/rule_topics.yaml").readText())
        val results = cases.map { case -> case["id"].toString() to check(case, documents) }
        println()
        results.forEach { (id, failure) -> println("${if (failure == null) "PASS" else "FAIL"} $id${failure?.let { " ($it)" }.orEmpty()}") }
        println("rule topics: ${results.count { it.second == null }}/${results.size} passed")
        File(root, "backend/build/eval").mkdirs()
        File(root, "backend/build/eval/rule-topics.json").writeText(
            json.writeValueAsString(documents.associate { it.id to it.stored.first() }),
        )
        return if (results.any { it.second != null }) 1 else 0
    }

    /** Null when the case passes, else why it failed. */
    private fun check(case: Map<String, Any?>, documents: List<Document>): String? = when (case["check"]) {
        "stable" -> {
            val agreement = agreement(documents) { it.topic.orEmpty() }
            val minimum = (case["min_agreement"] as Number).toDouble()
            "topic agreement %.2f < %.2f".format(agreement, minimum).takeIf { agreement < minimum }
        }
        "global_once" -> documents.filter { it.global }.flatMap { doc ->
            doc.raw.flatMap(::copies).map { "${doc.id} §${it.section} ×${it.countries}" }
        }.takeIf { it.isNotEmpty() }?.let { "repeated per country: ${it.take(5)}" }
        "clause" -> {
            val doc = documents.single { it.id == case["document"] }
            val rules = doc.stored.first().filter { case["section"] == null || section(it.section) == case["section"].toString() }
            val match = rules.any { rule ->
                (case["topic"] == null || rule.topic == case["topic"]) &&
                    (case["subject"] == null || rule.subject.lowercase() == case["subject"]) &&
                    (case["countries"] == null || rule.countries == case["countries"])
            }
            if (match) null else "got ${rules.map { "${it.topic} / ${it.subject} / ${it.countries}" }}"
        }
        "main_topic" -> {
            val doc = documents.single { it.id == case["document"] }
            val main = doc.stored.first().groupingBy { it.topic }.eachCount().maxByOrNull { it.value }?.key
            if (main == case["topic"]) null else "main topic $main"
        }
        else -> "unknown check ${case["check"]}"
    }

    /** Rules returned more than once with the same clause, contract type and text: per-country copies. */
    private fun copies(rules: List<ExtractedRule>): List<ExtractedRule> =
        rules.groupBy { Triple(section(it.section), it.contractType?.trim().orEmpty(), it.text.trim()) }
            .values.filter { it.size > 1 }.map { group -> group.first().copy(countries = group.flatMap { it.countries }) }

    /** Share of clauses (document, section, contract type) found in both runs that get the same [field] values. */
    private fun agreement(documents: List<Document>, field: (ExtractedRule) -> String): Double {
        val pairs = documents.flatMap { doc ->
            val (first, second) = doc.stored.map { run -> run.groupBy({ section(it.section) to it.contractType }, field).mapValues { it.value.toSet() } }
            first.keys.intersect(second.keys).map { first.getValue(it) == second.getValue(it) }
        }
        return pairs.count { it }.toDouble() / pairs.size.coerceAtLeast(1)
    }

    private fun report(documents: List<Document>) {
        println("Rule topics: ${documents.size} documents, processed twice")
        documents.forEach { doc ->
            val counts = doc.stored.map { it.size }
            val topics = doc.stored.first().groupingBy { it.topic }.eachCount()
            println("  ${doc.id} rules ${counts.joinToString("/")}, raw ${doc.raw.map { it.size }.joinToString("/")}, topics $topics")
        }
        println("Topic agreement: %.2f".format(agreement(documents) { it.topic.orEmpty() }))
        println("Subject agreement: %.2f".format(agreement(documents) { it.subject.lowercase() }))
        println("Key agreement (topic + subject): %.2f".format(agreement(documents) { "${it.topic} ${it.subject.lowercase()}" }))
        println("Raw per-country copies in global documents: ${documents.filter { it.global }.sumOf { doc -> doc.raw.sumOf { copies(it).size } }}")
    }

    private fun section(value: String?): String = value.orEmpty().removePrefix("§").trim().substringBefore(' ').trimEnd('.', ',', ';')

    @Suppress("UNCHECKED_CAST")
    private fun frontMatter(text: String): Map<String, Any?> =
        text.substringAfter("---\n", "").substringBefore("\n---", "").takeIf { it.isNotBlank() }?.let { Yaml().load<Map<String, Any?>>(it) }.orEmpty()
}
