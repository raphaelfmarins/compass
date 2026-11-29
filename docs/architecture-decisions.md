# Compass — Architecture Decision Log

The architecture board shows only the decisions that are hard to reverse or affect later phases. This file keeps the full log.

- Board: https://claude.ai/artifact/6AMGzNt22H9eVJiLbxmktW
- Journeys: https://claude.ai/artifact/WqnukSHfj1epSnzZ2neHrf
- Status: **Decided** (approved by the user) or **Proposed** (on the board, awaiting approval). Decisions are approved in the artifacts first, then recorded here.

| Phase | Topic | Choice | Why | Status |
|---|---|---|---|---|
| P1 | AI orchestration | Plain Kotlin pipeline | Linear flow; LangGraph adds nothing yet | Decided |
| P1 | Embeddings | voyage-4-nano, self-hosted (1024 dims) | No per-call cost; upgrade to the Voyage 4 API without re-indexing | Decided |
| P1 | Embeddings timing | Policy files get rules only in P1 admin flows; embeddings are computed when the manager answer pipeline is built, by re-processing existing files | Chunking depends on the retrieval design; avoids an idle service | Decided |
| P1 | Answer model | Claude Haiku on Bedrock | Fast and low cost; evals gate quality, Sonnet as fallback | Decided |
| P1 | Knowledge store | Postgres + pgvector | One database; exact filters by country, contract and union | Decided |
| P1 | Source files | HR uploads files (PDF, DOCX, TXT); Google Drive removed; originals kept in S3 | Matches the case's live onboarding; fewer moving parts | Decided |
| P1 | Policy versions | One live policy + one draft; previous versions kept in the backend; "Restore previous" in the UI; publish only after every file is processed; the newest file always wins and replaced rules are shown, with no in-app conflict resolution (HR edits the file and uploads again) | HR approves the whole policy in force, not file by file; simple and transparent | Decided |
| P1 | Try as manager | HR previews the draft in the manager experience with synthetic contexts (country/contract); preview chats not saved, excluded from Insights | Test before publishing without exposing real people | Decided |
| P1 | Rollout by country | Publish now for all countries, or set one date per country; one rollout at a time; restore cancels pending dates; no timer: the live version per country is the latest one whose activation date has passed, computed on read (caches expire at the next activation) | Countries adopt policies on different dates; keeps the version model simple | Decided |
| P1 | Document processing | Asynchronous per file, starting on upload, with progress shown | Large documents; runs on Temporal | Decided |
| P1 | Manager access | Google Workspace sign-in (Cognito federation). HR enables the Google groups that define managers; group members show as Invited and become Active after first access. Membership re-checked at sign-in and every 6h (`ACCESS_SYNC_INTERVAL`, Temporal schedule). Read-only Directory API scopes | No manual manager registration; access follows the company directory | Decided |
| P1 | Manager profile | First access in chat: preferred language and home location (country + state from a valid ISO 3166-2 list). Only the manager changes it | Simple onboarding without HR work | Decided |
| P1 | Situation location | Location is resolved per situation from the conversation (team members can be in other countries); the manager's home location is only a default; when unknown and relevant, Compass asks, never guesses. Same for contract type. No org chart file; full org chart comes with HRIS sync (P3) | Managers lead people in several countries; a wrong guess means a wrong policy | Decided |
| P1 | HR settings | Settings holds only Managers: enabled Google groups and their members (name, email, location, status). No company setup fields; countries come from policies and manager locations | Nothing for HR to maintain beyond groups | Decided |
| P1 | Admin role | The Admin role (HR team) is a Google group configured in each customer's setup; Admins manage policy and settings | Same directory-based model as managers; "Admin" fits customers where policy owners are not only HR | Decided |
| P1 | Demo access | Two shared accounts, `admin` and `manager`, in the fictional customer only | Lets reviewers test without a Workspace account | Decided |
| P1 | Channel | Mobile + web, same Next.js app, mobile first | No install | Decided |
| P1 | Web | Next.js BFF on ECS | api stays private; no auth code in the app | Decided |
| P1 | Frontend performance | Budgets at p75 on a mid-range phone over 4G: LCP and in-app navigation target p75 < 500 ms, fail when p95 > 800 ms (20 runs per scenario in CI; production alert on p95 over 1 h with at least 100 sessions); INP < 100 ms (fail 200 ms); BFF TTFB < 200 ms (fail 400 ms). Render-as-you-fetch: Partial Prerendering (Cache Components) static shell + Suspense streaming, one parallel screen fetch per page in the BFF, tag-based cache invalidation, prefetch, lazy only for secondary UI, optimistic updates, per-route JS budget. Playwright + bundle budgets in CI; Grafana Faro Web Vitals with alerts in production | Perceived fluidity is part of trust; budgets enforced, not hoped for | Decided |
| P1 | LLM access | Spring AI + Bedrock | Data stays in the AWS account; model switch is configuration | Decided |
| P1 | Identity | Cognito with Google Workspace federation per customer, plus demo users | One shared pool; tenant mapping in our database | Decided |
| P1 | Login | Central auth service (auth.vox-a.ai) + Cognito; access-token cookie on `.vox-a.ai`, refresh cookie host-only on the auth host (`Path=/session`) | Custom UX, reusable by other products; one more service to run | Decided |
| P1 | Edge | Both hosts proxied by Cloudflare (free Universal SSL `*.vox-a.ai`, Full strict TLS, Free Managed Ruleset); ALB ingress restricted to Cloudflare IP ranges | WAF and TLS at the edge for free; the origin is not reachable directly | Decided |
| P1 | Container images | Distroless `nonroot` runtimes pinned by digest (java25-debian13 for api/workers, nodejs26-debian13 for web/auth with Next.js standalone), arm64, multi-stage builds; CI builds the production image on every PR and smoke-tests `/health`; the same digest is deployed (build once) | Smallest attack surface without native-image risk; tests the exact artifact | Decided |
| P1 | Container platform | ECS Fargate | EKS only if it is the Wellhub platform standard | Decided |
| P1 | Delivery | GitHub Flow; deploys and releases only from `main` by GitHub Actions: one pipeline per component (backend = api + workers, web, auth, infra) filtered by paths, deploying on merge only the changed components, AWS via OIDC; image built once, version from the component manifest, tag `<component>/vX.Y.Z` + GitHub Release; manual rollback by version; Terraform applies its saved plan, stops on deletes of stateful resources and keeps the image the app pipelines deployed | Small, traceable releases per component; no drift between Terraform and app deploys (`docs/deploy.md`) | Decided |
| P1 | Observability | Self-hosted LGTM (Grafana, Prometheus, Loki, Tempo, Alloy) on ECS | ~US$ 80/month; data stays in our AWS account | Decided |
| P1 | Durable workflows | Temporal Cloud with a `workers` ECS service: one workflow per uploaded file, one per draft | Long documents, retries, visible progress and scheduled activation that survive restarts; the same platform serves Connect in P3, so nothing is rebuilt | Decided |
| P1 | Original files | S3, private, KMS-encrypted (customer managed key), one prefix per company | HR needs Download / Replace of the original file | Decided |
| P1 | File security | At upload (api, synchronous, pure domain check): real type by magic bytes (PDF, DOCX, TXT), 50 MB max, password protection, macros (docm, vbaProject), embedded executables or OLE objects, zip bombs; rejected files are not stored and come back with a per-file reason. During processing (workers): GuardDuty Malware Protection for S3 tags each object and the workflow waits for the tag (malware → file BLOCKED "Malware detected", every stored version deleted); hidden characters (zero-width, bidi controls, Unicode tags) stripped from extracted text, then Bedrock Guardrails prompt-attack filter via ApplyGuardrail (hit → BLOCKED "Hidden instructions found on page N"); links checked at domain level against Route 53 Resolver DNS Firewall (AWS managed aggregate threat list answers a sentinel CNAME; workers resolve only the domain, never fetch the URL; a timeout is unknown, not unsafe), unsafe links are stored as not recommendable and the file is not blocked. BLOCKED files block publishing until removed or replaced. Findings are audited without file content | Untrusted uploads feed a model that answers managers; every check runs in our AWS account, so no document data leaves AWS | Decided |
| P1 | Coverage gap | After every file is processed, the draft must say how managers reach HR for sensitive cases in each country it covers (rule topic `hr contact for sensitive cases`, rule-extraction prompt v2). Publishing with a gap needs one fix, applied in the same step: keep the previous version's contact (recommended when it has one; shown "From previous version" in Changes vs live), upload a file (processed alone; publish after it), or set it here (link, email or channel). Kept or set rules carry over to later drafts until a file covers them | Managers must always know where to take sensitive cases; one gap keeps the check simple | Decided |
| P1 | Security review | Advisory AI review of every PR diff (anthropics/claude-code-security-review pinned to a commit, Claude Haiku via the Anthropic API, Compass-specific instructions); comments on lines, never blocks the merge | Most code is written by agents; a focused second read on tenant isolation, personal data and prompt injection at low cost | Decided |
| P1 | Evals | Golden set on every PR, pairwise A vs B for prompt/model changes, 20% production sampling and shadow mode (scores only) | Catch quality drops before managers do | Decided |
| P1 | Privacy | De-identify step (PII detector + LLM); manager history encrypted per customer key; anonymized copy for evals in a separate store | Keep history safely; verified by privacy evals; needs Legal review before the pilot | Decided |
| P1 | Prompt registry | Prompt + model + retrieval settings, versioned in Git, active and candidate by config | Every change reviewed by PR and comparable in evals | Decided |
| — | Canary by customer | Not planned yet | Only useful with 3+ paying customers | Proposed |
| P1 | Manager history | Full history in All situations, paginated | Within retention, deletable by the manager | Decided |
| P1 | Experiments | OpenFeature flags in api and web (team-level assignment, prompt active/candidate); variant attached to every metric and trace via OpenTelemetry, so Grafana compares variants | Vendor-neutral flag API; one telemetry stack; no new service in P1 | Decided |
| P2 | Experiments platform | GrowthBook self-hosted as the OpenFeature provider, stats computed from Postgres | Causal readout (wellbeing test) when there are several experiments; swap provider without code changes | Proposed |
| P3 | Channels API | MCP server over the REST contract | Opens Claude, ChatGPT, Slack, Teams | Proposed |
| P3 | API gateway | AWS API Gateway or Envoy, decided in P3 | For MCP and public API clients; AWS is cheaper below ~30M requests/month | Proposed |
| P3 | Org sync | HRIS sync, the only source of the org chart | Org chart stays current without manual uploads | Proposed |
| P4 | More channels | App (native or webview, to be decided), WhatsApp | After mobile web proves use | Proposed |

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
| Account menu | Avatar and name in the sidebar; email and Sign out on click (Google pattern) |
| Test managers | Ana (São Paulo, Brazil) and Julien (Lyon, France); fictional customer Varanda Retail Group |
