package ai.voxa.compass.controller

import ai.voxa.compass.IntegrationTest
import ai.voxa.compass.service.ExtractedRule
import ai.voxa.compass.service.NotFoundException
import ai.voxa.compass.service.PolicyProcessingService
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

    private val nextWeek = Instant.now().plus(7, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)

    private fun file(name: String, content: String = "content of $name", part: String = "files") =
        MockMultipartFile(part, name, MediaType.TEXT_PLAIN_VALUE, content.toByteArray())

    private fun upload(vararg names: String): ResultActions =
        mvc.perform(multipart("/api/admin/policy/draft/files").apply { names.forEach { file(file(it)) } }.asAdmin())

    private fun uploadIds(vararg names: String): List<String> =
        JsonPath.read(upload(*names).andExpect(status().isCreated).andReturn().response.contentAsString, "$[*].id")

    private fun rule(topic: String, country: String, text: String, section: String? = null) =
        ExtractedRule(topic, country, null, text, section)

    private fun uploadProcessed(name: String, vararg rules: ExtractedRule): String =
        uploadIds(name).single().also { workers.complete(UUID.fromString(it), rules.toList()) }

    private fun overview() = mvc.perform(get("/api/admin/policy").asAdmin()).andExpect(status().isOk)

    private fun versionId(index: Int): String =
        JsonPath.read(overview().andReturn().response.contentAsString, "$.versions[$index].id")

    private fun rollout(vararg activations: Pair<String, Instant?>) = """
        {"activations": [${activations.joinToString { (country, at) -> if (at == null) """{"country":"$country"}""" else """{"country":"$country","activatesAt":"$at"}""" }}]}
    """

    private fun publish(vararg activations: Pair<String, Instant?>) = mvc.perform(
        post("/api/admin/policy/draft/publish").asAdmin()
            .contentType(MediaType.APPLICATION_JSON).content(rollout(*activations)),
    )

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
            upload("handbook.txt", "benefits.pdf")
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$", hasSize<Any>(2)))
                .andExpect(jsonPath("$[0].name").value("handbook.txt"))
                .andExpect(jsonPath("$[0].status").value("QUEUED"))
                .andExpect(jsonPath("$[0].progress").value(0))
                .andExpect(jsonPath("$[0].sizeBytes").value("content of handbook.txt".length))
                .andExpect(jsonPath("$[0].ruleCount").doesNotExist())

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
        fun `unsupported formats are rejected`() {
            upload("photo.png")
                .andExpect(status().isUnsupportedMediaType)
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        }

        @Test
        fun `uploads are blocked while a rollout is pending`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to nextWeek).andExpect(status().isNoContent)

            upload("benefits.txt")
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("A rollout is in progress"))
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
                .andExpect(jsonPath("$", hasSize<Any>(2)))
                .andExpect(jsonPath("$[?(@.name == 'vacation')].ruleCount").value(1))

            mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("country", "BR").param("topic", "vacation").asAdmin())
                .andExpect(jsonPath("$", hasSize<Any>(1)))
                .andExpect(jsonPath("$[0].text").value("20 days"))
                .andExpect(jsonPath("$[0].appliesTo.country").value("BR"))
                .andExpect(jsonPath("$[0].source.fileId").value(addendum))
                .andExpect(jsonPath("$[0].source.fileName").value("addendum.txt"))
                .andExpect(jsonPath("$[0].source.section").value("§1"))
                .andExpect(jsonPath("$[0].replaces.text").value("30 days"))
                .andExpect(jsonPath("$[0].replaces.fileName").value("handbook.txt"))

            mvc.perform(get("/api/admin/policy/versions/$draft/rules").param("country", "BR").param("fileId", handbook).asAdmin())
                .andExpect(jsonPath("$[*].topic").value(contains("parking")))

            mvc.perform(get("/api/admin/policy/versions/$draft/files").asAdmin())
                .andExpect(jsonPath("$[0].id").value(handbook))
                .andExpect(jsonPath("$[0].status").value("PROCESSED"))
                .andExpect(jsonPath("$[0].ruleCount").value(3))
                .andExpect(jsonPath("$[0].countries").value(contains("BR", "FR")))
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
            publish("BR" to null).andExpect(status().isNoContent)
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
                .andExpect(jsonPath("$.items[0].topic").value("vacation"))
                .andExpect(jsonPath("$.items[0].before.text").value("30 days"))
                .andExpect(jsonPath("$.items[0].after.text").value("20 days"))

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/changes").param("country", "BR").param("type", "REMOVED").asAdmin())
                .andExpect(jsonPath("$.items[0].before.text").value("free"))
                .andExpect(jsonPath("$.items[0].after").doesNotExist())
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

            publish("BR" to null).andExpect(status().isNoContent)

            overview()
                .andExpect(jsonPath("$.versions[0].status").value("LIVE"))
                .andExpect(jsonPath("$.versions[0].publishedBy").value("Helena Costa"))
                .andExpect(jsonPath("$.versions[0].publishedAt").exists())
                .andExpect(jsonPath("$.versions[0].changeCounts").doesNotExist())
                .andExpect(jsonPath("$.versions[0].progress").doesNotExist())
                .andExpect(jsonPath("$.versions[0].countries[*].state").value(contains("LIVE", "LIVE")))
        }

        @Test
        fun `a scheduled country keeps the version rolling out until its date`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"), rule("vacation", "FR", "25 jours"))

            publish("FR" to nextWeek).andExpect(status().isNoContent)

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
                .andExpect(jsonPath("$.versions[0].changeCounts[1].added").value(1))
        }

        @Test
        fun `publishing is blocked until every file is processed`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            uploadIds("benefits.txt")

            publish("BR" to null)
                .andExpect(status().isConflict)
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
        }

        @Test
        fun `publishing without a draft is not found`() {
            publish("BR" to null).andExpect(status().isNotFound)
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
        fun `restoring a previous version makes it live again`() {
            uploadProcessed("handbook.txt", rule("vacation", "BR", "30 days"))
            publish("BR" to null)
            uploadProcessed("handbook.txt", rule("vacation", "BR", "20 days"))
            publish("BR" to null)
            val first = versionId(1)

            mvc.perform(
                post("/api/admin/policy/versions/$first/restore").asAdmin()
                    .contentType(MediaType.APPLICATION_JSON).content(rollout("BR" to null)),
            ).andExpect(status().isNoContent)

            overview()
                .andExpect(jsonPath("$.versions[0].number").value(2))
                .andExpect(jsonPath("$.versions[0].status").value("PREVIOUS"))
                .andExpect(jsonPath("$.versions[1].status").value("LIVE"))
        }

        @Test
        fun `restoring an unknown version is not found`() {
            mvc.perform(
                post("/api/admin/policy/versions/${UUID.randomUUID()}/restore").asAdmin()
                    .contentType(MediaType.APPLICATION_JSON).content(rollout("BR" to null)),
            ).andExpect(status().isNotFound)
        }

        @Test
        fun `restoring the draft is a bad request`() {
            uploadIds("handbook.txt")

            mvc.perform(
                post("/api/admin/policy/versions/${versionId(0)}/restore").asAdmin()
                    .contentType(MediaType.APPLICATION_JSON).content(rollout("BR" to null)),
            ).andExpect(status().isBadRequest)
        }
    }

    @Nested
    inner class Processing {
        @Test
        fun `workers report progress and failures on draft files`() {
            val (handbook, benefits) = uploadIds("handbook.txt", "benefits.txt").map(UUID::fromString)

            workers.reportProgress(handbook, 40)
            workers.fail(benefits, "Unreadable file")

            mvc.perform(get("/api/admin/policy/versions/${versionId(0)}/files").asAdmin())
                .andExpect(jsonPath("$[0].status").value("PROCESSING"))
                .andExpect(jsonPath("$[0].progress").value(40))
                .andExpect(jsonPath("$[1].status").value("FAILED"))
                .andExpect(jsonPath("$[1].error").value("Unreadable file"))
            overview().andExpect(jsonPath("$.versions[0].progress").value(20))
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
}
