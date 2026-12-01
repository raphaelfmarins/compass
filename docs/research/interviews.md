# Discovery interviews (Brazil)

Notes from four discovery interviews: three managers, run with the [manager interview guide](manager-interview-guide.md), and one HR professional, run with the [HR interview guide](hr-interview-guide.md). Interviewees are anonymised: no names, employers or details that could identify a person. Quotes stay in the original Portuguese, with an English translation in italics.

## Manager A — healthcare (hospital, shift team)

**Context.** Leads a shift team in a hospital. During the situation they described, they were on shift in the hospital, with a phone and a computer. The team talks to them by phone or the ward extension.

**What they said.**
- The most frequent hard situation is sick leave announced at the last minute, with no time to find a replacement or move someone from another ward. The team ends up understaffed and overloaded: "Nesses casos não tem muito o que se fazer" *(In these cases there isn't much you can do)*.
- They escalate to the general coordination. Resolution takes time: reassigning someone means waiting for other wards to confirm their staff.
- When a personal matter could expose the employee, they share only what is necessary.
- Would they use the applicable policies on the phone, with guidance? "Sim! Principalmente por facilitar o acesso às orientações da instituição e permitir uma tomada de decisão mais rápida." *(Yes! Mainly because it makes the institution's guidance easier to reach and allows a faster decision.)*
- They would still miss direct support from coordination for situations that need a specific evaluation and decision.

**Takeaways.** Fits the core user: a first-line manager under a central coordination, on a phone, with minutes to act. Fast access to the rules is valued, but cases that need a judgement call must still reach the people who decide.

## Manager B — healthcare (hospital, 24h shifts, PJ contracts)

**Context.** Leads a team on 24-hour shifts in a hospital. The professionals are contractors (PJ), not employees (CLT), so they have no CLT rights such as paid leave or paid sick leave. During the situation they described, they were in their office with a computer.

**What they said.**
- The team comes to them practically every week. Shift swaps are frequent; shift organisation and swaps are the common demands.
- They know the rules well, authorise swaps themselves and resolve on the spot. The documentation that formalises each swap is kept in the files of the team's WhatsApp group.
- When a swap cannot happen for someone's personal reasons, they mediate without exposing the reasons: "preservar a privacidade e a individualidade de cada profissional é fundamental" *(preserving each professional's privacy and individuality is essential)*.
- Policies on the phone "não faria tanta diferença para mim" *(wouldn't make much difference to me)*: they master the procedures and write them themselves, validated by the hospital's Quality department.
- What they miss is mobile access to the hospital's patient record system.

**Takeaways.** Weekly frequency is real, but for scheduling, not leave. A manager who authors the procedures is not the user: Compass helps managers who apply rules written by someone else. Contract type (PJ vs CLT) changes which rules exist at all.

## Owner C — small retail business

**Context.** Owns and runs a small retail business. Everything goes through the phone and WhatsApp.

**What they said.**
- Rarely unsure: "geralmente eu procuro tudo no google" *(I usually look everything up on Google)*. Complex cases go to the accountant.
- Nothing is withheld from employees; they are clear about employees' rights and look up references before answering.
- "As políticas da empresa sou eu que faço" *(I'm the one who writes the company's policies)*. Employees have their contract and their duties.

**Takeaways.** Not the target customer: there is no central HR, no written policy to ground answers in, and the owner is also the rule-maker. Their alternatives (Google, the accountant) are good enough.

## HR D — HR manager (company with its own HR and payroll teams)

**Context.** Manages HR in a company where HR and payroll (DP) answer managers' questions. Managers reach HR in conversation, by email (often to formalise what was said) and through an internal WhatsApp chatbot.

**What they said.**
- The most frequent questions from managers: labour routines (leave, absences, lateness, sick notes, hour bank, working hours); conflicts and behaviour in the team; performance (feedback, reviews, low performance, development); people moves (hiring, promotions, pay changes, dismissals); and internal policies (benefits, rules, procedures).
- The volume is not measured today; it varies with each area's demand.
- A common mistake: a manager guides an employee on labour routines without checking the internal rules or asking HR. Particular to their culture: promising merit raises or promotions before HR's formal review. It has dropped after three years of culture work.
- The cost: conflicting information, rework to correct the guidance, dissatisfied employees and, in some cases, labour risk. It also erodes trust in management and the sense that policies are applied consistently.
- Policies live on the intranet, as PDF manuals and guides. HR and payroll keep them up to date, guided by Legal/Compliance, often together with Internal Communication.
- What HR would want to follow: the most frequent questions; volume and whether specific demands are rising; the questions left unresolved (where the tool falls short or the policy lacks information); the most critical topics; and which areas of the company ask the most.
- Aggregated indicators are enough to find patterns and act early, and protecting managers' privacy builds trust in the tool. For a critical indicator, they would want more detail on the context, within confidentiality rules, to act more precisely.

**Takeaways.** Confirms the buyer's pain: inconsistent guidance, rework and labour risk, with no measure of demand today. Confirms the policy source (PDF manuals owned by HR with Legal). Raises three asks for Insights to investigate with more HR interviews: unresolved questions, areas of the company, and more context on critical cases.

## Patterns

- **Value depends on who writes the rules.** The manager who applies rules set by a central function (A) wants Compass; the ones who write the rules (B, C) do not.
- **Shifts and staffing are the weekly situations.** Last-minute absences and shift swaps came up first, in both hospitals.
- **Contract type decides the answer.** With PJ contracts, leave and sick-pay questions do not arise; the rules differ from CLT.
- **Privacy is instinctive.** Both managers share only what is necessary and protect personal reasons.
- **Some cases need a person.** Escalation to coordination stays, for decisions that need evaluation.
- **Phone, WhatsApp and the ward extension are the channels.** No manager described an HR portal or ticketing system; HR D's company already answers managers through an internal WhatsApp chatbot.
- **HR fears inconsistency more than volume.** HR D described wrong guidance given without checking the rules, and cannot measure how many questions arrive today.

## What I changed because of it

Each point is checked against the product as it is today; where the product already did it, the interviews confirm it. None of the interviewees is a customer, so their own cases were not added to the eval set.

1. **Target customer.** Kept: multi-site companies with central HR and many first-line managers ([Product Strategy](../Product%20Strategy.md), "Who and where"). Not owner-led small businesses where the owner writes the rules (Owner C), nor managers who author the procedures (Manager B).
2. **Contract type changes the answer.** Answers resolve by the employee's contract; when it is unknown and the rules differ by contract, Compass asks instead of guessing ([decision log](../architecture-decisions.md), "Situation location" and "Answer pipeline").
3. **Share only what is necessary.** Names are pseudonymised before saving and before the model; history is visible to its manager only; HR sees groups of 5+ ([decision log](../architecture-decisions.md), "Name pseudonymisation", "Insights privacy").
4. **Bringing in HR or coordination stays a first-class outcome.** Sensitive and uncovered cases go to HR with the request already drafted for the manager to review ("HR involved" in the prototype; "Answer pipeline" and "Coverage gap" in the decision log). This is the direct support Manager A asked for.
5. **Channel.** Mobile web first, no install ([decision log](../architecture-decisions.md), "Channel"). WhatsApp stays an open question (P4, "More channels", proposed), to be decided on pilot data, not opinion.
6. **Scheduling first.** Shift swaps and staffing are a rule topic of their own ("Scheduling & overtime", decision log "Rule topics"). Out of scope: clinical systems such as patient records; Compass is not a system of record ([Product Strategy](../Product%20Strategy.md), "What Compass does not do").
7. **Policy source.** HR D's policies are PDF manuals owned by HR and payroll, reviewed by Legal: the format Compass ingests today, with HR reviewing the extracted rules before publishing ("Policy pipeline" in the decision log).
8. **What HR follows in Insights.** Already there: most frequent situations by category, volume and trend, and outcomes, including situations brought to HR ("Insights" in the decision log). Now built too:
   - **Unresolved questions by topic**, to show where the policy lacks information: the "Gaps to close" panel ([decision log](../architecture-decisions.md), "Coverage gaps in Insights"). Its value for HR still needs validation in more HR interviews.

   One HR interview is not enough to change the product, so these stay as points to investigate in more HR interviews, not as proposals:
   - **Areas of the company** with the most questions.
   - **More context on critical cases**, and how it fits with aggregate-only Insights (groups of 5+).
9. **Channel.** HR D's company already serves managers through an internal WhatsApp chatbot: one more signal for the WhatsApp open question, still decided on pilot data.
