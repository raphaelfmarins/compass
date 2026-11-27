package ai.voxa.compass.repository

import ai.voxa.compass.config.DirectoryProperties
import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.service.DirectoryGroup
import ai.voxa.compass.service.DirectoryGroups
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component

/** Stand-in for the Google Directory API: serves the demo groups from configuration for every company. */
@Component
@ConditionalOnProperty("compass.directory.provider", havingValue = "configured", matchIfMissing = true)
class ConfiguredDirectoryGroups(private val properties: DirectoryProperties) : DirectoryGroups {
    override fun search(companyId: String, query: String?): List<DirectoryGroup> = properties.groups
        .filter { query.isNullOrBlank() || it.email.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true) }
        .map { DirectoryGroup(it.email, it.name, it.members.size) }

    override fun members(companyId: String, groupEmail: String): Set<Member> = properties.groups
        .firstOrNull { it.email.equals(groupEmail, ignoreCase = true) }
        ?.members.orEmpty()
        .map { Member(it.email, it.name) }
        .toSet()
}
