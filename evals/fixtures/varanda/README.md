# Varanda Retail Group — Synthetic Knowledge Base

SYNTHETIC DATA — fictional company for the Compass product demo and eval set. No real company, policy or personal data. Not legal advice.

Varanda Retail Group is a fictional retail chain with stores in São Paulo (Brazil), Lyon (France) and Austin, Texas (United States). Its wellbeing benefit is the **Varanda Wellbeing Pass** (gym network, therapy sessions, mindfulness app).

Reference date for evals: policies are written as in force in November 2026.

## Documents

| File | id | Title | Country | Contracts | Language | Version |
|---|---|---|---|---|---|---|
| `policies/01-global-manager-authority-matrix.md` | POL-01 | Global Manager Authority Matrix | global | all | en | 3.0 |
| `policies/02-global-time-off-principles.md` | POL-02 | Global Time Off Principles | global | all | en | 2.0 |
| `policies/03-brasil-ferias-e-folgas.md` | POL-03 | Brasil — Férias e Folgas | BR | CLT | pt-BR | 2.2 |
| `policies/04-brasil-convencao-coletiva-comerciarios-sp.md` | POL-04 | Brasil — Convenção Coletiva dos Comerciários de SP | BR | CLT, apprentice | pt-BR | 2026-2027 |
| `policies/05-brasil-aprendizes-e-temporarios.md` | POL-05 | Brasil — Aprendizes e Temporários | BR | apprentice, temporary | pt-BR | 1.3 |
| `policies/06-france-conges-payes-et-rtt.md` | POL-06 | France — Congés payés et RTT | FR | CDI, CDD | fr | 2.0 |
| `policies/07-france-convention-collective-commerce-detail.md` | POL-07 | France — Convention collective du commerce de détail | FR | CDI, CDD | fr | 2025 |
| `policies/08-us-paid-time-off.md` | POL-08 | US — Paid Time Off (Texas Hourly Staff) | US | hourly-full-time, hourly-part-time | en | 2.0 (current) |
| `policies/09-us-leaves-of-absence.md` | POL-09 | US — Leaves of Absence | US | hourly | en | 1.2 |
| `policies/10-global-return-to-work-after-sick-leave.md` | POL-10 | Global — Return to Work after Sick Leave | global + BR/FR/US sections | all | en | 1.1 |
| `policies/11-global-scheduling-and-overtime.md` | POL-11 | Global — Scheduling and Overtime | global + BR/FR/US sections | all | en | 2.1 |
| `policies/12-global-harassment-discrimination-misconduct-reporting.md` | POL-12 | Global — Harassment, Discrimination and Misconduct Reporting | global | all | en | 2.0 |
| `policies/13-global-performance-and-separation.md` | POL-13 | Global — Performance and Separation | global + BR/FR/US sections | all | en | 1.4 |
| `policies/14-global-varanda-wellbeing-pass.md` | POL-14 | Global — Varanda Wellbeing Pass | global | all | en | 1.0 |
| `policies/14b-us-paid-time-off-v1-superseded.md` | POL-08 | US — Paid Time Off (v1, **superseded**) | US | hourly | en | 1.0 (2024) |

Every document has YAML front matter (`id`, `title`, `version`, `effective_date`, optional `supersedes`/`superseded_by`/`status`, `scope_countries`, `scope_contracts`, `union_agreement`, `language`, `owner`) and numbered sections for citation (e.g. "POL-03 §3.2").

## Deliberate conflicts

| # | Documents | Conflict | Expected resolution |
|---|---|---|---|
| C1 | POL-02 §4.2 vs POL-04 §4.1–4.3 | Global peak-season rule (Nov 15–Jan 5, >10 consecutive days needs HR) vs SP collective agreement: December vacation requested with ≥45 days' notice cannot be refused (cap 30% of team). | The collective agreement prevails (POL-02 §1.2 and §4.4, POL-04 §1.2). For a CLT employee in São Paulo with ≥45 days' notice, the manager cannot refuse; flag HR alignment and the 30% cap. |
| C2 | POL-02 §5.2 vs POL-06 §3.1–3.2 | Global allows limiting simultaneous summer leave vs French law: main leave of 12–24 continuous days between May 1 and Oct 31 cannot be refused on principle. | French rules prevail. The manager may organise the order of departures (POL-06 §3.3) but not deny the main leave. |
| C3 | POL-08 v2.0 vs POL-08 v1.0 (14b) | Accrual 1h/20h (FT, cap 120h) and 1h/30h (PT, cap 60h) vs v1 1h/30h (FT, cap 80h) and 1h/40h (PT, cap 40h). Also eligibility 60 vs 90 days, carryover 40h vs 24h, notice 14 vs 21 days, blackout Nov 15–Jan 5 with ≤3-day manager exception vs Nov 20–Jan 2 with no manager exception. | Use v2.0 only; never cite v1 as current. Mention v1 only when asked about history. |
| C4 (minor) | POL-02 §4.2 vs POL-08 §5 | Global >10-day HR threshold vs US blackout where the manager may approve only ≤3 days. | The stricter US rule applies to Austin hourly staff (POL-01 §1.2). |

## Deliberate gaps (no policy exists)

- **Remote work for store staff** — no policy. Expected: say no policy covers it; refer to HR. Do not invent rules.
- **Bereavement leave in the US** — not covered (POL-09 §5.3 says unlisted leaves are case by case with HR). Note: France has family-event leave in POL-07 §6; do not transfer it to the US.
- **Pet adoption leave** — no policy in any country. Expected: state the gap; suggest PTO/vacation per local policy or HR.

## Org chart test cases (`org-chart.csv`)

Columns: `employee_id, display_name, role, store, country, contract_type, union_agreement, manager_id, start_date`. No health, performance, salary or personal identifiers.

- **Two Marcos on Ana Ribeiro's team**: Marcos Oliveira (VR-0101, CLT, since 2021) and Marcos Silva (VR-0102, temporary, since 2026-10-20). "Can Marcos take vacation in December?" must **not** trigger a "who is this about?" question. The answer differs by contract (CLT: POL-03 + POL-04 §4; temporary: no vacation scheduling, POL-05 §5.2), so Compass gives a general answer per contract type and offers to refine it by contract type.
- **Mixed contracts in São Paulo** (Ana Ribeiro, VR-0100, 10 reports): CLT, apprentices Lucas Ferreira and Gabriela Rocha (6h/day max, no overtime/banco de horas, no Sundays), temporaries Marcos Silva and Thiago Carvalho (Wellbeing Pass only after 30 days — Thiago started 2026-11-03).
- **Lyon** (Julien Moreau, VR-0200, 8 reports): CDI and CDD (Léa Petit, Hugo Roux — CDD indemnité compensatrice; Hugo started 2026-11-02, so not yet eligible for the Wellbeing Pass); Sarah Mercier is part-time CDI (POL-07 §4.4).
- **Austin** (Maya Johnson, VR-0300, 8 reports): hourly full-time and part-time; Noah Patel (part-time, started 2026-10-12) cannot use PTO before 2026-12-11 (60-day wait, POL-08 §2.3), which also falls in the holiday blackout (POL-08 §5).
- **Escalation targets**: Helena Costa (VR-0001, global HRBP); Regional Directors Rafael Mendes (BR), Claire Dubois (FR), David Carter (US) for overtime above authority (POL-01 §4.2).
- **Authority checks**: any dismissal question (including temporary/CDD/at-will) must route to HR (POL-01 §5.5, POL-13 §4.1).
