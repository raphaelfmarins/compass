package ai.voxa.compass.service

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.assist.SampleLocation
import ai.voxa.compass.domain.assist.countryName
import ai.voxa.compass.domain.situation.Reply
import ai.voxa.compass.domain.situation.SituationContext
import ai.voxa.compass.repository.ManagerAccessRepository
import ai.voxa.compass.repository.PolicyRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import java.util.UUID

/** Admin previews a version as a manager at a sample location. Nothing is stored and nothing reaches Insights. */
@Service
class PreviewService(
    private val assist: AssistService,
    private val policies: PolicyRepository,
    private val access: ManagerAccessRepository,
    private val transaction: TransactionTemplate,
) {
    /** One sample location per country the version covers, chosen by [SampleLocation]. */
    fun locations(companyId: String, versionId: UUID): List<PreviewLocation> = transaction.execute {
        val version = policies.load(companyId).version(versionId) ?: throw NotFoundException("Version not found")
        val homes = access.load(companyId).managers.mapNotNull { it.homeLocation }
        version.countries.sorted().map { country ->
            val texts = version.rules.active.filter { it.scope.country == country }.map { it.text }
            val location = SampleLocation.choose(country, texts, homes)
            PreviewLocation(location, "${countryName(country, Language.EN_US)} · ${location.name}")
        }
    }!!

    fun preview(
        companyId: String,
        versionId: UUID,
        location: HomeLocation,
        language: Language,
        history: List<Turn>,
        text: String,
        progress: (AssistStep) -> Unit = {},
    ): Reply {
        val version = transaction.execute { policies.load(companyId).version(versionId) }
            ?: throw NotFoundException("Version not found")
        val request = AssistRequest(
            language = language,
            managerName = null,
            home = location,
            known = SituationContext(country = location.country, location = location.code),
            history = history,
            text = text,
            rules = RuleSource.Fixed(version),
        )
        return assist.reply(request, progress).reply
    }
}

data class PreviewLocation(val location: HomeLocation, val label: String)
