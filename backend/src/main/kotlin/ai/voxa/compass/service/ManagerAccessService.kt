package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Manager
import ai.voxa.compass.domain.access.ManagerAccess
import ai.voxa.compass.domain.access.ManagerGroup
import ai.voxa.compass.domain.access.ManagerStatus
import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.repository.ManagerAccessRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

data class GroupSummary(val group: ManagerGroup, val memberCount: Int)

data class ManagerPage(val items: List<Manager>, val total: Int, val page: Int, val size: Int)

/** Admin settings for manager access, plus the membership sync run by the workers. */
@Service
class ManagerAccessService(
    private val repository: ManagerAccessRepository,
    private val directory: DirectoryGroups,
) {
    @Transactional(readOnly = true)
    fun groups(companyId: String): List<GroupSummary> {
        val access = repository.load(companyId)
        return access.groups.map { GroupSummary(it, access.memberCount(it.email)) }
    }

    /** Enables a directory group and syncs right away, so its members show as invited. */
    @Transactional
    fun enableGroup(companyId: String, email: String): GroupSummary {
        val group = directory.search(companyId, email.trim()).firstOrNull { it.email.equals(email.trim(), ignoreCase = true) }
            ?: throw NotFoundException("Group not found in the directory")
        val access = repository.loadForUpdate(companyId)
        access.enableGroup(group.email, group.name)
        sync(access)
        val enabled = access.groups.first { it.email.equals(group.email, ignoreCase = true) }
        return GroupSummary(enabled, access.memberCount(enabled.email))
    }

    @Transactional
    fun disableGroup(companyId: String, email: String) {
        val access = repository.loadForUpdate(companyId)
        access.disableGroup(email)
        repository.save(access)
    }

    fun searchAvailableGroups(companyId: String, query: String?): List<DirectoryGroup> =
        directory.search(companyId, query)

    /** Managers who can sign in, sorted by name. */
    @Transactional(readOnly = true)
    fun managers(companyId: String, page: Int, size: Int): ManagerPage {
        require(page >= 0) { "Page must not be negative" }
        require(size in 1..MAX_PAGE_SIZE) { "Size must be between 1 and $MAX_PAGE_SIZE" }
        val managers = repository.load(companyId).managers
            .filter { it.status != ManagerStatus.REVOKED }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.email }))
        val offset = (page.toLong() * size).coerceAtMost(managers.size.toLong()).toInt()
        val items = managers.drop(offset).take(size)
        return ManagerPage(items, managers.size, page, size)
    }

    /** Companies whose manager access the scheduled sync refreshes. */
    @Transactional(readOnly = true)
    fun companiesWithManagerGroups(): List<String> = repository.companiesWithGroups()

    /** Re-reads the members of every enabled group; scheduled every ACCESS_SYNC_INTERVAL by the workers. */
    @Transactional
    fun syncMembership(companyId: String) = sync(repository.loadForUpdate(companyId))

    /**
     * Re-reads one person's enabled groups at sign-in, so joining or leaving a group applies at once. The directory is
     * read before the company is locked, so a slow directory never blocks other changes.
     */
    @Transactional
    fun syncMember(companyId: String, member: Member) {
        val groups = repository.load(companyId).enabledGroups.filter { directory.isMember(companyId, it, member.email) }.toSet()
        val access = repository.loadForUpdate(companyId)
        access.syncMember(member, groups)
        repository.save(access)
    }

    @Transactional(readOnly = true)
    fun canSignIn(companyId: String, email: String): Boolean = repository.canSignIn(companyId, email)

    private fun sync(access: ManagerAccess) {
        access.syncMembership(access.enabledGroups.associateWith { directory.members(access.companyId, it) })
        repository.save(access)
    }

    private companion object {
        const val MAX_PAGE_SIZE = 100
    }
}
