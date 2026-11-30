package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.service.PolicyProcessingService
import ai.voxa.compass.service.RuleIndexing
import io.temporal.activity.Activity
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Duration

@ActivityInterface
interface RuleIndexBackfillActivities {
    /** Embeds the rules of every company that miss an embedding; returns how many were indexed. */
    fun indexMissingRules(): Int
}

/**
 * One-off maintenance: embeds rules whose indexing failed before it retried until done (e.g. the 2026-11-30 bulk
 * upload). Started by hand (docs/deploy.md, Rule embeddings backfill); safe to run again.
 */
@WorkflowInterface
interface RuleIndexBackfillWorkflow {
    @WorkflowMethod
    fun backfill()

    companion object {
        const val WORKFLOW_ID = "rule-index-backfill"
    }
}

class RuleIndexBackfillWorkflowImpl : RuleIndexBackfillWorkflow {
    private val activities = Workflow.newActivityStub(
        RuleIndexBackfillActivities::class.java,
        ActivityOptions.newBuilder()
            .setTaskQueue(EMBEDDINGS_TASK_QUEUE)
            .setStartToCloseTimeout(Duration.ofHours(2))
            .setHeartbeatTimeout(Duration.ofMinutes(3))
            .setRetryOptions(UntilDone.RETRY)
            .build(),
    )

    override fun backfill() {
        val indexed = activities.indexMissingRules()
        Workflow.getLogger(javaClass).info("Indexed {} rules missing an embedding", indexed)
    }
}

/** Rules that already have an embedding are skipped, so a retry or a second run only indexes what is still missing. */
@Component
@Profile(WORKER_PROFILE)
class RuleIndexBackfillActivitiesImpl(
    private val processing: PolicyProcessingService,
    private val indexing: RuleIndexing,
) : RuleIndexBackfillActivities {
    override fun indexMissingRules(): Int {
        val context = Activity.getExecutionContext()
        return alertingWhenStuck("rule_index_backfill", RuleIndexBackfillWorkflow.WORKFLOW_ID) {
            processing.companyIds().sumOf { companyId ->
                indexing.index(processing.allRules(companyId)) { _, _ -> context.heartbeat(null) }
            }
        }
    }
}
