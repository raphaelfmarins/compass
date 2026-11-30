# Compass backend

Kotlin + Spring Boot REST API implementing the Manager and Admin contract in [`docs/api/openapi.yaml`](../docs/api/openapi.yaml), and the Temporal workers. Both are the same app: the `worker` Spring profile (`SPRING_PROFILES_ACTIVE=worker`) also polls the Temporal task queue `compass`, deployed as a separate service.

## Layers

| Package | Responsibility |
|---|---|
| `domain` | Pure business rules: policy versions, drafts, file processing, rule precedence, per-country rollouts (`policy`); manager access via Google groups (`access`); manager situations, All situations ordering, pseudonyms and link safety (`situation`); the answer pipeline's rules: location resolution, reply assembly, source view (`assist`). No framework code. |
| `service` | Use cases, transactions and ports (`FileStorage`, `ProcessingStorage`, `TextExtractor`, `RuleExtractor`, `PolicyFileProcessing`, `DirectoryGroups`). |
| `controller` | REST endpoints (`/api/admin/**`, `/api/me`, `/api/situations/**`, `/api/sources/**`, `/api/locations`), DTOs, server-sent replies and RFC 9457 problem responses. |
| `worker` | Temporal workflows and activities (inbound, like `controller`), the workflow starter and the access sync schedule. |
| `repository` | Outbound adapters: PostgreSQL via Spring Data JPA (maps domain ↔ entities), S3, Google Directory API and its configured stub, Apache Tika, the language model (Spring AI). |
| `config` | Security, storage, Temporal and model clients, typed properties. |

Each aggregate (a company's policy, a company's manager access) is loaded, changed in the domain and saved inside one transaction, serialised per company with a Postgres advisory lock. Every table carries `company_id`.

## Integration points

- **Upload checks** (api, before anything is stored): `FileInspection` checks the real type by magic bytes, the 50 MB limit, password protection, macros, embedded executables or OLE objects and zip bombs. Rejected files are not stored; `POST /draft/files` returns them with a reason, `PUT /draft/files/{id}` answers 422 with `reason`. Every rejection is recorded in `file_security_finding` (never file content).
- **Policy file processing**: uploads call `PolicyFileProcessing.start(companyId, fileId)` after commit, which starts `PolicyFileProcessingWorkflow` (id `policy-file-{fileId}`, one per file). Activities, in order: wait for the malware scan (polls the `GuardDutyMalwareScanStatus` tag every 10 s, up to 30 min; malware → `BLOCKED` and every stored version of the original deleted), read the original and extract its text by page with Apache Tika, stripping zero-width, bidi and Unicode tag characters (progress 10), screen the text (Bedrock Guardrails prompt-attack filter per page → `BLOCKED` "Hidden instructions found on page N"; link domains checked against the VPC's DNS Firewall, unsafe links stored on the file; 25), split it into sections (40), extract rules with the language model chunk by chunk (90), store them through `PolicyProcessingService.complete` (100, `PROCESSED`). Unreadable files fail at once with a short error; transient errors are retried 5 times with backoff, then the file is `FAILED`. A file that left the draft stops the workflow quietly.
- **No document text in Temporal**: workflows carry only ids and S3 keys. Text, sections, rules and rule translations pass between activities as JSON under `{companyId}/processing/{fileId}/`, deleted when the workflow ends. Logs never carry file content or links (the DNS check logs only how many domains timed out).
- **Rule translation**: after extraction, the `rule-translation` workflow step translates each rule into the UI languages other than its own (`RuleTranslationService`, `compass.rule-translation.parallelism` calls at a time, default 8); the translations are stored in `rule_translation` with the rules when the file is marked processed. A rule kept at publish gets the stored translations of the rule with the same text, in the publish transaction. If the step keeps failing, the file is processed with untranslated rules. The Admin Rules list only reads stored translations. Backfill: `RuleTranslationBackfillWorkflow` (`docs/deploy.md`).
- **Coverage gap**: once no draft file is queued or processing, `Policy.coverageGap()` lists the countries without a rule of subject `hr contact for sensitive cases` (any topic). Publishing then needs a `gapFix` (`KEEP_PREVIOUS` or `SET_HERE`), applied in the same transaction as version-level rules that carry over to later drafts until a file covers them.
- **Rule extraction**: Spring AI with Amazon Bedrock (Converse), Claude Haiku. The prompt, model and settings live together in the prompt registry, [`src/main/resources/prompts/`](src/main/resources/prompts/) (one file per version). `RULE_EXTRACTION_PROMPT` selects the version, `RULE_EXTRACTION_MODEL` overrides its model (e.g. a regional inference profile). Rules are kept only for BR, FR and US. Since v5 each rule has a topic from a fixed list (`RuleTopic`; an unknown code becomes `OTHER`), a free subject and the countries it applies in, so a global rule is stored once (copies the model returns per country are merged in code). Topic + subject + contract type, per country, decide which rule a newer file replaces and pair Changes vs live. Rules extracted before v5 were migrated as `OTHER` (V6, the old topic kept as the subject) and get real topics when the Admin uploads the file again (Replace, or upload a file with the same name); there is no re-process job. After `storeRules`, the workflow indexes the file's rules (step `rule-embeddings`, versioned; a failure leaves the file processed). Publishing indexes whatever is still missing.
- **Answer pipeline** (`AssistService`, one synchronous request in the api): the reading prompt (`prompts/situation-reading/`) reads people, place, contract, category, sensitivity, a policy-language summary and whether the message is small talk (thanks, a greeting or "what can you do?": the reply is then only a `smallTalk` code the web writes as a fixed line, with nothing retrieved and the situation left as it was; thanks that also ask something are answered, and any other question, unrelated ones included, goes through the pipeline); `SituationLocation` resolves the country (what the manager said, else the situation, else the manager's home; asks only when unknown and several countries have a policy; with no policy at all, the home location); retrieval takes the live version for that country (rollout-aware) and ranks its rules by cosine similarity in pgvector against the embedded question and the reading's policy-language summary (top 30, plus the other clauses of the same numbered sections of the 10 best hits, plus the HR contact rule); the answer prompt (`prompts/answer/`) routes and composes in the manager's language; `ReplyAssembly` enforces the rules in code (sensitive and uncovered go to HR, contract asked only when the rules differ by contract, only candidate rules cited, HR contact from the policy, unsafe links and internal rule refs such as R1 removed). The HR contact is the one the answer cites (e.g. the Ethics Line for a report about the manager's own manager), else the first contact of a cited policy, else the general one (set by an Admin, or the first by policy and section), never chosen by retrieval rank. An uncovered answer is a plain message (`verdict` only, with its sources and the HR contact; no why, next steps, wellbeing or HR draft), and an HR answer the model writes in that shape is marked uncovered; with no rule to answer from (no published policy for the country) the pipeline skips the answer model and returns that message itself, in the manager's language. Both count as "not known" in Insights. Model failures answer 503. Admin preview runs the same pipeline on a chosen version and stores nothing.
- **Embeddings**: `EMBEDDINGS_URL`, the internal `embeddings` service (`../embeddings`, voyage-4-nano, 1024 dimensions). Without it, retrieval falls back to unranked rules.
- **Manager history**: `manager_situation` and `situation_message`. Names (from the reading), the manager's name and emails or phone numbers in the manager's text are replaced by placeholders before storing. Title, context, messages and the placeholder map are AES-256-GCM encrypted with the company's data key, wrapped by KMS (`HISTORY_KMS_KEY_ARN`, encryption context `company_id`). Reads restore names for the owner only. A daily Temporal schedule (`history-retention`) deletes situations 12 months after their last activity. Each answered situation writes its anonymous Insights row (`situation`, same id), which deleting the conversation keeps.
- **Membership sync**: a Temporal schedule (`access-sync`) runs `AccessSyncWorkflow` every `ACCESS_SYNC_INTERVAL` (default `PT6H`, overlaps skipped), calling `DirectoryRoleService.sync` for every customer and every company with manager groups: members of the enabled manager groups and of the customer's admin groups. The worker creates or updates the schedule at start. Enabling a group also syncs right away. Rollouts need no timers: a version's live state is computed from its activation dates.
- **Customers**: one secret-free file per customer in `../config/customers/<id>.yml` (`docs/customer-onboarding.md`), packaged by the build at `classpath:customers/` (the image build receives the folder as the named build context `customers`). A change to a customer file is a backend change: bump the version.
- **Directory**: each company's directory follows its customer file. `provider: google` uses the Google Directory API (Admin SDK, read-only scopes `admin.directory.group.readonly` and `admin.directory.group.member.readonly`) through that customer's service account with domain-wide delegation, acting as its `adminSubject`; the key is read from the customer's Secrets Manager secret (`credentialsSecret`) once per process, so restart the services after changing it. Group members have no name in that API, so the email stands in for it. `provider: configured`, and companies without a customer file (local runs), use the demo groups in `application.yml`. A directory that cannot be read answers 503 `DIRECTORY_UNAVAILABLE` and logs `event=directory_unavailable` (company, cause type, Google status).
- **Roles**: computed per request in the security filter (`DirectoryRoleService`): members of the customer's `adminGroups` are `ADMIN`, active managers (enabled manager groups) are `MANAGER`; a person can be both. The directory is asked again (group `hasMember`, nested groups included) on the first request after each sign-in (the token's `auth_time` is newer than the person's last check) and by the access sync; requests in between read `directory_admin` and the manager tables. If that check fails, the stored roles stay (`event=directory_role_check_failed`), while someone never checked gets 503 `DIRECTORY_UNAVAILABLE`; the directory is asked again after a minute. Directory calls are bounded (5 s connect, 10 s read) and run outside any transaction; a group Google rejects (404, or 400 for a member outside its domain) counts as no membership and logs `event=directory_membership_rejected`. Cognito groups (`JWT_ROLES_CLAIM`) count only for companies with the configured directory (the demo users). `GET /api/me/roles` returns the roles to the web.
- **Original files**: S3 key `{companyId}/policy-files/{fileId}`; downloads are 302 redirects to a 5-minute presigned URL. `S3_ENDPOINT` points to S3-compatible local storage.

## Security

JWT resource server. `JWT_ISSUER_URI` and `JWT_JWK_SET_URI` are required (Cognito in production). The company id, roles and display name come from the claims named by `JWT_COMPANY_CLAIM` (default `custom:company_id`), `JWT_ROLES_CLAIM` (default `cognito:groups`) and `JWT_NAME_CLAIM` (default `name`). Every `/api/admin/**` endpoint requires the `ADMIN` role (case-insensitive). Manager endpoints need the caller's email (`JWT_EMAIL_CLAIM`, default `email`) to belong to a member of an enabled manager group; a situation is visible to its owner only. Only `/actuator/health` is public.

## Configuration

See the API section of the root [`.env.example`](../.env.example). Local defaults match `docker-compose.yml` (Postgres on 5432, SeaweedFS S3 on 8333 with `S3_ENDPOINT=http://localhost:8333`, Temporal on 7233).

| Variable | Default | Purpose |
|---|---|---|
| `TEMPORAL_ADDRESS` | `localhost:7233` | Temporal frontend; Temporal Cloud: `<namespace>.<account>.tmprl.cloud:7233` or the regional endpoint |
| `TEMPORAL_NAMESPACE` | `default` | Temporal namespace |
| `TEMPORAL_API_KEY` | empty | Temporal Cloud API key (secret); when set, TLS and API key auth are used |
| `ACCESS_SYNC_INTERVAL` | `PT6H` | Access sync schedule interval (ISO-8601) |
| `RULE_EXTRACTION_PROMPT` | `classpath:prompts/rule-extraction/v5.yml` | Active prompt registry entry |
| `RULE_EXTRACTION_MODEL` | from the prompt | Bedrock model or inference profile id override |
| `SITUATION_READING_PROMPT` / `ANSWER_PROMPT` / `SOURCE_TRANSLATION_PROMPT` | `v2.yml` (reading), `v4.yml` (answer), `v1.yml` (translation) | Answer pipeline prompt registry entries |
| `ASSIST_MODEL` | from the prompts | Model override for the answer pipeline |
| `READING_MODEL` / `ANSWER_MODEL` | `ASSIST_MODEL` | Model for one step only (e.g. a cheaper reading model); see `docs/model-comparison.md` |
| `READING_PROVIDER` / `ANSWER_PROVIDER` / `RULE_EXTRACTION_PROVIDER` | `bedrock` | Values of the provider feature flags (below): `bedrock` or `anthropic` |
| `ANTHROPIC_API_KEY` | empty | Anthropic API key (secret); required only when a provider flag is `anthropic`, else startup fails |
| `ANTHROPIC_READING_MODEL` / `ANTHROPIC_ANSWER_MODEL` / `ANTHROPIC_RULE_EXTRACTION_MODEL` | `claude-haiku-4-5` | Anthropic API model id of a step whose flag is `anthropic` |
| `EMBEDDINGS_URL` | `http://localhost:8090` | Embeddings service |
| `HISTORY_KMS_KEY_ARN` | empty | KMS key that wraps company data keys (Terraform sets it in AWS) |
| `HISTORY_LOCAL_KEY` | empty | Local runs only, when no KMS key: base64 32-byte key; empty uses a fixed local-only key |
| `MALWARE_SCAN_ENABLED` | `false` | Workers wait for GuardDuty Malware Protection for S3; off locally, where files count as clean |
| `GUARDRAIL_ID` / `GUARDRAIL_VERSION` | empty / `DRAFT` | Bedrock guardrail (prompt-attack filter) for hidden instructions; unset locally, where nothing is detected |
| `DNS_FIREWALL_ENABLED` | `false` | Check link domains against the VPC's Route 53 Resolver DNS Firewall (sentinel CNAME `blocked.compass.invalid`); off locally, where links count as safe |

Bedrock uses `AWS_REGION` and the AWS default credentials chain (task role in ECS).

### Model provider flags

Each model step runs on the provider its OpenFeature flag names: `reading-provider`, `answer-provider` and `rule-extraction-provider`, `bedrock` (default) or `anthropic` (`FlagsConfig`, `ModelSteps`). The flags use OpenFeature's in-memory provider with values from `compass.flags.values` (the `*_PROVIDER` variables above), so a flag service can replace it later without code changes. They are read when the service starts: change the value and restart (redeploy on ECS). Source translation always runs on Bedrock.

- `bedrock`: Spring AI Bedrock Converse, the model from `READING_MODEL` / `ANSWER_MODEL` / `ASSIST_MODEL` / `RULE_EXTRACTION_MODEL` or the prompt. Nothing changes when no flag is set.
- `anthropic`: Spring AI Anthropic (`spring-ai-anthropic`, same BOM) with `ANTHROPIC_API_KEY` and the step's `ANTHROPIC_*_MODEL`. Thinking is off, as on Bedrock, and the prompt's temperature is not sent: the Anthropic API rejects `temperature` for current models (Claude Haiku 5.5, Claude Sonnet 5). The client is built only when a flag selects it, so the key is needed only then.
- The Bedrock Guardrails prompt-attack check is not part of the model call: the workers apply it to document text with `ApplyGuardrail` before rule extraction, so it covers both providers unchanged.
- In AWS the key is the Secrets Manager secret `compass/anthropic-api-key`, set by `infra/terraform/scripts/set-anthropic-key.sh` and injected when Terraform's `anthropic_api_key_set` is `true` (`infra/terraform/README.md`). No flag is `anthropic` in production.

Run the workers locally: `SPRING_PROFILES_ACTIVE=worker ./gradlew bootRun` (with AWS credentials for Bedrock).

## Build and test

Requires JDK 17+ to run Gradle; the Java 25 toolchain is downloaded automatically. Integration tests need Docker (Testcontainers: `pgvector/pgvector:0.8.7-pg18`, `chrislusf/seaweedfs:4.55`, `temporalio/temporal:1.10.1`). Workflow unit tests use Temporal's in-memory `TestWorkflowEnvironment`; the language model is always mocked, so tests never call Bedrock.

```bash
./gradlew build                     # tests + 85% line coverage verification
./gradlew koverHtmlReport           # report at build/reports/kover/html/index.html
./gradlew eval                      # golden cases against Bedrock and the embeddings service (evals/README.md)
```

Container image: `Dockerfile` (layered Spring Boot jar on distroless Java 25, one image for api and workers); health at `GET /actuator/health`. See `docs/local-run.md`.
