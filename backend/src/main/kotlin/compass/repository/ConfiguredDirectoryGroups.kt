package compass.repository

import compass.config.DirectoryProperties
import compass.domain.access.Member
import compass.service.DirectoryGroup
import compass.service.DirectoryGroups

/** Stand-in for the Google Directory API: serves the demo groups from configuration (no nested groups). */
class ConfiguredDirectoryGroups(private val properties: DirectoryProperties) : DirectoryGroups {
    override fun search(companyId: String, query: String?): List<DirectoryGroup> = properties.groups
        .filter { query.isNullOrBlank() || it.email.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true) }
        .map { DirectoryGroup(it.email, it.name, it.members.size) }

    override fun members(companyId: String, groupEmail: String): Set<Member> = properties.groups
        .firstOrNull { it.email.equals(groupEmail, ignoreCase = true) }
        ?.members.orEmpty()
        .map { Member(it.email, it.name) }
        .toSet()

    override fun isMember(companyId: String, groupEmail: String, email: String): Boolean =
        members(companyId, groupEmail).any { it.email.equals(email.trim(), ignoreCase = true) }
}
