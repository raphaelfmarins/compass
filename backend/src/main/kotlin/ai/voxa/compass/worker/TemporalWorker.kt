package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import io.temporal.client.WorkflowClient
import io.temporal.worker.WorkerFactory
import io.temporal.worker.WorkerOptions
import jakarta.annotation.PreDestroy
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.annotation.Profile
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/**
 * Polls the task queues once the app is ready and keeps the access sync and history retention schedules in place. The
 * rule translation and rule embeddings backfills are registered but only run when started by hand.
 */
@Component
@Profile(WORKER_PROFILE)
class TemporalWorker(
    client: WorkflowClient,
    private val policyFileActivities: PolicyFileActivities,
    private val publishActivities: PolicyPublishActivities,
    private val accessSyncActivities: AccessSyncActivities,
    private val accessSyncSchedule: AccessSyncSchedule,
    private val retentionActivities: HistoryRetentionActivities,
    private val retentionSchedule: HistoryRetentionSchedule,
    private val translationBackfillActivities: RuleTranslationBackfillActivities,
    private val indexBackfillActivities: RuleIndexBackfillActivities,
) {
    private val factory = WorkerFactory.newInstance(client)

    @EventListener(ApplicationReadyEvent::class)
    fun start() {
        factory.newWorker(TASK_QUEUE).apply {
            registerWorkflowImplementationTypes(
                PolicyFileProcessingWorkflowImpl::class.java,
                PolicyPublishWorkflowImpl::class.java,
                AccessSyncWorkflowImpl::class.java,
                HistoryRetentionWorkflowImpl::class.java,
                RuleTranslationBackfillWorkflowImpl::class.java,
                RuleIndexBackfillWorkflowImpl::class.java,
            )
            registerActivitiesImplementations(
                policyFileActivities, publishActivities, accessSyncActivities, retentionActivities, translationBackfillActivities,
            )
        }
        embeddingsWorker()
        factory.start()
        accessSyncSchedule.register()
        retentionSchedule.register()
    }

    /**
     * Only the activities that call the embeddings service, [MAX_CONCURRENT_INDEXING] at a time per worker task, so a
     * bulk upload or publish queues here instead of saturating the service's CPU.
     */
    private fun embeddingsWorker() {
        val options = WorkerOptions.newBuilder().setMaxConcurrentActivityExecutionSize(MAX_CONCURRENT_INDEXING).build()
        factory.newWorker(EMBEDDINGS_TASK_QUEUE, options).registerActivitiesImplementations(
            policyFileActivities, publishActivities, indexBackfillActivities,
        )
    }

    @PreDestroy
    fun stop() = factory.shutdown()

    private companion object {
        const val MAX_CONCURRENT_INDEXING = 1
    }
}
