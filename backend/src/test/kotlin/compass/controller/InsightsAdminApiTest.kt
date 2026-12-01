package compass.controller

import compass.IntegrationTest
import compass.domain.access.Language
import compass.domain.insights.Category
import compass.domain.insights.Outcome
import compass.domain.insights.Situation
import compass.domain.insights.GapQuestion
import compass.repository.GapRepository
import compass.service.GapText
import compass.repository.SituationRepository
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.matchesPattern
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.time.Duration
import java.time.Instant
import java.util.UUID

class InsightsAdminApiTest : IntegrationTest() {
    @Autowired
    private lateinit var situations: SituationRepository

    @Autowired
    private lateinit var gaps: GapRepository

    /** A topic with English texts, and French ones when [french] is set. */
    private fun topic(title: String, company: String = companyId, french: String? = null): UUID = UUID.randomUUID().also {
        val texts = mapOf(Language.EN_US to GapText(title, "No rule on $title.", "Managers ask HR.", "Add a rule on $title.")) +
            listOfNotNull(french?.let { Language.FR_FR to GapText(it, "Aucune règle.", "Les managers demandent aux RH.", "Ajoutez une règle.") })
        gaps.createTopic(company, it, texts, FloatArray(1024) { 1f / 32 }, Instant.now())
    }

    /** [questions] questions on [topic] from [managers] distinct managers. */
    private fun ask(topic: UUID, managers: Int, questions: Int = managers, country: String = "BR", daysAgo: Long = 1, company: String = companyId) =
        repeat(questions) {
            gaps.record(
                UUID.randomUUID(),
                company,
                GapQuestion(topic, country, Category.OTHER, "manager-${it % managers}", Instant.now().minus(Duration.ofDays(daysAgo))),
            )
        }

    private fun save(
        managers: Int,
        country: String = "BR",
        outcome: Outcome = Outcome.SOLVED_BY_MANAGER,
        category: Category = Category.TIME_OFF,
        daysAgo: Long = 1,
        company: String = companyId,
    ) = situations.saveAll(
        company,
        (0 until managers).map {
            Situation(country, category, outcome, "manager-$it", Instant.now().minus(Duration.ofDays(daysAgo)))
        },
    )

    @Test
    fun `aggregates the last 4 weeks of all countries by default`() {
        save(6, country = "BR")
        save(5, country = "FR", outcome = Outcome.BROUGHT_TO_HR, category = Category.PAY)
        save(5, country = "US", outcome = Outcome.NOT_KNOWN, category = Category.OTHER)
        save(9, daysAgo = 40)

        mvc.perform(get("/api/admin/insights").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.period").value("P4W"))
            .andExpect(jsonPath("$.country").doesNotExist())
            .andExpect(jsonPath("$.total").value(16))
            .andExpect(jsonPath("$.trendPercent").value(78))
            .andExpect(jsonPath("$.outcomes.solvedByManagers").value(6))
            .andExpect(jsonPath("$.outcomes.broughtToHr").value(5))
            .andExpect(jsonPath("$.outcomes.notKnown").value(5))
            .andExpect(jsonPath("$.weeks", hasSize<Any>(8)))
            .andExpect(jsonPath("$.weeks[7].week").value(matchesPattern("\\d{4}-W\\d{2}")))
            .andExpect(jsonPath("$.categories", hasSize<Any>(7)))
            .andExpect(jsonPath("$.categories[0].category").value("TIME_OFF"))
            .andExpect(jsonPath("$.categories[0].count").value(6))
            .andExpect(jsonPath("$.gaps", hasSize<Any>(0)))
    }

    @Test
    fun `filters by country and period`() {
        save(6, country = "BR")
        save(7, country = "FR")
        save(8, country = "FR", daysAgo = 60)

        mvc.perform(get("/api/admin/insights").param("country", "FR").param("period", "P12W").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.country").value("FR"))
            .andExpect(jsonPath("$.period").value("P12W"))
            .andExpect(jsonPath("$.total").value(15))
            .andExpect(jsonPath("$.weeks", hasSize<Any>(12)))
    }

    @Test
    fun `hides groups from fewer than 5 managers`() {
        save(4)

        mvc.perform(get("/api/admin/insights").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.total").doesNotExist())
            .andExpect(jsonPath("$.outcomes.solvedByManagers").doesNotExist())
            .andExpect(jsonPath("$.categories[0].count").doesNotExist())
    }

    @Test
    fun `only shows the caller's company`() {
        save(6, company = "other-$companyId")

        mvc.perform(get("/api/admin/insights").asAdmin()).andExpect(jsonPath("$.total").value(0))
    }

    @Test
    fun `gaps show the 3 most asked topics from at least 5 managers in the period and country`() {
        val donation = topic("Leave for blood donation")
        ask(donation, 5, questions = 7)
        ask(donation, 5, country = "FR")
        ask(topic("Remote work abroad"), 6)
        ask(topic("Pet adoption leave"), 5, questions = 7, daysAgo = 40)
        ask(topic("Moving house leave"), 4, questions = 9)
        ask(topic("Jury duty"), 5)
        ask(topic("Other company's topic", company = "other-$companyId"), 9, company = "other-$companyId")

        mvc.perform(get("/api/admin/insights").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.gaps", hasSize<Any>(3)))
            .andExpect(jsonPath("$.gaps[0].title").value("Leave for blood donation"))
            .andExpect(jsonPath("$.gaps[0].count").value(12))
            .andExpect(jsonPath("$.gaps[0].category").value("OTHER"))
            .andExpect(jsonPath("$.gaps[0].diagnosis").value("No rule on Leave for blood donation."))
            .andExpect(jsonPath("$.gaps[0].impact").value("Managers ask HR."))
            .andExpect(jsonPath("$.gaps[0].suggestedAction").value("Add a rule on Leave for blood donation."))
            .andExpect(jsonPath("$.gaps[1].title").value("Remote work abroad"))
            .andExpect(jsonPath("$.gaps[2].title").value("Jury duty"))

        mvc.perform(get("/api/admin/insights").param("country", "FR").asAdmin())
            .andExpect(jsonPath("$.gaps", hasSize<Any>(1)))
            .andExpect(jsonPath("$.gaps[0].count").value(5))
        mvc.perform(get("/api/admin/insights").param("period", "P12W").asAdmin())
            .andExpect(jsonPath("$.gaps[1].title").value("Pet adoption leave"))
            .andExpect(jsonPath("$.gaps[2].title").value("Remote work abroad"))
    }

    @Test
    fun `gap texts come in the Admin's language, else in English`() {
        ask(topic("Leave for blood donation", french = "Congé pour don du sang"), 5)
        ask(topic("Remote work abroad"), 6)

        mvc.perform(get("/api/admin/insights").param("language", "fr-FR").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.gaps[0].title").value("Remote work abroad"))
            .andExpect(jsonPath("$.gaps[1].title").value("Congé pour don du sang"))
            .andExpect(jsonPath("$.gaps[1].diagnosis").value("Aucune règle."))
            .andExpect(jsonPath("$.gaps[1].suggestedAction").value("Ajoutez une règle."))
        mvc.perform(get("/api/admin/insights").param("language", "pt-BR").asAdmin())
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.gaps[1].title").value("Leave for blood donation"))
        mvc.perform(get("/api/admin/insights").asAdmin())
            .andExpect(jsonPath("$.gaps[1].title").value("Leave for blood donation"))
        mvc.perform(get("/api/admin/insights").param("language", "de-DE").asAdmin()).andExpect(status().isBadRequest)
    }

    @Test
    fun `unknown country or period is a bad request`() {
        mvc.perform(get("/api/admin/insights").param("country", "XX").asAdmin())
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
        mvc.perform(get("/api/admin/insights").param("period", "P3W").asAdmin()).andExpect(status().isBadRequest)
    }

    @Test
    fun `managers cannot read insights`() {
        mvc.perform(get("/api/admin/insights").asManager()).andExpect(status().isForbidden)
    }
}
