package ai.voxa.compass.repository

import jakarta.persistence.EntityManager
import org.springframework.stereotype.Component

/** Serialises changes to one company aggregate until the current transaction ends. */
@Component
class CompanyLock(private val entityManager: EntityManager) {
    fun acquire(aggregate: String, companyId: String) {
        entityManager.createNativeQuery("select cast(pg_advisory_xact_lock(hashtext(:key)) as text)")
            .setParameter("key", "$aggregate:$companyId")
            .singleResult
    }
}
