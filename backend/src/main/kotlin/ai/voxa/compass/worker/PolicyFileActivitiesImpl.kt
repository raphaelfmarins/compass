package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.service.NotFoundException
import ai.voxa.compass.service.PolicyFilePipeline
import ai.voxa.compass.service.ScanStatus
import ai.voxa.compass.service.UnprocessableFileException
import io.temporal.activity.Activity
import io.temporal.failure.ApplicationFailure
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

/** Runs the pipeline steps and turns errors that retrying cannot fix into non-retryable failures. */
@Component
@Profile(WORKER_PROFILE)
class PolicyFileActivitiesImpl(private val pipeline: PolicyFilePipeline) : PolicyFileActivities {
    override fun malwareScanStatus(file: PolicyFileRef): ScanStatus = translated {
        pipeline.malwareScanStatus(file.companyId, file.fileId)
    }

    override fun extractText(file: PolicyFileRef): String = translated {
        pipeline.extractText(file.companyId, file.fileId)
    }

    override fun screenText(file: PolicyFileRef, textKey: String): BlockReason? = translated {
        val context = Activity.getExecutionContext()
        pipeline.screenText(file.companyId, file.fileId, textKey) { context.heartbeat(null) }
    }

    override fun splitSections(file: PolicyFileRef, textKey: String): String = translated {
        pipeline.extractSections(file.companyId, file.fileId, textKey)
    }

    override fun extractSections(file: PolicyFileRef): String = translated {
        pipeline.extractSections(file.companyId, file.fileId, pipeline.extractText(file.companyId, file.fileId))
    }

    override fun extractRules(file: PolicyFileRef, sectionsKey: String): String = translated {
        val context = Activity.getExecutionContext()
        pipeline.extractRules(file.companyId, file.fileId, sectionsKey) { context.heartbeat(null) }
    }

    override fun translateRules(file: PolicyFileRef, rulesKey: String): String = translated {
        val context = Activity.getExecutionContext()
        pipeline.translateRules(file.companyId, file.fileId, rulesKey) { context.heartbeat(null) }
    }

    override fun storeRules(file: PolicyFileRef, rulesKey: String) = translated {
        pipeline.storeRules(file.fileId, rulesKey)
    }

    override fun storeTranslatedRules(file: PolicyFileRef, rulesKey: String, translationsKey: String) = translated {
        pipeline.storeRules(file.fileId, rulesKey, translationsKey)
    }

    override fun indexRules(file: PolicyFileRef) {
        translated { pipeline.indexRules(file.fileId) }
    }

    override fun blockFile(file: PolicyFileRef, reason: BlockReason) = translated {
        pipeline.block(file.companyId, file.fileId, reason)
    }

    /** Executions started before failure codes pass English text: those fail as [FailureReason.PROCESSING_FAILED]. */
    override fun failFile(file: PolicyFileRef, reason: String) = translated {
        pipeline.fail(file.fileId, FailureReason.fromCode(reason))
    }

    override fun discardResults(file: PolicyFileRef) = pipeline.discardResults(file.companyId, file.fileId)

    private fun <T> translated(step: () -> T): T = try {
        step()
    } catch (e: NotFoundException) {
        throw ApplicationFailure.newNonRetryableFailure(e.message, Failures.FILE_LEFT_DRAFT)
    } catch (e: UnprocessableFileException) {
        throw ApplicationFailure.newNonRetryableFailure(e.message, Failures.UNPROCESSABLE)
    }
}
