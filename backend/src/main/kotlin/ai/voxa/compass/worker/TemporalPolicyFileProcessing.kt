package ai.voxa.compass.worker

import ai.voxa.compass.service.PolicyFileProcessing
import ai.voxa.compass.service.PolicyProcessingService
import io.temporal.api.enums.v1.WorkflowIdReusePolicy
import io.temporal.client.WorkflowClient
import io.temporal.client.WorkflowExecutionAlreadyStarted
import io.temporal.client.WorkflowOptions
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.UUID

/** Starts one processing workflow per uploaded file. */
@Component
class TemporalPolicyFileProcessing(
    private val client: WorkflowClient,
    private val processing: PolicyProcessingService,
) : PolicyFileProcessing {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun start(companyId: String, fileId: UUID) {
        val options = WorkflowOptions.newBuilder()
            .setWorkflowId(PolicyFileProcessingWorkflow.workflowId(fileId))
            .setTaskQueue(TASK_QUEUE)
            .setWorkflowIdReusePolicy(WorkflowIdReusePolicy.WORKFLOW_ID_REUSE_POLICY_REJECT_DUPLICATE)
            .build()
        try {
            val workflow = client.newWorkflowStub(PolicyFileProcessingWorkflow::class.java, options)
            WorkflowClient.start(workflow::process, PolicyFileRef(companyId, fileId))
        } catch (e: WorkflowExecutionAlreadyStarted) {
            log.info("Processing of policy file {} already started", fileId)
        } catch (e: RuntimeException) {
            // The upload is already stored; a failed status lets Admin replace the file instead of waiting forever.
            log.error("Could not start processing of policy file {}", fileId, e)
            processing.fail(fileId, START_FAILED_MESSAGE)
        }
    }

    private companion object {
        const val START_FAILED_MESSAGE = "Processing could not start; replace the file to try again"
    }
}
