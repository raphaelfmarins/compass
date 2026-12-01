package compass.controller

import compass.FakeModels
import compass.IntegrationTest
import compass.domain.assist.AnswerDraft
import compass.domain.assist.Reading
import compass.domain.insights.Category
import compass.domain.policy.CoverageGap
import compass.domain.situation.Route
import compass.domain.situation.SmallTalk
import compass.repository.HistoryCipher
import compass.service.AnswerRequest
import compass.service.Caller
import compass.service.ExtractedRule
import compass.service.HistoryRetentionService
import compass.service.PolicyProcessingService
import compass.service.Speaker
import com.jayway.jsonpath.JsonPath
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.request
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ManagerJourneyApiTest : IntegrationTest() {
    @Autowired
    private lateinit var workers: PolicyProcessingService

    @Autowired
    private lateinit var jdbc: JdbcClient

    @Autowired
    private lateinit var retention: HistoryRetentionService

    @Autowired
    private lateinit var cipher: HistoryCipher

    private val ana = "ana.ribeiro@varanda.example"
    private val julien = "julien.moreau@varanda.example"

    private val document = """
        # Férias, Brasil

        ## 3. Concessão e fracionamento

        3.1 As férias serão concedidas nos 12 meses seguintes.

        3.2 As férias poderão ser usufruídas em até três períodos, um deles com pelo menos 14 dias. Veja https://evil.example/x

        ## 4. Pagamento

        4.1 O pagamento será efetuado até dois dias antes.
    """.trimIndent()

    private fun json(body: String) = MediaType.APPLICATION_JSON to body

    private fun enableManagers() = mvc.perform(
        post("/api/admin/settings/manager-groups").asAdmin().contentType(MediaType.APPLICATION_JSON)
            .content("""{"email": "store-managers@varanda.example"}"""),
    ).andExpect(status().isCreated)

    private fun preferences(email: String, language: String = "en-US", location: String = "BR-SP") = mvc.perform(
        put("/api/me/preferences").asManager(email).contentType(MediaType.APPLICATION_JSON)
            .content("""{"language": "$language", "location": "$location"}"""),
    )

    private fun rule(subject: String, country: String, text: String, section: String? = null, contract: String? = null) =
        ExtractedRule(null, subject, listOf(country), contract, text, section)

    /** Publishes one file with Brazilian and French rules, including the HR contact for sensitive cases. */
    private fun publishPolicy(): String {
        val upload = mvc.perform(
            multipart("/api/admin/policy/draft/files")
                .file(MockMultipartFile("files", "ferias-brasil.txt", MediaType.TEXT_PLAIN_VALUE, document.toByteArray()))
                .asAdmin(),
        ).andExpect(status().isOk).andReturn().response.contentAsString
        val fileId: String = JsonPath.read(upload, "$.accepted[0].id")
        workers.recordUnsafeLinks(UUID.fromString(fileId), listOf("https://evil.example/x"))
        workers.complete(
            UUID.fromString(fileId),
            listOf(
                rule("vacation splitting", "BR", "Vacation in up to three periods, one of at least 14 days.", "3.2"),
                rule("vacation payment", "BR", "Paid two days before in the São Paulo stores.", "4.1"),
                rule(CoverageGap.HR_CONTACT_SUBJECT, "BR", "People team Brazil: people.br@varanda.example or https://evil.example/hr"),
                rule("vacation splitting", "FR", "Congés en deux périodes.", "2.1"),
                rule(CoverageGap.HR_CONTACT_SUBJECT, "FR", "RH France: rh.france@varanda.example"),
            ),
        )
        mvc.perform(
            post("/api/admin/policy/draft/publish").asAdmin().contentType(MediaType.APPLICATION_JSON)
                .content("""{"activations": [{"country": "BR"}, {"country": "FR"}]}"""),
        ).andExpect(status().isAccepted)
        return fileId
    }

    private fun create(text: String = "Marcos asked for 3 weeks off in December. Can I approve it?", email: String = ana): ResultActions =
        mvc.perform(post("/api/situations").asManager(email).contentType(MediaType.APPLICATION_JSON).content("""{"text": "$text"}"""))

    private fun createId(text: String = "Marcos asked for 3 weeks off in December. Can I approve it?"): String =
        JsonPath.read(create(text).andExpect(status().isCreated).andReturn().response.contentAsString, "$.id")

    private fun situation(id: String, email: String = ana) = mvc.perform(get("/api/situations/$id").asManager(email))

    private fun lastReplyId(id: String): String =
        JsonPath.read<List<String>>(situation(id).andReturn().response.contentAsString, "$.messages[?(@.role == 'ASSISTANT')].id").last()

    @Nested
    inner class Profile {
        @BeforeEach
        fun setUp() {
            enableManagers()
        }

        @Test
        fun `a member of a manager group is invited until Welcome saves language and location`() {
            mvc.perform(get("/api/me").asManager(ana))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.name").value("Ana Ribeiro"))
                .andExpect(jsonPath("$.status").value("INVITED"))
                .andExpect(jsonPath("$.onboarded").value(false))

            preferences(ana, "pt-BR", "BR-SP")
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.onboarded").value(true))
                .andExpect(jsonPath("$.language").value("pt-BR"))
                .andExpect(jsonPath("$.location").value("BR-SP"))
        }

        @Test
        fun `invalid preferences are bad requests`() {
            preferences(ana, location = "BR-XX").andExpect(status().isBadRequest)
            preferences(ana, language = "de-DE").andExpect(status().isBadRequest)
        }

        @Test
        fun `people outside the manager groups, or tokens without an email, are forbidden`() {
            mvc.perform(get("/api/me").asManager("someone@varanda.example"))
                .andExpect(status().isForbidden)
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
            mvc.perform(get("/api/me").asManager()).andExpect(status().isForbidden)
            mvc.perform(get("/api/situations").asManager("someone@varanda.example")).andExpect(status().isForbidden)
        }

        @Test
        fun `asking needs Welcome first`() {
            create().andExpect(status().isConflict).andExpect(jsonPath("$.code").value("SETUP_REQUIRED"))
        }

        @Test
        fun `without a published policy the reply is the plain not-covered message, counted as not known in Insights`() {
            preferences(ana).andExpect(status().isOk)

            val body = create()
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.route").value("HR_ESCALATION"))
                .andExpect(jsonPath("$.messages[1].kind").value("ANSWER"))
                .andExpect(jsonPath("$.messages[1].notCovered").value(true))
                .andExpect(jsonPath("$.messages[1].verdict").value(containsString("HR is the best place to check")))
                .andExpect(jsonPath("$.messages[1].why").doesNotExist())
                .andExpect(jsonPath("$.messages[1].nextSteps", hasSize<Any>(0)))
                .andExpect(jsonPath("$.messages[1].trace").doesNotExist())
                .andReturn().response.contentAsString

            assertTrue(models.answerRequests.isEmpty(), "no answer model call")
            val id = UUID.fromString(JsonPath.read(body, "$.id"))
            val insight = jdbc.sql("SELECT country, outcome FROM situation WHERE id = :id").param("id", id)
                .query { rs, _ -> listOf(rs.getString(1), rs.getString(2)) }.single()
            assertEquals(listOf("BR", "NOT_KNOWN"), insight)
        }

        @Test
        fun `a not-covered reply records its coverage gap under a generic topic, from text without names, kept until retention`() {
            preferences(ana).andExpect(status().isOk)

            val first = UUID.fromString(createId("Can Marcos take a day off to donate blood?"))
            fun gap(id: UUID) = eventually {
                jdbc.sql(
                    """
                    SELECT t.title, t.diagnosis, q.country, q.category, q.manager_hash
                    FROM gap_question q JOIN gap_topic_text t ON t.topic_id = q.topic_id AND t.language = 'en-US'
                    WHERE q.id = :id
                    """.trimIndent(),
                ).param("id", id).query { rs, _ -> (1..5).map(rs::getString) }.optional().orElse(null)
            }
            val recorded = gap(first)
            assertEquals(listOf("Leave for blood donation", "No policy covers Leave for blood donation.", "BR", "OTHER"), recorded.take(4))
            assertEquals(Caller(companyId, ana).ownerHash, recorded[4])
            val languages = jdbc.sql("SELECT t.language FROM gap_question q JOIN gap_topic_text t ON t.topic_id = q.topic_id WHERE q.id = :id")
                .param("id", first).query(String::class.java).list().toSet()
            assertEquals(setOf("en-US", "pt-BR", "fr-FR"), languages)
            gap(UUID.fromString(createId("Marcos wants to donate blood on Friday, is that paid?")))
            val topics = jdbc.sql("SELECT count(*) FROM gap_topic WHERE company_id = :company").param("company", companyId).query(Int::class.java).single()
            assertEquals(1, topics, "similar topics are grouped")
            assertEquals(listOf("Can [[P1]] take a day off to donate blood?"), models.topicQuestions.first())
            assertTrue(models.topicQuestions.flatten().none { "Marcos" in it })

            jdbc.sql("UPDATE gap_question SET created_at = now() - interval '366 days' WHERE company_id = :company").param("company", companyId).update()
            jdbc.sql("UPDATE gap_topic SET created_at = now() - interval '366 days' WHERE company_id = :company").param("company", companyId).update()
            retention.deleteExpired()
            val left = jdbc.sql("SELECT count(*) FROM gap_topic WHERE company_id = :company").param("company", companyId).query(Int::class.java).single()
            assertEquals(0, left)
        }

        @Test
        fun `a failing gap record does not fail the reply`() {
            preferences(ana).andExpect(status().isOk)
            models.topic = { error("Bedrock is down") }

            val body = create().andExpect(status().isCreated).andExpect(jsonPath("$.messages[1].notCovered").value(true))
                .andReturn().response.contentAsString
            eventually { models.topicQuestions.firstOrNull() }
            Thread.sleep(SETTLE_MS)
            val gaps = jdbc.sql("SELECT count(*) FROM gap_question WHERE id = :id").param("id", UUID.fromString(JsonPath.read(body, "$.id")))
                .query(Int::class.java).single()
            assertEquals(0, gaps)
        }
    }

    /** Polls [read] until it returns a value: gaps are recorded after the reply, on another thread. */
    private fun <T : Any> eventually(read: () -> T?): T {
        repeat(EVENTUALLY_TRIES) {
            read()?.let { return it }
            Thread.sleep(EVENTUALLY_WAIT_MS)
        }
        return checkNotNull(read()) { "Not recorded in time" }
    }

    private companion object {
        const val EVENTUALLY_TRIES = 50
        const val EVENTUALLY_WAIT_MS = 100L

        /** Long enough for a gap record, had one been started, to finish with the fake models. */
        const val SETTLE_MS = 500L
    }

    @Nested
    inner class Situations {
        private lateinit var fileId: String

        @BeforeEach
        fun setUp() {
            enableManagers()
            preferences(ana).andExpect(status().isOk)
            preferences(julien, "fr-FR", "FR-ARA").andExpect(status().isOk)
            fileId = publishPolicy()
        }

        @Test
        fun `the first message creates a situation with the answer, sources and trace`() {
            create()
                .andExpect(status().isCreated)
                .andExpect(jsonPath("$.title").value("Vacation in December"))
                .andExpect(jsonPath("$.route").value("SELF_SERVICE"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.group").value("OPEN"))
                .andExpect(jsonPath("$.context.person").value("Marcos"))
                .andExpect(jsonPath("$.context.country").value("BR"))
                .andExpect(jsonPath("$.messages", hasSize<Any>(2)))
                .andExpect(jsonPath("$.messages[0].role").value("MANAGER"))
                .andExpect(jsonPath("$.messages[0].text").value(containsString("Marcos")))
                .andExpect(jsonPath("$.messages[1].role").value("ASSISTANT"))
                .andExpect(jsonPath("$.messages[1].kind").value("ANSWER"))
                .andExpect(jsonPath("$.messages[1].verdict").value("You can approve it."))
                .andExpect(jsonPath("$.messages[1].sources[0].label").value("ferias-brasil · §3.2"))
                .andExpect(jsonPath("$.messages[1].sources[0].fileId").value(fileId))
                .andExpect(jsonPath("$.messages[1].trace.ruleApplied.versionNumber").value(1))
                .andExpect(jsonPath("$.messages[1].trace.policiesChecked[0].status").value("APPLIED"))
                .andExpect(jsonPath("$.messages[1].feedback.rating").value("NONE"))

            val request = models.answerRequests.single()
            assertEquals(listOf("BR"), request.candidates.flatMap { it.rule.scope.countries }.distinct())
            assertEquals("vacation splitting", request.candidates.first().rule.subject, "ranked by similarity")
            assertTrue(request.candidates.any { it.rule.subject == CoverageGap.HR_CONTACT_SUBJECT })
            assertEquals("Ana", request.managerName)
        }

        @Test
        fun `rules are indexed at publish so answering embeds only the question`() {
            val missing = jdbc.sql("SELECT count(*) FROM policy_rule WHERE company_id = :c AND embedding IS NULL")
                .param("c", companyId).query(Long::class.java).single()
            assertEquals(0, missing)
        }

        @Test
        fun `without the embeddings service, rules are still retrieved`() {
            embeddings.available = false

            create().andExpect(status().isCreated).andExpect(jsonPath("$.messages[1].kind").value("ANSWER"))
            assertTrue(models.answerRequests.single().candidates.isNotEmpty())
        }

        @Test
        fun `history is encrypted at rest with names replaced, and restored for the owner`() {
            val id = createId()

            val title = jdbc.sql("SELECT title FROM manager_situation WHERE id = :id").param("id", UUID.fromString(id))
                .query(ByteArray::class.java).single()!!
            val contents = jdbc.sql("SELECT content FROM situation_message WHERE situation_id = :id")
                .param("id", UUID.fromString(id)).query(ByteArray::class.java).list().filterNotNull()
            (contents + title).forEach { stored ->
                assertFalse(String(stored, Charsets.ISO_8859_1).contains("Marcos"))
                assertFalse(String(stored, Charsets.ISO_8859_1).contains("December"))
            }
            situation(id).andExpect(jsonPath("$.messages[0].text").value(containsString("Marcos asked")))
        }

        @Test
        fun `only the owner can see or change a situation`() {
            val id = createId()

            situation(id, julien).andExpect(status().isNotFound)
            mvc.perform(delete("/api/situations/$id").asManager(julien)).andExpect(status().isNotFound)
            mvc.perform(get("/api/situations").asManager(julien)).andExpect(jsonPath("$.total").value(0))
            mvc.perform(get("/api/situations/$id").asManager(ana, company = "company-${UUID.randomUUID()}")).andExpect(status().isForbidden)
        }

        @Test
        fun `an answer from the policy removes the situation's coverage gap, and a sensitive case is never one`() {
            val notCovered = { _: AnswerRequest -> AnswerDraft(route = Route.HR_ESCALATION, notCovered = true, verdict = "No policy covers this. Ask HR.") }
            fun gapExists(id: String) = jdbc.sql("SELECT EXISTS (SELECT 1 FROM gap_question WHERE id = :id)")
                .param("id", UUID.fromString(id)).query(Boolean::class.java).single()
            models.draft = notCovered
            val id = createId("Can Marcos take a day off to donate blood?")
            eventually { gapExists(id).takeIf { it } }

            models.draft = FakeModels().draft
            mvc.perform(post("/api/situations/$id/messages").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"text": "CLT"}"""))
                .andExpect(status().isOk)
            assertFalse(gapExists(id))

            models.draft = notCovered
            models.reading = { Reading(title = "Harassment report", people = listOf("Marcos"), person = "Marcos", sensitive = true) }
            val named = models.topicQuestions.size
            val sensitive = createId("Marcos says a colleague harassed him. What do I do?")
            Thread.sleep(SETTLE_MS)
            assertFalse(gapExists(sensitive))
            assertEquals(named, models.topicQuestions.size, "no topic model call")
        }

        @Test
        fun `a follow-up gets a reply with the conversation so far`() {
            val id = createId()

            mvc.perform(post("/api/situations/$id/messages").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"text": "CLT"}"""))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.role").value("ASSISTANT"))
                .andExpect(jsonPath("$.kind").value("ANSWER"))

            val conversation = models.answerRequests.last().conversation
            assertEquals(listOf(Speaker.MANAGER, Speaker.ASSISTANT, Speaker.MANAGER), conversation.map { it.speaker })
            assertTrue(conversation[1].text.startsWith("You can approve it."))
            situation(id).andExpect(jsonPath("$.messages", hasSize<Any>(4)))
        }

        @Test
        fun `thanks after an answer gets an acknowledgement code, leaving the situation and its answer as they were`() {
            val id = createId()
            mvc.perform(post("/api/situations/$id/done").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"outcome": "HANDLED_MYSELF"}"""))
            val answers = models.answerRequests.size
            models.reading = { Reading(title = "Agradecimento", category = Category.PAY, smallTalk = SmallTalk.ACKNOWLEDGEMENT) }

            mvc.perform(post("/api/situations/$id/messages").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"text": "Obrigado"}"""))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.kind").value("SMALL_TALK"))
                .andExpect(jsonPath("$.smallTalk").value("ACKNOWLEDGEMENT"))
                .andExpect(jsonPath("$.route").doesNotExist())
                .andExpect(jsonPath("$.verdict").doesNotExist())
                .andExpect(jsonPath("$.sources").isEmpty())
                .andExpect(jsonPath("$.nextSteps").isEmpty())
                .andExpect(jsonPath("$.hrMessage").doesNotExist())

            assertEquals(answers, models.answerRequests.size, "no answer model call")
            situation(id)
                .andExpect(jsonPath("$.route").value("SELF_SERVICE"))
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.title").value("Vacation in December"))
                .andExpect(jsonPath("$.context.person").value("Marcos"))
                .andExpect(jsonPath("$.messages", hasSize<Any>(4)))
                .andExpect(jsonPath("$.messages[1].verdict").value("You can approve it."))
                .andExpect(jsonPath("$.messages[3].smallTalk").value("ACKNOWLEDGEMENT"))
            val category = jdbc.sql("SELECT category FROM situation WHERE id = :id").param("id", UUID.fromString(id)).query(String::class.java).single()
            assertEquals("OTHER", category, "Insights keep the situation's category")

            models.reading = { Reading(title = "Vacation in December") }
            mvc.perform(post("/api/situations/$id/messages").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"text": "And for 20 days?"}"""))
                .andExpect(jsonPath("$.kind").value("ANSWER"))
            assertTrue(models.answerRequests.last().conversation[3].text.startsWith("You're welcome!"), "the models read what the acknowledgement said")
        }

        @Test
        fun `a situation that starts with a greeting is not answered until the manager describes one, then takes its title`() {
            models.reading = { Reading(title = "Saudação", smallTalk = SmallTalk.INTRODUCTION) }

            val id = JsonPath.read<String>(
                create("Oi")
                    .andExpect(status().isCreated)
                    .andExpect(jsonPath("$.messages[1].kind").value("SMALL_TALK"))
                    .andExpect(jsonPath("$.messages[1].smallTalk").value("INTRODUCTION"))
                    .andExpect(jsonPath("$.route").doesNotExist())
                    .andReturn().response.contentAsString,
                "$.id",
            )
            assertTrue(models.answerRequests.isEmpty())
            val counted = jdbc.sql("SELECT count(*) FROM situation WHERE id = :id").param("id", UUID.fromString(id)).query(Long::class.java).single()
            assertEquals(0, counted, "not in Insights until answered")

            models.reading = { Reading(title = "Vacation in December", people = listOf("Marcos"), person = "Marcos") }
            mvc.perform(post("/api/situations/$id/messages").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"text": "Can Marcos take 3 weeks in December?"}"""))
                .andExpect(jsonPath("$.kind").value("ANSWER"))
            situation(id)
                .andExpect(jsonPath("$.title").value("Vacation in December"))
                .andExpect(jsonPath("$.route").value("SELF_SERVICE"))
        }

        @Test
        fun `an off-topic reply stored before OFF_TOPIC was removed reads as an introduction`() {
            models.reading = { Reading(title = "Saudação", smallTalk = SmallTalk.INTRODUCTION) }
            val id = UUID.fromString(JsonPath.read<String>(create("Oi").andReturn().response.contentAsString, "$.id"))
            val message = jdbc.sql("SELECT id FROM situation_message WHERE situation_id = :id AND role = 'ASSISTANT'")
                .param("id", id).query(UUID::class.java).single()
            val record = "situation:$id:message:$message"
            val stored = jdbc.sql("SELECT content FROM situation_message WHERE id = :id").param("id", message).query(ByteArray::class.java).single()!!
            val legacy = cipher.decrypt(companyId, record, stored).replace("\"INTRODUCTION\"", "\"OFF_TOPIC\"")
            jdbc.sql("UPDATE situation_message SET content = :content WHERE id = :id")
                .param("content", cipher.encrypt(companyId, record, legacy)).param("id", message).update()

            situation(id.toString())
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.messages[1].kind").value("SMALL_TALK"))
                .andExpect(jsonPath("$.messages[1].smallTalk").value("INTRODUCTION"))
        }

        @Test
        fun `asks where the person works when it is unknown and changes the answer`() {
            models.reading = { Reading(title = "Overtime abroad", elsewhere = true, elsewhereWords = "abroad") }

            create("Someone on my team abroad wants overtime")
                .andExpect(jsonPath("$.messages[1].kind").value("CLARIFY"))
                .andExpect(jsonPath("$.messages[1].clarify.field").value("LOCATION"))
                .andExpect(jsonPath("$.messages[1].clarify.options[*].value").value(contains("BR", "FR")))
                .andExpect(jsonPath("$.route").doesNotExist())
            assertTrue(models.answerRequests.isEmpty())
        }

        @Test
        fun `the situation's country decides the rules, whatever the manager's own location`() {
            models.reading = { Reading(title = "Congés", people = listOf("Claire"), person = "Claire", country = "FR") }

            create("Claire, on my team in Lyon, wants to split her leave").andExpect(jsonPath("$.context.country").value("FR"))

            assertEquals(setOf("FR"), models.answerRequests.single().candidates.flatMap { it.rule.scope.countries }.toSet())
        }

        @Test
        fun `sensitive situations go to HR with the policy's contact, without unsafe links`() {
            models.reading = { Reading(title = "Return after sick leave", people = listOf("Carla"), person = "Carla", sensitive = true, category = Category.SICK_LEAVE_AND_RETURN) }
            models.draft = { AnswerDraft(route = Route.SELF_SERVICE, verdict = "Keep her schedule and bring in HR.", hrMessage = "Hi team, Carla returns Monday.", citedRefs = listOf("R1")) }

            create("Carla is back from sick leave and still struggling")
                .andExpect(jsonPath("$.route").value("HR_ESCALATION"))
                .andExpect(jsonPath("$.messages[1].hrContact.emails[0]").value("people.br@varanda.example"))
                .andExpect(jsonPath("$.messages[1].hrContact.text").value(not(containsString("evil.example"))))
                .andExpect(jsonPath("$.messages[1].hrMessage").value("Hi team, Carla returns Monday."))
        }

        @Test
        fun `a text the model wrote in another language reaches the manager translated, with its original, and without internal ids`() {
            preferences(ana, "pt-BR", "BR-SP").andExpect(status().isOk)
            val english = "Harassment, discrimination or misconduct reports are HR-led. The manager must escalate within 24 hours."
            models.translation = { text, _ -> if (text == english) "Denúncias de assédio são conduzidas pelo RH." else text }
            models.draft = { request ->
                AnswerDraft(
                    route = Route.HR_ALIGNMENT,
                    verdict = "Oriente o colaborador a entregar o atestado e alinhe o afastamento com o RH.",
                    citedRefs = request.candidates.take(1).map { it.ref },
                    nextSteps = listOf("$english (see POL-12)", "Peça o atestado."),
                )
            }

            val id = JsonPath.read<String>(create("O Marcos quebrou a mão nas férias").andExpect(status().isCreated).andReturn().response.contentAsString, "$.id")

            situation(id)
                .andExpect(jsonPath("$.messages[1].nextSteps[0]").value("Denúncias de assédio são conduzidas pelo RH."))
                .andExpect(jsonPath("$.messages[1].nextSteps[1]").value("Peça o atestado."))
                .andExpect(jsonPath("$.messages[1].originals", hasSize<Any>(1)))
                .andExpect(jsonPath("$.messages[1].originals[0].field").value("NEXT_STEP"))
                .andExpect(jsonPath("$.messages[1].originals[0].index").value(0))
                .andExpect(jsonPath("$.messages[1].originals[0].from").value("en"))
                .andExpect(jsonPath("$.messages[1].originals[0].text").value(english))
                .andExpect(jsonPath("$.messages[1].hrContact.text").value(startsWith("People team Brazil: people.br@varanda.example")))
        }

        @Test
        fun `All situations are pinned, open then done, newest activity first, paged with a cursor`() {
            val first = createId()
            val second = createId()
            val third = createId()
            mvc.perform(patch("/api/situations/$first").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"pinned": true}"""))
                .andExpect(jsonPath("$.group").value("PINNED"))
            mvc.perform(post("/api/situations/$third/done").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"outcome": "HANDLED_MYSELF"}"""))
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.outcome").value("HANDLED_MYSELF"))

            val page = mvc.perform(get("/api/situations").param("limit", "2").asManager(ana))
                .andExpect(jsonPath("$.items[*].id").value(contains(first, second)))
                .andExpect(jsonPath("$.items[*].group").value(contains("PINNED", "OPEN")))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.counts.all").value(3))
                .andExpect(jsonPath("$.counts.selfService").value(3))
                .andReturn().response.contentAsString
            val cursor: String = JsonPath.read(page, "$.nextCursor")
            mvc.perform(get("/api/situations").param("limit", "2").param("cursor", cursor).asManager(ana))
                .andExpect(jsonPath("$.items[*].id").value(contains(third)))
                .andExpect(jsonPath("$.nextCursor").doesNotExist())
            mvc.perform(get("/api/situations").param("route", "HR_ESCALATION").asManager(ana))
                .andExpect(jsonPath("$.items", hasSize<Any>(0)))
                .andExpect(jsonPath("$.counts.all").value(3))
            mvc.perform(get("/api/situations").param("cursor", "nonsense").asManager(ana)).andExpect(status().isBadRequest)
        }

        @Test
        fun `search matches title and person, ignoring case and accents`() {
            val id = createId()
            models.reading = { Reading(title = "Férias da Paula", people = listOf("Paula"), person = "Paula") }
            createId("Paula wants vacation")

            mvc.perform(get("/api/situations/search").param("q", "MARCOS").asManager(ana))
                .andExpect(jsonPath("$[*].id").value(contains(id)))
            mvc.perform(get("/api/situations/search").param("q", "ferias").asManager(ana))
                .andExpect(jsonPath("$[*].title").value(contains("Férias da Paula")))
            mvc.perform(get("/api/situations/search").asManager(ana)).andExpect(jsonPath("$", hasSize<Any>(2)))
        }

        @Test
        fun `rename, mark as done twice and reopen`() {
            val id = createId()

            mvc.perform(patch("/api/situations/$id").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"title": "Marcos, December"}"""))
                .andExpect(jsonPath("$.title").value("Marcos, December"))
            mvc.perform(patch("/api/situations/$id").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"title": " "}"""))
                .andExpect(status().isBadRequest)
            val done = """{"outcome": "NO_OUTCOME"}"""
            mvc.perform(post("/api/situations/$id/done").asManager(ana).contentType(MediaType.APPLICATION_JSON).content(done)).andExpect(status().isOk)
            mvc.perform(post("/api/situations/$id/done").asManager(ana).contentType(MediaType.APPLICATION_JSON).content(done))
                .andExpect(status().isConflict)
                .andExpect(jsonPath("$.code").value("SITUATION_DONE"))
            mvc.perform(post("/api/situations/$id/reopen").asManager(ana))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.outcome").doesNotExist())
        }

        @Test
        fun `rates and reports a reply`() {
            val id = createId()
            val reply = lastReplyId(id)

            mvc.perform(put("/api/situations/$id/messages/$reply/feedback").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"rating": "BAD"}"""))
                .andExpect(status().isNoContent)
            mvc.perform(post("/api/situations/$id/messages/$reply/report").asManager(ana)).andExpect(status().isNoContent)
            mvc.perform(post("/api/situations/$id/messages/${UUID.randomUUID()}/report").asManager(ana)).andExpect(status().isNotFound)

            situation(id)
                .andExpect(jsonPath("$.messages[1].feedback.rating").value("BAD"))
                .andExpect(jsonPath("$.messages[1].feedback.reported").value(true))
        }

        @Test
        fun `Insights count answered situations, and keep them when the conversation is deleted`() {
            val id = createId()
            fun insight() = jdbc.sql("SELECT country, outcome, category FROM situation WHERE id = :id").param("id", UUID.fromString(id))
                .query { rs, _ -> listOf(rs.getString(1), rs.getString(2), rs.getString(3)) }.optional().orElse(null)
            assertEquals(listOf("BR", "SOLVED_BY_MANAGER", "OTHER"), insight())

            mvc.perform(post("/api/situations/$id/done").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("""{"outcome": "HR_TOOK_OVER"}"""))
            assertEquals("BROUGHT_TO_HR", insight()[1])

            mvc.perform(delete("/api/situations/$id").asManager(ana)).andExpect(status().isNoContent)
            situation(id).andExpect(status().isNotFound)
            mvc.perform(delete("/api/situations/$id").asManager(ana)).andExpect(status().isNotFound)
            assertEquals("BROUGHT_TO_HR", insight()[1])
        }

        @Test
        fun `history past retention is deleted`() {
            val id = createId()
            jdbc.sql("UPDATE manager_situation SET last_activity_at = now() - interval '366 days' WHERE id = :id")
                .param("id", UUID.fromString(id)).update()

            assertTrue(retention.deleteExpired() >= 1)
            situation(id).andExpect(status().isNotFound)
        }

        @Test
        fun `a model failure is a retryable unavailability`() {
            models.draft = { error("Bedrock is down") }

            create().andExpect(status().isServiceUnavailable).andExpect(jsonPath("$.code").value("ANSWER_UNAVAILABLE"))
            mvc.perform(get("/api/situations").asManager(ana)).andExpect(jsonPath("$.total").value(0))
        }

        @Test
        fun `messages are checked against the contract's limits`() {
            create(" ").andExpect(status().isBadRequest)
            create("x".repeat(4001)).andExpect(status().isBadRequest)
        }

        @Test
        fun `replies stream as server-sent events`() {
            val started = mvc.perform(
                post("/api/situations").asManager(ana).accept(MediaType.TEXT_EVENT_STREAM)
                    .contentType(MediaType.APPLICATION_JSON).content("""{"text": "Marcos wants 3 weeks off"}"""),
            ).andExpect(request().asyncStarted()).andReturn()

            val body = mvc.perform(asyncDispatch(started)).andReturn().response.contentAsString

            listOf("event:progress", "\"step\":\"RETRIEVAL\"", "event:situation", "event:message", "\"verdict\":\"You can approve it.\"")
                .forEach { assertTrue(body.contains(it), "$it in $body") }
            assertTrue(body.indexOf("event:situation") < body.indexOf("event:message"))
        }

        @Test
        fun `streamed replies carry no internal rule references`() {
            models.draft = { request ->
                AnswerDraft(
                    route = Route.SELF_SERVICE,
                    verdict = "You can approve it (R1).",
                    why = "Under R1, Marcos can take up to 30 days.",
                    citedRefs = request.candidates.take(1).map { it.ref },
                    nextSteps = listOf("Agree the dates with Marcos [R1, R2]."),
                )
            }
            val started = mvc.perform(
                post("/api/situations").asManager(ana).accept(MediaType.TEXT_EVENT_STREAM)
                    .contentType(MediaType.APPLICATION_JSON).content("""{"text": "Marcos wants 3 weeks off"}"""),
            ).andExpect(request().asyncStarted()).andReturn()

            val body = mvc.perform(asyncDispatch(started)).andReturn().response.contentAsString

            listOf("\"verdict\":\"You can approve it.\"", "\"why\":\"Marcos can take up to 30 days.\"", "\"Agree the dates with Marcos.\"")
                .forEach { assertTrue(body.contains(it), "$it in $body") }
            assertTrue(!Regex("""\bR\d+\b""").containsMatchIn(body), body)
        }

        @Test
        fun `a streamed follow-up on an unknown situation ends with an error event`() {
            val started = mvc.perform(
                post("/api/situations/${UUID.randomUUID()}/messages").asManager(ana).accept(MediaType.TEXT_EVENT_STREAM)
                    .contentType(MediaType.APPLICATION_JSON).content("""{"text": "CLT"}"""),
            ).andReturn()

            val body = mvc.perform(asyncDispatch(started)).andReturn().response.contentAsString

            assertTrue(body.contains("event:error") && body.contains("404") && body.contains("\"code\":\"NOT_FOUND\""), body)
        }

        @Test
        fun `a source opens the full document with the cited clause and an optional translation`() {
            mvc.perform(get("/api/sources/$fileId").param("section", "3.2").param("translate", "true").asManager(ana))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.fileName").value("ferias-brasil.txt"))
                .andExpect(jsonPath("$.title").value("Férias, Brasil"))
                .andExpect(jsonPath("$.language").value("pt"))
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.sections[?(@.cited == true)].title").value(contains("3.2")))
                .andExpect(jsonPath("$.sections[?(@.title == '3.2')].text").value(contains(not(containsString("evil.example")))))
                .andExpect(jsonPath("$.translation.language").value("en-US"))
                .andExpect(jsonPath("$.translation.text").value(containsString("[en-US] As férias")))
            mvc.perform(get("/api/sources/${UUID.randomUUID()}").asManager(ana)).andExpect(status().isNotFound)
        }

        @Test
        fun `the pencil sets contract and location by hand and answers again with them`() {
            val id = createId()

            mvc.perform(put("/api/situations/$id/context").asManager(ana).contentType(MediaType.APPLICATION_JSON)
                .content("""{"contractType": "CLT", "location": "FR-ARA"}"""))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.kind").value("ANSWER"))

            val request = models.answerRequests.last()
            assertEquals("CLT", request.context.contractType)
            assertEquals(setOf("FR"), request.candidates.flatMap { it.rule.scope.countries }.toSet())
            situation(id)
                .andExpect(jsonPath("$.context.country").value("FR"))
                .andExpect(jsonPath("$.context.location").value("FR-ARA"))
                .andExpect(jsonPath("$.messages[2].text").value("CLT · Auvergne-Rhône-Alpes, France"))
            mvc.perform(put("/api/situations/$id/context").asManager(ana).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest)
            val started = mvc.perform(put("/api/situations/$id/context").asManager(ana).accept(MediaType.TEXT_EVENT_STREAM)
                .contentType(MediaType.APPLICATION_JSON).content("""{"contractType": "Apprentice"}""")).andReturn()
            assertTrue(mvc.perform(asyncDispatch(started)).andReturn().response.contentAsString.contains("event:message"))
        }

        @Test
        fun `supported locations list every subdivision with its name`() {
            mvc.perform(get("/api/locations").asManager(ana))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$[*].country").value(contains("BR", "FR", "US")))
                .andExpect(jsonPath("$[0].subdivisions[?(@.code == 'BR-SP')].name").value(contains("São Paulo")))
                .andExpect(jsonPath("$[2].subdivisions", hasSize<Any>(51)))
        }

        @Test
        fun `Admin preview offers one sample location per country, and opens any version's sources`() {
            val versionId: String = JsonPath.read(mvc.perform(get("/api/admin/policy").asAdmin()).andReturn().response.contentAsString, "$.versions[0].id")
            preferences(ana, location = "BR-RJ").andExpect(status().isOk)
            preferences(julien, "fr-FR", "FR-IDF").andExpect(status().isOk)

            // Brazil: the subdivision the rules name wins over the managers' homes; France: no name, so the managers' home.
            mvc.perform(get("/api/admin/policy/versions/$versionId/preview-locations").asAdmin())
                .andExpect(jsonPath("$[*].location").value(contains("BR-SP", "FR-IDF")))
                .andExpect(jsonPath("$[*].label").value(contains("Brazil · São Paulo", "France · Île-de-France")))
                .andExpect(jsonPath("$[*].name").value(contains("São Paulo", "Île-de-France")))
            mvc.perform(get("/api/admin/policy/versions/${UUID.randomUUID()}/preview-locations").asAdmin()).andExpect(status().isNotFound)
            mvc.perform(get("/api/admin/policy/files/$fileId/source").param("section", "4.1").param("translate", "true").param("language", "fr-FR").asAdmin())
                .andExpect(jsonPath("$.sections[?(@.cited == true)].title").value(contains("4.1")))
                .andExpect(jsonPath("$.translation.language").value("fr-FR"))
            mvc.perform(get("/api/admin/policy/files/${UUID.randomUUID()}/source").asAdmin()).andExpect(status().isNotFound)
            mvc.perform(get("/api/admin/policy/files/$fileId/source").asManager(ana)).andExpect(status().isForbidden)
        }

        @Test
        fun `Admin previews a version without storing anything`() {
            val versionId: String = JsonPath.read(mvc.perform(get("/api/admin/policy").asAdmin()).andReturn().response.contentAsString, "$.versions[0].id")
            val body = """{"location": "FR-ARA", "language": "fr-FR", "text": "Puis-je fractionner les congés ?", "history": [{"role": "MANAGER", "text": "Bonjour"}]}"""

            mvc.perform(post("/api/admin/policy/versions/$versionId/preview").asAdmin().contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.role").value("ASSISTANT"))
                .andExpect(jsonPath("$.kind").value("ANSWER"))
                .andExpect(jsonPath("$.feedback").doesNotExist())
            assertEquals(setOf("FR"), models.answerRequests.single().candidates.flatMap { it.rule.scope.countries }.toSet())
            assertEquals(2, models.answerRequests.single().conversation.size)
            val stored = jdbc.sql("SELECT count(*) FROM manager_situation WHERE company_id = :c").param("c", companyId).query(Long::class.java).single()
            assertEquals(0, stored)

            mvc.perform(post("/api/admin/policy/versions/${UUID.randomUUID()}/preview").asAdmin().contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound)
            mvc.perform(post("/api/admin/policy/versions/$versionId/preview").asManager(ana).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden)
            val started = mvc.perform(
                post("/api/admin/policy/versions/$versionId/preview").asAdmin().accept(MediaType.TEXT_EVENT_STREAM)
                    .contentType(MediaType.APPLICATION_JSON).content(body),
            ).andReturn()
            assertTrue(mvc.perform(asyncDispatch(started)).andReturn().response.contentAsString.contains("event:message"))
        }
    }
}
