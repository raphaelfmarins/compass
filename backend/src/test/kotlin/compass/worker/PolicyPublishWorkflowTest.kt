package compass.worker

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import io.temporal.client.WorkflowOptions
import io.temporal.failure.ApplicationFailure
import io.temporal.testing.WorkflowReplayer
import io.temporal.workflow.Workflow
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.UUID
import kotlin.test.assertEquals

class PolicyPublishWorkflowTest {
    private val env = testEnvironment()
    private val activities = mockk<PolicyPublishActivities>(relaxed = true)
    private val publish = PolicyPublishRef("company-1", UUID.randomUUID())
    private val workflowId = PolicyPublishWorkflow.workflowId(publish.versionId)

    init {
        env.newWorker(TASK_QUEUE).apply {
            registerWorkflowImplementationTypes(PolicyPublishWorkflowImpl::class.java)
            registerActivitiesImplementations(activities)
        }
        env.newWorker(EMBEDDINGS_TASK_QUEUE).registerActivitiesImplementations(activities)
        env.start()
    }

    @AfterEach
    fun close() = env.close()

    private fun run() = env.workflowClient
        .newWorkflowStub(PolicyPublishWorkflow::class.java, WorkflowOptions.newBuilder().setTaskQueue(TASK_QUEUE).setWorkflowId(workflowId).build())
        .publish(publish)

    @Test
    fun `indexes and translates the missing rules, then switches the live version`() {
        run()

        verifyOrder {
            activities.indexDraftRules(publish)
            activities.translateDraftRules(publish)
            activities.completePublish(publish)
        }
    }

    @Test
    fun `translation retries a few times, then never blocks the publish`() {
        every { activities.translateDraftRules(publish) } throws IllegalStateException("throttled")

        run()

        verify(exactly = 3) { activities.translateDraftRules(publish) }
        verify(exactly = 1) { activities.completePublish(publish) }
    }

    @Test
    fun `a version no longer being published while its rules are translated stops quietly`() {
        every { activities.translateDraftRules(publish) } throws
            ApplicationFailure.newNonRetryableFailure("Version is not being published", PolicyPublishWorkflow.NOT_PUBLISHING)

        run()

        verify(exactly = 1) { activities.translateDraftRules(publish) }
        verify(exactly = 0) { activities.completePublish(any()) }
    }

    @Test
    fun `indexing retries until the embeddings service is back, however long it takes`() {
        val down = IllegalStateException("embeddings unavailable")
        every { activities.indexDraftRules(publish) } throws down andThenThrows down andThenThrows down andThenThrows down andThenThrows
            down andThenThrows down andThenThrows down andThenThrows down andThen Unit

        run()

        verify(exactly = 9) { activities.indexDraftRules(publish) }
        verify(exactly = 1) { activities.completePublish(publish) }
    }

    @Test
    fun `a version no longer being published stops quietly`() {
        every { activities.indexDraftRules(publish) } throws
            ApplicationFailure.newNonRetryableFailure("Version is not being published", PolicyPublishWorkflow.NOT_PUBLISHING)

        run()

        verify(exactly = 1) { activities.indexDraftRules(publish) }
        verify(exactly = 0) { activities.completePublish(any()) }
    }

    @Test
    fun `an execution started before rule translation replays without translating`() {
        val replay = testEnvironment()
        try {
            WorkflowReplayer.replayWorkflowExecutionFromResource(
                "workflow-histories/policy-publish-before-rule-translation.json",
                replay,
                PolicyPublishWorkflowImpl::class.java,
            )
        } finally {
            replay.close()
        }
    }

    @Test
    fun `an execution of the current version replays`() {
        run()
        val history = env.workflowClient.fetchHistory(workflowId)

        val replay = testEnvironment()
        try {
            WorkflowReplayer.replayWorkflowExecution(history, replay, PolicyPublishWorkflowImpl::class.java)
        } finally {
            replay.close()
        }
    }
}

class TemporalPolicyPublishingTest {
    private val env = testEnvironment()
    private val versionId = UUID.randomUUID()

    init {
        env.newWorker(TASK_QUEUE).registerWorkflowImplementationTypes(SlowWorkflow::class.java)
        env.start()
        SlowWorkflow.started.clear()
    }

    @AfterEach
    fun close() = env.close()

    @Test
    fun `a second start while the publish runs joins it`() {
        val starter = TemporalPolicyPublishing(env.workflowClient)

        starter.start("company-1", versionId)
        starter.start("company-1", versionId)
        env.workflowClient.newUntypedWorkflowStub(PolicyPublishWorkflow.workflowId(versionId)).getResult(Void::class.java)

        assertEquals(listOf(PolicyPublishRef("company-1", versionId)), SlowWorkflow.started)
    }

    class SlowWorkflow : PolicyPublishWorkflow {
        override fun publish(publish: PolicyPublishRef) {
            started += publish
            Workflow.sleep(Duration.ofMinutes(10))
        }

        companion object {
            val started = mutableListOf<PolicyPublishRef>()
        }
    }
}
