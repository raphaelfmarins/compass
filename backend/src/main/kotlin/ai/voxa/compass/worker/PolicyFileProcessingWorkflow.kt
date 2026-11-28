package ai.voxa.compass.worker

import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.service.ScanStatus
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.common.RetryOptions
import io.temporal.failure.ActivityFailure
import io.temporal.failure.ApplicationFailure
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import java.time.Duration
import java.util.UUID

const val TASK_QUEUE = "compass"

/** Failure types the activities raise for errors that retrying cannot fix. */
object Failures {
    /** The file was removed or replaced, or the draft discarded: stop quietly. */
    const val FILE_LEFT_DRAFT = "FileLeftDraft"

    /** The file cannot be processed; the message is shown to Admin. */
    const val UNPROCESSABLE = "Unprocessable"

    const val RETRIES_EXHAUSTED_MESSAGE = "Processing failed; replace the file to try again"
    const val UNSCANNABLE_MESSAGE = "The file could not be scanned for malware; replace it to try again"
    const val SCAN_TIMEOUT_MESSAGE = "The malware scan took too long; replace the file to try again"
}

data class PolicyFileRef(val companyId: String, val fileId: UUID)

@ActivityInterface
interface PolicyFileActivities {
    fun malwareScanStatus(file: PolicyFileRef): ScanStatus

    /** Returns the storage key of the extracted, cleaned text. */
    fun extractText(file: PolicyFileRef): String

    /** Returns why the file must be blocked, or null when the text is safe to send to the rule model. */
    fun screenText(file: PolicyFileRef, textKey: String): BlockReason?

    /** Returns the storage key of the extracted sections. */
    fun extractSections(file: PolicyFileRef, textKey: String): String

    /** Returns the storage key of the extracted rules. */
    fun extractRules(file: PolicyFileRef, sectionsKey: String): String

    fun storeRules(file: PolicyFileRef, rulesKey: String)

    fun blockFile(file: PolicyFileRef, reason: BlockReason)

    fun failFile(file: PolicyFileRef, error: String)

    fun discardResults(file: PolicyFileRef)
}

/** One run per uploaded file: malware scan, text, screening, sections, rules, then the processed status. */
@WorkflowInterface
interface PolicyFileProcessingWorkflow {
    @WorkflowMethod
    fun process(file: PolicyFileRef)

    companion object {
        fun workflowId(fileId: UUID) = "policy-file-$fileId"

        /** GuardDuty usually tags an object within seconds to a few minutes. */
        val SCAN_POLL_INTERVAL: Duration = Duration.ofSeconds(10)
        val SCAN_TIMEOUT: Duration = Duration.ofMinutes(30)
    }
}

class PolicyFileProcessingWorkflowImpl : PolicyFileProcessingWorkflow {
    private val retry = RetryOptions.newBuilder()
        .setInitialInterval(Duration.ofSeconds(2))
        .setBackoffCoefficient(2.0)
        .setMaximumInterval(Duration.ofMinutes(1))
        .setMaximumAttempts(5)
        .build()

    private val activities = Workflow.newActivityStub(
        PolicyFileActivities::class.java,
        ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofMinutes(5)).setRetryOptions(retry).build(),
    )

    /** Model calls take long; the activity heartbeats after every chunk. */
    private val modelActivities = Workflow.newActivityStub(
        PolicyFileActivities::class.java,
        ActivityOptions.newBuilder()
            .setStartToCloseTimeout(Duration.ofMinutes(30))
            .setHeartbeatTimeout(Duration.ofMinutes(3))
            .setRetryOptions(retry)
            .build(),
    )

    override fun process(file: PolicyFileRef) {
        try {
            if (!passesMalwareScan(file)) return
            val textKey = activities.extractText(file)
            val blocked = modelActivities.screenText(file, textKey)
            if (blocked != null) {
                activities.blockFile(file, blocked)
                return
            }
            val sectionsKey = activities.extractSections(file, textKey)
            val rulesKey = modelActivities.extractRules(file, sectionsKey)
            activities.storeRules(file, rulesKey)
            // Embeddings seam: index the stored rules here once the manager answer pipeline is approved.
        } catch (e: ActivityFailure) {
            val cause = e.cause as? ApplicationFailure
            when (cause?.type) {
                Failures.FILE_LEFT_DRAFT -> Unit
                Failures.UNPROCESSABLE -> failFile(file, cause.originalMessage)
                else -> failFile(file, Failures.RETRIES_EXHAUSTED_MESSAGE)
            }
        } finally {
            activities.discardResults(file)
        }
    }

    /** Waits for the scan result; blocks the file on malware. Returns true when processing can go on. */
    private fun passesMalwareScan(file: PolicyFileRef): Boolean {
        val deadline = Workflow.currentTimeMillis() + PolicyFileProcessingWorkflow.SCAN_TIMEOUT.toMillis()
        while (true) {
            when (activities.malwareScanStatus(file)) {
                ScanStatus.CLEAN -> return true
                ScanStatus.THREATS_FOUND -> {
                    activities.blockFile(file, BlockReason.MALWARE)
                    return false
                }
                ScanStatus.UNSCANNABLE -> {
                    failFile(file, Failures.UNSCANNABLE_MESSAGE)
                    return false
                }
                ScanStatus.PENDING -> {
                    if (Workflow.currentTimeMillis() >= deadline) {
                        failFile(file, Failures.SCAN_TIMEOUT_MESSAGE)
                        return false
                    }
                    Workflow.sleep(PolicyFileProcessingWorkflow.SCAN_POLL_INTERVAL)
                }
            }
        }
    }

    private fun failFile(file: PolicyFileRef, error: String) {
        try {
            activities.failFile(file, error)
        } catch (e: ActivityFailure) {
            Workflow.getLogger(javaClass).warn("Could not mark policy file {} as failed", file.fileId)
        }
    }
}
