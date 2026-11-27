package ai.voxa.compass.repository

import jakarta.persistence.CollectionTable
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Table
import java.util.UUID

@Entity
@Table(name = "manager_group")
class ManagerGroupEntity(
    @Id val id: UUID,
    val companyId: String,
    val email: String,
    var name: String,
)

@Entity
@Table(name = "manager")
class ManagerEntity(
    @Id val id: UUID,
    val companyId: String,
    val email: String,
    var name: String,
    var status: String,
    var language: String?,
    var homeLocation: String?,
    @ElementCollection
    @CollectionTable(name = "manager_membership", joinColumns = [JoinColumn(name = "manager_id")])
    var memberships: MutableSet<Membership> = mutableSetOf(),
)

@Embeddable
data class Membership(val companyId: String, val groupEmail: String)
