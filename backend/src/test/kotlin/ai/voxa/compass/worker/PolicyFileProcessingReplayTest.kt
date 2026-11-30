package ai.voxa.compass.worker

import ai.voxa.compass.service.ScanStatus
import io.mockk.every
import io.mockk.mockk
import io.temporal.client.WorkflowOptions
import io.temporal.testing.WorkflowReplayer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID

/** Deploys must not break running executions: recorded histories replay on the current workflow code. */
class PolicyFileProcessingReplayTest {
    private val env = testEnvironment()

    @AfterEach
    fun close() = env.close()

    @Test
    fun `an execution started before file security replays on the old path`() {
        WorkflowReplayer.replayWorkflowExecutionFromResource(
            "workflow-histories/policy-file-processing-before-file-security.json",
            env,
            PolicyFileProcessingWorkflowImpl::class.java,
        )
    }

    @Test
    fun `an execution started before rule embeddings replays without indexing`() {
        WorkflowReplayer.replayWorkflowExecutionFromResource(
            "workflow-histories/policy-file-processing-before-rule-embeddings.json",
            env,
            PolicyFileProcessingWorkflowImpl::class.java,
        )
    }

    @Test
    fun `an execution started before rule translation replays without translating`() {
        WorkflowReplayer.replayWorkflowExecutionFromResource(
            "workflow-histories/policy-file-processing-before-rule-translation.json",
            env,
            PolicyFileProcessingWorkflowImpl::class.java,
        )
    }

    @Test
    fun `an execution started before indexing came first replays with indexing after the processed status`() {
        WorkflowReplayer.replayWorkflowExecutionFromResource(
            "workflow-histories/policy-file-processing-before-index-before-processed.json",
            env,
            PolicyFileProcessingWorkflowImpl::class.java,
        )
    }

    @Test
    fun `an execution whose indexing failed before it retried until done replays and completes`() {
        WorkflowReplayer.replayWorkflowExecutionFromResource(
            "workflow-histories/policy-file-processing-before-index-before-processed-indexing-failed.json",
            env,
            PolicyFileProcessingWorkflowImpl::class.java,
        )
    }

    @Test
    fun `an execution of the current version replays`() {
        val activities = mockk<PolicyFileActivities>(relaxed = true)
        val file = PolicyFileRef("company-1", UUID.randomUUID())
        every { activities.malwareScanStatus(file) } returns ScanStatus.CLEAN
        every { activities.extractText(file) } returns "text-key"
        every { activities.screenText(file, "text-key") } returns null
        every { activities.splitSections(file, "text-key") } returns "sections-key"
        every { activities.extractRules(file, "sections-key") } returns "rules-key"
        every { activities.translateRules(file, "rules-key") } returns "translations-key"
        env.newWorker(TASK_QUEUE).apply {
            registerWorkflowImplementationTypes(PolicyFileProcessingWorkflowImpl::class.java)
            registerActivitiesImplementations(activities)
        }
        env.newWorker(EMBEDDINGS_TASK_QUEUE).registerActivitiesImplementations(activities)
        env.start()
        val id = PolicyFileProcessingWorkflow.workflowId(file.fileId)
        env.workflowClient.newWorkflowStub(
            PolicyFileProcessingWorkflow::class.java,
            WorkflowOptions.newBuilder().setTaskQueue(TASK_QUEUE).setWorkflowId(id).build(),
        ).process(file)

        val history = env.workflowClient.fetchHistory(id)

        val replay = testEnvironment()
        try {
            WorkflowReplayer.replayWorkflowExecution(history, replay, PolicyFileProcessingWorkflowImpl::class.java)
        } finally {
            replay.close()
        }
    }
}
