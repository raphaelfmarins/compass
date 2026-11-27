package ai.voxa.compass.worker

import ai.voxa.compass.config.TemporalConfig
import ai.voxa.compass.config.TemporalProperties
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import io.temporal.client.WorkflowClientOptions
import io.temporal.client.WorkflowOptions
import io.temporal.failure.ApplicationFailure
import io.temporal.testing.TestEnvironmentOptions
import io.temporal.testing.TestWorkflowEnvironment
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.UUID

class PolicyFileProcessingWorkflowTest {
    private val env = testEnvironment()
    private val activities = mockk<PolicyFileActivities>(relaxed = true)
    private val file = PolicyFileRef("company-1", UUID.randomUUID())

    init {
        env.newWorker(TASK_QUEUE).apply {
            registerWorkflowImplementationTypes(PolicyFileProcessingWorkflowImpl::class.java)
            registerActivitiesImplementations(activities)
        }
        env.start()
    }

    @AfterEach
    fun close() = env.close()

    private fun process() = env.workflowClient
        .newWorkflowStub(
            PolicyFileProcessingWorkflow::class.java,
            WorkflowOptions.newBuilder().setTaskQueue(TASK_QUEUE).setWorkflowId(PolicyFileProcessingWorkflow.workflowId(file.fileId)).build(),
        )
        .process(file)

    @Test
    fun `runs the steps passing storage keys, then discards intermediate results`() {
        every { activities.extractSections(file) } returns "sections-key"
        every { activities.extractRules(file, "sections-key") } returns "rules-key"

        process()

        verifyOrder {
            activities.extractSections(file)
            activities.extractRules(file, "sections-key")
            activities.storeRules(file, "rules-key")
            activities.discardResults(file)
        }
        verify(exactly = 0) { activities.failFile(any(), any()) }
    }

    @Test
    fun `an unprocessable file fails with its short error`() {
        every { activities.extractSections(file) } throws
            ApplicationFailure.newNonRetryableFailure("Could not read text from this file", Failures.UNPROCESSABLE)

        process()

        verify(exactly = 1) { activities.extractSections(file) }
        verify { activities.failFile(file, "Could not read text from this file") }
        verify(exactly = 0) { activities.extractRules(any(), any()) }
        verify { activities.discardResults(file) }
    }

    @Test
    fun `a file that left the draft stops without a status change`() {
        every { activities.extractSections(file) } returns "sections-key"
        every { activities.extractRules(file, "sections-key") } throws
            ApplicationFailure.newNonRetryableFailure("File not found in the draft", Failures.FILE_LEFT_DRAFT)

        process()

        verify(exactly = 0) { activities.failFile(any(), any()) }
        verify(exactly = 0) { activities.storeRules(any(), any()) }
    }

    @Test
    fun `transient errors are retried, then the file fails`() {
        every { activities.extractSections(file) } throws IllegalStateException("S3 unavailable")

        process()

        verify(exactly = 5) { activities.extractSections(file) }
        verify { activities.failFile(file, Failures.RETRIES_EXHAUSTED_MESSAGE) }
    }

    @Test
    fun `a transient error that recovers completes the file`() {
        every { activities.extractSections(file) } throws IllegalStateException("throttled") andThen "sections-key"
        every { activities.extractRules(file, "sections-key") } returns "rules-key"

        process()

        verify { activities.storeRules(file, "rules-key") }
        verify(exactly = 0) { activities.failFile(any(), any()) }
    }

    @Test
    fun `the workflow completes even when marking the file failed is not possible`() {
        every { activities.extractSections(file) } throws
            ApplicationFailure.newNonRetryableFailure("The file has no readable text", Failures.UNPROCESSABLE)
        every { activities.failFile(any(), any()) } throws
            ApplicationFailure.newNonRetryableFailure("File not found in the draft", Failures.FILE_LEFT_DRAFT)

        process()

        verify { activities.discardResults(file) }
    }
}
