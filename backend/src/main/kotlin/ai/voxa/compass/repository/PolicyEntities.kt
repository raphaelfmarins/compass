package ai.voxa.compass.repository

import jakarta.persistence.CollectionTable
import jakarta.persistence.Column
import jakarta.persistence.ElementCollection
import jakarta.persistence.Embeddable
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.MapKeyColumn
import jakarta.persistence.OrderColumn
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "policy_version")
class PolicyVersionEntity(
    @Id val id: UUID,
    val companyId: String,
    val number: Int,
    var status: String,
    val createdAt: Instant,
    @Column(name = "is_current") var current: Boolean,
    var publishedAt: Instant? = null,
    var publishedBy: String? = null,
    @ElementCollection
    @CollectionTable(name = "policy_version_file", joinColumns = [JoinColumn(name = "version_id")])
    @OrderColumn(name = "position")
    var files: MutableList<VersionFileRef> = mutableListOf(),
    @ElementCollection
    @CollectionTable(name = "policy_version_rule", joinColumns = [JoinColumn(name = "version_id")])
    @OrderColumn(name = "position")
    var rules: MutableList<VersionRuleEmbeddable> = mutableListOf(),
    var publishRequestedAt: Instant? = null,
    var publishRequestedBy: String? = null,
    var publishProgress: Int? = null,
    @ElementCollection
    @CollectionTable(name = "policy_version_publish_activation", joinColumns = [JoinColumn(name = "version_id")])
    @MapKeyColumn(name = "country")
    @Column(name = "activates_at")
    var publishActivations: MutableMap<String, Instant> = mutableMapOf(),
)

@Embeddable
data class VersionFileRef(val companyId: String, val fileId: UUID)

@Embeddable
data class VersionRuleEmbeddable(
    val id: UUID,
    val companyId: String,
    val topic: String,
    val subject: String,
    @JdbcTypeCode(SqlTypes.ARRAY) val countries: List<String>,
    val contractType: String?,
    val text: String,
    val section: String?,
    val origin: String,
    val sourceFileId: UUID?,
    val sourceFileName: String?,
)

@Entity
@Table(name = "policy_file")
class PolicyFileEntity(
    @Id val id: UUID,
    val companyId: String,
    val name: String,
    val sizeBytes: Long,
    val uploadedAt: Instant,
    var status: String,
    var progress: Int,
    /** A [ai.voxa.compass.domain.policy.FailureReason] name; rows from before codes hold English text. */
    @Column(name = "error") var failureReason: String?,
    var blockReason: String? = null,
    var blockPage: Int? = null,
    @ElementCollection
    @CollectionTable(name = "policy_rule", joinColumns = [JoinColumn(name = "file_id")])
    @OrderColumn(name = "position")
    var rules: MutableList<RuleEmbeddable> = mutableListOf(),
    @ElementCollection
    @CollectionTable(name = "policy_file_unsafe_link", joinColumns = [JoinColumn(name = "file_id")])
    @OrderColumn(name = "position")
    @Column(name = "url")
    var unsafeLinks: MutableList<String> = mutableListOf(),
)

@Embeddable
data class RuleEmbeddable(
    val id: UUID,
    val companyId: String,
    val topic: String,
    val subject: String,
    @JdbcTypeCode(SqlTypes.ARRAY) val countries: List<String>,
    val contractType: String?,
    val text: String,
    val section: String?,
)

@Entity
@Table(name = "policy_activation")
class PolicyActivationEntity(
    @Id val id: UUID,
    val companyId: String,
    val position: Int,
    val country: String,
    val versionNumber: Int,
    val activatesAt: Instant,
)

@Entity
@Table(name = "file_security_finding")
class FileSecurityFindingEntity(
    @Id val id: UUID,
    val companyId: String,
    val fileId: UUID?,
    val fileName: String,
    val kind: String,
    val reason: String?,
    val page: Int?,
    val linkCount: Int?,
    val foundAt: Instant,
)
