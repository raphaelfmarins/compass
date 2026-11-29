package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import ai.voxa.compass.service.HistoryRetentionService
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.api.enums.v1.ScheduleOverlapPolicy
import io.temporal.client.WorkflowOptions
import io.temporal.client.schedules.Schedule
import io.temporal.client.schedules.ScheduleActionStartWorkflow
import io.temporal.client.schedules.ScheduleAlreadyRunningException
import io.temporal.client.schedules.ScheduleClient
import io.temporal.client.schedules.ScheduleIntervalSpec
import io.temporal.client.schedules.ScheduleOptions
import io.temporal.client.schedules.SchedulePolicy
import io.temporal.client.schedules.ScheduleSpec
import io.temporal.client.schedules.ScheduleUpdate
import io.temporal.common.RetryOptions
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.time.Duration

@ActivityInterface
interface HistoryRetentionActivities {
    /** Returns how many situations were deleted. */
    fun deleteExpiredSituations(): Int
}

/** Deletes manager situations past retention (12 months without activity); started daily by its schedule. */
@WorkflowInterface
interface HistoryRetentionWorkflow {
    @WorkflowMethod
    fun purge()
}

class HistoryRetentionWorkflowImpl : HistoryRetentionWorkflow {
    private val activities = Workflow.newActivityStub(
        HistoryRetentionActivities::class.java,
        ActivityOptions.newBuilder()
            .setStartToCloseTimeout(Duration.ofMinutes(10))
            .setRetryOptions(RetryOptions.newBuilder().setMaximumAttempts(3).build())
            .build(),
    )

    override fun purge() {
        val deleted = activities.deleteExpiredSituations()
        Workflow.getLogger(javaClass).info("Deleted {} situations past retention", deleted)
    }
}

@Component
@Profile(WORKER_PROFILE)
class HistoryRetentionActivitiesImpl(private val retention: HistoryRetentionService) : HistoryRetentionActivities {
    override fun deleteExpiredSituations(): Int = retention.deleteExpired()
}

/** Keeps the daily Temporal schedule of the retention workflow. */
@Component
@Profile(WORKER_PROFILE)
class HistoryRetentionSchedule(private val schedules: ScheduleClient) {
    fun register() {
        val schedule = Schedule.newBuilder()
            .setAction(
                ScheduleActionStartWorkflow.newBuilder()
                    .setWorkflowType(HistoryRetentionWorkflow::class.java)
                    .setOptions(WorkflowOptions.newBuilder().setWorkflowId(WORKFLOW_ID).setTaskQueue(TASK_QUEUE).build())
                    .build(),
            )
            .setSpec(ScheduleSpec.newBuilder().setIntervals(listOf(ScheduleIntervalSpec(INTERVAL))).build())
            .setPolicy(SchedulePolicy.newBuilder().setOverlap(ScheduleOverlapPolicy.SCHEDULE_OVERLAP_POLICY_SKIP).build())
            .build()
        try {
            schedules.createSchedule(SCHEDULE_ID, schedule, ScheduleOptions.newBuilder().build())
        } catch (e: ScheduleAlreadyRunningException) {
            schedules.getHandle(SCHEDULE_ID).update { ScheduleUpdate(schedule) }
        }
    }

    companion object {
        const val SCHEDULE_ID = "history-retention"
        const val WORKFLOW_ID = "history-retention"
        val INTERVAL: Duration = Duration.ofDays(1)
    }
}
