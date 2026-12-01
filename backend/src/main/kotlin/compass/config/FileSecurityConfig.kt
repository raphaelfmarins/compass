package compass.config

import compass.repository.DnsFirewallLinkReputation
import compass.repository.GuardDutyMalwareScan
import compass.repository.GuardrailInjectionDetector
import compass.repository.JndiCnameLookup
import compass.service.InjectionDetector
import compass.service.LinkReputation
import compass.service.MalwareScan
import compass.service.ScanStatus
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient
import software.amazon.awssdk.services.s3.S3Client

/** The processing-time file checks: GuardDuty, Bedrock Guardrails and DNS Firewall in AWS; pass-through locally. */
@Configuration
@Profile(WORKER_PROFILE)
class FileSecurityConfig(private val properties: FileSecurityProperties) {
    @Bean
    fun malwareScan(s3: S3Client, storage: StorageProperties): MalwareScan =
        if (properties.malwareScan) GuardDutyMalwareScan(s3, storage.bucket) else MalwareScan { _, _ -> ScanStatus.CLEAN }

    @Bean
    fun injectionDetector(storage: StorageProperties): InjectionDetector =
        if (properties.guardrailId.isBlank()) {
            InjectionDetector { false }
        } else {
            val client = BedrockRuntimeClient.builder().region(Region.of(storage.region)).build()
            GuardrailInjectionDetector(client, properties.guardrailId, properties.guardrailVersion)
        }

    @Bean
    fun linkReputation(): LinkReputation =
        if (properties.dnsFirewall) {
            DnsFirewallLinkReputation(JndiCnameLookup(properties.dnsTimeout), properties.blockedDomainSentinel)
        } else {
            LinkReputation { emptySet() }
        }
}
