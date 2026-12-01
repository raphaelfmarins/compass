package compass.controller

import compass.IntegrationTest
import compass.TestDocuments
import compass.domain.access.Language
import compass.domain.policy.BlockReason
import compass.domain.policy.FailureReason
import compass.domain.policy.CoverageGap
import compass.domain.policy.RuleTopic
import compass.repository.FileSecurityFindingJpaRepository
import compass.service.ExtractedRule
import compass.service.NotFoundException
import compass.service.PolicyProcessingService
import compass.service.PolicyPublishService
import compass.service.RuleIndex
import compass.service.TranslationIncompleteException
import org.springframework.jdbc.core.simple.JdbcClient
import com.jayway.jsonpath.JsonPath
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PolicyAdminApiTest : IntegrationTest() {
    @Autowired
    private lateinit var workers: PolicyProcessingService

    @Autowired
    private lateinit var findings: FileSecurityFindingJpaRepository

    @Autowired
    private lateinit var publisher: PolicyPublishService

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var ruleIndex: RuleIndex

    private fun missingEmbeddings(): Long = jdbc.sql("SELECT count(*) FROM policy_rule WHERE company_id = :c AND embedding IS NULL")
        .param("c", companyId).query(Long::class.java).single()

    private val nextWeek = Instant.now().plus(7, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)

    private fun file(name: String, content: String = "content of $name", part: String = "files") =
        MockMultipartFile(part, name, MediaType.TEXT_PLAIN_VALUE, content.toByteArray())

    private fun upload(vararg names: String): ResultActions =
        mvc.perform(multipart("/api/admin/policy/draft/files").apply { names.forEach { file(file(it)) } }.asAdmin())

    private fun uploadIds(vararg names: String): List<String> =
        JsonPath.read(upload(*names).andExpect(status().isOk).andReturn().response.contentAsString, "$.accepted[*].id")

    private fun rule(subject: String, country: String, text: String, section: String? = null) =
        ExtractedRule(TOPICS[subject]?.name ?: "INVENTED", subject, listOf(country), null, text, section)

    private fun uploadProcessed(name: String, vararg rules: ExtractedRule): String =
        uploadIds(name).single().also { workers.complete(UUID.fromString(it), rules.toList()) }

    private fun overview() = mvc.perform(get("/api/admin/policy").asAdmin()).andExpect(status().isOk)

    private fun versionId(index: Int): String =
        JsonPath.read(overview().andReturn().response.contentAsString, "$.versions[$index].id")

    private fun activations(vararg activations: Pair<String, Instant?>) =
        activations.joinToString { (country, at) -> if (at == null) """{"country":"$country"}""" else """{"country":"$country","activatesAt":"$at"}""" }

    private fun restore(versionId: String, replacing: String? = null) = mvc.perform(
        post("/api/admin/policy/versions/$versionId/restore").apply { replacing?.let { param("replacing", it) } }.asAdmin(),
    )

    private fun ruleIds(versionId: String): List<String> =
        JsonPath.read(mvc.perform(get("/api/admin/policy/versions/$versionId/rules").asAdmin()).andReturn().response.contentAsString, "$[*].id")

    /** Publishes with a "Set it here" gap fix by default, which is ignored when the draft has no gap. */
    private fun publish(vararg activations: Pair<String, Instant?>, gapFix: String? = SET_HERE) = mvc.perform(
        post("/api/admin/policy/draft/publish").asAdmin()
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"activations": [${activations(*activations)}]${gapFix?.let { ""","gapFix": $it""" }.orEmpty()}}"""),
    )

    private val hrContact = CoverageGap.HR_CONTACT_SUBJECT

    private fun filesOf(versionIndex: Int) = mvc.perform(get("/api/admin/policy/versions/${versionId(versionIndex)}/files").asAdmin())

    private fun uploadBytes(name: String, content: ByteArray): ResultActions = mvc.perform(
        multipart("/api/admin/policy/draft/files").file(MockMultipartFile("files", name, null, content)).asAdmin(),
    )

    @Nested
    inner class Reads {
        @Autowired
        private lateinit var entityManagerFactory: EntityManagerFactory

        private fun statementsOf(path: String): Long {
            val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics.apply { isStatisticsEnabled = true }
            statistics.clear()
            mvc.perform(get(path).asAdmin()).andExpect(status().isOk)
            return statistics.prepareStatementCount.also { statistics.isStatisticsEnabled = false }
        }

        @Test
        fun `reading the policy takes the same queries however many files and versions it has`() {
            uploadProcessed("a.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to null).andExpect(status().isAccepted)
            val rules = "/api/admin/policy/versions/${versionId(0)}/rules"
            val small = listOf("/api/admin/policy", rules).map(::statementsOf)

            listOf("b.txt", "c.txt", "d.txt").forEach { uploadProcessed(it, rule("vacation", "BR", "$it days")) }
            publish("BR" to null).andExpect(status().isAccepted)
            uploadProcessed("e.txt", rule("overtime", "BR", "paid"))

            assertEquals(small, listOf("/api/admin/policy", rules).map(::statementsOf))
        }
    }

    @Nested
    inner class Security {
        @Test
        fun `requests without a token are unauthorized`() {
            mvc.perform(get("/api/admin/policy")).andExpect(status().isUnauthorized)
        }

        @Test
        fun `managers cannot call admin endpoints`() {
            mvc.perform(get("/api/admin/policy").asManager()).andExpect(status().isForbidden)
        }

        @Test
        fun `tokens without a company are forbidden`() {
            mvc.perform(get("/api/admin/policy").header("Authorization", "Bearer ${token(null, listOf("admin"))}"))
                .andExpect(status().isForbidden)
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        }

        @Test
        fun `health is public`() {
            mvc.perform(get("/actuator/health")).andExpect(status().isOk)
        }

        @Test
        fun `a company never sees another company's policy`() {
            val fileId = uploadIds("handbook.txt").single()

            mvc.perform(get("/api/admin/policy").asAdmin("other-company"))
                .andExpect(jsonPath("$.versions", hasSize<Any>(0)))
            mvc.perform(get("/api/admin/policy/files/$fileId/download").asAdmin("other-company"))
                .andExpect(status().isNotFound)
        }
    }

    @Nested
    inner class Draft {
        @Test
        fun `uploading files creates a draft and starts processing each file`() {
            upload("handbook.txt", "benefits.txt")
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.accepted", hasSize<Any>(2)))
                .andExpect(jsonPath("$.rejected", hasSize<Any>(0)))
                .andExpect(jsonPath("$.accepted[0].name").value("handbook.txt"))
                .andExpect(jsonPath("$.accepted[0].status").value("QUEUED"))
                .andExpect(jsonPath("$.accepted[0].progress").value(0))
                .andExpect(jsonPath("$.accepted[0].sizeBytes").value("content of handbook.txt".length))
                .andExpect(jsonPath("$.accepted[0].ruleCount").doesNotExist())

            overview()
                .andExpect(jsonPath("$.rolloutPending").value(false))
                .andExpect(jsonPath("$.versions[0].number").value(1))
                .andExpect(jsonPath("$.versions[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.versions[0].progress").value(0))
                .andExpect(jsonPath("$.versions[0].changeCounts", hasSize<Any>(0)))
            val fileIds: List<String> = JsonPath.read(
                mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/files").asAdmin())
                    .andReturn().response.contentAsString,
                "$[*].id",
            )
            assertTrue(processing.started.map(UUID::toString).containsAll(fileIds))
        }

        @Test
        fun `unsupported formats are rejected and create no draft`() {
            upload("photo.png")
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.accepted", hasSize<Any>(0)))
                .andExpect(jsonPath("$.rejected[0].name").value("photo.png"))
                .andExpect(jsonPath("$.rejected[0].reason").value("UNSUPPORTED_TYPE"))

            overview().andExpect(jsonPath("$.versions", hasSize<Any>(0)))
        }

        @Test
        fun `uploads are blocked while a rollout is pending`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to nextWeek).andExpect(status().isAccepted)

            upload("benefits.txt")
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("ROLLOUT_IN_PROGRESS"))
        }

        @Test
        fun `replacing a file swaps it for the new upload`() {
            val (handbook) = uploadIds("handbook.txt", "benefits.txt")

            mvc.perform(
                multipart(HttpMethod.PUT, "/api/admin/policy/draft/files/$handbook")
                    .file(file("handbook-2026.txt", part = "file")).asAdmin(),
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.name").value("handbook-2026.txt"))
                .andExpect(jsonPath("$.status").value("QUEUED"))

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/files").asAdmin())
                .andExpect(jsonPath("$[*].name").value(contains("benefits.txt", "handbook-2026.txt")))
            mvc.perform(get("/api/admin/policy/files/$handbook/download").asAdmin()).andExpect(status().isNotFound)
        }

        @Test
        fun `replacing an unknown file is not found`() {
            uploadIds("handbook.txt")

            mvc.perform(
                multipart(HttpMethod.PUT, "/api/admin/policy/draft/files/${UUID.randomUUID()}")
                    .file(file("handbook.txt", part = "file")).asAdmin(),
            ).andExpect(status().isNotFound)
        }

        @Test
        fun `removing a file drops it from the draft`() {
            val (handbook) = uploadIds("handbook.txt", "benefits.txt")

            mvc.perform(delete("/api/admin/policy/draft/files/$handbook").asAdmin()).andExpect(status().isNoContent)

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/files").asAdmin())
                .andExpect(jsonPath("$[*].name").value(contains("benefits.txt")))
            mvc.perform(delete("/api/admin/policy/draft/files/$handbook").asAdmin()).andExpect(status().isNotFound)
        }

        @Test
        fun `discarding the draft removes it`() {
            uploadIds("handbook.txt")

            mvc.perform(delete("/api/admin/policy/draft").asAdmin()).andExpect(status().isNoContent)

            overview().andExpect(jsonPath("$.versions", hasSize<Any>(0)))
            mvc.perform(delete("/api/admin/policy/draft").asAdmin()).andExpect(status().isNotFound)
        }
    }

    @Nested
    inner class Review {
        @Test
        fun `rules and topics of a version show sources and replaced rules`() {
            val handbook = uploadProcessed(
                "handbook.txt",
                rule("vacation", "BR", "30 days", "§3.1"),
                rule("parking", "BR", "free"),
                rule("vacation", "FR", "25 jours"),
            )
            val addendum = uploadProcessed("addendum.txt", rule("vacation", "BR", "20 days", "§1"))
            val draft = versionId(0)

            mvc.perform(get("/api/admin/policy/versions/$draft/topics").param("country", "BR").asAdmin())
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[*].code").value(contains(*RuleTopic.entries.map { it.name }.toTypedArray())))
                .andExpect(jsonPath("$[?(@.code == 'TIME_OFF')].ruleCount").value(contains(1)))
                .andExpect(jsonPath("$[?(@.code == 'OTHER')].ruleCount").value(contains(1)))
                .andExpect(jsonPath("$[?(@.code == 'CONDUCT')].ruleCount").value(contains(0)))

            mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("country", "BR").param("topic", "TIME_OFF").asAdmin())
                .andExpect(jsonPath("$", hasSize<Any>(1)))
                .andExpect(jsonPath("$[0].text").value("20 days"))
                .andExpect(jsonPath("$[0].appliesTo.countries").value(contains("BR")))
                .andExpect(jsonPath("$[0].source.fileId").value(addendum))
                .andExpect(jsonPath("$[0].source.fileName").value("addendum.txt"))
                .andExpect(jsonPath("$[0].source.section").value("§1"))
                .andExpect(jsonPath("$[0].replaces.text").value("30 days"))
                .andExpect(jsonPath("$[0].replaces.fileName").value("handbook.txt"))

            mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("country", "BR").param("fileId", handbook).asAdmin())
                .andExpect(jsonPath("$[*].topic").value(contains("OTHER")))

            mvc.perform(get("/api/admin/policy/versions/$draft/files").asAdmin())
                .andExpect(jsonPath("$[0].id").value(handbook))
                .andExpect(jsonPath("$[0].status").value("PROCESSED"))
                .andExpect(jsonPath("$[0].ruleCount").value(3))
                .andExpect(jsonPath("$[0].countries").value(contains("BR", "FR")))
        }

        @Test
        fun `rules in another language come with their stored translation into the asked one, without calling the model`() {
            val older = "As férias são comunicadas com 30 dias de antecedência ao empregado."
            val newer = "As férias são comunicadas com 45 dias de antecedência ao empregado."
            val english = "The employee must request time off 14 days in advance."
            val ferias = uploadIds("ferias.txt").single()
            workers.complete(UUID.fromString(ferias), listOf(rule("vacation", "BR", older)), listOf(mapOf(Language.EN_US to "Vacation: 30 days' notice.")))
            val feriasV4 = uploadIds("ferias-v4.txt").single()
            workers.complete(
                UUID.fromString(feriasV4),
                listOf(rule("vacation", "BR", newer), rule("leave", "BR", english)),
                listOf(
                    mapOf(Language.EN_US to "Vacation: 45 days' notice.", Language.FR_FR to "Congés : préavis de 45 jours."),
                    mapOf(Language.PT_BR to "O empregado pede folga com 14 dias."),
                ),
            )
            val draft = versionId(0)
            fun rules(language: String?) = mvc.perform(
                get("/api/admin/policy/versions/$draft/rules").param("country", "BR")
                    .apply { language?.let { param("language", it) } }.asAdmin(),
            )

            rules("en-US").andExpect(status().isOk)
                .andExpect(jsonPath("$[?(@.topic == 'TIME_OFF')].text").value(contains(newer)))
                .andExpect(jsonPath("$[?(@.topic == 'TIME_OFF')].translation.from").value(contains("pt")))
                .andExpect(jsonPath("$[?(@.topic == 'TIME_OFF')].translation.text").value(contains("Vacation: 45 days' notice.")))
                .andExpect(jsonPath("$[?(@.topic == 'TIME_OFF')].replaces.translation.text").value(contains("Vacation: 30 days' notice.")))
                .andExpect(jsonPath("$[?(@.translation)].topic").value(contains("TIME_OFF")))
            rules("pt-BR").andExpect(jsonPath("$[?(@.translation)].translation.text").value(contains("O empregado pede folga com 14 dias.")))
            rules("fr-FR").andExpect(jsonPath("$[?(@.topic == 'TIME_OFF')].replaces.translation").doesNotExist())
            rules(null).andExpect(jsonPath("$[*].translation").doesNotExist())
            rules("de-DE").andExpect(status().isBadRequest)
            assertTrue(models.translated.isEmpty())
        }

        @Test
        fun `a rule without a stored translation is listed in its original text and never translated on view`() {
            val text = "As horas extras são limitadas a 2 horas por dia para o empregado."
            uploadProcessed("jornada.txt", rule("overtime", "BR", text))
            val draft = versionId(0)

            repeat(2) {
                mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("language", "en-US").asAdmin())
                    .andExpect(status().isOk)
                    .andExpect(jsonPath("$[0].text").value(text))
                    .andExpect(jsonPath("$[0].translation").doesNotExist())
            }
            assertTrue(models.translated.isEmpty())
        }

        @Test
        fun `a global rule is one rule for every country, counted once on every view`() {
            val global = "Managers approve time off requests within 3 days."
            val globalFile = uploadProcessed(
                "global.txt",
                rule("time off approval", "BR", global, "1.1"),
                rule("time off approval", "FR", global, "1.1"),
                rule("time off approval", "US", global, "1.1"),
            )
            uploadProcessed("brasil.txt", rule("vacation", "BR", "30 days", "2.1"))
            val draft = versionId(0)
            fun rules(country: String?) =
                mvc.perform(get("/api/admin/policy/versions/$draft/rules").apply { country?.let { param("country", it) } }.asAdmin())
            fun topics(country: String?) =
                mvc.perform(get("/api/admin/policy/versions/$draft/topics").apply { country?.let { param("country", it) } }.asAdmin())

            rules(null).andExpect(status().isOk)
                .andExpect(jsonPath("$", hasSize<Any>(2)))
                .andExpect(jsonPath("$[0].text").value(global))
                .andExpect(jsonPath("$[0].appliesTo.countries").value(contains("BR", "FR", "US")))
                .andExpect(jsonPath("$[1].appliesTo.countries").value(contains("BR")))
            rules("FR").andExpect(jsonPath("$", hasSize<Any>(1)))
                .andExpect(jsonPath("$[0].appliesTo.countries").value(contains("BR", "FR", "US")))
            rules("BR").andExpect(jsonPath("$", hasSize<Any>(2)))
            topics(null).andExpect(jsonPath("$[?(@.code == 'TIME_OFF')].ruleCount").value(contains(2)))
            topics("US").andExpect(jsonPath("$[?(@.code == 'TIME_OFF')].ruleCount").value(contains(1)))
            mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("fileId", globalFile).asAdmin())
                .andExpect(jsonPath("$", hasSize<Any>(1)))
            filesOf(0).andExpect(jsonPath("$[0].ruleCount").value(1)).andExpect(jsonPath("$[0].countries").value(contains("BR", "FR", "US")))

            fun changes(country: String?) =
                mvc.perform(get("/api/admin/policy/versions/$draft/changes").apply { country?.let { param("country", it) } }.asAdmin())
            changes(null)
                .andExpect(jsonPath("$.counts.added").value(2))
                .andExpect(jsonPath("$.items", hasSize<Any>(2)))
                .andExpect(jsonPath("$.items[0].after.appliesTo.countries").value(contains("BR", "FR", "US")))
            changes("US").andExpect(jsonPath("$.counts.added").value(1)).andExpect(jsonPath("$.items", hasSize<Any>(1)))
            // Per-country counts see the global rule in each country; the draft's total (Publish) is the list above.
            overview().andExpect(jsonPath("$.versions[0].changeCounts[*].added").value(contains(2, 1, 1)))
        }

        @Test
        fun `a global rule stored once is listed and counted once, in every country it applies in`() {
            val global = ExtractedRule("CONDUCT", "harassment reports", listOf("BR", "FR", "US"), null, "Report harassment to HR within 24 hours.", "3.1")
            uploadProcessed("global.txt", global, rule("vacation", "BR", "30 days", "2.1"))
            val draft = versionId(0)
            fun topics(country: String?) =
                mvc.perform(get("/api/admin/policy/versions/$draft/topics").apply { country?.let { param("country", it) } }.asAdmin())

            topics(null).andExpect(jsonPath("$[?(@.code == 'CONDUCT')].ruleCount").value(contains(1)))
            topics("FR")
                .andExpect(jsonPath("$[?(@.code == 'CONDUCT')].ruleCount").value(contains(1)))
                .andExpect(jsonPath("$[?(@.code == 'TIME_OFF')].ruleCount").value(contains(0)))
            mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("country", "US").param("topic", "CONDUCT").asAdmin())
                .andExpect(jsonPath("$", hasSize<Any>(1)))
                .andExpect(jsonPath("$[0].topic").value("CONDUCT"))
                .andExpect(jsonPath("$[0].appliesTo.countries").value(contains("BR", "FR", "US")))
            filesOf(0).andExpect(jsonPath("$[0].ruleCount").value(2)).andExpect(jsonPath("$[0].countries").value(contains("BR", "FR", "US")))
            mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("topic", "harassment").asAdmin())
                .andExpect(status().isBadRequest)
        }

        @Test
        fun `invalid country is a bad request`() {
            uploadIds("handbook.txt")

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/topics").param("country", "DE").asAdmin())
                .andExpect(status().isBadRequest)
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        }

        @Test
        fun `unknown version is not found`() {
            mvc.perform(get("/api/admin/policy/versions/${UUID.randomUUID()}/files").asAdmin())
                .andExpect(status().isNotFound)
                .andExpect(jsonPath("$.title").value("Not Found"))
        }

        @Test
        fun `changes compare the draft with the version live in the country`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"), rule("parking", "BR", "free"))
            publish("BR" to null).andExpect(status().isAccepted)
            uploadProcessed("handbook.txt", rule("vacation", "BR", "20 days"), rule("remote work", "BR", "2 days"))

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/changes").param("country", "BR").asAdmin())
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.counts.added").value(1))
                .andExpect(jsonPath("$.counts.changed").value(1))
                .andExpect(jsonPath("$.counts.removed").value(1))
                .andExpect(jsonPath("$.items", hasSize<Any>(3)))

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/changes").param("country", "BR").param("type", "CHANGED").asAdmin())
                .andExpect(jsonPath("$.counts.added").value(1))
                .andExpect(jsonPath("$.items", hasSize<Any>(1)))
                .andExpect(jsonPath("$.items[0].topic").value("TIME_OFF"))
                .andExpect(jsonPath("$.items[0].before.text").value("30 days"))
                .andExpect(jsonPath("$.items[0].after.text").value("20 days"))

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/changes").param("country", "BR").param("type", "REMOVED").asAdmin())
                .andExpect(jsonPath("$.items[0].before.text").value("free"))
                .andExpect(jsonPath("$.items[0].after").doesNotExist())
        }

        @Test
        fun `changes in another language come with their stored translation into the asked one, without calling the model`() {
            val older = "As férias são comunicadas com 30 dias de antecedência ao empregado."
            val newer = "As férias são comunicadas com 45 dias de antecedência ao empregado."
            val parking = "O estacionamento é gratuito para todos os empregados da empresa."
            val english = "The employee must request time off 14 days in advance."
            val ferias = uploadIds("ferias.txt").single()
            workers.complete(
                UUID.fromString(ferias),
                listOf(rule("vacation", "BR", older), rule("parking", "BR", parking)),
                listOf(mapOf(Language.EN_US to "Vacation: 30 days' notice."), mapOf(Language.EN_US to "Parking is free.")),
            )
            publish("BR" to null).andExpect(status().isAccepted)
            val feriasV2 = uploadIds("ferias.txt").single()
            workers.complete(
                UUID.fromString(feriasV2),
                listOf(rule("vacation", "BR", newer), rule("remote work", "BR", english)),
                listOf(mapOf(Language.EN_US to "Vacation: 45 days' notice."), mapOf(Language.PT_BR to "O empregado pede folga com 14 dias.")),
            )
            models.translated.clear()
            val draft = versionId(0)
            fun changes(language: String?, type: String) = mvc.perform(
                get("/api/admin/policy/versions/$draft/changes").param("country", "BR").param("type", type)
                    .apply { language?.let { param("language", it) } }.asAdmin(),
            )

            changes("en-US", "CHANGED").andExpect(status().isOk)
                .andExpect(jsonPath("$.items[0].after.text").value(newer))
                .andExpect(jsonPath("$.items[0].after.translation.from").value("pt"))
                .andExpect(jsonPath("$.items[0].after.translation.text").value("Vacation: 45 days' notice."))
                .andExpect(jsonPath("$.items[0].before.text").value(older))
                .andExpect(jsonPath("$.items[0].before.translation.text").value("Vacation: 30 days' notice."))
            changes("en-US", "REMOVED").andExpect(jsonPath("$.items[0].before.translation.text").value("Parking is free."))
            changes("en-US", "ADDED").andExpect(jsonPath("$.items[0].after.translation").doesNotExist())
            changes("pt-BR", "ADDED").andExpect(jsonPath("$.items[0].after.translation.text").value("O empregado pede folga com 14 dias."))
            changes("fr-FR", "CHANGED").andExpect(jsonPath("$.items[0].after.translation").doesNotExist())
            changes(null, "CHANGED").andExpect(jsonPath("$.items[0].after.translation").doesNotExist())
            changes("de-DE", "CHANGED").andExpect(status().isBadRequest)
            assertTrue(models.translated.isEmpty())
        }

        @Test
        fun `changes of an unknown version are not found`() {
            mvc.perform(get("/api/admin/policy/versions/${UUID.randomUUID()}/changes").param("country", "BR").asAdmin())
                .andExpect(status().isNotFound)
        }

        @Test
        fun `download redirects to a short-lived link to the original file`() {
            val fileId = uploadIds("handbook.txt").single()

            val location = mvc.perform(get("/api/admin/policy/files/$fileId/download").asAdmin())
                .andExpect(status().isFound)
                .andExpect(header().string("Location", containsString("X-Amz-Expires=300")))
                .andReturn().response.getHeader("Location")!!

            val response = HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(URI.create(location)).build(), HttpResponse.BodyHandlers.ofString())
            assertEquals(200, response.statusCode())
            assertEquals("content of handbook.txt", response.body())
            assertTrue(response.headers().firstValue("Content-Disposition").get().contains("handbook.txt"))
        }

        @Test
        fun `download of an unknown file is not found`() {
            mvc.perform(get("/api/admin/policy/files/${UUID.randomUUID()}/download").asAdmin())
                .andExpect(status().isNotFound)
        }
    }

    @Nested
    inner class Publish {
        @Test
        fun `publishing now makes the draft live in every country`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"), rule("vacation", "US", "15 days"))

            publish("BR" to null).andExpect(status().isAccepted)

            overview()
                .andExpect(jsonPath("$.versions[0].status").value("LIVE"))
                .andExpect(jsonPath("$.versions[0].publishedBy").value("Helena Costa"))
                .andExpect(jsonPath("$.versions[0].publishedAt").exists())
                .andExpect(jsonPath("$.versions[0].changeCounts").doesNotExist())
                .andExpect(jsonPath("$.versions[0].progress").doesNotExist())
                .andExpect(jsonPath("$.versions[0].countries[*].state").value(contains("LIVE", "LIVE")))
        }

        @Test
        fun `publishing answers at once and the draft shows its progress until it is live`() {
            publishing.completes = false
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            val draftId = versionId(0)

            publish("BR" to null)
                .andExpect(status().isAccepted)
                .andExpect(jsonPath("$.versionId").value(draftId))
                .andExpect(jsonPath("$.progress").value(0))

            overview()
                .andExpect(jsonPath("$.versions[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.versions[0].publishProgress").value(0))

            publisher.indexMissingRules(companyId, UUID.fromString(draftId))
            overview().andExpect(jsonPath("$.versions[0].publishProgress").value(99))
            assertEquals(0, missingEmbeddings())

            publisher.complete(companyId, UUID.fromString(draftId))
            overview()
                .andExpect(jsonPath("$.versions[0].status").value("LIVE"))
                .andExpect(jsonPath("$.versions[0].publishedBy").value("Helena Costa"))
                .andExpect(jsonPath("$.versions[0].publishProgress").doesNotExist())
        }

        @Test
        fun `a second publish while one runs conflicts, and the draft cannot change meanwhile`() {
            publishing.completes = false
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to null).andExpect(status().isAccepted)

            publish("BR" to null).andExpect(status().isConflict).andExpect(jsonPath("$.code").value("PUBLISH_IN_PROGRESS"))
            upload("benefits.txt").andExpect(status().isConflict).andExpect(jsonPath("$.code").value("PUBLISH_IN_PROGRESS"))
            mvc.perform(delete("/api/admin/policy/draft").asAdmin())
                .andExpect(status().isConflict).andExpect(jsonPath("$.code").value("PUBLISH_IN_PROGRESS"))
        }

        @Test
        fun `a publish that cannot start leaves the draft as it was, so it can be published again`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publishing.failure = IllegalStateException("Temporal unreachable")

            publish("BR" to null)
                .andExpect(status().isServiceUnavailable)
                .andExpect(jsonPath("$.code").value("PUBLISH_UNAVAILABLE"))
            overview()
                .andExpect(jsonPath("$.versions[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.versions[0].publishProgress").doesNotExist())

            publishing.failure = null
            publish("BR" to null).andExpect(status().isAccepted)
            overview().andExpect(jsonPath("$.versions[0].status").value("LIVE"))
        }

        @Test
        fun `a workflow step for a version no longer being published is not found, so a second run does nothing`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            val draftId = UUID.fromString(versionId(0))
            publish("BR" to null).andExpect(status().isAccepted)

            assertThrows<NotFoundException> { publisher.indexMissingRules(companyId, draftId) }
            assertThrows<NotFoundException> { publisher.translateMissingRules(companyId, draftId) }
            assertThrows<NotFoundException> { publisher.complete(companyId, draftId) }
        }

        @Test
        fun `publishing translates the rules whose translation failed while their file was processed`() {
            publishing.completes = false
            val overtime = "As horas extras são limitadas a 2 horas por dia para o empregado."
            uploadProcessed("jornada.txt", rule("overtime", "BR", overtime))
            publish("BR" to null).andExpect(status().isAccepted)
            val draftId = UUID.fromString(versionId(0))

            publisher.translateMissingRules(companyId, draftId)
            publisher.translateMissingRules(companyId, draftId)

            translations("en-US").andExpect(jsonPath("$[*].translation.text").value(contains("[en-US] $overtime")))
            translations("fr-FR").andExpect(jsonPath("$[*].translation.text").value(contains("[fr-FR] $overtime")))
            assertEquals(2, models.translated.count { it == overtime })
        }

        @Test
        fun `a translation that fails again at publish keeps the others and fails the step, so it is retried`() {
            publishing.completes = false
            val overtime = "As horas extras são limitadas a 2 horas por dia para o empregado."
            uploadProcessed("jornada.txt", rule("overtime", "BR", overtime))
            publish("BR" to null).andExpect(status().isAccepted)
            val draftId = UUID.fromString(versionId(0))
            models.translation = { text, language -> check(language != Language.FR_FR) { "throttled" }; "[${language.tag}] $text" }

            assertThrows<TranslationIncompleteException> { publisher.translateMissingRules(companyId, draftId) }

            translations("en-US").andExpect(jsonPath("$[*].translation.text").value(contains("[en-US] $overtime")))
            translations("fr-FR").andExpect(jsonPath("$[*].translation").isEmpty)
        }

        private fun translations(language: String) =
            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/rules").param("country", "BR").param("language", language).asAdmin())
                .andExpect(status().isOk)

        @Test
        fun `a scheduled country keeps the version rolling out until its date`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"), rule("vacation", "FR", "25 jours"))

            publish("FR" to nextWeek).andExpect(status().isAccepted)

            overview()
                .andExpect(jsonPath("$.rolloutPending").value(true))
                .andExpect(jsonPath("$.versions[0].status").value("ROLLING_OUT"))
                .andExpect(jsonPath("$.versions[0].countries[0].country").value("BR"))
                .andExpect(jsonPath("$.versions[0].countries[0].state").value("LIVE"))
                .andExpect(jsonPath("$.versions[0].countries[1].state").value("SCHEDULED"))
                .andExpect(jsonPath("$.versions[0].countries[1].activatesAt").value(nextWeek.toString()))
                .andExpect(jsonPath("$.versions[0].changeCounts[0].country").value("BR"))
                .andExpect(jsonPath("$.versions[0].changeCounts[0].added").value(0))
                .andExpect(jsonPath("$.versions[0].changeCounts[1].country").value("FR"))
                // The vacation rule and the HR contact set at publish.
                .andExpect(jsonPath("$.versions[0].changeCounts[1].added").value(2))
        }

        @Test
        fun `publishing is blocked until every file is processed`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            uploadIds("benefits.txt")

            publish("BR" to null)
                .andExpect(status().isConflict)
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FILES_NOT_PROCESSED"))
        }

        @Test
        fun `publishing without a draft is not found`() {
            publish("BR" to null).andExpect(status().isNotFound).andExpect(jsonPath("$.code").value("NOT_FOUND"))
        }

        @Test
        fun `activation dates in the past are a bad request`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))

            publish("BR" to Instant.parse("2020-01-01T00:00:00Z")).andExpect(status().isBadRequest)
        }

        @Test
        fun `an empty rollout is a bad request`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))

            mvc.perform(
                post("/api/admin/policy/draft/publish").asAdmin()
                    .contentType(MediaType.APPLICATION_JSON).content("""{"activations": []}"""),
            ).andExpect(status().isBadRequest)
        }

        @Test
        fun `restoring a previous version replaces the draft with a copy of it, published like any draft`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to null)
            uploadProcessed("handbook.txt", rule("vacation", "BR", "20 days"))
            publish("BR" to null)
            uploadIds("benefits.txt")
            val first = versionId(2)

            restore(first, replacing = versionId(0))
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.number").value(3))
                .andExpect(jsonPath("$.status").value("DRAFT"))
            val draft = versionId(0)

            overview()
                .andExpect(jsonPath("$.versions", hasSize<Any>(3)))
                .andExpect(jsonPath("$.versions[1].status").value("LIVE"))
            assertEquals(ruleIds(first), ruleIds(draft))
            assertEquals(emptySet(), ruleIndex.missing(ruleIds(draft).map(UUID::fromString)), "embeddings are reused")
            mvc.perform(get("/api/admin/policy/versions/$draft/changes").param("country", "BR").param("type", "CHANGED").asAdmin())
                .andExpect(jsonPath("$.items[0].before.text").value("20 days"))
                .andExpect(jsonPath("$.items[0].after.text").value("30 days"))

            publish("BR" to null).andExpect(status().isAccepted)

            overview()
                .andExpect(jsonPath("$.versions[0].number").value(3))
                .andExpect(jsonPath("$.versions[0].status").value("LIVE"))
                .andExpect(jsonPath("$.versions[1].status").value("PREVIOUS"))
        }

        @Test
        fun `restoring over a draft the Admin did not see is a conflict`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to null)
            uploadProcessed("handbook.txt", rule("vacation", "BR", "20 days"))
            publish("BR" to null)
            uploadIds("benefits.txt")

            restore(versionId(2))
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.code").value("DRAFT_CHANGED"))
            filesOf(0).andExpect(jsonPath("$[*].name", contains("handbook.txt", "benefits.txt")))
        }

        @Test
        fun `restoring the live version is a bad request`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to null)

            restore(versionId(0)).andExpect(status().isBadRequest)
        }

        @Test
        fun `restoring an unknown version is not found`() {
            restore(UUID.randomUUID().toString()).andExpect(status().isNotFound)
        }

        @Test
        fun `restoring the draft is a bad request`() {
            uploadIds("handbook.txt")

            restore(versionId(0)).andExpect(status().isBadRequest)
        }
    }

    @Nested
    inner class Processing {
        @Test
        fun `a processed file without rules has a rule count of 0 and does not stop publishing`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"), rule(hrContact, "BR", "Email hr@varanda.example"))
            uploadProcessed("menu.txt")

            filesOf(0)
                .andExpect(jsonPath("$[1].status").value("PROCESSED"))
                .andExpect(jsonPath("$[1].ruleCount").value(0))
            publish("BR" to null).andExpect(status().isAccepted)
        }

        @Test
        fun `workers report progress and failures on draft files`() {
            val (handbook, benefits) = uploadIds("handbook.txt", "benefits.txt").map(UUID::fromString)

            workers.reportProgress(handbook, 40)
            workers.fail(benefits, FailureReason.NO_TEXT)

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/files").asAdmin())
                .andExpect(jsonPath("$[0].status").value("PROCESSING"))
                .andExpect(jsonPath("$[0].progress").value(40))
                .andExpect(jsonPath("$[1].status").value("FAILED"))
                .andExpect(jsonPath("$[1].failureReason").value("NO_TEXT"))
                .andExpect(jsonPath("$[1].blockReason").doesNotExist())
            overview().andExpect(jsonPath("$.versions[0].progress").value(20))
        }

        @Test
        fun `a file whose rules are being indexed stays processing and its rules show once it is processed`() {
            val handbook = UUID.fromString(uploadIds("handbook.txt").single())
            val rules = { mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/rules").asAdmin()) }

            workers.storeToIndex(handbook, listOf(rule("vacation", "BR", "30 days")))

            filesOf(0).andExpect(jsonPath("$[0].status").value("PROCESSING")).andExpect(jsonPath("$[0].progress").value(99))
            rules().andExpect(jsonPath("$", hasSize<Any>(0)))
            publish("BR" to null).andExpect(status().isConflict).andExpect(jsonPath("$.code").value("FILES_NOT_PROCESSED"))

            workers.markIndexed(handbook)

            filesOf(0).andExpect(jsonPath("$[0].status").value("PROCESSED")).andExpect(jsonPath("$[0].progress").value(100))
            rules().andExpect(jsonPath("$[*].text").value(contains("30 days")))
        }

        @Test
        fun `workers are told when a file left the draft`() {
            val handbook = UUID.fromString(uploadIds("handbook.txt").single())
            mvc.perform(delete("/api/admin/policy/draft").asAdmin())

            assertThrows<NotFoundException> { workers.reportProgress(handbook, 10) }
            assertThrows<NotFoundException> { workers.reportProgress(UUID.randomUUID(), 10) }
        }

        @Test
        fun `a new draft keeps the published files and their rules`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to null)

            uploadIds("benefits.txt")

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/files").asAdmin())
                .andExpect(jsonPath("$[*].name").value(contains("handbook.txt", "benefits.txt")))
                .andExpect(jsonPath("$[0].ruleCount").value(1))
            mvc.perform(get("/api/admin/policy/versions/${versionId(1)}/files").asAdmin())
                .andExpect(jsonPath("$[*].name").value(contains("handbook.txt")))
        }
    }

    @Nested
    inner class FileSecurity {
        @Test
        fun `rejected files are not stored, the rest join the draft, and rejections are audited without content`() {
            val macros = TestDocuments.docx("Text", extraParts = mapOf("word/vbaProject.bin" to byteArrayOf(1)))
            mvc.perform(
                multipart("/api/admin/policy/draft/files")
                    .file(MockMultipartFile("files", "handbook.txt", null, "Vacation is 30 days.".toByteArray()))
                    .file(MockMultipartFile("files", "benefits.docx", null, macros))
                    .file(MockMultipartFile("files", "benefits-2026.docm", null, macros))
                    .file(MockMultipartFile("files", "handbook.pdf", null, "%PDF-1.7 << /Encrypt 1 0 R >>".toByteArray()))
                    .asAdmin(),
            )
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.accepted[*].name").value(contains("handbook.txt")))
                .andExpect(jsonPath("$.rejected[*].name").value(contains("benefits.docx", "benefits-2026.docm", "handbook.pdf")))
                .andExpect(jsonPath("$.rejected[*].reason").value(contains("MACROS", "MACROS", "PASSWORD_PROTECTED")))

            filesOf(0).andExpect(jsonPath("$[*].name").value(contains("handbook.txt")))
            val audit = findings.findByCompanyIdOrderByFoundAt(companyId)
            assertEquals(listOf("MACROS", "MACROS", "PASSWORD_PROTECTED"), audit.mapNotNull { it.reason }.sorted())
            assertTrue(audit.all { it.kind == "REJECTED" && it.fileId == null })
        }

        @Test
        fun `a rejected replacement keeps the draft file and says why`() {
            val (handbook) = uploadIds("handbook.txt")

            mvc.perform(
                multipart(HttpMethod.PUT, "/api/admin/policy/draft/files/$handbook")
                    .file(MockMultipartFile("file", "handbook.pdf", null, "not a pdf".toByteArray())).asAdmin(),
            )
                .andExpect(status().isUnsupportedMediaType)
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FILE_REJECTED"))
                .andExpect(jsonPath("$.reason").value("UNSUPPORTED_TYPE"))

            filesOf(0).andExpect(jsonPath("$[*].id").value(contains(handbook)))
        }

        @Test
        fun `a blocked file shows its finding and blocks publishing`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"), rule(hrContact, "BR", "Email hr@varanda.example"))
            val scan = UUID.fromString(uploadIds("scan.txt").single())
            workers.block(scan, BlockReason(BlockReason.Kind.HIDDEN_INSTRUCTIONS, 3))

            filesOf(0)
                .andExpect(jsonPath("$[1].status").value("BLOCKED"))
                .andExpect(jsonPath("$[1].blockReason").value("HIDDEN_INSTRUCTIONS"))
                .andExpect(jsonPath("$[1].blockPage").value(3))
                .andExpect(jsonPath("$[1].failureReason").doesNotExist())
                .andExpect(jsonPath("$[1].ruleCount").doesNotExist())
            publish("BR" to null)
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.code").value("BLOCKED_FILES"))
        }

        @Test
        fun `the original of a file with malware cannot be downloaded`() {
            val fileId = UUID.fromString(uploadIds("handbook.txt").single())
            workers.block(fileId, BlockReason.MALWARE)

            filesOf(0)
                .andExpect(jsonPath("$[0].blockReason").value("MALWARE"))
                .andExpect(jsonPath("$[0].blockPage").doesNotExist())
            mvc.perform(get("/api/admin/policy/files/$fileId/download").asAdmin()).andExpect(status().isNotFound)
        }

        @Test
        fun `unsafe links are counted on the file`() {
            val fileId = UUID.fromString(uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days")))
            workers.recordUnsafeLinks(fileId, listOf("http://phish.example/login"))

            filesOf(0).andExpect(jsonPath("$[0].hiddenLinkCount").value(1))
        }
    }

    @Nested
    inner class Gap {
        private val contact = "Open a confidential request at help.varanda.example/hr."

        @Test
        fun `a draft without an HR contact has a gap once every file is processed`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            uploadIds("benefits.txt")
            overview().andExpect(jsonPath("$.versions[0].coverageGap").doesNotExist())

            workers.fail(UUID.fromString(JsonPath.read<List<String>>(filesOf(0).andReturn().response.contentAsString, "$[*].id")[1]), FailureReason.UNREADABLE)

            overview()
                .andExpect(jsonPath("$.versions[0].coverageGap.missingCountries").value(contains("BR")))
                .andExpect(jsonPath("$.versions[0].coverageGap.previousContact").doesNotExist())
        }

        @Test
        fun `publishing with a gap needs a fix`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))

            publish("BR" to null, gapFix = null).andExpect(status().isConflict).andExpect(jsonPath("$.code").value("GAP_FIX_REQUIRED"))
            publish("BR" to null, gapFix = """{"type": "SET_HERE", "contact": " "}""")
                .andExpect(status().isBadRequest)
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
            publish("BR" to null, gapFix = """{"type": "KEEP_PREVIOUS"}""")
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.code").value("NO_PREVIOUS_CONTACT"))
        }

        @Test
        fun `setting the contact here publishes it as an Admin rule without a source`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))

            publish("BR" to null, gapFix = """{"type": "SET_HERE", "contact": "#people-care"}""").andExpect(status().isAccepted)

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/rules").param("country", "BR").param("topic", "CONDUCT").asAdmin())
                .andExpect(jsonPath("$[0].text").value("#people-care"))
                .andExpect(jsonPath("$[0].origin").value("ADMIN"))
                .andExpect(jsonPath("$[0].source").doesNotExist())
        }

        @Test
        fun `a rule kept at publish keeps its translations, without a model call`() {
            val ptContact = "Os casos sensíveis vão para o canal #people-care com o time de RH."
            val handbook = uploadIds("handbook.txt").single()
            workers.complete(
                UUID.fromString(handbook),
                listOf(rule("vacation", "BR", "30 days"), rule(hrContact, "BR", ptContact, "§1")),
                listOf(
                    mapOf(Language.PT_BR to "30 dias", Language.FR_FR to "30 jours"),
                    mapOf(Language.EN_US to "Sensitive cases go to #people-care.", Language.FR_FR to "Les cas sensibles vont à #people-care."),
                ),
            )
            publish("BR" to null).andExpect(status().isAccepted)
            // Translated while processed, so the publish has nothing left to translate.
            workers.complete(
                UUID.fromString(uploadIds("handbook.txt").single()),
                listOf(rule("vacation", "BR", "35 days")),
                listOf(mapOf(Language.PT_BR to "35 dias", Language.FR_FR to "35 jours")),
            )

            publish("BR" to null, gapFix = """{"type": "KEEP_PREVIOUS"}""").andExpect(status().isAccepted)

            fun kept(language: String) = mvc.perform(
                get("/api/admin/policy/versions/${versionId(0)}/rules").param("country", "BR").param("topic", "CONDUCT")
                    .param("language", language).asAdmin(),
            )
            kept("en-US")
                .andExpect(jsonPath("$[0].origin").value("PREVIOUS_VERSION"))
                .andExpect(jsonPath("$[0].text").value(ptContact))
                .andExpect(jsonPath("$[0].translation.text").value("Sensitive cases go to #people-care."))
            kept("fr-FR").andExpect(jsonPath("$[0].translation.text").value("Les cas sensibles vont à #people-care."))
            assertTrue(models.translated.isEmpty())
        }

        @Test
        fun `keeping the previous version shows the rule as kept in changes vs live`() {
            val contacts = uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"), rule(hrContact, "BR", contact, "§1"))
            publish("BR" to null).andExpect(status().isAccepted)
            uploadProcessed("handbook.txt", rule("vacation", "BR", "35 days"))
            overview().andExpect(jsonPath("$.versions[0].coverageGap.previousContact").value(contact))

            publish("BR" to nextWeek, gapFix = """{"type": "KEEP_PREVIOUS"}""").andExpect(status().isAccepted)

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/changes").param("country", "BR").asAdmin())
                .andExpect(jsonPath("$.counts.changed").value(1))
                .andExpect(jsonPath("$.counts.added").value(0))
                .andExpect(jsonPath("$.items[?(@.type == 'KEPT')].after.text").value(contains(contact)))
                .andExpect(jsonPath("$.items[?(@.type == 'KEPT')].after.origin").value(contains("PREVIOUS_VERSION")))
                .andExpect(jsonPath("$.items[?(@.type == 'KEPT')].after.source.fileId").value(contains(contacts)))
                .andExpect(jsonPath("$.items[?(@.type == 'KEPT')].after.source.fileName").value(contains("handbook.txt")))
        }
    }

    private companion object {
        const val SET_HERE = """{"type": "SET_HERE", "contact": "#people-care"}"""

        /** The topic extraction gives each subject used here; any other subject comes with an invented topic. */
        val TOPICS = mapOf(
            "vacation" to RuleTopic.TIME_OFF,
            "time off approval" to RuleTopic.TIME_OFF,
            "leave" to RuleTopic.SICK_LEAVE,
            "overtime" to RuleTopic.SCHEDULING,
            "remote work" to RuleTopic.SCHEDULING,
            CoverageGap.HR_CONTACT_SUBJECT to RuleTopic.CONDUCT,
        )
    }
}
