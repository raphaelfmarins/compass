package ai.voxa.compass.domain.access

/** A company's manager access: the Google groups Admin enables to define managers, and the resulting managers. */
class ManagerAccess(val companyId: String) {
    private val groups = linkedSetOf<String>()
    private val managersByEmail = linkedMapOf<String, Manager>()

    val enabledGroups: Set<String> get() = groups.toSet()

    val managers: List<Manager> get() = managersByEmail.values.toList()

    fun manager(email: String): Manager? = managersByEmail[normalize(email)]

    fun enableGroup(email: String) {
        val group = normalize(email)
        require(EMAIL.matches(group)) { "Invalid group email $email" }
        groups.add(group)
    }

    fun disableGroup(email: String) {
        val group = normalize(email)
        if (groups.remove(group)) {
            managersByEmail.values.forEach { it.groups -= group }
        }
    }

    /** Receives the current members of each group; members of groups that are not enabled are ignored. */
    fun syncMembership(membersByGroup: Map<String, Set<String>>) {
        val groupsByPerson = membersByGroup
            .mapKeys { normalize(it.key) }
            .filterKeys { it in groups }
            .flatMap { (group, members) -> members.map { normalize(it) to group } }
            .groupBy({ it.first }, { it.second })

        managersByEmail.values.forEach { it.groups = groupsByPerson[it.email].orEmpty().toSet() }
        groupsByPerson.forEach { (email, memberGroups) ->
            managersByEmail.getOrPut(email) { Manager(email) }.groups = memberGroups.toSet()
        }
    }

    fun signIn(email: String): Manager {
        val manager = manager(email)
        check(manager != null && manager.canSignIn) { "Access denied" }
        return manager
    }

    private fun normalize(email: String) = email.trim().lowercase()

    private companion object {
        val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    }
}
