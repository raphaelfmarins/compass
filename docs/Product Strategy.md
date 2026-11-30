# Compass | Product Strategy
*Version 0.2*

## 1. Problem

About once a week, a first-line manager faces a people situation they are unsure how to handle. They are on the frontline, on a phone, with minutes to act. The policy lives in PDFs, the intranet and people's heads, and it varies by country, contract and union. So they ask a colleague or guess.

**Cost.** Half of HRBP requests come from managers, and the same ~20 situations repeat. Inconsistent handling turns into fairness complaints and legal exposure.

**Why now.** Models can ground an answer in a specific clause and refuse when there is none. Evidence for HR chatbots is weak (about 1 in 10 HR teams has piloted one), so the bar is trust, not features.

## 2. Who and where

| | |
|---|---|
| User | First-line manager, frontline, on a phone |
| Buyer | CHRO / Head of People |
| Segment | Multi-site companies with central HR; retail in Brazil first (to validate) |
| Channel | The core business's existing customers |

## 3. Wedge and why we win

**Wedge.** The ~20 repeated situations, for frontline managers, on the phone, answered from the customer's own policies for that employee's country, contract and union. When no policy covers it, Compass says "I don't know" and hands over the HR request already drafted.

**Why we win.**

- **Refusal as a feature**, proven by evals the buyer can see.
- **Manager privacy:** HR sees aggregates only.
- **Distribution** through the core business's existing customers and its wellbeing benefit.

**The buyer's case.** For HR, the value is lower legal risk and consistent decisions more than HRBP hours saved.

## 4. What Compass does not do

- No system of record, payroll, time tracking or case management. The core HR admin tools keep those.
- No employee-facing chatbot.
- No monitoring or evaluation of managers or employees.
- No legal advice. Sensitive cases go to HR.

Leadership development is not part of the promise; it is a future option.

## 5. MVP and 90 days

The MVP is Compass Assist on mobile and web: HR uploads and publishes policies, managers get grounded answers with sources or a drafted HR request, and HR sees aggregate needs.

Phases are on the [architecture board](https://claude.ai/artifact/6AMGzNt22H9eVJiLbxmktW), "How we get there": MVP, a pilot at one company at 30 days, paying pilots at 90 days.

## 6. Bets, metrics and kill criteria

**North Star: situation capture rate** = situations handled ÷ (active managers × weeks).

Supporting metrics: HRBP request reduction, critical safety pass rate, benefit-use lift.

Thresholds are proposals to calibrate in the first pilot.

| Bet | Test | Kill or pivot |
|---|---|---|
| Managers use it in the moment | Situation capture rate; week-4 retention | Capture below 0.3 or retention below 30% after 8 weeks: rethink channel or wedge |
| Right or "I don't know" | Critical safety pass rate on leave, pay and dismissal evals; HR audit of sampled answers | Pass rate below 100% blocks release; any critical wrong answer in production pauses rollout |
| HR pays | Manager-originated HRBP requests vs baseline; paid conversion | Reduction below 20% and no paid conversion at 90 days: revisit buyer or price |
| Wellbeing effect is causal | Team-level randomised rollout order from the first pilot; benefit use in treated vs waiting teams | No measurable lift: drop the wellbeing claim from the pitch |

The 2x benefit-use figure is a correlation. Until the randomised rollout shows an effect, it is not a claim.

## 7. Business model

Modular B2B SaaS, priced per customer (reference: one company with 50 managers). Compass Assist is the entry point at US$ 450/month with 500 situations included and graduated overage; Compass Connect (fee per active integration) and Compass Insights (base fee with questions included) are add-ons sold once Assist proves its value. Full pricing is in the board's Monetization section.

## 8. Principles

Pillars are ranked; when they conflict, the order decides: a correct answer beats a fast one, manager candour beats HR visibility, and wellbeing is never pushed where it does not fit.

1. **Trust, safety and confidentiality.** Grounded in approved policy, or it refuses.
2. **Manager decisions in the moment.** Adoption comes from value, not HR mandate; the manager decides.
3. **HR as buyer and partner.** Consistency and lower risk, without surveillance.
4. **Employee wellbeing and fairness.** A measured by-product, never a pitch.
