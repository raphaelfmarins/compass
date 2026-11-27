package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.service.ManagerAccessService
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.common.RetryOptions
import io.temporal.failure.ActivityFailure
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Duration

@ActivityInterface
interface AccessSyncActivities {
    fun companiesWithManagerGroups(): List<String>

    fun syncMembership(companyId: String)
}

/** Re-reads the members of every company's enabled manager groups; started by the access sync schedule. */
@WorkflowInterface
interface AccessSyncWorkflow {
    @WorkflowMethod
    fun sync()
}

class AccessSyncWorkflowImpl : AccessSyncWorkflow {
    private val activities = Workflow.newActivityStub(
        AccessSyncActivities::class.java,
        ActivityOptions.newBuilder()
            .setStartToCloseTimeout(Duration.ofMinutes(5))
            .setRetryOptions(RetryOptions.newBuilder().setMaximumAttempts(3).build())
            .build(),
    )

    /** A failing company does not stop the others; it is retried at the next run. */
    override fun sync() {
        activities.companiesWithManagerGroups().forEach { companyId ->
            try {
                activities.syncMembership(companyId)
            } catch (e: ActivityFailure) {
                Workflow.getLogger(javaClass).warn("Access sync failed for company {}", companyId)
            }
        }
    }
}

@Component
@Profile(WORKER_PROFILE)
class AccessSyncActivitiesImpl(private val access: ManagerAccessService) : AccessSyncActivities {
    override fun companiesWithManagerGroups(): List<String> = access.companiesWithManagerGroups()

    override fun syncMembership(companyId: String) = access.syncMembership(companyId)
}
