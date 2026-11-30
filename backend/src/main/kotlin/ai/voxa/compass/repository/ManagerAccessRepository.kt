package ai.voxa.compass.repository

import ai.voxa.compass.domain.access.HomeLocation
import ai.voxa.compass.domain.access.Language
import ai.voxa.compass.domain.access.Manager
import ai.voxa.compass.domain.access.ManagerAccess
import ai.voxa.compass.domain.access.ManagerGroup
import ai.voxa.compass.domain.access.ManagerStatus
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Repository
import java.util.UUID

/** Loads and stores the [ManagerAccess] aggregate. Callers must run inside a transaction. */
@Repository
class ManagerAccessRepository(
    private val groups: ManagerGroupJpaRepository,
    private val managers: ManagerJpaRepository,
    private val lock: CompanyLock,
    private val entityManager: EntityManager,
) {
    fun load(companyId: String): ManagerAccess = ManagerAccess.rehydrate(
        companyId,
        groups.findByCompanyId(companyId).map { ManagerGroup(it.email, it.name) },
        managers.findByCompanyId(companyId).map { it.toDomain() },
    )

    fun companiesWithGroups(): List<String> = groups.findCompanyIds()

    /** Whether the person is a manager who can sign in, without loading the whole aggregate. */
    fun canSignIn(companyId: String, email: String): Boolean =
        managers.existsByCompanyIdAndEmailAndStatusNot(companyId, email.trim().lowercase(), ManagerStatus.REVOKED.name)

    /** Loads the access and blocks other changes to it until the transaction ends. */
    fun loadForUpdate(companyId: String): ManagerAccess {
        lock.acquire("access", companyId)
        return load(companyId)
    }

    fun save(access: ManagerAccess) {
        val companyId = access.companyId
        saveGroups(companyId, access.groups)
        saveManagers(companyId, access.managers)
        entityManager.flush()
    }

    private fun saveGroups(companyId: String, domainGroups: List<ManagerGroup>) {
        val stored = groups.findByCompanyId(companyId).associateBy { it.email }
        stored.values.filter { entity -> domainGroups.none { it.email == entity.email } }.forEach(groups::delete)
        entityManager.flush()
        domainGroups.forEach { group ->
            val entity = stored[group.email]
                ?: ManagerGroupEntity(UUID.randomUUID(), companyId, group.email, group.name).also(entityManager::persist)
            entity.name = group.name
        }
    }

    private fun saveManagers(companyId: String, domainManagers: List<Manager>) {
        val stored = managers.findByCompanyId(companyId).associateBy { it.email }
        domainManagers.forEach { manager ->
            val entity = stored[manager.email]
                ?: ManagerEntity(UUID.randomUUID(), companyId, manager.email, manager.name, "", null, null)
                    .also(entityManager::persist)
            entity.name = manager.name
            entity.status = manager.status.name
            entity.language = manager.language?.tag
            entity.homeLocation = manager.homeLocation?.code
            val memberships = manager.groups.map { Membership(companyId, it) }.toSet()
            if (entity.memberships != memberships) {
                entity.memberships.clear()
                entity.memberships.addAll(memberships)
            }
        }
    }

    private fun ManagerEntity.toDomain() = Manager.rehydrate(
        email = email,
        name = name,
        status = ManagerStatus.valueOf(status),
        language = language?.let(Language::fromTag),
        homeLocation = homeLocation?.let(::HomeLocation),
        groups = memberships.map { it.groupEmail }.toSet(),
    )
}
