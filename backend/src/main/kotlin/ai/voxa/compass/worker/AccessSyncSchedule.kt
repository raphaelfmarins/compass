package ai.voxa.compass.worker

import ai.voxa.compass.config.AccessSyncProperties
import ai.voxa.compass.config.WORKER_PROFILE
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
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component

/** Keeps the Temporal schedule that runs the access sync every ACCESS_SYNC_INTERVAL. */
@Component
@Profile(WORKER_PROFILE)
class AccessSyncSchedule(private val schedules: ScheduleClient, private val properties: AccessSyncProperties) {
    /** Creates the schedule, or updates it so a changed interval applies. */
    fun register() {
        val schedule = schedule()
        try {
            schedules.createSchedule(SCHEDULE_ID, schedule, ScheduleOptions.newBuilder().build())
        } catch (e: ScheduleAlreadyRunningException) {
            schedules.getHandle(SCHEDULE_ID).update { ScheduleUpdate(schedule) }
        }
    }

    private fun schedule(): Schedule = Schedule.newBuilder()
        .setAction(
            ScheduleActionStartWorkflow.newBuilder()
                .setWorkflowType(AccessSyncWorkflow::class.java)
                .setOptions(WorkflowOptions.newBuilder().setWorkflowId(WORKFLOW_ID).setTaskQueue(TASK_QUEUE).build())
                .build(),
        )
        .setSpec(ScheduleSpec.newBuilder().setIntervals(listOf(ScheduleIntervalSpec(properties.interval))).build())
        .setPolicy(SchedulePolicy.newBuilder().setOverlap(ScheduleOverlapPolicy.SCHEDULE_OVERLAP_POLICY_SKIP).build())
        .build()

    companion object {
        const val SCHEDULE_ID = "access-sync"
        const val WORKFLOW_ID = "access-sync"
    }
}
