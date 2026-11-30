package ai.voxa.compass.worker

import ai.voxa.compass.domain.policy.FailureReason
import ai.voxa.compass.service.PolicyProcessingService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.temporal.client.WorkflowClient
import io.temporal.client.WorkflowStub
import io.temporal.testing.TestWorkflowEnvironment
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals

class TemporalPolicyFileProcessingTest {
    private val env = testEnvironment()
    private val processing = mockk<PolicyProcessingService>(relaxed = true)
    private val fileId = UUID.randomUUID()

    init {
        env.newWorker(TASK_QUEUE).registerWorkflowImplementationTypes(RecordingWorkflow::class.java)
        env.start()
        RecordingWorkflow.processed.clear()
    }

    @AfterEach
    fun close() = env.close()

    @Test
    fun `starts one workflow per file on the task queue`() {
        val starter = TemporalPolicyFileProcessing(env.workflowClient, processing)

        starter.start("company-1", fileId)
        starter.start("company-1", fileId)
        env.workflowClient.newUntypedWorkflowStub(PolicyFileProcessingWorkflow.workflowId(fileId)).getResult(Void::class.java)

        assertEquals(listOf(PolicyFileRef("company-1", fileId)), RecordingWorkflow.processed)
        verify(exactly = 0) { processing.fail(any(), any()) }
    }

    @Test
    fun `fails the file when the workflow cannot start`() {
        val client = mockk<WorkflowClient>()
        every { client.newWorkflowStub(PolicyFileProcessingWorkflow::class.java, any<io.temporal.client.WorkflowOptions>()) } throws
            IllegalStateException("Temporal unavailable")

        TemporalPolicyFileProcessing(client, processing).start("company-1", fileId)

        verify { processing.fail(fileId, FailureReason.PROCESSING_FAILED) }
    }

    class RecordingWorkflow : PolicyFileProcessingWorkflow {
        override fun process(file: PolicyFileRef) {
            processed += file
        }

        companion object {
            val processed = mutableListOf<PolicyFileRef>()
        }
    }
}
