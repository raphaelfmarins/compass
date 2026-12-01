package compass.service

import compass.domain.access.HomeLocation
import compass.domain.access.Language
import compass.domain.assist.SampleLocation
import compass.domain.assist.countryName
import compass.domain.situation.Reply
import compass.domain.situation.SituationContext
import compass.repository.ManagerAccessRepository
import compass.repository.PolicyRepository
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
            val texts = version.rules.active.filter { it.scope.appliesIn(country) }.map { it.text }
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
