# Build story

How I built Compass in one week, with AI agents doing most of the typing and me making the calls. Every fact here comes from the git history, the merged pull requests, the CI runs and the decision log (`docs/architecture-decisions.md`). Anything I could not verify is marked "(to confirm)". Times are local (UTC−3).

## Timeline

| Day | What happened |
|---|---|
| **Thu 26 Nov** | First commit at 08:17. Phase 0 only: product strategy, user journeys, the architecture board and the interface prototype as artifacts for approval, a synthetic knowledge base for a fictional retailer (Brazil, US, France) and a 59-case eval set. Merged as PR #1. No code. |
| **Fri 27 Nov** | Decisions approved and recorded (PR #2). Then the build: Kotlin API with the HR policy and access domain, Next.js Admin screens, a central auth service on Cognito, Temporal workers, distroless images, CI on arm64. Terraform for AWS in the afternoon; Admin live on `compass.vox-a.ai` that evening (PR #4, 19:52). Per-component deploy pipelines from `main` (PR #6). Switched from git flow to GitHub Flow the same day (PR #5). |
| **Sat 28 Nov** | Admin Insights and the account menu (PR #8). Policy file security: magic-byte checks, GuardDuty malware scan, Bedrock Guardrails for hidden instructions, DNS Firewall for links, and the "how do managers reach HR" coverage gap at publish (PR #9). |
| **Sun 29 Nov** | The busiest day: 29 PRs. Manager journey backend and frontend built in parallel against one API contract (PRs #14, #16), self-hosted embeddings, discovery interview guides, advisory AI security review on PRs, model comparison (PR #21), one CI/CD pipeline with no cloud credentials on PRs (PR #22), Admin translations (en-US, pt-BR, fr-FR), answer prompt v4, error codes instead of copy (PRs #34, #35), rule-extraction v5. Last commit at 23:51. |
| **Mon 30 Nov** | Hardening. Autoscaling and CloudWatch alarms (PR #42), stateless web BFF (PR #44), durable publish after an incident (PR #43), evals in CI on `main` as a deploy gate (PRs #46, #52), code owners and branch rules (PR #50), per-customer configuration and directory roles (PR #53). |

52 pull requests merged in five days. Each one was reviewed and merged before the next one that depended on it.

## What was live after day one

Nothing, on purpose. Day one (26 Nov) ended with the plan, the artifacts awaiting approval, the knowledge base and the eval set in `main`. I did not want to build before the architecture and the screens were approved.

The first production release came at the end of day two (27 Nov). PR #4 records Terraform "applied and live": `https://compass.vox-a.ai/health` and `https://auth.vox-a.ai/sign-in` answered through Cloudflare, and the Admin pages loaded data as the demo admin. The first deploy through the pipeline was the backend at 20:06 the same evening (CI run 46080619648). The web and auth first went out through the pipeline on 28 Nov; before that they were deployed by the Terraform apply and scripts (to confirm). The manager chat went live on 29 Nov.

## Key decisions

1. **Approve in artifacts first, then build.** The architecture board and the prototype are the spec. Every decision went in as "Proposed" and became "Decided" only when I approved it. This cost day one and saved rework on every day after it.
2. **Plain Kotlin pipeline, two small model calls, rules in code.** Read the situation, retrieve the live rules for that country, compose. What the product must never get wrong (send sensitive cases to HR, cite only real rules, never guess a location) is code, not prompt. LangGraph added nothing for a linear flow.
3. **Claude Haiku on Bedrock.** Data stays in our AWS account and the model is a config switch. Evals decide quality, not the model name.
4. **Self-hosted embeddings and pgvector.** voyage-4-nano in our VPC, one Postgres for rules and vectors. No per-call cost, no data leaving AWS, exact filters by country and contract.
5. **Temporal for anything long.** File processing, publishing, access sync and history retention survive restarts and show progress.
6. **Privacy by design, not by policy.** Names are replaced by placeholders before saving, history is encrypted with a per-customer key, kept 12 months, and visible only to its manager. Insights hide groups of fewer than five managers.
7. **Small releases per component.** GitHub Flow, one pipeline, each changed component deploys after its own tests, the same image digest that was tested.

## How I worked with AI

- **Claude Code as the team.** `CLAUDE.md` sets the rules every agent follows: YAGNI, KISS, DRY, layered code, TDD for business rules, integration tests for every API, a Postman collection per feature, latest LTS versions pinned.
- **Agents in parallel.** Independent work ran in separate agents and git worktrees against a shared contract. On 29 Nov the Manager backend and frontend were built at the same time from the Manager API contract, then integrated. Work that touched the same files ran in sequence.
- **Review loop before every PR.** `/code-review` on the diff; `silent-failure-hunter` when error handling changed; `pr-test-analyzer` when tests changed. Findings were fixed in the same PR ("Address review: ..." commits on 30 Nov). An advisory AI security review also comments on every PR diff in CI.
- **Evals as the quality gate.** 80 golden cases now. Every prompt or model change is measured (`docs/model-comparison.md`). Since 30 Nov the evals run on `main` and a regression in a critical case holds the backend deploy.
- **Nothing architectural without my approval.** Agents propose in the artifact; I approve; then they build. The decision log is the record.

## Where I overruled AI

- **Over-process.** Git flow with a `develop` branch was set up on day two. I dropped it the same evening for GitHub Flow (PR #5): one person, short branches, `main` only.
- **Cloud credentials on pull requests.** PR plans used an AWS role. I removed it: PRs now run with no cloud credentials (PR #22). The evals got their own Bedrock-only role in a main-only environment, and I dropped the manual "run on any branch" option.
- **The higher-scoring model.** gpt-oss-20b/120b scored 45/62 and Sonnet 5 44/62, against 42/62 for Haiku 4.5. I kept Haiku 4.5 on Bedrock: two or three cases is within run-to-run noise, it is faster, and data stays in AWS. The remaining failures are citations and routing, not the model.
- **A prompt rewrite that was too broad.** The first answer prompt v4 rewrote too much and broke cases. I had it redone (to confirm: my call, not the agent's) as a minimal diff over v3 (PR #30), which then measured better once a placeholder bug was fixed.
- **Copy in the API.** The API returned English sentences. I made it return codes only, as RFC 9457 errors; the web owns all copy in three languages (PRs #34, #35).
- **Redundant UI.** I removed titles, labels and breadcrumbs that repeated what the screen already shows. The route is a colour mark, not a text label; sidebar labels were shortened (PR #28). Which other cuts were mine rather than agent-led is to confirm.
- **Publish that looked done but was not.** On 30 Nov 14 re-uploaded files saturated the embeddings service. Files still reached 100% without their rules indexed, and publish then timed out. I had publish moved into a durable workflow, with indexing required before a file counts as processed (PR #43).
- **A clever shortcut that regressed.** Off-topic messages were short-circuited as small talk (PR #47). The evals on `main` caught a real policy question being treated as small talk; I reverted the short-circuit (PR #51).

## What I cut and why

- **Google Drive as a source.** HR uploads files. It matches the live onboarding in the case and removes a connector, OAuth scopes and sync.
- **Org chart before Phase 3.** Compass reads country and contract from the conversation and asks when it matters. The org chart comes with HRIS sync, not a file HR must maintain.
- **LLM judge.** The automated checks run; the claim and tone judge is not built yet. Tone is not scored (to confirm when it lands).
- **WhatsApp and a native app.** Mobile web first. Other channels only after it proves use.
- **Customer admin UI.** A new customer is a reviewed, secret-free config file for now (`config/customers/<id>.yml`). The UI waits for Phase 3.
- **Sonnet 5 on Bedrock.** It needs a Marketplace agreement I have not accepted. It was compared on the Anthropic API only.
- **Experiments platform, API gateway, canary by customer.** Proposed for later phases; not needed with one customer.

Honest status: the best setup passes about two thirds of the golden cases. The known gaps are neighbouring-clause citations, self-service versus HR routing and contract questions.

## What managers and HR told me

TODO: add the interview notes (manager and HR discovery interviews in Brazil, guides in `docs/research/`).
