package ai.voxa.compass.worker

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
}

data class PolicyFileRef(val companyId: String, val fileId: UUID)

@ActivityInterface
interface PolicyFileActivities {
    /** Returns the storage key of the extracted sections. */
    fun extractSections(file: PolicyFileRef): String

    /** Returns the storage key of the extracted rules. */
    fun extractRules(file: PolicyFileRef, sectionsKey: String): String

    fun storeRules(file: PolicyFileRef, rulesKey: String)

    fun failFile(file: PolicyFileRef, error: String)

    fun discardResults(file: PolicyFileRef)
}

/** One run per uploaded file: text, sections, rules, then the processed status. */
@WorkflowInterface
interface PolicyFileProcessingWorkflow {
    @WorkflowMethod
    fun process(file: PolicyFileRef)

    companion object {
        fun workflowId(fileId: UUID) = "policy-file-$fileId"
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
    private val ruleActivities = Workflow.newActivityStub(
        PolicyFileActivities::class.java,
        ActivityOptions.newBuilder()
            .setStartToCloseTimeout(Duration.ofMinutes(30))
            .setHeartbeatTimeout(Duration.ofMinutes(3))
            .setRetryOptions(retry)
            .build(),
    )

    override fun process(file: PolicyFileRef) {
        try {
            val sectionsKey = activities.extractSections(file)
            val rulesKey = ruleActivities.extractRules(file, sectionsKey)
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

    private fun failFile(file: PolicyFileRef, error: String) {
        try {
            activities.failFile(file, error)
        } catch (e: ActivityFailure) {
            Workflow.getLogger(javaClass).warn("Could not mark policy file {} as failed", file.fileId)
        }
    }
}
