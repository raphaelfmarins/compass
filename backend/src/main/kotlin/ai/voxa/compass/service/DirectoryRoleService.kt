package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.domain.access.Role
import ai.voxa.compass.domain.access.needsDirectoryCheck
import ai.voxa.compass.domain.access.rolesOf
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/** The signed-in person as the token describes them; [signedInAt] is the token's `auth_time`. */
data class SignedInUser(
    val companyId: String,
    val email: String,
    val name: String?,
    val signedInAt: Instant?,
    val tokenGroups: List<String>,
)

/**
 * Roles from each company's directory: members of the customer's admin groups are Admins, members of the manager
 * groups HR enabled are Managers; a person can be both. The directory is asked again on the first request after each
 * sign-in and by the access sync every 6h; requests in between read the stored result. Demo users of a company with
 * the configured directory (or without a customer file) keep their Cognito groups.
 */
@Service
class DirectoryRoleService(
    private val customers: Customers,
    private val directory: DirectoryGroups,
    private val store: DirectoryRoleStore,
    private val managers: ManagerAccessService,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** When each person's last failed directory check happened, so an outage is not retried on every request. */
    private val failedAt = ConcurrentHashMap<Pair<String, String>, Instant>()

    /** Fails with [DirectoryUnavailableException] when the directory cannot tell the roles of someone never checked. */
    fun roles(user: SignedInUser): Set<Role> {
        val checkedAt = store.checkedAt(user.companyId, user.email)
        if (needsDirectoryCheck(checkedAt, user.signedInAt)) check(user, firstCheck = checkedAt == null)
        val trustsTokenGroups = customers.find(user.companyId)?.trustsTokenGroups ?: true
        return rolesOf(
            admin = store.isAdmin(user.companyId, user.email),
            manager = managers.canSignIn(user.companyId, user.email),
            tokenGroups = user.tokenGroups,
            trustTokenGroups = trustsTokenGroups,
        )
    }

    /** Companies the access sync refreshes: every customer, plus any company with manager groups. */
    fun companiesToSync(): List<String> = (customers.all().map { it.id } + managers.companiesWithManagerGroups()).distinct()

    /** Re-reads the members of the company's admin groups and enabled manager groups. */
    fun sync(companyId: String) {
        managers.syncMembership(companyId)
        val adminGroups = customers.find(companyId)?.adminGroups.orEmpty()
        store.replaceAdmins(companyId, adminGroups.flatMap { directory.members(companyId, it) }.map { it.email }.toSet())
    }

    /**
     * A directory that cannot be read keeps the stored roles of someone checked before; someone never checked cannot
     * be told apart from a stranger, so their request fails as unavailable. After a failure the directory is asked
     * again only after [RETRY_AFTER]; the failure is logged for the team without the person's email.
     */
    private fun check(user: SignedInUser, firstCheck: Boolean) {
        val key = user.companyId to user.email.trim().lowercase()
        val now = clock.instant()
        val retryAt = failedAt[key]?.plus(RETRY_AFTER)
        if (retryAt != null && now.isBefore(retryAt)) {
            if (firstCheck) throw DirectoryUnavailableException(user.companyId, IllegalStateException("Directory check failed recently"))
            return
        }
        try {
            // The directory is read outside any transaction, so a slow directory holds neither a connection nor a lock.
            val admin = customers.find(user.companyId)?.adminGroups.orEmpty().any { directory.isMember(user.companyId, it, user.email) }
            val managerGroups = managers.enabledGroups(user.companyId).filter { directory.isMember(user.companyId, it, user.email) }.toSet()
            managers.syncMember(user.companyId, Member(user.email, user.name ?: user.email), managerGroups)
            store.saveCheck(user.companyId, user.email, admin, now)
            failedAt.remove(key)
        } catch (e: DirectoryUnavailableException) {
            failedAt[key] = now
            if (firstCheck) throw e // logged where the request fails
            log.error("event=directory_role_check_failed company={} cause={} problem={}", user.companyId, e.cause?.javaClass?.name, e.secretProblem)
        }
    }

    private companion object {
        val RETRY_AFTER: Duration = Duration.ofMinutes(1)
    }
}
