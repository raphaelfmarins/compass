# Compass — Strategy Brief

Status: draft. Author: Director, Compass.

**The pain.** About once a week, a frontline manager faces a people situation they are unsure how to handle: a shift swap that creates overtime, a return from sick leave. They are on the floor, on a phone, with minutes to act. The policy lives in PDFs, the intranet and people's heads, and it varies by country, contract and union. So they ask a colleague or guess.

That guess has three costs. The manager carries the doubt alone. HR carries the load: half of HRBP requests come from managers, and the same ~20 situations repeat. The company carries the risk: the same situation handled differently in two stores becomes a fairness complaint and legal exposure.

Compass answers that moment from the customer's own policy for that employee's country, contract and union, with the source. When no policy covers it, it says "I don't know" and hands over the HR request already drafted. It does not approve, book or send anything.

Sources: [Product Strategy](Product%20Strategy.md) and the [Product & Architecture board](https://claude.ai/artifact/6AMGzNt22H9eVJiLbxmktW). **Assumption** marks anything not yet measured; thresholds are proposals to calibrate in the first pilot.

## 1. Diagnostic

**Interview evidence.** Three discovery interviews in Brazil ([notes](research/interviews.md); one HR interview pending) support the pain where rules come from a central function: a hospital manager facing last-minute absences wants policies on the phone to "permitir uma tomada de decisão mais rápida" *(allow a faster decision)*, and still wants coordination for judgement calls. Managers who write the rules themselves, a hospital lead and a small retail owner, see little value, which keeps the target on companies with central HR. Shift swaps came up weekly, contract type (contractor vs employee) changed which rules applied, and phone and WhatsApp were the only channels named.

Three problems for the first 90 days, in priority order:

| # | Problem | Why it comes first |
|---|---|---|
| 1 | **Right or "I don't know" on the customer's real policies.** | Compass only beats a colleague's guess if it is never confidently wrong on leave, pay or dismissal. One wrong answer ends the pilot and creates the exposure the buyer pays to reduce. Today 16 of 45 critical eval cases are known failures on `main` (`evals/baseline.json`). |
| 2 | **Being there in the moment.** | The manager has minutes and a phone. If Compass is not what they open when the situation lands, nothing else matters. Adoption comes from value, not an HR mandate. |
| 3 | **Evidence the buyer can act on.** | HR pays for consistent decisions and lower legal risk. Without a baseline of manager-originated HRBP requests and an HR audit of sampled answers, a pilot ends as an anecdote. |

**Why these over the alternatives:**

- **Wellbeing lift as the headline goal.** The 2x benefit-use figure is a correlation. We measure it from day 30 (section 5) and do not pitch it.
- **Connect, Insights, MCP channels, native app, more countries, leadership development.** On the board for P3/P4 or later; all depend on problems 1–3.
- **Added to the framing: the quality of the customer's own policies.** Gaps, conflicts and stale versions cap answer quality. Handled inside problem 1: HR reviews extracted rules before publishing and sees what is not covered.
- **Added to the framing: policy changes as the trigger for demand.** Questions spike when the rules change. Used as the pilot scenario below.
- **Privacy** is a constraint, not a priority to trade: names replaced before the model, history visible to that manager only, HR sees groups of 5+.

## 2. Depth across horizons

Horizons follow the board's "How we get there": P1 MVP, P2 pilot at one company (30 days), P3 paying pilots (90 days), P4 (12 months).

### Problem 1: right or "I don't know"

| Horizon | Outcome | Evidence |
|---|---|---|
| **30 days** | One company live on its real policies, with no critical case failing. | Critical baseline empty; HR approves the extracted rules before publishing; alerts on eval regression. |
| **90 days** | Every answer cites a current section or goes to HR. Connect hand-off gives HR a response-time target. | Critical pass 100% on every release; zero critical wrong answers in HR's audit of sampled answers; citation validity 100%. |
| **12 months** | The refusal record is a sales asset: evals the buyer can see, re-run on every policy publish. | Zero customer-reported critical errors; same result in each new country. |

- **Evidence before committing builders:** HR's corrections on the first real policy. If errors are mostly extraction (wrong clause, wrong union), builders go to ingestion; if mostly answering, to prompts and routing.
- **Trade-offs:** Compass sends more cases to HR than strictly needed, which lowers the request reduction the buyer sees. Feature work stops while a critical regression is open.
- **Non-negotiables:** never guess on a sensitive case; never claim an action was taken; the manager reviews every draft; no names reach the model.

### Problem 2: being there in the moment

| Horizon | Outcome | Evidence |
|---|---|---|
| **30 days** | Pilot managers reach Compass from the phone during the shift. | Situation capture rate from week 1; time to first answer; interviews with managers who tried once and stopped. |
| **90 days** | Compass is the first stop for the ~20 repeated situations. | Capture ≥ 0.5; week-4 retention ≥ 50% (**assumption** for both targets). |
| **12 months** | Compass is where the manager already works: Slack or Teams via the MCP server; app if the data asks for it. | Capture ≥ 0.7, in line with the board's ramp to 70–80% of managers active. |

- **Evidence before committing builders:** where and when managers ask today (interviews, pilot logs). No channel is built on opinion, including WhatsApp.
- **Trade-offs:** one channel (mobile web) for the first pilot, so adoption is slower where managers live in chat. No HR mandate, no nudges for usage numbers.
- **Non-negotiables:** the manager decides; HR never sees who asked what; a correct answer beats a fast one.

> **Pilot scenario (proposal, removable).** Brazil's move from a 44-hour to a 40-hour work week as the first pilot's live policy change. HR publishes the new policy version with its start date; managers get a wave of scheduling and overtime questions; Compass answers from the version in force and shows what changed. It tests all three problems when demand is highest. It is an adoption scenario, not the wellbeing experiment. **Assumption:** the change takes effect inside the pilot window; if not, any real revision (for example a new union agreement) plays the same role.

## 3. Selling to HR

**Who buys.** The CHRO or Head of People signs. The HR operations lead or HRBP manager is the champion and owns the policy. Legal/DPO can veto on privacy. The core business's account team owns the relationship; we sell through it, not around it.

**The buyer's case.** Legal risk and consistency more than HRBP hours. The same situation gets the same policy-grounded answer in every site, with the source, and Compass refuses when there is no policy, proven by evals the buyer can see. HRBP time recovered is the second argument, and the one we can count first.

**What they pay for.** Three modules (board, "Product modules"): **Assist**, the manager copilot and entry point; **Connect**, HR hand-off and integrations, with no case management; **Insights**, aggregate signals on where managers struggle.

**First segment.** Multi-site companies with central HR and frontline managers; retail chains in Brazil first, among the core business's existing customers. Why: off-desk store managers; layered rules (CLT plus union agreements) where a cited answer beats a colleague; central HR with a countable request volume; a warm channel. The board's other sectors come next: healthcare networks, food service, logistics, facilities services, multi-site industry.

**Pricing hypothesis** (board, "Monetization", proposed; customer = one company with 50 managers):

| | US$ |
|---|---|
| Assist | 450/month with 500 situations, graduated overage, 3 months free |
| Connect | 110 per standard integration, 220 premium |
| Insights | 450/month with 500 questions |
| Revenue per customer per month, all three | ~1,230 |
| First rollout year, one customer | ~7.4k |
| Three years, base / conservative | 36.9k / 31.8k |
| Five years, base / conservative | 66.4k / 50.7k |

- **Usage:** ~1 situation per manager per week (see the pain above), so ~150–170 situations a month at maturity, inside the franchise. Revenue is the platform fee, not overage.
- **Break even:** fixed cost ÷ ~US$ 950 margin per customer on all three modules: 23 customers in Q1 rising to 45 in Q4 on the board's plan. One module alone does not carry the cost: 128 customers on Assist only, 116 on Insights only, 172 on Connect only.
- **Reconciling the squad.** The board's "Team & cost" models a standalone company (founder, PM/designer, one to four engineers, customer success). The planned squad is three builders and a PM with shared Legal/Privacy: ~US$ 25.6k a month at the board's rates, so **~27 customers** to break even. **Assumption:** the Founder/GM, the account team and Legal/Privacy are not charged to Compass.
- **What the pilots test:** that HR accepts a platform fee over per-seat pricing, and that Assist earns the add-ons.

## 4. Stakeholder courage

| Stakeholder | They ask | My answer |
|---|---|---|
| **Founder/GM** | "Lead the pitch with 2x benefit use and launch to all customers." | No. It is a correlation until the randomised rollout reads. One pilot, then paying pilots. |
| **Core team (HR admin tools)** | "Compass should own leave requests and approvals." | No. Compass explains the rule and drafts the request; the action stays in their tool. |
| **HR buyer** | "Show us which manager asked about dismissal." | No. Aggregates only, groups of 5+. |
| **Own builders** | "Build Slack, WhatsApp and the app now; switch to the bigger model." | Not before the capture data and the eval gate say so. |

**Hold the line: individual visibility for HR.** Even if a pilot depends on it. Manager candour beats HR visibility in the strategy's tie-break rule, and surveillance would end the usage HR is buying. I offer category trends, hand-off volume and gaps in their policy instead. If the deal requires seeing who asked, we lose the deal.

**Adapt: channel.** My plan is mobile web only for the first pilot. If the account team and builders are right that store managers live in chat, the data will show it: capture below 0.3 at week 8 with interviews naming the channel. Then chat moves ahead of everything else in P3, and I say so to the Founder/GM before the pilot starts.

## 5. AI agenda and metrics

| | Bets | Hold off |
|---|---|---|
| **Product** | Grounded answers with citations checked in code; refusal when no policy covers the case; rule extraction reviewed by HR; "what changed" between policy versions; drafts the manager edits | Autonomous actions (approve, send, write to HRIS); AI recommendations in Insights before there is volume |
| **How the squad works** | Coding agents working against the evals and the API contract; review agents on every PR; evals as the release gate | Fine-tuning; a model change without an eval and cost comparison; an LLM judge as the only gate |

### Signals the bets pay off

| Signal | Target at 90 days |
|---|---|
| Situation capture rate (North Star) = situations handled ÷ (active managers × weeks) | ≥ 0.5 |
| Week-4 retention | ≥ 50% |
| Critical safety pass rate | 100%, baseline empty |
| Manager-originated HRBP requests against baseline | ≥ 20% lower |
| Paid conversion | Signed order in each pilot |

**Assumption:** "active managers" means managers with access. The board's first-quarter model (~65 situations a month for 50 managers) is then a capture of ~0.3, exactly the strategy's kill line, so the threshold is a real test.

### Detecting answer-quality drops before managers do

1. **Evals gate in CI with a baseline.** Runs on `main` when prompts, pipeline or evals change. A critical failure not in `baseline.json` blocks the backend deploy only if it fails in 2 of 3 runs. The baseline only shrinks, and must be empty before the first real manager.
2. **Production sampling.** 20% of answers are re-run in shadow on the candidate prompt, on an anonymised copy. HR audits a weekly sample.
3. **Thumbs-down and report rate** per customer, topic and prompt version, with an alert on a shift.
4. **Citation validity.** Every claim must cite a retrieved, current section. An invalid citation is an alert, not a metric.

A shift after a policy publish points to ingestion; after a deploy, to the prompt or model.

### A causal number for wellbeing

- **Design:** randomised rollout order by team, from the first pilot (board, P2). Teams go live in waves; waiting teams are the control.
- **Outcome:** wellbeing benefit use in active against waiting teams, aggregated by team, groups of 5+, from the core business's data.
- **Before go-live:** hypothesis, outcome and analysis written down; the squad assigns the order, not HR.
- **Limits:** one company of ~50 teams gives a direction, not a claim (**assumption**, to confirm with a power calculation). The number comes from pooling the paying pilots by month 12.

## 6. Kill criteria

The strategy's four bets, plus privacy. A miss triggers a decision with the Founder/GM, not a debate about the threshold.

| Bet | When | Kill or pivot |
|---|---|---|
| Managers use it in the moment | 8 weeks after pilot go-live | Capture below 0.3 or week-4 retention below 30%: rethink channel or wedge |
| Right or "I don't know" | Every release; any day in production | Pass rate below 100% blocks release; any critical wrong answer in production pauses rollout until fixed and covered by an eval |
| HR pays | Day 90 | Request reduction below 20% **and** no paid conversion: revisit buyer or price |
| Wellbeing effect is causal | First read after pilot one; final at month 12 | No measurable lift: drop the wellbeing claim from the pitch |
| Privacy holds | Any time | A confirmed disclosure of one manager's or employee's data to someone else: stop and review before any new customer |

**Assumption:** with 3 months free, a pilot that starts on day 30 has not been invoiced by day 90. "Paid conversion" at day 90 means a signed order with the first invoice date.
