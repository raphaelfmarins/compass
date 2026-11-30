package ai.voxa.compass.worker

import ai.voxa.compass.domain.policy.BlockReason
import ai.voxa.compass.service.ScanStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import io.temporal.client.WorkflowOptions
import io.temporal.failure.ApplicationFailure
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
        env.newWorker(EMBEDDINGS_TASK_QUEUE).registerActivitiesImplementations(activities)
        env.start()
        every { activities.malwareScanStatus(file) } returns ScanStatus.CLEAN
        every { activities.extractText(file) } returns "text-key"
        every { activities.screenText(file, "text-key") } returns null
        every { activities.splitSections(file, "text-key") } returns "sections-key"
        every { activities.extractRules(file, "sections-key") } returns "rules-key"
        every { activities.translateRules(file, "rules-key") } returns "translations-key"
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
    fun `scans, screens and extracts passing storage keys, then discards intermediate results`() {
        process()

        verifyOrder {
            activities.malwareScanStatus(file)
            activities.extractText(file)
            activities.screenText(file, "text-key")
            activities.splitSections(file, "text-key")
            activities.extractRules(file, "sections-key")
            activities.translateRules(file, "rules-key")
            activities.storeRulesToIndex(file, "rules-key", "translations-key")
            activities.indexRules(file)
            activities.markIndexed(file)
            activities.discardResults(file)
        }
        verify(exactly = 0) { activities.storeTranslatedRules(any(), any(), any()) }
        verify(exactly = 0) { activities.failFile(any(), any()) }
        verify(exactly = 0) { activities.blockFile(any(), any()) }
    }

    @Test
    fun `when translation keeps failing, the file is processed with its rules untranslated`() {
        every { activities.translateRules(file, "rules-key") } throws IllegalStateException("model unavailable")

        process()

        verify(exactly = 5) { activities.translateRules(file, "rules-key") }
        verify { activities.storeRulesToIndex(file, "rules-key", null) }
        verify { activities.markIndexed(file) }
        verify(exactly = 0) { activities.failFile(any(), any()) }
    }

    @Test
    fun `a file that left the draft while its rules were translated stops`() {
        every { activities.translateRules(file, "rules-key") } throws
            ApplicationFailure.newNonRetryableFailure("File not found in the draft", Failures.FILE_LEFT_DRAFT)

        process()

        verify(exactly = 0) { activities.storeRulesToIndex(any(), any(), any()) }
        verify(exactly = 0) { activities.failFile(any(), any()) }
        verify { activities.discardResults(file) }
    }

    @Test
    fun `indexing retries until the embeddings service is back, and only then is the file processed`() {
        every { activities.indexRules(file) } throws IllegalStateException("embeddings unavailable") andThenThrows
            IllegalStateException("embeddings unavailable") andThenThrows IllegalStateException("embeddings unavailable") andThenThrows
            IllegalStateException("embeddings unavailable") andThenThrows IllegalStateException("embeddings unavailable") andThenThrows
            IllegalStateException("embeddings unavailable") andThen Unit

        process()

        verify(exactly = 7) { activities.indexRules(file) }
        verifyOrder {
            activities.storeRulesToIndex(file, "rules-key", "translations-key")
            activities.indexRules(file)
            activities.markIndexed(file)
        }
        verify(exactly = 0) { activities.failFile(any(), any()) }
    }

    @Test
    fun `a file that left the draft while its rules were indexed stops`() {
        every { activities.indexRules(file) } throws
            ApplicationFailure.newNonRetryableFailure("File not found in the draft", Failures.FILE_LEFT_DRAFT)

        process()

        verify(exactly = 1) { activities.indexRules(file) }
        verify(exactly = 0) { activities.markIndexed(any()) }
        verify(exactly = 0) { activities.failFile(any(), any()) }
        verify { activities.discardResults(file) }
    }

    @Test
    fun `waits for the malware scan result before reading the file`() {
        every { activities.malwareScanStatus(file) } returnsMany listOf(ScanStatus.PENDING, ScanStatus.PENDING, ScanStatus.CLEAN)

        process()

        verify(exactly = 3) { activities.malwareScanStatus(file) }
        verify { activities.storeRulesToIndex(file, "rules-key", "translations-key") }
    }

    @Test
    fun `malware blocks the file and stops processing`() {
        every { activities.malwareScanStatus(file) } returns ScanStatus.THREATS_FOUND

        process()

        verify { activities.blockFile(file, BlockReason.MALWARE) }
        verify(exactly = 0) { activities.extractText(any()) }
        verify { activities.discardResults(file) }
    }

    @Test
    fun `a file the scanner cannot scan fails`() {
        every { activities.malwareScanStatus(file) } returns ScanStatus.UNSCANNABLE

        process()

        verify { activities.failFile(file, "UNSCANNABLE") }
        verify(exactly = 0) { activities.extractText(any()) }
    }

    @Test
    fun `a scan that never finishes fails the file after the timeout`() {
        every { activities.malwareScanStatus(file) } returns ScanStatus.PENDING

        process()

        verify { activities.failFile(file, "SCAN_TIMEOUT") }
        verify(exactly = 0) { activities.extractText(any()) }
    }

    @Test
    fun `hidden instructions block the file before any rule extraction`() {
        val reason = BlockReason(BlockReason.Kind.HIDDEN_INSTRUCTIONS, 3)
        every { activities.screenText(file, "text-key") } returns reason

        process()

        verify { activities.blockFile(file, reason) }
        verify(exactly = 0) { activities.splitSections(any(), any()) }
        verify(exactly = 0) { activities.extractRules(any(), any()) }
        verify { activities.discardResults(file) }
    }

    @Test
    fun `an unprocessable file fails with its reason`() {
        every { activities.extractText(file) } throws
            ApplicationFailure.newNonRetryableFailure("UNREADABLE", Failures.UNPROCESSABLE)

        process()

        verify(exactly = 1) { activities.extractText(file) }
        verify { activities.failFile(file, "UNREADABLE") }
        verify(exactly = 0) { activities.extractRules(any(), any()) }
        verify { activities.discardResults(file) }
    }

    @Test
    fun `a file that left the draft stops without a status change`() {
        every { activities.extractRules(file, "sections-key") } throws
            ApplicationFailure.newNonRetryableFailure("File not found in the draft", Failures.FILE_LEFT_DRAFT)

        process()

        verify(exactly = 0) { activities.failFile(any(), any()) }
        verify(exactly = 0) { activities.storeRulesToIndex(any(), any(), any()) }
    }

    @Test
    fun `transient errors are retried, then the file fails`() {
        every { activities.extractText(file) } throws IllegalStateException("S3 unavailable")

        process()

        verify(exactly = 5) { activities.extractText(file) }
        verify { activities.failFile(file, "PROCESSING_FAILED") }
    }

    @Test
    fun `a transient error that recovers completes the file`() {
        every { activities.extractText(file) } throws IllegalStateException("throttled") andThen "text-key"

        process()

        verify { activities.markIndexed(file) }
        verify(exactly = 0) { activities.failFile(any(), any()) }
    }

    @Test
    fun `the workflow completes even when marking the file failed is not possible`() {
        every { activities.extractText(file) } throws
            ApplicationFailure.newNonRetryableFailure("NO_TEXT", Failures.UNPROCESSABLE)
        every { activities.failFile(any(), any()) } throws
            ApplicationFailure.newNonRetryableFailure("File not found in the draft", Failures.FILE_LEFT_DRAFT)

        process()

        verify { activities.discardResults(file) }
    }
}
