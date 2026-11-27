package ai.voxa.compass.worker

import ai.voxa.compass.config.AccessSyncProperties
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.temporal.api.enums.v1.ScheduleOverlapPolicy
import io.temporal.client.schedules.Schedule
import io.temporal.client.schedules.ScheduleActionStartWorkflow
import io.temporal.client.schedules.ScheduleAlreadyRunningException
import io.temporal.client.schedules.ScheduleClient
import io.temporal.client.schedules.ScheduleHandle
import io.temporal.client.schedules.ScheduleUpdate
import io.temporal.client.schedules.ScheduleUpdateInput
import io.temporal.client.schedules.ScheduleDescription
import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.test.assertEquals

class AccessSyncScheduleTest {
    private val client = mockk<ScheduleClient>(relaxed = true)
    private val schedule = AccessSyncSchedule(client, AccessSyncProperties(Duration.ofHours(6)))

    @Test
    fun `creates a schedule that starts the access sync every interval, skipping overlaps`() {
        val created = slot<Schedule>()

        schedule.register()

        verify { client.createSchedule("access-sync", capture(created), any()) }
        val action = created.captured.action as ScheduleActionStartWorkflow
        assertEquals("AccessSyncWorkflow", action.workflowType)
        assertEquals(TASK_QUEUE, action.options.taskQueue)
        assertEquals(Duration.ofHours(6), created.captured.spec.intervals.single().every)
        assertEquals(ScheduleOverlapPolicy.SCHEDULE_OVERLAP_POLICY_SKIP, created.captured.policy?.overlap)
    }

    @Test
    fun `updates an existing schedule so a changed interval applies`() {
        val handle = mockk<ScheduleHandle>(relaxed = true)
        every { client.createSchedule(any(), any(), any()) } throws ScheduleAlreadyRunningException(null)
        every { client.getHandle("access-sync") } returns handle
        val updater = slot<io.temporal.workflow.Functions.Func1<ScheduleUpdateInput, ScheduleUpdate>>()

        schedule.register()

        verify { handle.update(capture(updater)) }
        val updated = updater.captured.apply(ScheduleUpdateInput(mockk<ScheduleDescription>()))
        assertEquals(Duration.ofHours(6), updated.schedule.spec.intervals.single().every)
    }
}
