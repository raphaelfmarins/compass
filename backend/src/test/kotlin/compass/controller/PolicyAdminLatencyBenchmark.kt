package compass.controller

import com.jayway.jsonpath.JsonPath
import compass.IntegrationTest
import compass.domain.policy.RuleTopic
import compass.service.ExtractedRule
import compass.service.PolicyProcessingService
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.Locale
import java.util.UUID

/**
 * Latency of the API calls the Admin · Policy page makes on a version switch, with a policy shaped like the Varanda demo
 * (docs/demo-policies/case-varanda: 14 files, about 250 rules) in three published versions and a draft.
 * Opt-in: COMPASS_BENCHMARK=true ./gradlew test --tests '*PolicyAdminLatencyBenchmark'
 */
@EnabledIfEnvironmentVariable(named = "COMPASS_BENCHMARK", matches = "true")
class PolicyAdminLatencyBenchmark : IntegrationTest() {
    @Autowired
    private lateinit var workers: PolicyProcessingService

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Test
    fun `version switch calls`() {
        publishVersion(FILES.indices.toList(), edition = 0)
        publishVersion(listOf(2, 5, 7), edition = 1)
        publishVersion(listOf(3, 8, 11), edition = 2)
        uploadVersion(listOf(4, 6), edition = 3)

        val versions: List<String> = JsonPath.read(call("/api/admin/policy"), "$.versions[*].id")
        val (draft, live, previous) = versions
        val base = "/api/admin/policy/versions"
        val calls = listOf(
            "overview" to "/api/admin/policy",
            "files (draft)" to "$base/$draft/files",
            "topics (live)" to "$base/$live/topics",
            "rules (live, pt-BR)" to "$base/$live/rules?language=pt-BR",
            "topics (previous)" to "$base/$previous/topics",
            "rules (previous, pt-BR)" to "$base/$previous/rules?language=pt-BR",
            "topics (draft)" to "$base/$draft/topics",
            "rules (draft, pt-BR)" to "$base/$draft/rules?language=pt-BR",
            "changes (draft)" to "$base/$draft/changes",
            "changes (draft, BR)" to "$base/$draft/changes?country=BR",
        )
        repeat(WARMUP) { calls.forEach { call(it.second) } }

        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics.apply { isStatisticsEnabled = true }
        println("| Call | p50 ms | p95 ms | SQL statements |")
        println("|---|---:|---:|---:|")
        calls.forEach { (name, path) ->
            statistics.clear()
            call(path)
            val statements = statistics.prepareStatementCount
            val millis = (1..RUNS).map { val start = System.nanoTime(); call(path); (System.nanoTime() - start) / 1_000_000.0 }.sorted()
            println("| $name | ${"%.1f".format(Locale.ROOT, millis[RUNS / 2])} | ${"%.1f".format(Locale.ROOT, millis[RUNS * 95 / 100])} | $statements |")
        }
    }

    private fun call(path: String): String =
        mvc.perform(get(path).asAdmin()).andExpect(status().isOk).andReturn().response.contentAsString

    private fun uploadVersion(fileIndexes: List<Int>, edition: Int) = fileIndexes.forEach { index ->
        val (name, countries) = FILES[index]
        val upload = MockMultipartFile("files", name, MediaType.TEXT_PLAIN_VALUE, "content of $name".toByteArray())
        val response = mvc.perform(multipart("/api/admin/policy/draft/files").file(upload).asAdmin()).andExpect(status().isOk)
            .andReturn().response.contentAsString
        val fileId: String = JsonPath.read<List<String>>(response, "$.accepted[*].id").single()
        workers.complete(UUID.fromString(fileId), rulesOf(index, countries, edition))
    }

    private fun publishVersion(fileIndexes: List<Int>, edition: Int) {
        uploadVersion(fileIndexes, edition)
        mvc.perform(
            post("/api/admin/policy/draft/publish").asAdmin().contentType(MediaType.APPLICATION_JSON)
                .content("""{"activations": [{"country":"BR"},{"country":"FR"},{"country":"US"}], "gapFix": {"type": "SET_HERE", "contact": "#people-care"}}"""),
        ).andExpect(status().isAccepted)
    }

    /** 18 rules per file; a later edition rewrites a third of them; every fourth subject is shared across files. */
    private fun rulesOf(file: Int, countries: List<String>, edition: Int) = (0 until RULES_PER_FILE).map { i ->
        val topic = RuleTopic.entries[(file + i) % (RuleTopic.entries.size - 1)]
        val subject = if (i % 4 == 0) "shared subject $i" else "subject $file-$i"
        val text = "Rule $i of file $file: ${"employees must follow this clause in detail. ".repeat(4)}" +
            if (i % 3 == 0) "(edition $edition)" else ""
        ExtractedRule(topic.name, subject, countries, null, text, "Section ${i / 6 + 1}")
    }

    private companion object {
        const val WARMUP = 5
        const val RUNS = 20
        const val RULES_PER_FILE = 18
        val ALL = listOf("BR", "FR", "US")
        val FILES = listOf(
            "01-global-manager-authority-matrix.txt" to ALL,
            "02-global-time-off-principles.txt" to ALL,
            "03-brasil-ferias-e-folgas.txt" to listOf("BR"),
            "04-brasil-convencao-coletiva-comerciarios-sp.txt" to listOf("BR"),
            "05-brasil-aprendizes-e-temporarios.txt" to listOf("BR"),
            "06-france-conges-payes-et-rtt.txt" to listOf("FR"),
            "07-france-convention-collective-commerce-detail.txt" to listOf("FR"),
            "08-us-paid-time-off.txt" to listOf("US"),
            "09-us-leaves-of-absence.txt" to listOf("US"),
            "10-global-return-to-work-after-sick-leave.txt" to ALL,
            "11-global-scheduling-and-overtime.txt" to ALL,
            "12-global-harassment-discrimination-misconduct-reporting.txt" to ALL,
            "13-global-performance-and-separation.txt" to ALL,
            "14-global-varanda-wellbeing-pass.txt" to ALL,
        )
    }
}
