package ai.voxa.compass.repository

import ai.voxa.compass.domain.policy.Activation
import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.domain.policy.RuleOrigin
import ai.voxa.compass.domain.policy.RuleTopic
import ai.voxa.compass.domain.policy.FileStatus
import ai.voxa.compass.domain.policy.Policy
import ai.voxa.compass.domain.policy.PolicyFile
import ai.voxa.compass.domain.policy.PolicyVersion
import ai.voxa.compass.domain.policy.PublishRequest
import ai.voxa.compass.domain.policy.Rule
import ai.voxa.compass.domain.policy.Scope
import ai.voxa.compass.domain.policy.VersionStatus
import jakarta.persistence.EntityManager
import org.springframework.stereotype.Repository
import java.time.Clock
import java.util.UUID

/** Loads and stores the [Policy] aggregate. Callers must run inside a transaction. */
@Repository
class PolicyRepository(
    private val versions: PolicyVersionJpaRepository,
    private val files: PolicyFileJpaRepository,
    private val activations: PolicyActivationJpaRepository,
    private val lock: CompanyLock,
    private val entityManager: EntityManager,
    private val clock: Clock,
) {
    fun load(companyId: String): Policy {
        val filesById = files.findByCompanyId(companyId).associate { it.id to it.toDomain() }
        val storedVersions = versions.findByCompanyIdOrderByNumber(companyId)
        return Policy.rehydrate(
            companyId = companyId,
            clock = clock,
            versions = storedVersions.map { version ->
                PolicyVersion(
                    id = version.id,
                    number = version.number,
                    createdAt = version.createdAt,
                    files = version.files.map { filesById.getValue(it.fileId) },
                    status = VersionStatus.valueOf(version.status),
                    publishedAt = version.publishedAt,
                    publishedBy = version.publishedBy,
                    versionRules = version.rules.map { it.toDomain() },
                    publishRequest = version.publishRequestedAt?.let { requestedAt ->
                        PublishRequest(requestedAt, version.publishRequestedBy, version.publishActivations.toMap(), version.publishProgress ?: 0)
                    },
                )
            },
            activations = activations.findByCompanyIdOrderByPosition(companyId)
                .map { Activation(it.country, it.versionNumber, it.activatesAt) },
            currentVersionNumber = storedVersions.firstOrNull { it.current }?.number,
        )
    }

    /** Loads the policy and blocks other changes to it until the transaction ends. */
    fun loadForUpdate(companyId: String): Policy {
        lock.acquire("policy", companyId)
        return load(companyId)
    }

    fun companyIds(): List<String> = versions.findCompanyIds()

    fun companyOfFile(fileId: UUID): String? = files.findById(fileId).map { it.companyId }.orElse(null)

    /** Stores the policy and deletes files no longer in any version, returning their ids. */
    fun save(policy: Policy): Set<UUID> {
        val companyId = policy.companyId
        val domainVersions = policy.allVersions
        // A file copied into the draft may have changed there; the newest version holds its latest state.
        val domainFiles = domainVersions.flatMap { it.files }.associateBy { it.id }

        saveFiles(companyId, domainFiles.values)
        saveVersions(companyId, domainVersions, policy.currentVersionNumber)
        val orphans = deleteOrphanFiles(companyId, domainFiles.keys)
        saveActivations(companyId, policy.activations)
        return orphans
    }

    private fun saveFiles(companyId: String, domainFiles: Collection<PolicyFile>) {
        val stored = files.findAllById(domainFiles.map { it.id }).associateBy { it.id }
        domainFiles.forEach { file ->
            val entity = stored[file.id]
                ?: PolicyFileEntity(file.id, companyId, file.name, file.sizeBytes, file.uploadedAt, "", 0, null)
                    .also(entityManager::persist)
            entity.status = file.status.name
            entity.progress = file.progress
            entity.failureReason = file.failureReason?.name
            entity.blockReason = file.blockReason?.kind?.name
            entity.blockPage = file.blockReason?.page
            val rules = file.rules.map { it.toEmbeddable(companyId) }
            if (entity.rules != rules) {
                entity.rules.clear()
                entity.rules.addAll(rules)
            }
            if (entity.unsafeLinks != file.unsafeLinks) {
                entity.unsafeLinks.clear()
                entity.unsafeLinks.addAll(file.unsafeLinks)
            }
        }
        entityManager.flush()
    }

    private fun saveVersions(companyId: String, domainVersions: List<PolicyVersion>, currentNumber: Int?) {
        val stored = versions.findByCompanyIdOrderByNumber(companyId).associateBy { it.id }
        stored.values.filter { entity -> domainVersions.none { it.id == entity.id } }.forEach(versions::delete)
        entityManager.flush()
        domainVersions.forEach { version ->
            val entity = stored[version.id]
                ?: PolicyVersionEntity(version.id, companyId, version.number, "", version.createdAt, false)
                    .also(entityManager::persist)
            entity.status = version.status.name
            entity.current = version.number == currentNumber
            entity.publishedAt = version.publishedAt
            entity.publishedBy = version.publishedBy
            val request = version.publishRequest
            entity.publishRequestedAt = request?.requestedAt
            entity.publishRequestedBy = request?.requestedBy
            entity.publishProgress = request?.progress
            val activations = request?.scheduled.orEmpty()
            if (entity.publishActivations != activations) {
                entity.publishActivations.clear()
                entity.publishActivations.putAll(activations)
            }
            val refs = version.files.map { VersionFileRef(companyId, it.id) }
            if (entity.files != refs) {
                entity.files.clear()
                entity.files.addAll(refs)
            }
            val rules = version.versionRules.map { it.toVersionEmbeddable(companyId) }
            if (entity.rules != rules) {
                entity.rules.clear()
                entity.rules.addAll(rules)
            }
        }
        entityManager.flush()
    }

    private fun deleteOrphanFiles(companyId: String, referenced: Set<UUID>): Set<UUID> {
        val orphans = files.findByCompanyId(companyId).filter { it.id !in referenced }
        files.deleteAll(orphans)
        entityManager.flush()
        return orphans.map { it.id }.toSet()
    }

    private fun saveActivations(companyId: String, domainActivations: List<Activation>) {
        activations.deleteByCompany(companyId)
        domainActivations.forEachIndexed { position, activation ->
            entityManager.persist(
                PolicyActivationEntity(
                    UUID.randomUUID(), companyId, position, activation.country, activation.version, activation.activatesAt,
                ),
            )
        }
    }

    private fun PolicyFileEntity.toDomain(): PolicyFile = PolicyFile(
        id = id,
        name = name,
        sizeBytes = sizeBytes,
        uploadedAt = uploadedAt,
        status = FileStatus.valueOf(status),
        progress = progress,
        rules = rules.map {
            Rule(it.subject, Scope(it.countries, it.contractType), it.text, name, it.section, it.id, topic = RuleTopic.fromCode(it.topic))
        },
        failureReason = failureReason?.let(FailureReason::fromCode),
        blockReason = blockReason?.let { BlockReason(BlockReason.Kind.valueOf(it), blockPage) },
        unsafeLinks = unsafeLinks.toList(),
    )

    private fun Rule.toEmbeddable(companyId: String) =
        RuleEmbeddable(id, companyId, topic.name, subject, scope.countries, scope.contractType, text, section)

    private fun VersionRuleEmbeddable.toDomain() = Rule(
        subject, Scope(countries, contractType), text, sourceFileName, section, id, RuleOrigin.valueOf(origin), sourceFileId,
        RuleTopic.fromCode(topic),
    )

    private fun Rule.toVersionEmbeddable(companyId: String) = VersionRuleEmbeddable(
        id, companyId, topic.name, subject, scope.countries, scope.contractType, text, section, origin.name, sourceFileId, sourceFile,
    )
}
