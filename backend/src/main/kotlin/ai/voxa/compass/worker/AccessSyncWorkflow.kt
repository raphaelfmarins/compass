package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.service.DirectoryRoleService
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityMethod
import io.temporal.activity.ActivityOptions
import io.temporal.common.RetryOptions
import io.temporal.failure.ActivityFailure
import io.temporal.failure.ApplicationFailure
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Duration

/** Activity type names are kept from the first version, so runs in flight during a deploy still replay. */
@ActivityInterface
interface AccessSyncActivities {
    @ActivityMethod(name = "CompaniesWithManagerGroups")
    fun companiesToSync(): List<String>

    @ActivityMethod(name = "SyncMembership")
    fun sync(companyId: String)
}

/** Re-reads every company's admin groups and enabled manager groups; started by the access sync schedule. */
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
        activities.companiesToSync().forEach { companyId ->
            try {
                activities.sync(companyId)
            } catch (e: ActivityFailure) {
                Workflow.getLogger(javaClass).error("event=access_sync_failed company={} cause={}", companyId, (e.cause as? ApplicationFailure)?.type)
            }
        }
    }
}

@Component
@Profile(WORKER_PROFILE)
class AccessSyncActivitiesImpl(private val roles: DirectoryRoleService) : AccessSyncActivities {
    override fun companiesToSync(): List<String> = roles.companiesToSync()

    override fun sync(companyId: String) = roles.sync(companyId)
}
