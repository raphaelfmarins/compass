package ai.voxa.compass.domain.access

enum class ManagerStatus { INVITED, ACTIVE, REVOKED }

class Manager internal constructor(val email: String) {
    var status = ManagerStatus.INVITED
        private set
    var language: Language? = null
        private set
    var homeLocation: HomeLocation? = null
        private set

    /** Enabled groups the manager belonged to at the last sync. */
    internal var groups: Set<String> = emptySet()
        set(value) {
            field = value
            status = when {
                value.isEmpty() -> ManagerStatus.REVOKED
                status != ManagerStatus.REVOKED -> status
                language != null -> ManagerStatus.ACTIVE
                else -> ManagerStatus.INVITED
            }
        }

    val canSignIn: Boolean get() = status != ManagerStatus.REVOKED

    /** The manager's own action; Admin has no operation to change these. */
    fun updatePreferences(language: Language, homeLocation: HomeLocation) {
        check(canSignIn) { "Access revoked" }
        this.language = language
        this.homeLocation = homeLocation
        status = ManagerStatus.ACTIVE
    }
}
