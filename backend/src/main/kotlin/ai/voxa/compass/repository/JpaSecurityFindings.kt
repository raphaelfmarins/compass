package ai.voxa.compass.repository

import ai.voxa.compass.service.SecurityFinding
import ai.voxa.compass.service.SecurityFindings
import org.springframework.stereotype.Repository
import java.time.Clock
import java.util.UUID

/** The audit trail of file security findings. */
@Repository
class JpaSecurityFindings(private val findings: FileSecurityFindingJpaRepository, private val clock: Clock) : SecurityFindings {
    override fun record(finding: SecurityFinding) {
        findings.save(
            FileSecurityFindingEntity(
                id = UUID.randomUUID(),
                companyId = finding.companyId,
                fileId = finding.fileId,
                fileName = finding.fileName,
                kind = finding.kind.name,
                reason = finding.reason,
                page = finding.page,
                linkCount = finding.linkCount,
                foundAt = clock.instant(),
            ),
        )
    }
}
