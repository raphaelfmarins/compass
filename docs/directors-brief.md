# Compass — Director's Brief

Status: draft for the hiring panel (take-home case, Part 2). Author: Director, Compass.

Compass is a mobile-first copilot for first-line people managers. A manager describes a situation; Compass says what the company policy allows for that person, cites the source, drafts the next step for the manager to review, and hands sensitive or uncovered cases to HR. HR teams at client companies buy it. The squad is three builders and a PM, with shared Legal/Privacy. The core business owns the client relationship and the HR admin tools; Compass does not approve, book or send anything, and does not rebuild leave, payroll or case-management workflows.

**Assumption** marks anything not yet measured. Product facts come from this repo: [README](../README.md), [architecture decisions](architecture-decisions.md), [assistant voice](assistant-voice.md), [evals](../evals/README.md), [cost estimate](cost-estimate.md), [model comparison](model-comparison.md) and the approved [Product & Architecture board](https://claude.ai/artifact/6AMGzNt22H9eVJiLbxmktW).

## 1. Diagnostic: three problems for the first 90 days

> **TODO(author): add discovery interview insights here (pending).** Guides in `docs/research/`; synthesis on the [discovery board](https://claude.ai/artifact/LdjJKZ7WFQA1Ck2hfXjUok). Expected to confirm or reorder priorities 2 and 3.

| # | Problem | Why it comes first |
|---|---|---|
| 1 | **Answer trust on high-stakes topics** (leave, pay, dismissal), which depends on **policy ingestion quality per company** | One wrong answer on pay or dismissal ends the pilot and creates legal exposure for the client. Today 16 of 45 critical eval cases fail on `main` (`evals/baseline.json`); the last full run passed 40/62 (65%). Retrieval quality also varies with each company's documents: re-extracting rules moved the score by several cases. |
| 2 | **Habit in the moment of need** (distribution to the floor) | Managers are on the shop floor with a phone, not at a desk. If Compass is not the first thing they open when a situation lands, the buyer sees no usage and nothing else matters. HR mandates do not create habit; useful answers in under ~5 s do (p50 4.3 s today). |
| 3 | **Buyer proof of fewer avoidable HR escalations** | The CHRO pays for HR capacity and consistent decisions, not for "AI". Without a credible before/after on avoidable HR requests, pilots do not convert. |

**Deliberately not prioritised in 90 days:**

- **Privacy across BR/US/EU** is a non-negotiable requirement, not a problem to solve later. It is already in the design: names replaced before the model, history encrypted per customer and visible to the manager only, Insights hidden below 5 managers. Legal/Privacy signs off each new country before go-live (LGPD, US state law, GDPR with a DPIA for France).
- **Connect, Insights, native app, WhatsApp, more countries, leadership content.** Each one depends on problems 1–3 being solved first. They stay on the board as P3/P4.
- **Wellbeing causal impact.** It needs volume and a control group; it is a 12-month question (section 5c).

## 2. Depth: problems 1 and 3 across horizons

### Problem 1 — answer trust

| Horizon | Outcome | Evidence |
|---|---|---|
| **30 days** | Pilot live at one company (real policies, one country, ~50 managers). Their policy goes through ingestion with HR review before publishing. | Zero critical errors in production sampling; critical eval pass ≥ 90% on our cases plus a customer smoke set built from their policy; HR reviewer agrees with ≥ 95% of extracted rules. |
| **90 days** | Critical baseline empty. Every high-stakes answer cites a current section or goes to HR. | Critical pass 100% for two consecutive releases; "Bad" rate < 5% of answers; citation validity 100% (checked in code). |
| **12 months** | Trust is a sales asset: a published quality report per customer, renewed each policy change. | Zero client-reported critical errors; customer smoke set runs on every publish. |

- **Evidence before committing builders:** the HR reviewer's corrections on the first real policy. If most errors are extraction (wrong clause, wrong country), builders go to ingestion; if most are answering, they go to prompts and routing. We do not guess which.
- **Trade-offs:** we route to HR more often than needed (lower self-service rate) rather than risk a wrong "yes" on pay. We accept slower feature work: nothing new ships while a critical regression is open.
- **Non-negotiable:** never guess on sensitive cases; never claim an action was taken; every claim cites a current section; manager reviews every draft; no names reach the model.

### Problem 3 — buyer proof

| Horizon | Outcome | Evidence |
|---|---|---|
| **30 days** | HR baseline captured: avoidable requests per manager per week, by category, for 4 weeks before go-live. | Baseline from the client's HR ticketing or inbox (counts only). |
| **90 days** | 2–3 paying pilots; avoidable HR requests down in Compass teams against teams not yet live. | ≥ 20% fewer avoidable requests (**assumption** for the target); ≥ 40% of enabled managers active weekly; "Mark as done" shows ≥ 50% handled without HR. |
| **12 months** | Outcome for the next stage: Assist renewals plus a Connect or Insights expansion, on the same evidence. | 15+ paying customers; net revenue retention ≥ 110%; cost per supported situation stays near US$ 0.03. |

- **Evidence before committing builders:** HR confirms which request categories are "avoidable" in their own words, and gives us the counts. Without a baseline we do not build reporting.
- **Trade-offs:** we stagger go-live by site to get a comparison group, which slows full rollout by a few weeks. We report outcomes HR can audit, not engagement vanity numbers.
- **Non-negotiable:** the proof is aggregated (groups of 5+ managers). HR never sees who asked what.

## 3. Selling to HR

**Who buys.** The CHRO or Head of People signs. An HR operations lead or HRBP manager is the champion and owns the policy. Legal/DPO holds a veto on privacy. The core business's account team owns the relationship and opens the door; we do not sell around them.

**What they pay for.** HR capacity recovered (fewer avoidable requests), consistent decisions across sites (less legal risk), and an aggregate view of where managers struggle. Not seats of a chatbot.

**First segment.** Multi-site retail in Brazil, 500–5,000 employees, already a client of the core business. Why:

- Off-desk frontline managers with frequent situations (scheduling, leave, absence, conduct).
- Layered policy (CLT, regional union agreements), where a cited answer beats asking a colleague.
- Central, overloaded HR with measurable request volume; the existing relationship makes pilots cheap.
- Next: healthcare networks and food service (board, "Target customers"); the US and France once Brazil converts.

**Pricing hypothesis** (approved board, "Monetization"; one customer = 50 managers):

| Module | Price (US$ / month) | Unit cost | Margin |
|---|---|---|---|
| **Assist** (entry) | 450 with 500 situations; overage 0.22 → 0.15 → 0.07 (graduated, floor 0.06); 3 months free (6 with annual) | AI ~0.03 per situation (measured); serve ~110 per customer (**assumption**) | 72% base |
| **Connect** | 110 per standard integration (Slack, Teams, Google Chat), 220 premium (SAP, Workday, TOTVS); 25% off from the 4th | 27 / 55 (**assumption**) | 75% |
| **Insights** | 450 with 500 agent questions, then 0.75 → 0.45 | ~0.05 per question (**assumption**) | 82% base |

- **Per customer:** year 1 ≈ US$ 9.6k revenue (3 free months, then Assist, Connect from month 7, Insights from month 10); 5-year base ≈ US$ 97k, conservative ≈ US$ 68k.
- **Break even:** fixed cost ÷ ~US$ 940 margin per customer on all three modules. On the board's standalone plan that is 23 customers in Q1 rising to 46 in Q4 (first-year cost US$ 392.7k). For this squad (three builders and a PM at the board's salary rates, ~US$ 25k/month plus ~US$ 0.4k infra) it is **~27 customers** (**assumption**: shared Legal/Privacy and the core team's account time not charged to Compass).
- **What we test in pilots:** that HR accepts a platform fee with a situation franchise over per-seat pricing; that 500 situations is the right franchise for 50 managers (~10 per manager per month); that the free period converts at ≥ 50%.
- **Value check (assumption):** 50 managers avoiding 2 HR requests a month each, at ~US$ 20 of HR time per request, is ~US$ 2,000 a month, against US$ 450–890 for Assist.

## 4. Stakeholder courage

| Stakeholder | Push-back | Response |
|---|---|---|
| **Founder/GM** | "Turn it on for every core client now; bundle it free to lift benefit usage." | No. Broad launch before critical evals are clean risks one wrong dismissal answer at scale. Three pilots, paid after the free period. Wellbeing is suggested only where it fits; pushing it for numbers breaks manager trust and the causal measurement. |
| **Core team (HR admin tools)** | "Compass should own leave requests and approvals too." | No. That is their product. Compass explains the rule and drafts the request; the action happens in their tool. We integrate (HRIS sync for the org chart, links into their flows) and never duplicate. |
| **HR buyer** | "Show us which manager asked about dismissal." | No. Manager candour beats HR visibility (Product Strategy, pillar order). Insights stays aggregate with groups of 5+. Surveillance would kill usage, and usage is what HR is buying. |
| **Own builders** | "Switch to the stronger model / start Connect / build the native app." | Not yet. Model changes go through the eval gate with cost per situation (`model-comparison.md`: Haiku 4.5 scores within two cases of the best tested setup at half the cost). Connect and the app wait for paid demand. |

**Hold the line — HR buyer asking for individual visibility.** Even if a large pilot depends on it. Manager history is visible only to that manager; Insights hides groups under 5. I offer what HR actually needs: category trends, escalation volume and gaps in their policy. If the deal requires surveillance, we lose the deal.

**Adapt — core client team wants pilots free and tied to their renewal cycle.** I accept the timing and keep the free period inside the approved pricing (3 months, 6 with annual). In return the pilot contract states the success criteria and the paid conversion date up front. The free period stays; the open-ended free pilot does not.

## 5. AI agenda and metrics

| | Bets | Hold off |
|---|---|---|
| **Product** | Grounded answers with code-checked citations (Claude Haiku 4.5, read then answer); rule extraction per company, reviewed by HR before publishing (topic agreement 1.00 between runs); cross-lingual answers; drafts the manager edits | Autonomous actions (approve, send, write to HRIS); AI recommendations in Insights before there is volume and a control group |
| **How the squad works** | Coding agents with parallel subagents against evals and the API contract; review agents on every PR; evals as the release gate, owned by the squad | Fine-tuning (no proven need, hurts portability); an LLM judge as the only gate |

### (a) Signals the bets pay off

| Signal | Target at 90 days |
|---|---|
| Weekly Successfully Supported Managers (North Star) | ≥ 40% of enabled managers |
| Week-4 retention of managers who used it once | ≥ 50% |
| Situations handled without HR ("Mark as done") | ≥ 50% |
| Critical eval pass rate | 100% (baseline empty) |
| Cost per supported situation | ≤ US$ 0.05 |

### (b) Detecting answer-quality drops before managers do

1. **Evals gate in CI.** 80 cases, 45 critical. Run on `main` when prompts, pipeline or evals change. A critical failure not in `baseline.json` is re-run once and then holds the backend deploy. The baseline only shrinks without explicit approval.
2. **Production sampling.** 20% of answers are re-run in shadow on the candidate prompt and scored (anonymised copy only). The LLM judge is not built yet; until it is, the squad reviews a weekly sample by hand.
3. **Citation validity.** Every answer is checked in code: each claim cites a retrieved, current section. Any invalid citation is an alert, not a metric.
4. **Manager signals.** "Bad" rate and copy/report rates per customer, category and prompt version.
5. **Drift alerts in Grafana** on route mix, not-covered rate, clarifying-question rate, latency and tokens, per customer and per prompt version. A shift after a policy publish points to ingestion; after a deploy, to the prompt or model.
6. **Per-customer smoke set (proposal):** a few cases generated from each customer's policy, run on every publish.

### (c) A causal number for team wellbeing

- **Design:** stepped-wedge rollout by site (or team where sites are small). Sites go live in randomised order; not-yet-live sites are the control at each step.
- **Outcome:** wellbeing benefit usage by team members (activation and monthly use), aggregated per team, groups of 5+, from the core business's benefit data. Usage is an access signal, not a health measure.
- **Pre-registration before the first site goes live:** hypothesis, primary outcome, minimum detectable effect, analysis (mixed model with site and period effects), stopping rules. Assignment is done by the squad, not by HR.
- **Guardrail:** wellbeing suggestions stay situational. If suggestion frequency changes mid-study, the study restarts.
- **When:** design at 90 days, first read at ~9 months, result at 12 months. Needs ~20+ sites (**assumption**, to confirm with a power calculation on the baseline).

## 6. Kill criteria

Reviewed at each checkpoint with the Founder/GM. One miss triggers a decision meeting; the "kill" column ends or pivots the bet.

| When | Pivot if | Kill if |
|---|---|---|
| **Any time** | A critical error reaches a manager (wrong leave, pay or dismissal guidance): pause that customer until fixed and covered by an eval. | A confirmed disclosure of one manager's or employee's data to someone else. |
| **Day 30** | Critical eval pass < 90% on the pilot's policy. | No company agrees to a pilot with real policies. |
| **Day 90** | Weekly active < 25% of enabled managers, or no measurable drop in avoidable HR requests. | Fewer than 2 of 3 pilots convert to paid, **and** weekly active < 25%. |
| **Month 6** | Cost per situation > US$ 0.10, or Assist margin < 50%. | Fewer than 6 paying customers. |
| **Month 12** | Net revenue retention < 100%. | Fewer than 15 paying customers, or no buyer renews on the evidence. |
