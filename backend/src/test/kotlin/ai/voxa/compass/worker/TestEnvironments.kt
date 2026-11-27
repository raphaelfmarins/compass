package ai.voxa.compass.worker

import ai.voxa.compass.config.TemporalConfig
import ai.voxa.compass.config.TemporalProperties
import io.temporal.client.WorkflowClientOptions
import io.temporal.testing.TestEnvironmentOptions
import io.temporal.testing.TestWorkflowEnvironment

/** In-memory Temporal with time skipping and the app's data converter. */
fun testEnvironment(): TestWorkflowEnvironment = TestWorkflowEnvironment.newInstance(
    TestEnvironmentOptions.newBuilder()
        .setWorkflowClientOptions(
            WorkflowClientOptions.newBuilder()
                .setDataConverter(TemporalConfig(TemporalProperties("unused", "default")).temporalDataConverter())
                .build(),
        )
        .build(),
)
