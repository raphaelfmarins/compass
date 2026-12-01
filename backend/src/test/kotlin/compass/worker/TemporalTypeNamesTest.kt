package compass.worker

import io.temporal.common.metadata.POJOActivityInterfaceMetadata
import io.temporal.common.metadata.POJOWorkflowInterfaceMetadata
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/**
 * Running workflows and schedules reference these names, so renaming a class, method or package must not change them.
 */
class TemporalTypeNamesTest {
    @Test
    fun `workflow types keep their registered names`() {
        val names = listOf(
            PolicyFileProcessingWorkflow::class.java,
            PolicyPublishWorkflow::class.java,
            AccessSyncWorkflow::class.java,
            HistoryRetentionWorkflow::class.java,
            RuleTranslationBackfillWorkflow::class.java,
            RuleIndexBackfillWorkflow::class.java,
        ).map { POJOWorkflowInterfaceMetadata.newInstance(it).workflowMethod.get().name }

        assertEquals(
            listOf(
                "PolicyFileProcessingWorkflow",
                "PolicyPublishWorkflow",
                "AccessSyncWorkflow",
                "HistoryRetentionWorkflow",
                "RuleTranslationBackfillWorkflow",
                "RuleIndexBackfillWorkflow",
            ),
            names,
        )
    }

    @Test
    fun `activity types keep their registered names`() {
        val names = listOf(
            PolicyFileActivities::class.java,
            PolicyPublishActivities::class.java,
            AccessSyncActivities::class.java,
            HistoryRetentionActivities::class.java,
            RuleTranslationBackfillActivities::class.java,
            RuleIndexBackfillActivities::class.java,
        ).flatMap { type -> POJOActivityInterfaceMetadata.newInstance(type).methodsMetadata.map { it.activityTypeName } }

        assertEquals(
            setOf(
                "MalwareScanStatus", "ExtractText", "ScreenText", "SplitSections", "ExtractSections", "ExtractRules",
                "TranslateRules", "StoreRules", "StoreTranslatedRules", "StoreRulesToIndex", "IndexRules", "MarkIndexed",
                "BlockFile", "FailFile", "DiscardResults",
                "IndexDraftRules", "TranslateDraftRules", "CompletePublish",
                "CompaniesWithManagerGroups", "SyncMembership",
                "DeleteExpiredSituations",
                "TranslateMissingRules",
                "IndexMissingRules",
            ),
            names.toSet(),
        )
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun `task queues keep their names`() {
        assertEquals("compass", TASK_QUEUE)
        assertEquals("compass-embeddings", EMBEDDINGS_TASK_QUEUE)
    }
}
