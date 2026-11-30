package ai.voxa.compass.worker

import ai.voxa.compass.config.WORKER_PROFILE
import io.temporal.client.WorkflowClient
import io.temporal.worker.WorkerFactory
import jakarta.annotation.PreDestroy
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.annotation.Profile
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component

/**
 * Polls the task queue once the app is ready and keeps the access sync and history retention schedules in place. The
 * rule translation backfill is registered but only runs when started by hand.
 */
@Component
@Profile(WORKER_PROFILE)
class TemporalWorker(
    client: WorkflowClient,
    private val policyFileActivities: PolicyFileActivities,
    private val accessSyncActivities: AccessSyncActivities,
    private val accessSyncSchedule: AccessSyncSchedule,
    private val retentionActivities: HistoryRetentionActivities,
    private val retentionSchedule: HistoryRetentionSchedule,
    private val translationBackfillActivities: RuleTranslationBackfillActivities,
) {
    private val factory = WorkerFactory.newInstance(client)

    @EventListener(ApplicationReadyEvent::class)
    fun start() {
        factory.newWorker(TASK_QUEUE).apply {
            registerWorkflowImplementationTypes(
                PolicyFileProcessingWorkflowImpl::class.java,
                AccessSyncWorkflowImpl::class.java,
                HistoryRetentionWorkflowImpl::class.java,
                RuleTranslationBackfillWorkflowImpl::class.java,
            )
            registerActivitiesImplementations(policyFileActivities, accessSyncActivities, retentionActivities, translationBackfillActivities)
        }
        factory.start()
        accessSyncSchedule.register()
        retentionSchedule.register()
    }

    @PreDestroy
    fun stop() = factory.shutdown()
}
