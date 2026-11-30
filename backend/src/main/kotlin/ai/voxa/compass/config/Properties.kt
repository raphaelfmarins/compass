package ai.voxa.compass.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties("compass.storage")
data class StorageProperties(
    val bucket: String,
    val region: String,
    /** Set only for S3-compatible local storage; AWS S3 is used when empty. */
    val endpoint: String? = null,
    /** Static keys for local storage; the AWS default credentials chain is used when empty. */
    val accessKeyId: String? = null,
    val secretAccessKey: String? = null,
    val downloadUrlTtl: Duration = Duration.ofMinutes(5),
)

@ConfigurationProperties("compass.security")
data class SecurityProperties(
    val companyClaim: String,
    val rolesClaim: String,
    val nameClaim: String,
    val emailClaim: String = "email",
)

/**
 * The customer's directory. `provider` is `configured` (demo groups below, for local and demo runs)
 * or `google` (Google Directory API, read-only, through a service account with domain-wide delegation).
 */
@ConfigurationProperties("compass.directory")
data class DirectoryProperties(
    val provider: String = "configured",
    val groups: List<Group> = emptyList(),
    val google: Google = Google(),
) {
    data class Group(val email: String, val name: String, val members: List<Member> = emptyList())

    data class Member(val email: String, val name: String)

    data class Google(
        /** Service account key JSON. */
        val credentials: String = "",
        /** Workspace admin the service account acts as. */
        val adminSubject: String = "",
        val customer: String = "my_customer",
        val apiUrl: String = "https://admin.googleapis.com",
    )
}

/** Local dev server by default; Temporal Cloud when an API key is set. */
@ConfigurationProperties("compass.temporal")
data class TemporalProperties(
    val target: String,
    val namespace: String,
    val apiKey: String? = null,
)

@ConfigurationProperties("compass.access-sync")
data class AccessSyncProperties(val interval: Duration = Duration.ofHours(6))

/**
 * File security checks during processing. Each AWS check is off unless configured, for local runs without AWS:
 * then every file counts as clean, without hidden instructions and with safe links.
 */
@ConfigurationProperties("compass.file-security")
data class FileSecurityProperties(
    /** Wait for GuardDuty Malware Protection for S3 to tag each original. */
    val malwareScan: Boolean = false,
    /** Bedrock guardrail with the prompt-attack filter; checked when an id is set. */
    val guardrailId: String = "",
    val guardrailVersion: String = "DRAFT",
    /** Check link domains against the Route 53 Resolver DNS Firewall of the VPC. */
    val dnsFirewall: Boolean = false,
    /** The CNAME the DNS Firewall answers for blocked domains. */
    val blockedDomainSentinel: String = "blocked.compass.invalid",
    val dnsTimeout: Duration = Duration.ofSeconds(2),
)

/**
 * The manager answer pipeline's prompts from the prompt registry (`prompts/`). [model] overrides the prompts' model
 * when set; [readingModel] and [answerModel] override it for one step.
 */
@ConfigurationProperties("compass.assist")
data class AssistProperties(
    val readingPrompt: String,
    val answerPrompt: String,
    val translationPrompt: String,
    val model: String? = null,
    val readingModel: String? = null,
    val answerModel: String? = null,
    /** Reply texts in another language than the manager's: model calls at a time, and how long a reply waits for them. */
    val translationParallelism: Int = 4,
    val translationTimeout: Duration = Duration.ofSeconds(20),
)

/** Rule translation while a file is processed and in the backfill: at most [parallelism] model calls at a time (Bedrock quota). */
@ConfigurationProperties("compass.rule-translation")
data class RuleTranslationProperties(val parallelism: Int = 8)

/**
 * Claude on the Anthropic API, used by a model step only when its provider flag is `anthropic`: the API key (a
 * secret, never printed) and each step's Anthropic model id.
 */
@ConfigurationProperties("compass.anthropic")
data class AnthropicProperties(
    val apiKey: String = "",
    val readingModel: String = DEFAULT_ANTHROPIC_MODEL,
    val answerModel: String = DEFAULT_ANTHROPIC_MODEL,
    val ruleExtractionModel: String = DEFAULT_ANTHROPIC_MODEL,
) {
    override fun toString() =
        "AnthropicProperties(apiKey=${if (apiKey.isBlank()) "" else "***"}, readingModel=$readingModel, answerModel=$answerModel, ruleExtractionModel=$ruleExtractionModel)"

    private companion object {
        const val DEFAULT_ANTHROPIC_MODEL = "claude-haiku-4-5"
    }
}

/** OpenFeature flag values by flag key (e.g. `reading-provider`), served by the in-memory provider. */
@ConfigurationProperties("compass.flags")
data class FlagProperties(val values: Map<String, String> = emptyMap())

/**
 * The internal embeddings service (voyage-4-nano). Indexing rules is CPU inference, so it gets a generous [timeout];
 * a manager's question gets a short [queryTimeout], after which rules are ranked without similarity.
 */
@ConfigurationProperties("compass.embeddings")
data class EmbeddingsProperties(
    val url: String,
    val timeout: Duration = Duration.ofSeconds(60),
    val queryTimeout: Duration = Duration.ofSeconds(3),
)

/**
 * Manager history encryption: company data keys wrapped by the KMS key [kmsKeyArn] in AWS. Without it (local runs),
 * by [localKey] (base64, 32 bytes), or by a fixed local-only key when that is empty too.
 */
@ConfigurationProperties("compass.history")
data class HistoryProperties(val kmsKeyArn: String = "", val localKey: String = "")

/** The active prompt version from the prompt registry (`prompts/`); [model] overrides the prompt's model when set. */
@ConfigurationProperties("compass.rule-extraction")
data class RuleExtractionProperties(
    val prompt: String,
    val model: String? = null,
)
