# Compass

A mobile-first AI copilot for people managers. A manager describes a situation in their own words; Compass explains what the company policy says for that specific team member, shows the source, prepares the next action for the manager to review, and brings in HR when a situation is sensitive or not covered.

- Product strategy: [docs/Product Strategy.md](docs/Product%20Strategy.md)
- Director's brief (case Part 2): [docs/directors-brief.md](docs/directors-brief.md)
- Architecture decisions and what we keep about people: [docs/architecture-decisions.md](docs/architecture-decisions.md)
- Deploy and release: [docs/deploy.md](docs/deploy.md)
- Build story: [docs/build-story.md](docs/build-story.md)
- Evaluation report (pass rate and failures explained): [docs/eval-report.md](docs/eval-report.md)
- Case brief: provided by the hiring team (kept locally, not versioned)

## Links

| Item | Link | Status |
|---|---|---|
| Product & Architecture | https://claude.ai/artifact/6AMGzNt22H9eVJiLbxmktW | Approved |
| User journeys | https://claude.ai/artifact/WqnukSHfj1epSnzZ2neHrf | Phase 0 — draft |
| Interface prototype | https://claude.ai/artifact/FkrAnjkaeW9jxvHH78Lsk2 | Approved (Admin and Manager journeys) |
| Discovery interviews | https://claude.ai/artifact/LdjJKZ7WFQA1Ck2hfXjUok | Guides in `docs/research/` |
| Live product | https://compass.vox-a.ai | Live — Phase 1 (Admin) |

## MVP scope

**In scope**

- Manager chat on the phone: situation in natural language → policy answer with source → next step.
- Answers resolved for the specific situation (country, contract type, union agreement): Compass reads them from the conversation and asks when they are unknown and relevant, never guesses. Team members can be in different countries.
- Manager access from the customer's Google Workspace: HR enables the groups that define managers; each manager sets language and home location on first access.
- Action drafts (message to the team member, request to HR), always reviewed by the manager before sending.
- Explicit HR escalation for sensitive situations (harassment, health, dismissal) and for uncovered situations. Compass does not guess.
- Contextual wellbeing support, only where it fits the situation.
- HR policy management: upload many files, review the combined draft with the source of every rule and the changes against the live policy, preview it as a manager, publish now or per country on a date, and restore a previous version.
- HR insights: aggregated situation trends with no way to identify a manager or a team member.
- Multi-company: a new company is onboarded through the product, without code changes.
- Privacy by design: the manager history keeps the conversation with names and contact details replaced by placeholders, encrypted per customer and visible only to that manager; HR analytics are aggregated with a minimum group size.
- Evaluation suite (40+ cases) running against the production pipeline, with results in Grafana.

**Out of scope (for now)**

- Compass Connect (HR service workflows) and Compass Insights (organizational improvement).
- Dedicated leadership development content.
- Native app and messaging channels (e.g. WhatsApp).
- Connectors to Google Drive, SharePoint or intranets (files are uploaded).

**Fictional customer:** a retail company operating in Brazil, the United States and France, with synthetic policies and one wellbeing benefit. The full org chart comes later through HRIS sync.

## Stack

- Frontend: Next.js (App Router), TypeScript, Tailwind CSS, shadcn/ui — mobile first.
- Backend: Kotlin, Spring Boot, layered (domain, controller, service, repository, config).
- Data: PostgreSQL with pgvector.
- Embeddings: voyage-4-nano (open weights, self-hosted, 1024 dimensions). Upgrade path to the Voyage 4 API models without re-indexing, since the family shares one embedding space.
- Observability: Grafana reading product and evaluation metrics.
- Infrastructure: AWS (us-east-1) with Terraform; DNS on Cloudflare.

## Delivery plan

| Phase | Goal | Exit criteria |
|---|---|---|
| 0. Design & approval | Architecture, screens, API contract and data model | Architecture and prototype approved |
| 1. Walking skeleton | End-to-end answer with source, live on the phone | compass.vox-a.ai answers a real question |
| 2. Core product | Ingestion and retrieval, answer pipeline, action drafts, wellbeing, eval harness | Full manager flow, evals running in the pipeline |
| 3. Trust, HR and multi-company | Privacy and history, HR insights, second company onboarding, 40+ evals | All case requirements covered |
| 4. Narrative | Director's brief, build story, demo rehearsal | Submission ready |

Phases 1–3 run with parallel subagents, each owning one area against the contract defined in Phase 0.

Time budget: 48 focused hours. Each phase is delivered as its own pull request, reviewed and merged before the next one starts, so every change stays traceable.
