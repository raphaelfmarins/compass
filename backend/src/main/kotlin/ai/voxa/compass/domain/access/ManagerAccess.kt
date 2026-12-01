package ai.voxa.compass.domain.access

data class ManagerGroup(val email: String, val name: String)

data class Member(val email: String, val name: String)

/** A company's manager access: the Google groups Admin enables to define managers, and the resulting managers. */
class ManagerAccess(val companyId: String) {
    private val groupsByEmail = linkedMapOf<String, ManagerGroup>()
    private val managersByEmail = linkedMapOf<String, Manager>()

    val enabledGroups: Set<String> get() = groupsByEmail.keys.toSet()

    val groups: List<ManagerGroup> get() = groupsByEmail.values.toList()

    val managers: List<Manager> get() = managersByEmail.values.toList()

    fun manager(email: String): Manager? = managersByEmail[normalize(email)]

    fun memberCount(group: String): Int = managersByEmail.values.count { normalize(group) in it.groups }

    fun enableGroup(email: String, name: String) {
        val group = normalize(email)
        require(EMAIL.matches(group)) { "Invalid group email $email" }
        groupsByEmail[group] = ManagerGroup(group, name)
    }

    fun disableGroup(email: String) {
        val group = normalize(email)
        if (groupsByEmail.remove(group) != null) {
            managersByEmail.values.forEach { it.groups -= group }
        }
    }

    /** Receives the current members of each group; members of groups that are not enabled are ignored. */
    fun syncMembership(membersByGroup: Map<String, Set<Member>>) {
        val memberships = membersByGroup
            .mapKeys { normalize(it.key) }
            .filterKeys { it in groupsByEmail }
            .flatMap { (group, members) -> members.map { it.copy(email = normalize(it.email)) to group } }
        val groupsByPerson = memberships.groupBy({ it.first.email }, { it.second })
        val names = memberships.associate { it.first.email to it.first.name }

        managersByEmail.values.forEach { it.groups = groupsByPerson[it.email].orEmpty().toSet() }
        groupsByPerson.forEach { (email, memberGroups) ->
            val manager = managersByEmail.getOrPut(email) { Manager(email, names.getValue(email)) }
            manager.name = names.getValue(email)
            manager.groups = memberGroups.toSet()
        }
    }

    /**
     * One person's groups, read from the directory at sign-in: someone who joined an enabled group becomes an invited
     * manager; a manager in no enabled group any more is revoked. Groups that are not enabled are ignored.
     */
    fun syncMember(member: Member, memberGroups: Set<String>) {
        val email = normalize(member.email)
        val groups = memberGroups.map(::normalize).filter { it in groupsByEmail }.toSet()
        val manager = managersByEmail[email] ?: if (groups.isEmpty()) return else Manager(email, member.name).also { managersByEmail[email] = it }
        manager.groups = groups
    }

    fun signIn(email: String): Manager {
        val manager = manager(email)
        check(manager != null && manager.canSignIn) { "Access denied" }
        return manager
    }

    private fun normalize(email: String) = email.trim().lowercase()

    companion object {
        private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

        /** Rebuilds stored access. */
        internal fun rehydrate(companyId: String, groups: List<ManagerGroup>, managers: List<Manager>) =
            ManagerAccess(companyId).apply {
                groups.forEach { groupsByEmail[it.email] = it }
                managers.forEach { managersByEmail[it.email] = it }
            }
    }
}
