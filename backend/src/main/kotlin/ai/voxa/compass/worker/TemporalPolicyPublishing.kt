package ai.voxa.compass.worker

import ai.voxa.compass.service.PolicyPublishing
import io.temporal.client.WorkflowClient
import io.temporal.client.WorkflowExecutionAlreadyStarted
import io.temporal.client.WorkflowOptions
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.UUID

/** Starts the publish workflow of a draft; one workflow id per version, so a second start joins the running one. */
@Component
class TemporalPolicyPublishing(private val client: WorkflowClient) : PolicyPublishing {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun start(companyId: String, versionId: UUID) {
        val options = WorkflowOptions.newBuilder()
            .setWorkflowId(PolicyPublishWorkflow.workflowId(versionId))
            .setTaskQueue(TASK_QUEUE)
            .build()
        try {
            val workflow = client.newWorkflowStub(PolicyPublishWorkflow::class.java, options)
            WorkflowClient.start(workflow::publish, PolicyPublishRef(companyId, versionId))
        } catch (e: WorkflowExecutionAlreadyStarted) {
            log.info("Publish of version {} already started", versionId)
        }
    }
}
