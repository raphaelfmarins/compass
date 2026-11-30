package ai.voxa.compass.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.util.UUID

interface PolicyVersionJpaRepository : JpaRepository<PolicyVersionEntity, UUID> {
    fun findByCompanyIdOrderByNumber(companyId: String): List<PolicyVersionEntity>

    @Query("select distinct v.companyId from PolicyVersionEntity v order by v.companyId")
    fun findCompanyIds(): List<String>
}

interface PolicyFileJpaRepository : JpaRepository<PolicyFileEntity, UUID> {
    fun findByCompanyId(companyId: String): List<PolicyFileEntity>
}

interface PolicyActivationJpaRepository : JpaRepository<PolicyActivationEntity, UUID> {
    fun findByCompanyIdOrderByPosition(companyId: String): List<PolicyActivationEntity>

    @Modifying
    @Query("delete from PolicyActivationEntity a where a.companyId = :companyId")
    fun deleteByCompany(companyId: String)
}

interface FileSecurityFindingJpaRepository : JpaRepository<FileSecurityFindingEntity, UUID> {
    fun findByCompanyIdOrderByFoundAt(companyId: String): List<FileSecurityFindingEntity>
}

interface ManagerGroupJpaRepository : JpaRepository<ManagerGroupEntity, UUID> {
    fun findByCompanyId(companyId: String): List<ManagerGroupEntity>

    @Query("select distinct g.companyId from ManagerGroupEntity g order by g.companyId")
    fun findCompanyIds(): List<String>
}

interface ManagerJpaRepository : JpaRepository<ManagerEntity, UUID> {
    fun findByCompanyId(companyId: String): List<ManagerEntity>

    fun existsByCompanyIdAndEmailAndStatusNot(companyId: String, email: String, status: String): Boolean
}
