# Compass — Architecture Decision Log

This file is the single source of the architecture decisions and of what Compass keeps about people. The architecture board shows the system; decisions are approved in the artifacts, then recorded here.

- Board: https://claude.ai/artifact/6AMGzNt22H9eVJiLbxmktW
- Journeys: https://claude.ai/artifact/WqnukSHfj1epSnzZ2neHrf
- Status: **Decided** (approved by the user) or **Proposed** (awaiting approval).

## Decisions

### Web

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Channel | Mobile + web, same Next.js app, mobile first | No install | Decided |
| P1 | Web | Next.js BFF, api internal; stateless: no server-side cache of data that changes, so any web task serves any request | api stays private; no auth code in the app; the web service autoscales without session affinity or a shared cache | Decided |
| P1 | Localization | Web in en-US, pt-BR and fr-FR: the proxy serves each page from a hidden `[locale]` root segment chosen by the `compass_locale` cookie; URLs stay unchanged. Managers set it in Welcome/Preferences (saved on the profile), Admins in Admin Preferences (cookie only; an Admin who is also an onboarded Manager saves it on the manager profile too). Manager and Admin apps are fully translated; policy files stay in their original language. Every rule text in the Admin (Rules list, a file's rules under Files, Changes vs live) shows rules written in another language machine-translated into the Admin's (see Rule translation), original on demand | Every locale keeps its prerendered static shell; no locale in links | Decided |
| P1 | Frontend performance | Budgets at p75 on a mid-range phone over 4G: LCP and in-app navigation target p75 < 500 ms, fail when p95 > 800 ms (20 runs per scenario in CI; production alert on p95 over 1 h with at least 100 sessions); INP < 100 ms (fail 200 ms); BFF TTFB < 200 ms (fail 400 ms). Render-as-you-fetch: Partial Prerendering (Cache Components) static shell + Suspense streaming, one parallel screen fetch per page in the BFF, prefetch, lazy only for secondary UI, optimistic updates, per-route JS budget. Playwright + bundle budgets in CI; Grafana Faro Web Vitals with alerts in production | Perceived fluidity is part of trust; budgets enforced, not hoped for | Decided |
| P4 | More channels | App (native or webview, to be decided), WhatsApp | After mobile web proves use | Proposed |

### API

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Privacy | Names pseudonymised before saving (reading step + contact patterns) and restored server-side for the owner only; manager history encrypted with a per-company data key wrapped by KMS; kept 12 months; anonymized copy for evals in a separate store | Keep history safely; verified by privacy evals; needs Legal review before the pilot | Decided |
| P1 | Insights privacy | Hide any group from fewer than 5 distinct managers; when only one group is hidden, hide the next smallest too | No single manager can be singled out, even from totals | Decided |
| P1 | Insights feed | Each answered situation writes its Insights row (country, category, outcome, opaque manager hash, creation time; shown per week) with the same id; the outcome comes from Mark as done, else from the route. A "not covered" answer also feeds the coverage gaps (Coverage gaps in Insights) | Admin Insights get real data; nothing of the conversation reaches Insights | Decided |
| P1 | Coverage gaps in Insights | After a "not covered" answer (not a sensitive case, which is an HR matter rather than a policy gap), once per situation and without making the manager wait (a background thread after the reply is stored), the gap-topic prompt (Claude Haiku on Bedrock) names a generic topic of 3–6 words (e.g. "Leave for blood donation") from the manager's messages with names already replaced; the prompt forbids names, dates and case details, and the manager's text is never stored. The topic is embedded (voyage-4-nano) and joins the company's closest topic from cosine similarity 0.85 (`Gaps.SIMILARITY_THRESHOLD`, to calibrate on real topics), else becomes a new topic (created under a per-company lock, so two similar questions at once share one topic) whose title, diagnosis, impact and suggested action the gap-advice prompt writes once, from the English topic alone, in every UI language (en-US, pt-BR, fr-FR) in one call, as rules are translated once per language. The Insights API returns them in the Admin's UI language (`language`, as for the Admin Rules list), in English when a topic has none in it. Stored: `gap_topic` (embedding of the English title), `gap_topic_text` (title and the three texts per language) and one `gap_question` row per situation (same id; company, country, category, topic, opaque manager hash, creation time), removed when a later turn is answered from the policy. The panel shows the 3 topics with the most questions in the period and country, each from 5+ distinct managers (Insights privacy), under their most frequent category; a topic without questions in the period drops out. A failure loses that gap and logs `coverage_gap_failed` at ERROR with ids only. Detecting that a topic is now covered is not built | HR sees what the policy is missing, from real questions, without any conversation reaching Insights; an estimated US$0.0006 per uncovered question (about 500 input tokens) plus US$0.003 per new topic (texts in three languages, about 300 input and 450 output tokens), at US$1.10 / 5.50 per 1M tokens; embeddings are self-hosted | Decided |
| P1 | Reply streaming | Replies as JSON, or server-sent events (`progress` per step, then `message` or `error`) when the BFF accepts `text/event-stream` | Perceived speed while the pipeline runs; same contract for both | Decided |
| P1 | API errors and copy | The API returns codes and data, never user-facing text. Errors are RFC 9457 Problem Details with the matching HTTP status (400, 401, 403, 404, 409 for a state rule, 413, 415, 422, 503 when a dependency is down, 500 only for bugs) and a stable `code` member; `detail` is for developers. The web owns all copy and its translations (en-US, pt-BR, fr-FR), keyed by those codes and enums | One place for copy and languages; clients branch on stable codes, not text | Decided |
| P1 | Operational errors | Errors the customer can fix show on screen with the action to take (API codes, web copy); errors they cannot fix retry automatically and alert the tech team: they log at ERROR with a stable `event` and ids only, never rule text or personal data (`docs/deploy.md`, Operational alerts) | Admins only see what they can act on; the team hears about the rest first | Decided |
| P1 | History encryption | Envelope encryption: one data key per company (`company_data_key`), generated and wrapped by the KMS key `alias/compass-history` with the company as encryption context; AES-256-GCM per field, bound to company and record | Per-customer key as decided; a leaked row decrypts nowhere else | Decided |
| P1 | Name pseudonymisation | Names (from the reading step), the manager's name and contact details in the manager's text are replaced by placeholders before storing; the placeholder map is encrypted apart and names are restored server-side (api) for the owner only, at read time | Content columns never hold names; one place restores them, so every device shows the same history | Decided |
| P1 | History retention | Situations deleted 12 months after their last activity by a daily Temporal schedule (`history-retention`); the anonymous Insights row is kept; coverage gap rows are deleted 12 months after the question (past the longest Insights period), with the topics no question uses any more | Retention without manual work; Insights keep counts only | Decided |
| P1 | Manager history | Full history in All situations, paginated | Within retention, deletable by the manager | Decided |
| P1 | Manager profile | First access in chat: preferred language and home location (country + state from a valid ISO 3166-2 list). Only the manager changes it | Simple onboarding without HR work | Decided |
| P1 | Situation location | Location is resolved per situation from the conversation (team members can be in other countries); the manager's home location is only a default; when unknown and relevant, Compass asks, never guesses. Same for contract type. No org chart file; full org chart comes with HRIS sync (P3) | Managers lead people in several countries; a wrong guess means a wrong policy | Decided |
| P1 | HR settings | Settings holds only Managers: enabled Google groups and their members (name, email, location, status). No company setup fields; countries come from policies and manager locations | Nothing for HR to maintain beyond groups | Decided |
| P3 | API gateway | AWS API Gateway or Envoy, decided in P3 | For MCP and public API clients; AWS is cheaper below ~30M requests/month | Proposed |

### Identity & Access

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Login | Central auth service (auth.vox-a.ai) + Cognito; access-token cookie on `.vox-a.ai`, refresh cookie host-only on the auth host (`Path=/session`) | Custom UX, reusable by other products; one more service to run | Decided |
| P1 | Identity | Cognito with Google Workspace federation per customer, plus demo users | One shared pool; sign-in domain → company mapping from each customer's configuration file (see Customer configuration) | Decided |
| P1 | Manager access | Google Workspace sign-in (Cognito federation). HR enables the Google groups that define managers; group members show as Invited and become Active after first access; each manager is stored with name, email, status, group memberships and, once set by the manager, language and home location. Membership re-checked at sign-in and every 6h (`ACCESS_SYNC_INTERVAL`, Temporal schedule). Read-only Directory API scopes | No manual manager registration; access follows the company directory | Decided |
| P1 | Admin role | The Admin role (HR team) is a Google group configured in each customer's setup; Admins manage policy and settings | Same directory-based model as managers; "Admin" fits customers where policy owners are not only HR | Superseded by Directory roles |
| P1 | Demo access | Two shared accounts, `admin` and `manager`, in the fictional customer only | Lets anyone try the product without a Workspace account | Decided |
| P1 | Directory roles | Each company has its own directory: Varanda keeps its configured demo groups; Google Workspace customers use the Directory API (read-only group and member scopes) through domain-wide delegation in their Workspace. Roles come from the directory at sign-in and every 6h: members of the company's admin groups are Admins, members of HR-enabled manager groups are Managers; a person can be both. Federated users no longer get the Cognito `ADMIN` group by hand; demo users keep it | Access follows each customer's own directory; no manual role assignment | Decided |
| P1 | Admin and Manager | A person with both roles signs in to Admin by default and switches between Admin and Manager from the account menu in the sidebar footer; no role chooser at sign-in; their manager situations stay private like any manager's | One sign-in, no extra step; privacy unchanged | Decided |

### AI Intelligence

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | AI orchestration | Plain Kotlin pipeline | Linear flow; LangGraph adds nothing yet | Decided |
| P1 | LLM access | Spring AI + Bedrock | Data stays in the AWS account; model switch is configuration | Decided |
| P1 | Answer model | Claude Haiku on Bedrock | Fast and low cost; evals gate quality, Sonnet as fallback | Decided |
| P1 | Answer pipeline | One synchronous request in the api: read the situation (Haiku), resolve country and location (ask only when unknown and it changes the answer), retrieve the live rules for that country (rollout-aware) ranked by similarity to the question and its policy-language summary (top 30 plus sibling clauses, plus the HR contact), route and compose (Haiku), then code checks (sensitive and uncovered go to HR, contract asked only when the rules differ by contract, only candidate rules cited, HR contact from the policy, unsafe links and internal rule refs such as R1 removed; uncovered answers are a short plain message, and with no rule to answer from the model is not called). Prompts versioned in `prompts/` | Two small model calls keep retrieval scoped to the right country; the rules the product must never break are code, not prompt | Decided |
| P1 | Evals | Golden set run locally before merge and in CI on main after merge (see Evals in CI), pairwise A vs B for prompt/model changes, 20% production sampling and shadow mode (scores only) | Catch quality drops before managers do | Decided |
| P1 | Evals in CI | Evals run in GitHub Actions only on main after merge, when prompts, answer pipeline or evals change, in a main-only `evals` environment whose AWS role can only invoke the Compass model; a regression in a critical case (not in `evals/baseline.json`, failing in at least 2 of 3 repetitions) holds the backend deploy; known failures in the baseline do not. Pre-merge evals run locally. | Quality gate without exposing cloud access to PRs; a dedicated AWS role, trusted only by the `evals` environment, can only invoke the Compass model on Bedrock; the majority rule absorbs model variance, which flipped a different critical case on each run under a single re-run, for up to 2 extra case runs per case in question; about US$1 per run | Decided |
| P1 | Prompt registry | Prompt + model + retrieval settings, versioned in Git, active and candidate by config | Every change reviewed by PR and comparable in evals | Decided |
| P1 | Experiments | OpenFeature flags in api and web (team-level assignment, prompt active/candidate); variant attached to every metric and trace via OpenTelemetry, so Grafana compares variants | Vendor-neutral flag API; one telemetry stack; no new service in P1 | Decided |
| P2 | Experiments platform | GrowthBook self-hosted as the OpenFeature provider, stats computed from Postgres | Causal readout (wellbeing test) when there are several experiments; swap provider without code changes | Proposed |

### Policy pipeline

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Durable workflows | Temporal Cloud with a `workers` ECS service: one workflow per uploaded file, one per publish, plus schedules for access sync (every 6h) and history retention | Long documents, retries, visible progress and scheduled activation that survive restarts; the same platform serves Connect in P3, so nothing is rebuilt | Decided |
| P1 | Document processing | Asynchronous per file, starting on upload, with progress shown | Large documents; runs on Temporal | Decided |
| P1 | Source files | HR uploads files (PDF, DOCX, TXT); Google Drive removed; originals kept in S3 | A company can be onboarded live, in one session; fewer moving parts | Decided |
| P1 | Policy versions | One live policy + one draft; previous versions kept in the backend; publish only after every file is processed; the newest file always wins and replaced rules are shown, with no in-app conflict resolution (HR edits the file and uploads again). "Restore" shows only on a version live in no country and creates a draft with that version's files and rules (same rule ids, so stored embeddings and translations are reused: no reprocessing, no model calls); an existing draft is replaced after confirmation, and only the draft the Admin saw (409 `DRAFT_CHANGED` otherwise); refused while a rollout is pending or a publish runs. The Admin lands on the draft's Changes vs live and publishes it through the normal publish (dates per country, durable workflow). The strip always reads: live = in production, previous = what just left it | HR approves the whole policy in force, not file by file; a restore is reviewed and rolled out like any change, so the strip never mislabels versions | Decided |
| P1 | Rollout by country | Publish now for all countries, or set one date per country; one rollout at a time (no new draft, upload or restore until it finishes); no timer: the live version per country is the latest one whose activation date has passed, computed on read | Countries adopt policies on different dates; keeps the version model simple | Decided |
| P1 | File security | At upload (api, synchronous, pure domain check): real type by magic bytes (PDF, DOCX, TXT), 50 MB max, password protection, macros (docm, vbaProject), embedded executables or OLE objects, zip bombs; rejected files are not stored and come back with a per-file reason. During processing (workers): GuardDuty Malware Protection for S3 tags each object and the workflow waits for the tag (malware → file BLOCKED "Malware detected", every stored version deleted); hidden characters (zero-width, bidi controls, Unicode tags) stripped from extracted text, then Bedrock Guardrails prompt-attack filter via ApplyGuardrail (hit → BLOCKED "Hidden instructions found on page N"); links checked at domain level against Route 53 Resolver DNS Firewall (AWS managed aggregate threat list answers a sentinel CNAME; workers resolve only the domain, never fetch the URL; a timeout is unknown, not unsafe), unsafe links are stored as not recommendable and the file is not blocked. BLOCKED files block publishing until removed or replaced. Findings are audited without file content | Untrusted uploads feed a model that answers managers; every check runs in our AWS account, so no document data leaves AWS | Decided |
| P1 | Coverage gap | After every file is processed, the draft must say how managers reach HR for sensitive cases in each country it covers (rule subject `hr contact for sensitive cases`, whatever its topic; rule-extraction prompt v2, a subject since v5). Publishing with a gap needs one fix, applied in the same step: keep the previous version's contact (recommended when it has one; shown "From previous version" in Changes vs live), upload a file (processed alone; publish after it), or set it here (link, email or channel). Kept or set rules carry over to later drafts until a file covers them | Managers must always know where to take sensitive cases; one gap keeps the check simple | Decided |
| P1 | Rule topics | Extraction (rule-extraction prompt v5, temperature 0) picks each rule's topic from a fixed list: Time off, Sick leave & return, Scheduling & overtime, Conduct, Separation, Wellbeing Pass, Other (anything else becomes Other in code; the API returns codes, the web owns the labels). A free subject names the clause detail; one rule per clause; a global rule is stored once with every country it applies in, not once per country. Rules extracted before v5 file under Other until their file is uploaded again | Stable topics across files and re-processing; true counts; reliable 'changed vs live' | Decided |
| P1 | Rule translation | Rules translated into the other UI languages while the file is processed: a workflow step (`rule-translation`) after extraction translates each rule into every UI language but its own (source-translation prompt, bounded concurrency, 2 calls per rule) and the translations are stored with the rules, so a file reaches 100% only after translation; a rule copied under a new id (kept at publish) takes the stored translations of the rule with its text in the same transaction; rules show only when processed; viewing never triggers translation. A translation that still fails after retries does not block the file or publishing: the rule shows in its original language until the version is published (see Translation at publish), the file is processed again or the one-off backfill runs (`docs/deploy.md`) | Instant rule lists; translation paid once per file | Decided |
| P1 | Publishing | Publish checks the draft and starts a durable Temporal workflow (one per published version), answering at once (202): the workflow indexes the rules still missing an embedding in batches (heartbeats, retries until done), then switches the live version with the requested dates (a date that passed meanwhile activates at the switch). The draft shows "Publishing" with a percentage (share of its rules indexed) and the page stays usable; a second publish, the draft's files, discard and restore wait for it (409 `PUBLISH_IN_PROGRESS`) | A slow or busy embeddings service never blocks the Admin's request; a publish never ends half done | Decided |
| P1 | Translation at publish | The publish workflow translates the draft's rules still missing a translation (e.g. a model call throttled while many files were processed at once) after indexing and before the switch: workflow step `rule-translation` (versioned, so executions started before it finish without it), translations already stored kept, heartbeats after each model call, up to 3 attempts (30 s, then 60 s apart) while any translation still fails, within 30 minutes in all. It never blocks the publish: a rule still untranslated after the attempts shows in its original language until a later publish or the backfill | A live version never keeps rules untranslated because of a transient model failure, without a manual backfill | Decided |
| P1 | Try as manager | HR previews the draft in the manager experience with synthetic contexts (country/contract); preview chats not saved, excluded from Insights | Test before publishing without exposing real people | Decided |

### Knowledge Base

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Embeddings | voyage-4-nano, self-hosted (1024 dims); rule texts indexed into pgvector at processing and publish; only the manager's question is embedded at answer time | No vendor lock-in and no per-call cost; fast answers; upgrade to the Voyage 4 API without re-indexing | Decided |
| P1 | Embeddings timing | Rule texts are indexed into pgvector while a file is processed, before it is marked processed: a file reaches 100% only once its rules are indexed (workflow step `index-before-processed`, retried until done). Indexing activities run on their own task queue (`compass-embeddings`), one at a time per worker, so bulk uploads and publishes queue instead of overloading the service and managers' questions stay fast. The publish workflow indexes anything still missing (kept or Admin-set rules, files processed before indexing); answering embeds only the question | No rule embedding while answering; a busy embeddings service delays files, never fails them | Decided |
| P1 | Embeddings service | `embeddings` container (Python, sentence-transformers, CPU, arm64; model MongoDB/voyage-4-nano, Apache-2.0, baked in at a pinned revision, runs offline), its own pipeline and version; ECS service reachable only from api and workers over Service Connect | Self-hosted as decided; no data leaves the VPC | Decided |
| P1 | Knowledge store | Postgres + pgvector | One database; exact filters by country, contract and union | Decided |

### Observability

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Observability | Self-hosted LGTM (Grafana, Prometheus, Loki, Tempo, Alloy) on ECS | ~US$ 80/month; data stays in our AWS account | Decided |

### Platform

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Container platform | ECS Fargate | EKS only if it is the core business's platform standard | Decided |
| P1 | Container images | Distroless `nonroot` runtimes pinned by digest (java25-debian13 for api/workers, nodejs26-debian13 for web/auth with Next.js standalone), arm64, multi-stage builds; CI builds the production image on every PR and smoke-tests `/health`; the same digest is deployed (build once) | Smallest attack surface without native-image risk; tests the exact artifact | Decided |
| P1 | Delivery | GitHub Flow; one GitHub Actions pipeline (`ci.yml`): pull requests test only the changed components (backend = api + workers, web, auth, embeddings, infra; Terraform only fmt and validate); PRs run with no cloud credentials; on `main` each changed component deploys after its tests pass, AWS via OIDC; image built once per version, version from the component manifest, tag `<component>/vX.Y.Z` + GitHub Release; manual rollback by version (`rollback.yml`); Terraform planned and applied after merge (the saved plan is applied as is), stops on deletes of stateful resources and keeps the image the deploys published | Small, traceable releases per component that never ship untested code; no drift between Terraform and app deploys (`docs/deploy.md`) | Decided |
| P1 | Main branch | A ruleset on `main`: changes only through pull requests (no direct push, force-push or deletion); the CI jobs must pass; one approval from a code owner (`.github/CODEOWNERS`), dismissed when new commits are pushed. The repository owner may merge their own pull requests without approval; everyone else needs a code owner's approval. GitHub Pro on the personal account (no organization or teams); when more people need to merge without approval, move to an organization with a code-owners team | Outside contributions are reviewed by an owner without slowing down the owner's own flow | Decided |
| P1 | Autoscaling | Every ECS service scales on load (target tracking, min 1); database storage grows automatically. Application Auto Scaling on 60% average CPU, max tasks web 4, api 4, auth 2, workers 3, embeddings 3 (longer cooldowns for embeddings, whose image is large); RDS storage autoscaling 20 → 100 GB; no session affinity (web keeps no server-side cache of data that changes); CloudWatch alarms (at max tasks, embeddings CPU, ALB 5xx, ERROR logs) to an SNS topic, email delivery off until an address is set | Bulk uploads and traffic peaks don't slow answers; pay for load only when it happens (idle cost unchanged at 1 task each, `infra/terraform/README.md`) | Decided |
| P1 | Customer configuration | One versioned, secret-free file per customer, `config/customers/<id>.yml`: id, name, email domains, admin Google groups, directory provider and the Secrets Manager name of the directory secret, which holds the service-account key and the Workspace admin subject (a person's email, so kept out of Git; the file's `adminSubject` is only a fallback). Terraform reads it for the sign-in domain → company mapping (replaces the `federated_companies` variable); the backend reads it for each company's directory. Until a customer admin UI exists (P3) | One reviewed place per customer; no secrets in Git | Decided |
| P1 | Database operations | Versioned SQL runbooks only, started from GitHub Actions (`Demo data`, manual, main only, environment `production`, role `compass-github-db-ops` that may only start one task). The task (`compass-db-ops`) has no service: the pinned PostgreSQL 18 image with psql, the workers' subnets and security group, reads only the database secret, logs to CloudWatch. Each runbook runs in one transaction between guards that roll it back if any company other than the demo company changed. Today: demo cleanup and demo Insights simulation (`docs/deploy.md`) | The database is private and the backend images are distroless (no shell for ECS Exec); reviewed SQL in Git, an audit trail in Actions, no AWS keys on a laptop and no bastion host; customers' data can't be hit by a demo runbook | Decided |
| P1 | Security review | Advisory AI review of every PR diff (anthropics/claude-code-security-review pinned to a commit, Claude Haiku via the Anthropic API, Compass-specific instructions), a job of the CI pipeline; comments on lines, never blocks the merge | Most code is written by agents; a focused second read on tenant isolation, personal data and prompt injection at low cost | Decided |

### Cloudflare DNS

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Edge | Both hosts proxied by Cloudflare (free Universal SSL `*.vox-a.ai`, Full strict TLS, Free Managed Ruleset); ALB ingress restricted to Cloudflare IP ranges | WAF and TLS at the edge for free; the origin is not reachable directly | Decided |

### AWS

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | Original files | S3, private, KMS-encrypted (customer managed key), one prefix per company | HR needs Download / Replace of the original file | Decided |

### External

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P3 | Org sync | HRIS sync, the only source of the org chart | Org chart stays current without manual uploads | Proposed |
| P3 | Channels API | MCP server over the REST contract | Opens Claude, ChatGPT, Slack, Teams | Proposed |

### Other

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| — | Canary by customer | Not planned yet | Only useful with 3+ paying customers | Proposed |

## What we keep about people

| Phase | Data | Kept as | Who sees it | Status |
|---|---|---|---|---|
| P1 | Manager history | Conversation (title, context, messages) with names and contact details replaced by placeholders (see Name pseudonymisation), encrypted with the per-customer data key; owner kept as an opaque hash; 12 months by default, deletable | That manager only | Decided |
| P1 | Names in text | Replaced before the model | Nobody | Decided |
| P1 | Eval dataset | Anonymized copy (no names or ids, generalized dates and details); separate store; 12-month rolling | Squad only | Decided |
| P1 | Decision trace | Stored with the history | That manager | Proposed |
| P1 | Situation events | Insights row: country, category, outcome, opaque manager hash, creation time (shown per week); no conversation content | HR, groups of 5+ managers | Decided |
| P1 | Coverage gaps | Generic topic (title, diagnosis, impact and suggested action in en-US, pt-BR and fr-FR, embedding; no names, dates or case details) and, per uncovered situation, country, category, topic, opaque manager hash and creation time; no conversation content; 12 months | HR, topics from 5+ managers | Decided |
| P1 | Manager access | Google group members: name, email, status (Invited → Active), enabled groups; preferred language and home location set by the manager | HR admins; the manager for their own profile | Decided |
| P1 | Eval results | Every run | Squad | Decided |
| P3 | Org chart sync | Contract attributes from HRIS | Compass only | Proposed |

## Product decisions (Manager and Admin journeys)

Approved in the prototype (https://claude.ai/artifact/FkrAnjkaeW9jxvHH78Lsk2). The screens are the spec; this list keeps the rules behind them.

| Topic | Decision |
|---|---|
| Manager chat | Feels like ChatGPT/Claude: one centered composer, no example prompts; clarifying questions as chips; Copy · Good · Bad · More under every reply |
| Vocabulary | "Situation" everywhere (never chat, conversation or history); New situation, Recents, All situations, Preferences |
| First access | Welcome with a 3-step timeline: Language → Location (country segmented, state select) → Ready ("Only you can see your situations.") |
| Clarifying questions | Contract or location asked only when it changes the answer; location comes from the situation when the manager says it, never guessed |
| Answer voice | Verdict, why with its source, next steps (all relevant), wellbeing when it fits; strictly YAGNI, KISS and DRY, no word limit (`docs/assistant-voice.md`) |
| Traceability | "How Compass got here" under each answer; every source chip opens the full document |
| Route | Situation colour comes from the pipeline route: green self-service, amber HR alignment, red HR escalation; shown as a colour mark with tooltip, no text label |
| HR route | Compass names the HR contact and channel and gives a ready-to-copy message; sending happens outside Compass |
| Mark as done | One small confirm with outcome chips (Handled it myself, Aligned with HR, HR took it over, No outcome), the same from the situation, All situations and Recents; feeds Insights in aggregate only |
| All situations | Search above route filter tabs; Pinned, Open, Done, each sorted by last activity; row shortcuts and "…" menu (Pin, Rename, Mark as done/Reopen, Delete); single delete only; 20 per page |
| Navigation | Desktop: left sidebar (New situation, Search ⌘K, All situations, Recents with "…", account menu). Mobile: top bar and drawer with the same items |
| History privacy | Encrypted, visible only to the manager, names pseudonymised before saving, kept 12 months, deletable per situation |
| Insights | Groups from fewer than 5 distinct managers hidden, plus the next smallest when only one is hidden; country tabs; period 4W · 12W · 6M · 12M |
| Preview as manager | Admin previews any version in the Manager chat UI, Copy only; not saved, not counted in Insights |
| Account menu | Avatar and name in the sidebar; email, Preferences and Sign out on click (Google pattern); on mobile the same in a bottom sheet; a person with both roles switches between Admin and Manager here. Admin sidebar: the collapse/expand icon sits at the right of the account row (stacked when collapsed) |
| Test managers | Ana (São Paulo, Brazil) and Julien (Lyon, France); fictional customer Varanda Retail Group |
