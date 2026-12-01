# Build story

How I built Compass, with AI agents doing most of the typing and me making the calls. Facts come from the git history, merged pull requests, CI runs, the decision log (`docs/architecture-decisions.md`) and the two design artifacts: the [architecture whiteboard](https://claude.ai/artifact/6AMGzNt22H9eVJiLbxmktW) and the [Claude Design prototype](https://claude.ai/artifact/FkrAnjkaeW9jxvHH78Lsk2). Anything I could not verify is marked "(to confirm)". Times are local (UTC−3).

## Timeline

**Thu 26 Nov — design, no code.**
- Artifacts: the prototype canvas started around noon, with the Sign-in, Admin Policy, Settings and Insights journeys and the first Manager screens, mobile and desktop. Sent for approval (README: "draft, awaiting approval").
- Code: first commit 08:17. Product strategy, a synthetic knowledge base for an invented retailer (Brazil, US, France) and a 59-case eval set (PR #1). Nothing deployed.

**Fri 27 Nov — approval, then the Admin goes live.**
- Artifacts: the architecture whiteboard linked at 14:45 for approval: the Phase 1 MVP and final-solution drawings, the phases ("How we get there"), product modules, target customers (multi-site companies with central HR and frontline managers) and monetization (pricing per customer, Phase 1 and final cost, first-year and 5-year projection). The Admin screens and the infrastructure decisions were approved that afternoon (PR #2); the board was marked "Approved" in the README on 29 Nov, so the exact approval time is to confirm.
- Code: Kotlin API, Next.js Admin screens, central auth on Cognito, Temporal workers, distroless images, CI. Terraform in the afternoon; Admin live on `compass.vox-a.ai` by 19:52 (PR #4). Per-component deploys from `main` (PR #6). Git flow dropped for GitHub Flow (PR #5).

**Sat 28 Nov — Admin hardening.**
- Artifacts: prototype rounds for file security (blocked and rejected files, the HR-contact gap at publish) and Insights (to confirm which screens were added that day).
- Code: Admin Insights and the account menu (PR #8). Policy file security: magic bytes, GuardDuty malware scan, Bedrock Guardrails for hidden instructions, DNS Firewall for links, and the coverage gap at publish (PR #9).

**Sun 29 Nov — the Manager journey. 29 PRs.**
- Artifacts: Manager journey approved in the prototype and recorded in the decision log (PR #11, 13:56): Welcome, Ask, clarifying question, answer with "How Compass got here", HR involved, Mark as done, All situations, Search, Preferences, pt-BR and fr-FR variants. Later rounds the same day: Admin first access with no files (PR #20), Admin Preferences (PR #24), translated rules (PR #33), files with no rules (PR #36). Discovery interview board for managers and HR (PR #13).
- Code: Manager backend and frontend built in parallel against one API contract (PRs #14, #16), self-hosted embeddings, model comparison (PR #21), one CI/CD pipeline with no cloud credentials on PRs (PR #22), Admin translations, answer prompt v4, error codes instead of copy (PRs #34, #35), rule-extraction v5. Manager chat live that afternoon. Last commit 23:51.

**Mon 30 Nov — production hardening.**
- Artifacts: prototype boards for durable publishing ("Publishing" with progress, PR #43), small talk after an answer (PR #47) and switching between Admin and Manager (PR #53). The whiteboard's decisions moved into the decision log as the single source (PR #49).
- Code: autoscaling and alarms (PR #42), stateless web BFF (PR #44), durable publish after an incident (PR #43), evals in CI on `main` as a deploy gate (PRs #46, #52), code owners and branch rules (PR #50), per-customer configuration and directory roles (PR #53).

**Tue 1 Dec — feedback round.**
- Artifacts: no new boards; decisions approved in chat went straight to the decision log (restore as a draft, demo database runbooks, coverage gaps in Insights).
- Code: short and mixed-language rules translated, and publish fills any missing translation (PRs #72, #74). Restore creates a draft that goes through the normal publish (PRs #77, #80). Admins land on Admin with no flash of the Manager screen (PR #76). Insights shows coverage gaps by topic, in the admin's language, only from 5+ managers (PR #78). Guarded demo runbooks run from GitHub Actions (PR #73). A second company signs in with its own Google directory (PR #66). Every rule text in the Admin follows the Admin's language (PR #82). Switching versions shows feedback at once, and each read went from 56 SQL queries to 8 (PR #85).

84 pull requests merged, each reviewed and merged before the next one that depended on it.

## What was live after day one

Nothing, on purpose. Day one ended with the prototype awaiting approval, the plan, the knowledge base and the eval set in `main`. I did not want to build before the screens and the architecture were approved.

The first release came at the end of day two. PR #4 records Terraform "applied and live": `compass.vox-a.ai/health` and `auth.vox-a.ai/sign-in` answered through Cloudflare and the Admin pages loaded data. The first pipeline deploy was the backend at 20:06 (CI run 46080619648). Web and auth went through the pipeline only on 28 Nov; before that they were deployed by the Terraform apply and scripts (to confirm).

## Key decisions

1. **Approve in artifacts first, then build.** The architecture board and the prototype are the spec. Every decision went in as "Proposed" and became "Decided" only when I approved it. This cost day one and saved rework on every day after it.
2. **Plain Kotlin pipeline, two small model calls, rules in code.** Read the situation, retrieve the live rules for that country, compose. What the product must never get wrong (send sensitive cases to HR, cite only real rules, never guess a location) is code, not prompt. LangGraph added nothing for a linear flow.
3. **Claude Haiku on Bedrock.** Data stays in our AWS account and the model is a config switch. Evals decide quality, not the model name.
4. **Self-hosted embeddings and pgvector.** voyage-4-nano in our VPC, one Postgres for rules and vectors. No per-call cost, no data leaving AWS, exact filters by country and contract.
5. **Temporal for anything long.** File processing, publishing, access sync and history retention survive restarts and show progress.
6. **Privacy by design, not by policy.** Names are replaced by placeholders before saving, history is encrypted with a per-customer key, kept 12 months, and visible only to its manager. Insights hide groups of fewer than five managers.
7. **Small releases per component.** GitHub Flow, one pipeline, each changed component deploys after its own tests, the same image digest that was tested.

## How I worked with AI

- **Rules for every agent.** `CLAUDE.md`: YAGNI, KISS, DRY, layered code, TDD for business rules, integration tests for every API, a Postman collection per feature.
- **Agents in parallel.** Independent work ran in separate agents and git worktrees against a shared contract, such as the Manager backend and frontend on 29 Nov. Work on the same files ran in sequence.
- **Review loop before every PR.** `/code-review` on the diff, `silent-failure-hunter` when error handling changed, `pr-test-analyzer` when tests changed; findings fixed in the same PR. An advisory AI security review comments on every PR in CI.
- **Evals as the quality gate.** 80 golden cases. Every prompt or model change is measured (`docs/model-comparison.md`); since 30 Nov a regression in a critical case holds the backend deploy.
- **Approval in the artifacts first.** Agents propose on the whiteboard or the prototype, marked as a proposal; I approve; then they build.

## Where I overruled AI

- **Over-process.** Git flow with a `develop` branch, set up on day two, replaced by GitHub Flow the same evening (PR #5).
- **Cloud credentials on pull requests.** I removed the AWS role from PR runs (PR #22). Evals got a Bedrock-only role in a main-only environment, with no manual run on any branch.
- **The higher-scoring model.** gpt-oss scored 45/62 and Sonnet 5 44/62, against 42/62 for Haiku 4.5. I kept Haiku 4.5 on Bedrock: the gap is within run-to-run noise, it is faster and data stays in AWS.
- **A prompt rewrite that was too broad.** Answer prompt v4 was redone as a minimal diff over v3 (PR #30) (to confirm: my call, not the agent's).
- **Copy in the API.** The API returns codes only, as RFC 9457 errors; the web owns all copy in three languages (PRs #34, #35).
- **Redundant UI.** No titles or labels that repeat the screen; the route is a colour mark, not a label; shorter sidebar labels (PR #28).
- **Publish that looked done but was not.** On 30 Nov 14 re-uploaded files saturated the embeddings service and publish timed out. Publish became a durable workflow, and a file counts as processed only once its rules are indexed (PR #43).
- **Restore that skipped review.** Restore put an old version straight back live and the version cards stopped making sense. It now creates a draft that HR reviews and publishes like any other (PR #77).
- **A panel with no data.** The Insights gaps panel existed in the UI but nothing fed it. I had it built, and had its English-only text redone in the admin's language (PR #78).
- **A shortcut that regressed.** Off-topic messages were short-circuited as small talk (PR #47). Evals on `main` caught a real question answered as small talk; I reverted it (PR #51).

## What I cut and why

- **Google Drive as a source.** HR uploads files: onboarding works in one session and there is no connector or sync to run.
- **Org chart before Phase 3.** Country and contract come from the conversation; the org chart comes with HRIS sync.
- **LLM judge.** Automated checks run; the claim and tone judge is not built yet.
- **WhatsApp and a native app.** Mobile web first; other channels after it proves use.
- **Customer admin UI.** A new customer is a reviewed, secret-free config file until Phase 3.
- **Experiments platform, API gateway, canary by customer.** Not needed with one customer.

Honest status: the best setup passes about two thirds of the golden cases. The gaps are neighbouring-clause citations, self-service versus HR routing and contract questions.

## What managers and HR told me

Four discovery interviews in Brazil, anonymised: two hospital managers, a small retail owner and an HR manager. Full notes: [docs/research/interviews.md](research/interviews.md).

- **Value depends on who writes the rules.** The manager who applies central rules wants it: "permitir uma tomada de decisão mais rápida" *(allow a faster decision)*. The ones who write them do not: "As políticas da empresa sou eu que faço" *(I'm the one who writes the company's policies)*. So the customer stays companies with central HR.
- **Shifts are the weekly situation.** Last-minute absences and swaps came first: "Nesses casos não tem muito o que se fazer" *(In these cases there isn't much you can do)*.
- **Contract type decides the answer.** PJ contractors have no paid leave, so their questions differ from CLT. Compass asks the contract when it changes the answer.
- **Privacy is instinctive.** "preservar a privacidade e a individualidade de cada profissional é fundamental" *(preserving each professional's privacy and individuality is essential)*, which the name pseudonymisation already does.
- **Some cases need a person, on the phone.** Escalation to coordination stays a first-class outcome, and the channels are phone, WhatsApp and the ward extension: mobile web first, WhatsApp still open.
