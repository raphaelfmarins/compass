package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.service.PolicyProcessingService
import ai.voxa.compass.service.RuleTranslationService
import io.temporal.activity.Activity
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.common.RetryOptions
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Duration

@ActivityInterface
interface RuleTranslationBackfillActivities {
    /** Translates the rules of every company that miss a translation; returns how many translations were stored. */
    fun translateMissingRules(): Int
}

/**
 * One-off maintenance: translates rules processed before translation was a processing step, or whose translation
 * failed. Started by hand (docs/deploy.md, Rule translation backfill); safe to run again.
 */
@WorkflowInterface
interface RuleTranslationBackfillWorkflow {
    @WorkflowMethod
    fun backfill()

    companion object {
        const val WORKFLOW_ID = "rule-translation-backfill"
    }
}

class RuleTranslationBackfillWorkflowImpl : RuleTranslationBackfillWorkflow {
    private val activities = Workflow.newActivityStub(
        RuleTranslationBackfillActivities::class.java,
        ActivityOptions.newBuilder()
            .setStartToCloseTimeout(Duration.ofHours(2))
            .setHeartbeatTimeout(Duration.ofMinutes(3))
            .setRetryOptions(RetryOptions.newBuilder().setInitialInterval(Duration.ofSeconds(30)).setMaximumAttempts(3).build())
            .build(),
    )

    override fun backfill() {
        val stored = activities.translateMissingRules()
        Workflow.getLogger(javaClass).info("Stored {} missing rule translations", stored)
    }
}

/** Translations already stored are kept, so a retry or a second run only translates what is still missing. */
@Component
@Profile(WORKER_PROFILE)
class RuleTranslationBackfillActivitiesImpl(
    private val processing: PolicyProcessingService,
    private val translations: RuleTranslationService,
) : RuleTranslationBackfillActivities {
    override fun translateMissingRules(): Int {
        val context = Activity.getExecutionContext()
        return processing.companyIds().sumOf { companyId ->
            translations.fillMissing(processing.allRules(companyId)) { context.heartbeat(null) }
        }
    }
}
