package compass.worker

import compass.domain.policy.BlockReason
import compass.domain.policy.FailureReason
import compass.service.ScanStatus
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

    /** The file cannot be processed; the message is the [FailureReason] name. */
    const val UNPROCESSABLE = "Unprocessable"
}

data class PolicyFileRef(val companyId: String, val fileId: UUID)

@ActivityInterface
interface PolicyFileActivities {
    fun malwareScanStatus(file: PolicyFileRef): ScanStatus

    /** Returns the storage key of the extracted, cleaned text. */
    fun extractText(file: PolicyFileRef): String

    /** Returns why the file must be blocked, or null when the text is safe to send to the rule model. */
    fun screenText(file: PolicyFileRef, textKey: String): BlockReason?

    /** Returns the storage key of the sections of the screened text. */
    fun splitSections(file: PolicyFileRef, textKey: String): String

    /**
     * The step before file security: text and sections in one go, without screening. Kept only for executions
     * started before that change (see [PolicyFileProcessingWorkflowImpl]); remove it once none can still run.
     */
    fun extractSections(file: PolicyFileRef): String

    /** Returns the storage key of the extracted rules. */
    fun extractRules(file: PolicyFileRef, sectionsKey: String): String

    /** Returns the storage key of the translations of the extracted rules into the other UI languages. */
    fun translateRules(file: PolicyFileRef, rulesKey: String): String

    fun storeRules(file: PolicyFileRef, rulesKey: String)

    /** Stores the rules with their translations; marks the file processed. */
    fun storeTranslatedRules(file: PolicyFileRef, rulesKey: String, translationsKey: String)

    /** Stores the rules, with their translations when [translationsKey] is set; the file stays processing until [markIndexed]. */
    fun storeRulesToIndex(file: PolicyFileRef, rulesKey: String, translationsKey: String?)

    /** Embeds the stored rules for retrieval (embeddings service); heartbeats after every batch. */
    fun indexRules(file: PolicyFileRef)

    /** Marks the file processed once its rules are indexed. */
    fun markIndexed(file: PolicyFileRef)

    fun blockFile(file: PolicyFileRef, reason: BlockReason)

    /** [reason] is a [FailureReason] name; it stays a string so executions started before codes keep working. */
    fun failFile(file: PolicyFileRef, reason: String)

    fun discardResults(file: PolicyFileRef)
}

/**
 * One run per uploaded file: malware scan, text, screening, sections, rules, rule translations, rule embeddings, then
 * the processed status.
 */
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

    /**
     * Executions started before [INDEX_BEFORE_PROCESSED_CHANGE] index after the file is processed, with a few retries;
     * a failure leaves the rules for the next publish.
     */
    private val indexActivities = Workflow.newActivityStub(
        PolicyFileActivities::class.java,
        ActivityOptions.newBuilder()
            .setStartToCloseTimeout(Duration.ofMinutes(15))
            .setRetryOptions(RetryOptions.newBuilder().setInitialInterval(Duration.ofSeconds(5)).setMaximumAttempts(3).build())
            .build(),
    )

    /**
     * The embeddings service runs on CPU and is shared with managers' questions: indexing waits its turn on its own
     * task queue and retries until it succeeds, so the file reaches 100% only with its rules indexed.
     */
    private val untilIndexed = Workflow.newActivityStub(
        PolicyFileActivities::class.java,
        ActivityOptions.newBuilder()
            .setTaskQueue(EMBEDDINGS_TASK_QUEUE)
            .setStartToCloseTimeout(Duration.ofMinutes(30))
            .setHeartbeatTimeout(Duration.ofMinutes(3))
            .setRetryOptions(UntilDone.RETRY)
            .build(),
    )

    /**
     * Every change to the steps is versioned (docs/deploy.md, Running workflows): executions started before a change replay
     * and finish on the old path, new ones take the new path.
     */
    override fun process(file: PolicyFileRef) {
        try {
            val version = Workflow.getVersion(FILE_SECURITY_CHANGE, Workflow.DEFAULT_VERSION, FILE_SECURITY_VERSION)
            val sectionsKey = if (version == Workflow.DEFAULT_VERSION) {
                activities.extractSections(file)
            } else {
                screenedSections(file) ?: return
            }
            val rulesKey = modelActivities.extractRules(file, sectionsKey)
            when {
                Workflow.getVersion(RULE_TRANSLATION_CHANGE, Workflow.DEFAULT_VERSION, RULE_TRANSLATION_VERSION) == Workflow.DEFAULT_VERSION -> {
                    activities.storeRules(file, rulesKey)
                    indexAfterProcessed(file)
                }
                Workflow.getVersion(INDEX_BEFORE_PROCESSED_CHANGE, Workflow.DEFAULT_VERSION, INDEX_BEFORE_PROCESSED_VERSION) == Workflow.DEFAULT_VERSION -> {
                    storeTranslatedRules(file, rulesKey)
                    indexAfterProcessed(file)
                }
                else -> {
                    activities.storeRulesToIndex(file, rulesKey, translate(file, rulesKey))
                    untilIndexed.indexRules(file)
                    activities.markIndexed(file)
                }
            }
        } catch (e: ActivityFailure) {
            val cause = e.cause as? ApplicationFailure
            when (cause?.type) {
                Failures.FILE_LEFT_DRAFT -> Unit
                Failures.UNPROCESSABLE -> failFile(file, cause.originalMessage)
                else -> failFile(file, FailureReason.PROCESSING_FAILED)
            }
        } finally {
            activities.discardResults(file)
        }
    }

    /** Malware scan, text and screening; returns the sections key, or null when the file was blocked or failed. */
    private fun screenedSections(file: PolicyFileRef): String? {
        if (!passesMalwareScan(file)) return null
        val textKey = activities.extractText(file)
        val blocked = modelActivities.screenText(file, textKey)
        if (blocked != null) {
            activities.blockFile(file, blocked)
            return null
        }
        return activities.splitSections(file, textKey)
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
                    failFile(file, FailureReason.UNSCANNABLE)
                    return false
                }
                ScanStatus.PENDING -> {
                    if (Workflow.currentTimeMillis() >= deadline) {
                        failFile(file, FailureReason.SCAN_TIMEOUT)
                        return false
                    }
                    Workflow.sleep(PolicyFileProcessingWorkflow.SCAN_POLL_INTERVAL)
                }
            }
        }
    }

    /**
     * Translation never blocks the file: when it keeps failing, the rules are stored untranslated and show in their
     * original language until the publish workflow translates them, the file is processed again or the backfill runs
     * (docs/deploy.md).
     */
    private fun storeTranslatedRules(file: PolicyFileRef, rulesKey: String) {
        val translationsKey = translate(file, rulesKey)
        if (translationsKey == null) {
            activities.storeRules(file, rulesKey)
        } else {
            activities.storeTranslatedRules(file, rulesKey, translationsKey)
        }
    }

    /** Returns the translations key, or null when translation kept failing. */
    private fun translate(file: PolicyFileRef, rulesKey: String): String? = try {
        modelActivities.translateRules(file, rulesKey)
    } catch (e: ActivityFailure) {
        if ((e.cause as? ApplicationFailure)?.type == Failures.FILE_LEFT_DRAFT) throw e
        Workflow.getLogger(javaClass).warn("Could not translate the rules of policy file {}", file.fileId)
        null
    }

    /** Old paths: the file stays processed when indexing fails; publishing indexes what is still missing. */
    private fun indexAfterProcessed(file: PolicyFileRef) {
        if (Workflow.getVersion(RULE_EMBEDDINGS_CHANGE, Workflow.DEFAULT_VERSION, RULE_EMBEDDINGS_VERSION) == Workflow.DEFAULT_VERSION) return
        try {
            indexActivities.indexRules(file)
        } catch (e: ActivityFailure) {
            Workflow.getLogger(javaClass).warn("Could not index the rules of policy file {}", file.fileId)
        }
    }

    private companion object {
        /** Malware scan, hidden-text screening and link checks before rule extraction. */
        const val FILE_SECURITY_CHANGE = "file-security"
        const val FILE_SECURITY_VERSION = 1

        /** Rule embeddings after the rules are stored. */
        const val RULE_EMBEDDINGS_CHANGE = "rule-embeddings"
        const val RULE_EMBEDDINGS_VERSION = 1

        /** Rule translations into the other UI languages before the file is marked processed. */
        const val RULE_TRANSLATION_CHANGE = "rule-translation"
        const val RULE_TRANSLATION_VERSION = 1

        /** Rule embeddings before the file is marked processed, retried until they succeed, on [EMBEDDINGS_TASK_QUEUE]. */
        const val INDEX_BEFORE_PROCESSED_CHANGE = "index-before-processed"
        const val INDEX_BEFORE_PROCESSED_VERSION = 1
    }

    private fun failFile(file: PolicyFileRef, reason: FailureReason) = failFile(file, reason.name)

    private fun failFile(file: PolicyFileRef, reason: String) {
        try {
            activities.failFile(file, reason)
        } catch (e: ActivityFailure) {
            Workflow.getLogger(javaClass).warn("Could not mark policy file {} as failed", file.fileId)
        }
    }
}
