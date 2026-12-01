package compass.worker

import compass.config.WORKER_PROFILE
import compass.service.NotFoundException
import compass.service.PolicyPublishService
import io.temporal.activity.Activity
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.common.RetryOptions
import io.temporal.failure.ActivityFailure
import io.temporal.failure.ApplicationFailure
import io.temporal.failure.CanceledFailure
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Duration
import java.util.UUID

/** Payloads carry only ids; the requested dates and the publisher stay on the draft in the database. */
data class PolicyPublishRef(val companyId: String, val versionId: UUID)

@ActivityInterface
interface PolicyPublishActivities {
    /** Embeds the publishing draft's rules that miss an embedding (embeddings service); heartbeats after every batch. */
    fun indexDraftRules(publish: PolicyPublishRef)

    /** Translates the publishing draft's rules that miss a translation; heartbeats after every model call. */
    fun translateDraftRules(publish: PolicyPublishRef)

    /** Activates the draft with the requested dates. */
    fun completePublish(publish: PolicyPublishRef)
}

/**
 * One run per publish of a draft: index the rules still missing an embedding, translate those still missing a
 * translation, then switch the live version. Indexing and the switch retry until they succeed, so a publish never ends
 * half done; translation retries a few times and never blocks it. The Admin sees the progress on the draft.
 */
@WorkflowInterface
interface PolicyPublishWorkflow {
    @WorkflowMethod
    fun publish(publish: PolicyPublishRef)

    companion object {
        fun workflowId(versionId: UUID) = "policy-publish-$versionId"

        /** Rule translations filled before the switch (docs/deploy.md, Running workflows). */
        const val RULE_TRANSLATION_CHANGE = "rule-translation"
        const val RULE_TRANSLATION_VERSION = 1

        /** The version is no longer being published (already live, or the request was dropped): stop quietly. */
        const val NOT_PUBLISHING = "NotPublishing"
    }
}

class PolicyPublishWorkflowImpl : PolicyPublishWorkflow {
    private val indexing = Workflow.newActivityStub(
        PolicyPublishActivities::class.java,
        ActivityOptions.newBuilder()
            .setTaskQueue(EMBEDDINGS_TASK_QUEUE)
            .setStartToCloseTimeout(Duration.ofHours(1))
            .setHeartbeatTimeout(Duration.ofMinutes(3))
            .setRetryOptions(UntilDone.RETRY)
            .build(),
    )

    /**
     * A few spaced attempts, so model throttling has time to pass, within a total budget: the draft stays locked while
     * it publishes, so translation holds it for at most [TRANSLATION_BUDGET].
     */
    private val translating = Workflow.newActivityStub(
        PolicyPublishActivities::class.java,
        ActivityOptions.newBuilder()
            .setStartToCloseTimeout(Duration.ofMinutes(15))
            .setScheduleToCloseTimeout(TRANSLATION_BUDGET)
            .setHeartbeatTimeout(Duration.ofMinutes(3))
            .setRetryOptions(RetryOptions.newBuilder().setInitialInterval(Duration.ofSeconds(30)).setMaximumAttempts(3).build())
            .build(),
    )

    private val activities = Workflow.newActivityStub(
        PolicyPublishActivities::class.java,
        ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofMinutes(1)).setRetryOptions(UntilDone.RETRY).build(),
    )

    /** Executions started before [PolicyPublishWorkflow.RULE_TRANSLATION_CHANGE] replay and finish without translating. */
    override fun publish(publish: PolicyPublishRef) {
        try {
            indexing.indexDraftRules(publish)
            val version = Workflow.getVersion(
                PolicyPublishWorkflow.RULE_TRANSLATION_CHANGE,
                Workflow.DEFAULT_VERSION,
                PolicyPublishWorkflow.RULE_TRANSLATION_VERSION,
            )
            if (version != Workflow.DEFAULT_VERSION) translateMissing(publish)
            activities.completePublish(publish)
        } catch (e: ActivityFailure) {
            if ((e.cause as? ApplicationFailure)?.type != PolicyPublishWorkflow.NOT_PUBLISHING) throw e
            Workflow.getLogger(javaClass).info("Version {} is no longer being published", publish.versionId)
        }
    }

    /** A rule left untranslated shows in its original language until a later publish or the backfill translates it. */
    private fun translateMissing(publish: PolicyPublishRef) = try {
        translating.translateDraftRules(publish)
    } catch (e: ActivityFailure) {
        if (e.cause is CanceledFailure || (e.cause as? ApplicationFailure)?.type == PolicyPublishWorkflow.NOT_PUBLISHING) throw e
        Workflow.getLogger(javaClass).warn("Could not translate every rule of version {}", publish.versionId)
    }

    private companion object {
        val TRANSLATION_BUDGET: Duration = Duration.ofMinutes(30)
    }
}

@Component
@Profile(WORKER_PROFILE)
class PolicyPublishActivitiesImpl(private val service: PolicyPublishService) : PolicyPublishActivities {
    override fun indexDraftRules(publish: PolicyPublishRef) {
        val context = Activity.getExecutionContext()
        alertingWhenStuck(PUBLISH_EVENT, publish.versionId) {
            notPublishingStops { service.indexMissingRules(publish.companyId, publish.versionId) { context.heartbeat(null) } }
        }
    }

    override fun translateDraftRules(publish: PolicyPublishRef) {
        val context = Activity.getExecutionContext()
        notPublishingStops { service.translateMissingRules(publish.companyId, publish.versionId) { context.heartbeat(null) } }
    }

    override fun completePublish(publish: PolicyPublishRef) = alertingWhenStuck(PUBLISH_EVENT, publish.versionId) {
        notPublishingStops { service.complete(publish.companyId, publish.versionId) }
    }

    private fun <T> notPublishingStops(step: () -> T): T = try {
        step()
    } catch (e: NotFoundException) {
        throw ApplicationFailure.newNonRetryableFailure(e.message, PolicyPublishWorkflow.NOT_PUBLISHING)
    }

    private companion object {
        const val PUBLISH_EVENT = "policy_publish"
    }
}
