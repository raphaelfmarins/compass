package ai.voxa.compass.service

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.UUID

/** Placeholder until the Temporal workers exist: records the hand-off only. */
@Component
class LoggingPolicyFileProcessing : PolicyFileProcessing {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun start(companyId: String, fileId: UUID) {
        log.info("Policy file {} queued for processing", fileId)
    }
}
