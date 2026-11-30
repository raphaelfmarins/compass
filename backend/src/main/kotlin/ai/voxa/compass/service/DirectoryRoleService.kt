package ai.voxa.compass.service

import ai.voxa.compass.domain.access.Member
import ai.voxa.compass.domain.access.Role
import ai.voxa.compass.domain.access.needsDirectoryCheck
import ai.voxa.compass.domain.access.rolesOf
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant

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

    fun roles(user: SignedInUser): Set<Role> {
        if (needsDirectoryCheck(store.checkedAt(user.companyId, user.email), user.signedInAt)) check(user)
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
     * A directory that cannot be read keeps the stored roles (none for someone never checked) and is asked again on
     * the next request; the failure is logged for the team without the person's email.
     */
    private fun check(user: SignedInUser) {
        try {
            val admin = customers.find(user.companyId)?.adminGroups.orEmpty().any { directory.isMember(user.companyId, it, user.email) }
            managers.syncMember(user.companyId, Member(user.email, user.name ?: user.email))
            store.saveCheck(user.companyId, user.email, admin, clock.instant())
        } catch (e: DirectoryUnavailableException) {
            log.error("event=directory_role_check_failed company={} cause={}", user.companyId, e.cause?.javaClass?.name)
        }
    }
}
