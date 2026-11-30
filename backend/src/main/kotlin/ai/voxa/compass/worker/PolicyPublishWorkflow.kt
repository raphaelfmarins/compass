package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.service.NotFoundException
import ai.voxa.compass.service.PolicyPublishService
import io.temporal.activity.Activity
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.failure.ActivityFailure
import io.temporal.failure.ApplicationFailure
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

    /** Activates the draft with the requested dates. */
    fun completePublish(publish: PolicyPublishRef)
}

/**
 * One run per publish of a draft: index the rules still missing an embedding, then switch the live version. Every
 * step retries until it succeeds, so a publish never ends half done; the Admin sees the progress on the draft.
 */
@WorkflowInterface
interface PolicyPublishWorkflow {
    @WorkflowMethod
    fun publish(publish: PolicyPublishRef)

    companion object {
        fun workflowId(versionId: UUID) = "policy-publish-$versionId"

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

    private val activities = Workflow.newActivityStub(
        PolicyPublishActivities::class.java,
        ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofMinutes(1)).setRetryOptions(UntilDone.RETRY).build(),
    )

    override fun publish(publish: PolicyPublishRef) {
        try {
            indexing.indexDraftRules(publish)
            activities.completePublish(publish)
        } catch (e: ActivityFailure) {
            if ((e.cause as? ApplicationFailure)?.type != PolicyPublishWorkflow.NOT_PUBLISHING) throw e
            Workflow.getLogger(javaClass).info("Version {} is no longer being published", publish.versionId)
        }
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
