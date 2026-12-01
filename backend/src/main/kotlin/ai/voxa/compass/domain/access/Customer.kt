package ai.voxa.compass.domain.access

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.Instant

enum class Role { ADMIN, MANAGER }

enum class DirectoryProvider {
    /** Demo groups from the backend configuration. */
    @JsonProperty("configured")
    CONFIGURED,

    /** Google Workspace through the Directory API, read-only, with domain-wide delegation. */
    @JsonProperty("google")
    GOOGLE,
}

/**
 * A company's directory. For Google: the Workspace admin the service account acts as ([adminSubject]), the Workspace
 * [customer] and the Secrets Manager name of the service-account key ([credentialsSecret]).
 */
data class DirectorySettings(
    val provider: DirectoryProvider,
    val adminSubject: String = "",
    val customer: String = "my_customer",
    val credentialsSecret: String = "",
) {
    init {
        if (provider == DirectoryProvider.GOOGLE) {
            require(EMAIL.matches(adminSubject)) { "A Google directory needs the email of a Workspace admin as adminSubject" }
            require(credentialsSecret.isNotBlank()) { "A Google directory needs credentialsSecret" }
        }
    }
}

/** One customer's configuration (`config/customers/<id>.yml`); it holds no secrets. */
data class Customer(
    val id: String,
    val name: String,
    val emailDomains: List<String>,
    val adminGroups: List<String> = emptyList(),
    val directory: DirectorySettings,
) {
    init {
        require(ID.matches(id)) { "Invalid customer id $id" }
        require(emailDomains.isNotEmpty()) { "Customer $id needs at least one email domain" }
        require(adminGroups.all(EMAIL::matches)) { "Customer $id has an invalid admin group" }
    }

    /** Demo users of a company with the configured directory keep their Cognito groups; others get roles only from the directory. */
    val trustsTokenGroups: Boolean get() = directory.provider == DirectoryProvider.CONFIGURED
}

/** What a person may do, from the directory (admin-group member, active manager) plus the token's groups where trusted. */
fun rolesOf(admin: Boolean, manager: Boolean, tokenGroups: Collection<String>, trustTokenGroups: Boolean): Set<Role> {
    val fromToken = if (trustTokenGroups) Role.entries.filter { role -> tokenGroups.any { it.equals(role.name, ignoreCase = true) } } else emptyList()
    return buildSet {
        if (admin) add(Role.ADMIN)
        if (manager) add(Role.MANAGER)
        addAll(fromToken)
    }
}

/** The directory is asked again when the person was never checked or signed in after the last check. */
fun needsDirectoryCheck(checkedAt: Instant?, signedInAt: Instant?): Boolean =
    checkedAt == null || (signedInAt != null && checkedAt.isBefore(signedInAt))

private val ID = Regex("^[a-z0-9][a-z0-9-]{0,63}$")
private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
