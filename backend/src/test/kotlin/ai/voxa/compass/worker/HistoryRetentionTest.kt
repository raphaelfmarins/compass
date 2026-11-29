package ai.voxa.compass.worker

import ai.voxa.compass.service.HistoryRetentionService
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.temporal.api.enums.v1.ScheduleOverlapPolicy
import io.temporal.client.WorkflowOptions
import io.temporal.client.schedules.Schedule
import io.temporal.client.schedules.ScheduleActionStartWorkflow
import io.temporal.client.schedules.ScheduleAlreadyRunningException
import io.temporal.client.schedules.ScheduleClient
import io.temporal.client.schedules.ScheduleHandle
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration
import kotlin.test.assertEquals

class HistoryRetentionTest {
    private val env = testEnvironment()
    private val retention = mockk<HistoryRetentionService>()

    init {
        env.newWorker(TASK_QUEUE).apply {
            registerWorkflowImplementationTypes(HistoryRetentionWorkflowImpl::class.java)
            registerActivitiesImplementations(HistoryRetentionActivitiesImpl(retention))
        }
        env.start()
    }

    @AfterEach
    fun close() = env.close()

    @Test
    fun `the workflow deletes situations past retention`() {
        every { retention.deleteExpired() } returns 2

        env.workflowClient
            .newWorkflowStub(HistoryRetentionWorkflow::class.java, WorkflowOptions.newBuilder().setTaskQueue(TASK_QUEUE).build())
            .purge()

        verify(exactly = 1) { retention.deleteExpired() }
    }

    @Test
    fun `a daily schedule starts it, skipping overlaps, and is updated when it exists`() {
        val client = mockk<ScheduleClient>(relaxed = true)
        val created = slot<Schedule>()

        HistoryRetentionSchedule(client).register()

        verify { client.createSchedule("history-retention", capture(created), any()) }
        val action = created.captured.action as ScheduleActionStartWorkflow
        assertEquals("HistoryRetentionWorkflow", action.workflowType)
        assertEquals(Duration.ofDays(1), created.captured.spec.intervals.single().every)
        assertEquals(ScheduleOverlapPolicy.SCHEDULE_OVERLAP_POLICY_SKIP, created.captured.policy?.overlap)

        val handle = mockk<ScheduleHandle>(relaxed = true)
        every { client.createSchedule(any(), any(), any()) } throws ScheduleAlreadyRunningException(null)
        every { client.getHandle("history-retention") } returns handle
        HistoryRetentionSchedule(client).register()
        verify { handle.update(any()) }
    }
}
