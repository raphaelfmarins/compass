package ai.voxa.compass.worker

import ai.voxa.compass.service.DirectoryRoleService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.temporal.client.WorkflowOptions
import io.temporal.testing.TestWorkflowEnvironment
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class AccessSyncWorkflowTest {
    private val env = testEnvironment()
    private val roles = mockk<DirectoryRoleService>(relaxed = true)

    init {
        env.newWorker(TASK_QUEUE).apply {
            registerWorkflowImplementationTypes(AccessSyncWorkflowImpl::class.java)
            registerActivitiesImplementations(AccessSyncActivitiesImpl(roles))
        }
        env.start()
    }

    @AfterEach
    fun close() = env.close()

    private fun sync() = env.workflowClient
        .newWorkflowStub(AccessSyncWorkflow::class.java, WorkflowOptions.newBuilder().setTaskQueue(TASK_QUEUE).build())
        .sync()

    @Test
    fun `syncs every company to sync`() {
        every { roles.companiesToSync() } returns listOf("company-1", "company-2")

        sync()

        verify { roles.sync("company-1") }
        verify { roles.sync("company-2") }
    }

    @Test
    fun `a failing company does not stop the others`() {
        every { roles.companiesToSync() } returns listOf("company-1", "company-2")
        every { roles.sync("company-1") } throws IllegalStateException("directory unavailable")

        sync()

        verify(exactly = 3) { roles.sync("company-1") }
        verify { roles.sync("company-2") }
    }
}
