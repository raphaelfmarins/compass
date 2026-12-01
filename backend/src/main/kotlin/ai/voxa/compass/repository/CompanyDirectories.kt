package ai.voxa.compass.repository

import ai.voxa.compass.config.DirectoryProperties
import ai.voxa.compass.domain.access.DirectoryProvider
import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.service.Customers
import ai.voxa.compass.service.DirectoryCredentials
import ai.voxa.compass.service.DirectoryGroup
import ai.voxa.compass.service.DirectoryGroups
import ai.voxa.compass.service.DirectoryUnavailableException
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.util.concurrent.ConcurrentHashMap

/**
 * Routes each company to its own directory: Google Workspace when its customer file says `provider: google` (with the
 * key and admin subject from that customer's secret, [DirectorySecret], read once per process: restart the services
 * after changing it), else the
 * configured demo groups. Any failure reading a Google directory becomes [DirectoryUnavailableException].
 */
@Component
class CompanyDirectories(
    private val customers: Customers,
    private val credentials: DirectoryCredentials,
    private val properties: DirectoryProperties,
    private val json: JsonMapper,
) : DirectoryGroups {
    private val configured = ConfiguredDirectoryGroups(properties)
    private val google = ConcurrentHashMap<String, GoogleDirectoryGroups>()

    override fun search(companyId: String, query: String?): List<DirectoryGroup> = read(companyId) { search(companyId, query) }

    override fun members(companyId: String, groupEmail: String): Set<Member> = read(companyId) { members(companyId, groupEmail) }

    override fun isMember(companyId: String, groupEmail: String, email: String): Boolean =
        read(companyId) { isMember(companyId, groupEmail, email) }

    private fun <T> read(companyId: String, call: DirectoryGroups.() -> T): T {
        val directory = customers.find(companyId)?.directory
        if (directory?.provider != DirectoryProvider.GOOGLE) return configured.call()
        return try {
            google.computeIfAbsent(companyId) {
                val secret = DirectorySecret.parse(credentials.secret(directory.credentialsSecret), directory.adminSubject, json)
                GoogleDirectoryGroups(directory.customer, secret, properties.googleApiUrl, json)
            }.call()
        } catch (e: Exception) {
            throw DirectoryUnavailableException(companyId, e)
        }
    }
}
