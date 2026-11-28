package ai.voxa.compass.config

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.KotlinModule
import io.temporal.client.WorkflowClient
import io.temporal.client.WorkflowClientOptions
import io.temporal.client.schedules.ScheduleClient
import io.temporal.client.schedules.ScheduleClientOptions
import io.temporal.common.converter.DataConverter
import io.temporal.common.converter.DefaultDataConverter
import io.temporal.common.converter.JacksonJsonPayloadConverter
import io.temporal.serviceclient.WorkflowServiceStubs
import io.temporal.serviceclient.WorkflowServiceStubsOptions
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** The api and the workers run the same app; the `worker` profile also polls the task queue. */
const val WORKER_PROFILE = "worker"

/**
 * Clients for the local dev server or Temporal Cloud. Connections are lazy, so the api starts without Temporal.
 * Payloads carry only ids and storage keys, never document text or personal data.
 */
@Configuration
class TemporalConfig(private val properties: TemporalProperties) {
    @Bean(destroyMethod = "shutdown")
    fun workflowServiceStubs(): WorkflowServiceStubs {
        val options = WorkflowServiceStubsOptions.newBuilder().setTarget(properties.target)
        properties.apiKey?.takeIf { it.isNotBlank() }?.let { apiKey ->
            options.setEnableHttps(true).addApiKey { apiKey }
        }
        return WorkflowServiceStubs.newServiceStubs(options.build())
    }

    /**
     * Temporal's JSON converter (Jackson 2) with Kotlin support, so payloads can be Kotlin data classes.
     * Unknown properties (computed ones, or fields added by a newer deploy) are ignored when reading.
     */
    @Bean
    fun temporalDataConverter(): DataConverter {
        val mapper = JacksonJsonPayloadConverter.newDefaultObjectMapper()
            .registerModule(KotlinModule.Builder().build())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
        return DefaultDataConverter.newDefaultInstance().withPayloadConverterOverrides(JacksonJsonPayloadConverter(mapper))
    }

    @Bean
    fun workflowClient(stubs: WorkflowServiceStubs, dataConverter: DataConverter): WorkflowClient =
        WorkflowClient.newInstance(
            stubs,
            WorkflowClientOptions.newBuilder()
                .setNamespace(properties.namespace)
                .setDataConverter(dataConverter)
                .build(),
        )

    @Bean
    fun scheduleClient(stubs: WorkflowServiceStubs, dataConverter: DataConverter): ScheduleClient =
        ScheduleClient.newInstance(
            stubs,
            ScheduleClientOptions.newBuilder()
                .setNamespace(properties.namespace)
                .setDataConverter(dataConverter)
                .build(),
        )
}
