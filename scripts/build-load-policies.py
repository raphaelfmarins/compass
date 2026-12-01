#!/usr/bin/env python3
"""Writes docs/demo-policies/case-heavy: 30 synthetic policy files (about 3,000 rules) of the fictional
Northwind Retail for load tests. Deterministic: every run gives the same files.

Every clause has a bold heading "<qualifier> <concept>" that is unique in its country for its topic, so the
extracted rules keep distinct topic + subject + contract type keys and no file replaces another file's rules.
"""
import random
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "docs" / "demo-policies" / "case-heavy"

COUNTRIES = {
    "BR": {
        "name": "Brazil",
        "cur": "BRL",
        "hrbp": "the HR business partner in São Paulo",
        "sites": ["the São Paulo Paulista store", "the Curitiba Batel store", "the Recife Boa Viagem store",
                  "the Porto Alegre Moinhos store", "the Belo Horizonte Savassi store",
                  "the Campinas distribution center", "the Salvador Barra store"],
        "contracts": {"CLT": "CLT employees", "PJ": "PJ contractors", "temporary": "temporary workers",
                      "part-time": "part-time employees"},
        "contractor": "PJ",
        "group": "team",
    },
    "US": {
        "name": "the United States",
        "cur": "USD",
        "hrbp": "the HR business partner in Austin",
        "sites": ["the Austin Domain store", "the Denver Cherry Creek store", "the Columbus Easton store",
                  "the Raleigh Crabtree store", "the Phoenix Biltmore store", "the Dallas distribution center",
                  "the Portland Pearl store"],
        "contracts": {"employee": "full-time employees", "contractor": "independent contractors",
                      "temporary": "temporary workers", "part-time": "part-time employees"},
        "contractor": "contractor",
        "group": "crew",
    },
    "FR": {
        "name": "France",
        "cur": "EUR",
        "hrbp": "the HR business partner in Lyon",
        "sites": ["the Lyon Part-Dieu store", "the Lille Euralille store", "the Bordeaux Mériadeck store",
                  "the Nantes Atlantis store", "the Marseille Prado store", "the Saint-Priest distribution center",
                  "the Toulouse Blagnac store"],
        "contracts": {"CDI": "CDI employees", "contractor": "freelance contractors",
                      "temporary": "temporary agency workers", "part-time": "part-time employees"},
        "contractor": "contractor",
        "group": "staff",
    },
}

# Country-specific value ranges; a clause picks one value per placeholder.
VALUES = {
    "notice": {"BR": [30, 33, 36, 45], "US": [7, 10, 14, 21], "FR": [30, 45, 60, 90]},
    "request": {"BR": [15, 20, 30], "US": [10, 14, 21], "FR": [15, 30, 45]},
    "ot_daily": {"BR": [2], "US": [3, 4], "FR": [2, 3]},
    "ot_premium": {"BR": [50, 60, 70], "US": [50], "FR": [25, 50]},
    "ot_weekly": {"BR": [8, 10, 12], "US": [8, 10, 12], "FR": [6, 8, 10]},
    "rest": {"BR": [11], "US": [8, 10], "FR": [11]},
    "cert": {"BR": [2, 3], "US": [3, 5], "FR": [2, 3]},
    "sick_paid": {"BR": [15], "US": [5, 6, 7, 8], "FR": [3, 7, 10]},
    "probation": {"BR": [45, 90], "US": [60, 90], "FR": [60, 90, 120]},
    "final_pay": {"BR": [10], "US": [3, 6], "FR": [7, 15]},
    "small": {"BR": [150, 200, 250, 300], "US": [40, 50, 60, 75], "FR": [35, 45, 50, 60]},
    "large": {"BR": [1200, 1500, 2000], "US": [300, 400, 500], "FR": [250, 300, 400]},
    "meal": {"BR": [35, 40, 45], "US": [10, 12, 15], "FR": [9, 10, 11]},
    "retention": {"BR": [5, 10], "US": [3, 4, 7], "FR": [5, 6]},
}

STORE_TEAMS = [
    ("Bakery", "the bakery team"), ("Butchery", "the butchery counter team"), ("Checkout", "the checkout team"),
    ("Fresh produce", "the fresh produce team"), ("Stockroom", "the stockroom team"),
    ("Service desk", "the customer service desk team"), ("Visual merchandising", "the visual merchandising team"),
    ("Loss prevention", "the loss prevention team"), ("Store management", "the store management team"),
    ("Weekend shift", "the weekend shift team"),
]
OPS_TEAMS = [
    ("Warehouse", "the distribution center warehouse team"), ("Forklift", "the forklift operator team"),
    ("Delivery driver", "the home delivery driver team"), ("Overnight replenishment", "the overnight replenishment team"),
    ("E-commerce picking", "the e-commerce picking team"), ("Finance office", "the head office finance team"),
    ("IT support", "the IT support desk team"), ("Buying office", "the buying office team"),
    ("Contact center", "the customer contact center team"), ("Field management", "the regional field management team"),
]
APPROVERS = ["the store manager", "the area manager", "the operations director", "the department head"]

# Concept: (heading, contractors allowed, {placeholder: value kind or list}, [templates]).
# Every template sentence names {team}, so no two clauses share a sentence.
TOPICS = {
    "time-off": [
        ("vacation requests", False, {"a": "request", "b": [3, 5, 7]}, [
            "{Who} request vacation in the HR app at least {a} days before the first day off. {Appr} answers within {b} working days, and a request from {team} left unanswered by then is escalated to HR.",
            "Vacation for {who} is booked through the HR app no later than {a} days in advance; {appr} replies to {team} within {b} working days.",
        ]),
        ("peak season blackout", False, {"a": [2, 3, 4]}, [
            "{Who} may not take vacation during the {a} weeks before the year-end holidays at {site}. Exceptions for {team} need written approval from {appr}.",
            "No vacation is granted to {who} in the {a} weeks before the year-end holidays; {appr} may allow an exception for {team} in writing.",
        ]),
        ("vacation carry-over", False, {"a": [3, 5, 10], "m": [3, 6]}, [
            "{Who} may carry up to {a} unused vacation days into the next year. Days carried over by {team} must be taken within the first {m} months.",
            "Up to {a} vacation days of {who} may move to the following year, to be used by {team} within {m} months.",
        ]),
        ("public holiday work", False, {"p": [50, 100], "m": [30, 60]}, [
            "{Who} who work on a public holiday receive a {p}% premium on those hours or a replacement day off within {m} days, as agreed with the manager of {team}.",
            "Work on a public holiday by {who} is paid at a {p}% premium; instead, {team} may take a day off within {m} days.",
        ]),
        ("parental leave notice", False, {"a": [4, 8, 12]}, [
            "{Who} tell {appr} about planned parental leave at least {a} weeks before it starts, so cover for {team} can be planned.",
            "Planned parental leave of {who} is notified {a} weeks in advance; the manager of {team} arranges cover and asks for no medical details.",
        ]),
        ("bereavement leave", False, {"a": [2, 3, 5], "b": [1, 2]}, [
            "{Who} receive {a} paid days off after the death of a spouse, partner, child or parent, and {b} day(s) for a grandparent or sibling. No document is asked of {team} within those limits.",
            "After the death of a close family member, {who} get {a} paid days off ({b} day(s) for a grandparent or sibling); longer absences in {team} are agreed with {appr}.",
        ]),
        ("wedding leave", False, {"a": [3, 4, 5], "m": [30, 60]}, [
            "{Who} receive {a} consecutive paid days off for their wedding or civil partnership, taken within {m} days of the event. {Appr} approves the dates for {team}.",
            "For a wedding or civil partnership, {who} get {a} paid days, used within {m} days; dates in {team} are approved by {appr}.",
        ]),
        ("half-day leave", False, {"a": [2, 4, 6], "b": [2, 3, 7]}, [
            "{Who} may split up to {a} vacation days a year into half days, booked at least {b} days ahead. Half days are not available to {team} during inventory weeks.",
            "Up to {a} vacation days a year may be taken as half days by {who}, with {b} days' notice; {team} cannot book half days in inventory weeks.",
        ]),
        ("unpaid leave", False, {"m": [6, 12, 24], "a": [4, 8, 12], "b": [10, 15]}, [
            "{Who} with at least {m} months of service may ask for unpaid leave of up to {a} weeks. {Appr} decides within {b} days and records the decision for {team} in the HR app.",
            "Unpaid leave of up to {a} weeks is open to {who} after {m} months of service; {appr} answers {team} within {b} days.",
        ]),
        ("volunteer days", False, {"a": [1, 2], "b": [7, 14]}, [
            "{Who} receive {a} paid volunteer day(s) a year for registered charity work, agreed with {appr} at least {b} days before. No more than two members of {team} may volunteer on the same day.",
            "Charity volunteering gives {who} {a} paid day(s) a year, requested {b} days ahead; {appr} keeps at least half of {team} on duty.",
        ]),
    ],
    "sick-leave": [
        ("sickness notification", False, {"h": [2, 4]}, [
            "{Who} who are sick inform their manager before the start of the shift and no later than {h} hours after it. A text message to the manager on duty is enough for {team}.",
            "Sickness absence in {team} is reported by {who} to the manager on duty before the shift, or within {h} hours of its start at the latest.",
        ]),
        ("medical certificate deadline", False, {"a": "cert"}, [
            "{Who} send the medical certificate through the HR app within {a} days of the first day of absence. Late certificates from {team} are accepted when the delay is justified.",
            "A medical certificate reaches HR within {a} days of the first sick day of {who}; HR may accept a justified delay from {team}.",
        ]),
        ("self-certified absence", False, {"a": [1, 2, 3], "b": [2, 3, 4]}, [
            "{Who} may be absent for up to {a} day(s) in a row without a certificate, no more than {b} times a year. Beyond that, {team} provide a certificate from the first day.",
            "Self-certified sickness of up to {a} day(s) is allowed {b} times a year for {who}; after that, {team} need a certificate from day one.",
        ]),
        ("company sick pay", False, {"a": "sick_paid"}, [
            "{Who} receive full pay for the first {a} days of each sickness absence. After that, pay for {team} follows the statutory scheme of {cty}.",
            "Northwind pays {who} in full for {a} days of each sickness absence; later days for {team} follow the statutory rules of {cty}.",
        ]),
        ("medical privacy", True, {"r": "retention"}, [
            "Managers of {team} may not ask about a diagnosis or keep copies of medical certificates. Only HR stores certificates for {team}, for {r} years.",
            "No manager of {team} asks for a diagnosis or keeps certificates; HR holds the certificates of {team} for {r} years.",
        ]),
        ("return-to-work meeting", False, {"a": [5, 7, 10, 14], "b": [2, 3]}, [
            "After a sickness absence longer than {a} days, the manager of {team} holds a return-to-work meeting within {b} working days, covering workload and adjustments and never the diagnosis.",
            "{Who} back from more than {a} days of sickness meet the manager of {team} within {b} working days to agree adjustments.",
        ]),
        ("fitness for work", False, {"a": [21, 30, 60]}, [
            "{Who} returning from an absence of {a} days or more need a fitness-for-work note before resuming duties. HR, not the manager of {team}, requests the note.",
            "A fitness-for-work note is required before {who} resume work after {a} days of absence; HR asks {team} for it.",
        ]),
        ("phased return", False, {"a": [2, 4, 6], "p": [50, 60]}, [
            "{Who} may return on reduced hours for up to {a} weeks after a long absence, at no less than {p}% of contracted hours. {Appr} approves the plan for {team}.",
            "A phased return of up to {a} weeks at {p}% or more of contracted hours is open to {who}; {appr} signs the plan for {team}.",
        ]),
        ("sickness during vacation", False, {"a": [3, 5, 7]}, [
            "{Who} who fall sick during vacation keep the vacation days covered by a medical certificate sent within {a} days. The days are rescheduled with the manager of {team}.",
            "Vacation days lost to certified sickness are given back to {who} if HR receives the certificate within {a} days; {team} reschedule them with their manager.",
        ]),
        ("medical appointments", False, {"a": [2, 3, 4], "b": [2, 3]}, [
            "{Who} receive up to {a} hours of paid time a month for medical appointments that cannot be held outside working hours, with {b} days' notice to the manager of {team}.",
            "Paid time of up to {a} hours a month covers medical appointments of {who}; {team} give their manager {b} days' notice.",
        ]),
    ],
    "scheduling": [
        ("schedule publication", False, {"a": [7, 10, 14]}, [
            "Schedules for {team} are published in the HR app at least {a} days before the week starts. Later changes need the agreement of the member of {team} affected.",
            "The manager publishes the schedule of {team} {a} days ahead; any later change needs the consent of the person in {team} it affects.",
        ]),
        ("overtime approval", False, {"a": "ot_daily", "p": "ot_premium"}, [
            "{Who} work overtime only with prior approval from {appr}, up to {a} hours a day. Overtime in {team} is paid with a {p}% premium.",
            "Overtime by {who} needs advance approval from {appr} and is capped at {a} hours a day; {team} receive a {p}% premium on it.",
        ]),
        ("weekly overtime cap", False, {"a": "ot_weekly"}, [
            "Overtime for {who} may not exceed {a} hours a week. Above that cap, {appr} approves in writing for {team}.",
            "{Who} work no more than {a} hours of overtime a week; a higher figure for {team} needs written approval from {appr}.",
        ]),
        ("rest between shifts", True, {"a": "rest"}, [
            "{Who} have at least {a} consecutive hours of rest between two shifts. A roster that breaks this rule for {team} is blocked in the HR app.",
            "There are at least {a} hours of rest between the shifts of {who}; the HR app rejects rosters of {team} that break it.",
        ]),
        ("meal breaks", False, {"a": [5, 6], "b": [30, 45, 60]}, [
            "{Who} on shifts longer than {a} hours take a meal break of at least {b} minutes. Breaks in {team} are staggered so the area is never left unattended.",
            "A meal break of {b} minutes or more is taken by {who} on shifts over {a} hours; the manager of {team} staggers the breaks.",
        ]),
        ("shift swaps", False, {"a": [2, 3, 4], "b": [24, 48]}, [
            "{Who} may swap up to {a} shifts a month with a colleague in the same role, approved by {appr} at least {b} hours before the shift. Swaps outside {team} are not allowed.",
            "Up to {a} shift swaps a month are allowed within {team}, approved by {appr} {b} hours before the shift starts.",
        ]),
        ("time clock corrections", False, {"a": [2, 3, 5], "b": [3, 4]}, [
            "Missed clock-ins in {team} are corrected by the manager within {a} days with a reason recorded. More than {b} corrections a month for one person in {team} go to {appr}.",
            "The manager of {team} fixes a missed clock-in within {a} days; a member of {team} with over {b} corrections in a month is referred to {appr}.",
        ]),
        ("split shifts", False, {"a": [1, 2, 3], "b": [2, 3, 4]}, [
            "{Who} may be scheduled on a split shift no more than {a} time(s) a week, with a gap of at most {b} hours. Split shifts in {team} need the employee's written agreement.",
            "Split shifts for {who} are limited to {a} a week with a gap of {b} hours or less, and only with the written consent of the member of {team}.",
        ]),
        ("Sunday work", False, {"a": [1, 2, 3], "p": [50, 100], "b": [7, 15]}, [
            "{Who} work no more than {a} Sunday(s) a month. Each Sunday worked in {team} is paid at a {p}% premium or compensated with a day off within {b} days.",
            "Sunday work by {who} is limited to {a} a month; {team} receive a {p}% premium or a day off within {b} days.",
        ]),
        ("on-call duty", True, {"amt": "small", "a": [1, 2]}, [
            "{Who} placed on call receive {cur} {amt} per on-call week, and call-outs are paid as overtime. On-call duty in {team} is limited to {a} week(s) a month.",
            "An on-call week pays {who} {cur} {amt}; no member of {team} is on call for more than {a} week(s) a month.",
        ]),
    ],
    "conduct": [
        ("dress code", True, {}, [
            "{Who} wear the Northwind uniform and a visible name badge during working hours at {site}. Exceptions for {team} on religious or medical grounds are agreed with {appr}.",
            "The uniform and name badge are worn by {who} on every shift; {appr} agrees religious or medical exceptions for {team}.",
        ]),
        ("supplier gifts", True, {"amt": "small", "a": [5, 7, 10]}, [
            "{Who} may not accept gifts from suppliers worth more than {cur} {amt} a year. Gifts above that value offered to {team} are declared in the HR app within {a} days.",
            "Supplier gifts over {cur} {amt} a year are refused by {who}; any such offer to {team} is declared within {a} days.",
        ]),
        ("personal phone use", True, {"m": [5, 10]}, [
            "{Who} keep personal phones away from work areas and use them only on breaks. In an emergency, a member of {team} may take a call of up to {m} minutes after telling the manager on duty.",
            "Personal phones of {who} stay in the locker during shifts; urgent calls of up to {m} minutes in {team} are allowed with the manager's consent.",
        ]),
        ("conflict of interest", True, {"a": [10, 15, 30]}, [
            "{Who} declare any family relationship with a colleague in their reporting line or with a supplier within {a} days of becoming aware of it. {Appr} decides on the measures for {team}.",
            "A family link with a supplier or a colleague in the reporting line is declared by {who} within {a} days; {appr} sets the measures for {team}.",
        ]),
        ("confidential information", True, {"a": [24, 48]}, [
            "{Who} may not share sales figures, prices before launch or customer data outside Northwind. A suspected breach by {team} is reported to {appr} within {a} hours.",
            "Sales figures, unreleased prices and customer data handled by {team} stay inside Northwind, and a suspected leak is reported to {appr} within {a} hours.",
        ]),
        ("harassment response", True, {"a": [12, 24]}, [
            "Harassment of any kind is forbidden in {team}, and a manager who witnesses it stops the behaviour at once and records the facts within {a} hours.",
            "Unwanted comments, contact or intimidation are forbidden in {team}, and a manager who sees them intervenes and writes down the facts within {a} hours.",
        ]),
        ("fair decisions", False, {"m": [12, 24]}, [
            "Decisions about shifts, training and promotion in {team} are based only on job-related criteria. The manager keeps the reason for each decision about {team} for {m} months.",
            "Only job-related criteria count when {who} are given shifts, training or promotion; reasons for decisions in {team} are kept for {m} months.",
        ]),
        ("investigation confidentiality", True, {"r": "retention"}, [
            "During an investigation involving {team}, only the investigator, {appr} and the people interviewed know about the case. Statements from {team} are kept for {r} years.",
            "An investigation in {team} is known only to the investigator, {appr} and the witnesses; witness statements from {team} are kept for {r} years.",
        ]),
        ("social media", True, {}, [
            "{Who} may not post photos of back-office areas, customers or colleagues taken at {site}. Posts about Northwind by {team} state that the views are personal.",
            "Photos of customers, colleagues or back-office areas at {site} are not posted by {who}; online comments by {team} about Northwind are clearly personal.",
        ]),
        ("alcohol and drugs", True, {}, [
            "{Who} may not work under the influence of alcohol or drugs. A manager of {team} who suspects impairment removes the person from duty with pay for the rest of the shift and informs {appr} the same day.",
            "Working while impaired by alcohol or drugs is forbidden for {who}; a suspected case in {team} is sent home on full pay and reported to {appr} that day.",
        ]),
    ],
    "separation": [
        ("resignation notice", False, {"a": "notice"}, [
            "{Who} who resign give at least {a} days' notice in writing. {Appr} may waive part of the notice for {team} at the employee's request.",
            "A resignation by {who} is given in writing with {a} days' notice; {appr} may shorten it for {team} on request.",
        ]),
        ("dismissal notice", False, {"a": "notice"}, [
            "Northwind gives {who} at least {a} days' notice of dismissal, or pay in lieu, except for serious misconduct. {Appr} approves each notice for {team} before it is issued.",
            "Dismissal of {who} comes with {a} days' notice or pay in lieu unless there is serious misconduct; notices in {team} are approved by {appr}.",
        ]),
        ("probation ending", False, {"a": "probation", "b": [1, 2, 7]}, [
            "Either party may end the contract of {who} during the first {a} days with {b} day(s) of notice. The manager of {team} records the reason in the HR app.",
            "During the {a}-day probation, the contract of {who} can end on {b} day(s) of notice; the manager of {team} writes down why.",
        ]),
        ("exit interview", True, {"a": [5, 10]}, [
            "{Who} leaving Northwind are offered an exit interview with HR in their last {a} days. Answers from {team} are reported only in aggregate.",
            "HR offers {who} an exit interview during their last {a} days; results from {team} are shared only in aggregate.",
        ]),
        ("final pay", False, {"a": "final_pay", "b": [1, 2]}, [
            "Final pay for {who}, including unused vacation, is paid within {a} days of the last working day. The manager of {team} confirms the last day in the HR app within {b} day(s).",
            "{Who} receive final pay and unused vacation within {a} days of leaving; the manager of {team} confirms the leaving date within {b} day(s).",
        ]),
        ("equipment return", True, {"a": [3, 5, 7]}, [
            "{Who} return uniforms, badges, keys and devices on their last working day. Items not returned by {team} within {a} days are reported to {appr}.",
            "Badges, keys, devices and uniforms of {who} are handed back on the last day; missing items from {team} after {a} days go to {appr}.",
        ]),
        ("access removal", True, {"h": [2, 4, 24]}, [
            "System and building access for {who} ends with the last shift. The manager of {team} confirms the removal within {h} hours.",
            "Access of {who} to systems and buildings is closed at the end of the last shift, confirmed by the manager of {team} within {h} hours.",
        ]),
        ("garden leave", False, {"a": [7, 14, 30]}, [
            "{Appr} may place {who} on paid garden leave for up to {a} days of the notice period. During garden leave, members of {team} do not contact customers or suppliers.",
            "Up to {a} days of the notice of {who} may be paid garden leave at the decision of {appr}; {team} on garden leave stay away from customers and suppliers.",
        ]),
        ("reference letters", True, {"a": [5, 10, 15]}, [
            "Reference letters for {who} confirm only dates and job title unless the person asks in writing for more. Requests from former members of {team} are answered within {a} days.",
            "A reference for {who} states dates and role only, unless more is requested in writing; former members of {team} get it within {a} days.",
        ]),
        ("contract non-renewal", False, {"a": [10, 15, 30]}, [
            "{Who} on fixed-term contracts are told whether the contract will be renewed at least {a} days before it ends. {Appr} signs off non-renewals in {team}.",
            "Renewal decisions for fixed-term {who} are shared {a} days before the end date; {appr} approves each non-renewal in {team}.",
        ]),
    ],
    "wellbeing": [
        ("allowance amount", False, {"amt": "small", "m": [3, 6]}, [
            "{Who} receive a Northwind Wellbeing Allowance of {cur} {amt} a month on the wellbeing card. Unused balance for {team} carries over for {m} months.",
            "The Wellbeing Allowance gives {who} {cur} {amt} a month; balance not used by {team} stays available for {m} months.",
        ]),
        ("gym network", False, {"m": [3, 6, 12]}, [
            "{Who} may use the allowance at partner gyms, pools and studios near {site} and may switch provider once every {m} months. Classes outside the network are not reimbursed for {team}.",
            "Partner gyms, pools and studios are covered for {who}, with one provider change every {m} months; {team} are not refunded for classes outside the network.",
        ]),
        ("therapy sessions", False, {"a": [2, 4, 6]}, [
            "{Who} may book up to {a} online therapy sessions a month through the allowance. Sessions used by {team} are confidential and never reported to managers.",
            "The allowance covers {a} online therapy sessions a month for {who}; no manager learns whether {team} use them.",
        ]),
        ("wellness apps", False, {"amt": "small"}, [
            "{Who} may spend up to {cur} {amt} of the allowance a year on approved meditation, sleep and fitness apps. Apps not on the approved list are not reimbursed for {team}.",
            "Approved meditation, sleep and fitness apps are covered up to {cur} {amt} a year for {who}; other apps used by {team} are not refunded.",
        ]),
        ("allowance eligibility", False, {"a": [30, 60, 90]}, [
            "{Who} become eligible for the allowance after {a} days of service. Eligibility for {team} ends on the last day of the contract.",
            "The allowance starts for {who} after {a} days of service and stops for {team} on the last contract day.",
        ]),
        ("dependant cover", False, {"a": [1, 2, 3], "amt": "meal"}, [
            "{Who} may add up to {a} dependant(s) to the wellbeing plan at {cur} {amt} per dependant a month, deducted from pay. Dependants of {team} keep access until the end of the leaving month.",
            "Up to {a} dependant(s) of {who} can join the plan for {cur} {amt} each a month; cover for dependants of {team} ends with the leaving month.",
        ]),
        ("usage confidentiality", False, {"a": [30, 50]}, [
            "Northwind receives only aggregated usage data for {team} from the wellbeing partner, with a minimum group of {a} people. Managers of {team} may not ask anyone whether they use the allowance.",
            "Usage data on {team} reaches Northwind only in groups of {a} or more, and no manager asks whether a person uses the allowance.",
        ]),
        ("allowance during leave", False, {"m": [3, 6, 12]}, [
            "{Who} keep the allowance during sick, parental or unpaid leave of up to {m} months. Longer leave suspends the allowance for {team} until the return.",
            "The allowance continues for {who} during leave of up to {m} months; for longer leave, {team} get it back on return.",
        ]),
        ("allowance misuse", False, {"m": [3, 6]}, [
            "Use of the allowance by {who} outside its purpose, such as reselling gym passes, is misconduct. Misuse in {team} is reported to {appr} and the amount is recovered from pay within {m} months.",
            "Reselling passes or other misuse of the allowance by {who} is misconduct; {appr} recovers the amount from {team} within {m} months.",
        ]),
        ("manager mentions", False, {}, [
            "Managers of {team} may mention the allowance at onboarding and in 1:1s after busy periods, without assumptions about anyone's health. They never note such mentions in the performance records of {team}.",
            "The allowance may be mentioned to {who} at onboarding or after an intense period, with no assumptions about health; mentions are not recorded in the files of {team}.",
        ]),
    ],
    "other": [
        ("policy scope", True, {}, [
            "This policy applies to {who} at every site in {cty}, including {site}. Where a collective agreement gives {team} better terms, the agreement prevails.",
            "{Who} in {cty}, {site} included, are covered by this policy; better terms in a collective agreement for {team} prevail.",
        ]),
        ("policy precedence", True, {"r": "retention"}, [
            "When this document and an older Northwind policy disagree on a rule for {team}, this document prevails from 1 January 2027. Earlier versions for {team} are kept for {r} years.",
            "From 1 January 2027 this document replaces older Northwind policies on any rule for {team}; previous versions for {team} are archived for {r} years.",
        ]),
        ("unlisted cases", True, {"a": [5, 10]}, [
            "Cases for {team} that this policy does not cover are decided case by case by {appr}, who records the decision within {a} days.",
            "{Appr} decides any situation of {team} this policy does not list and writes the decision down within {a} days.",
        ]),
        ("employee discount", False, {"p": [10, 15, 20], "amt": "large"}, [
            "{Who} receive a {p}% discount on Northwind products, up to {cur} {amt} of purchases a month. The discount for {team} is personal and may not be shared.",
            "A personal {p}% discount on up to {cur} {amt} of purchases a month applies to {who}; {team} may not pass it on.",
        ]),
        ("uniform allowance", False, {"a": [2, 3, 4]}, [
            "{Who} receive {a} uniform sets a year at no cost. Extra uniforms for {team} are charged at cost unless damaged at work.",
            "Northwind provides {who} with {a} free uniform sets a year; extra sets for {team} are paid at cost unless worn out by work.",
        ]),
        ("meal benefit", False, {"amt": "meal"}, [
            "{Who} receive a meal benefit of {cur} {amt} per working day, credited monthly. The benefit for {team} is not paid for days of absence.",
            "A meal benefit of {cur} {amt} per day worked is credited monthly to {who}; {team} do not receive it for absent days.",
        ]),
        ("training budget", False, {"amt": "large", "a": [3, 5]}, [
            "Each member of {team} has a training budget of {cur} {amt} a year, approved by {appr}. Courses for {team} longer than {a} days need a written learning plan.",
            "{Who} may use {cur} {amt} a year on training approved by {appr}; courses over {a} days for {team} need a learning plan.",
        ]),
        ("travel expenses", True, {"a": [15, 30], "amt": "large"}, [
            "{Who} claim travel expenses with receipts within {a} days of the trip. Hotel costs for {team} above {cur} {amt} for a whole trip need approval from {appr}.",
            "Travel claims of {who} are filed within {a} days with receipts; hotel spend by {team} over {cur} {amt} per trip needs {appr}'s approval.",
        ]),
        ("company devices", True, {"h": [4, 12, 24]}, [
            "Company phones and laptops issued to {team} are for work, with limited personal use outside working hours. A lost device of {team} is reported within {h} hours.",
            "Devices given to {who} are for work use; {team} report a lost or stolen device within {h} hours.",
        ]),
        ("personnel file retention", True, {"r": "retention"}, [
            "Personnel files for {who} are kept for {r} years after the contract ends and then deleted. Managers of {team} keep no personal copies of HR documents.",
            "HR deletes the personnel files of {who} {r} years after they leave; managers of {team} hold no private copies.",
        ]),
    ],
}

# (topic key, slug, title, teams): 10 files per country, 30 in total.
FILES = [
    ("time-off", "time-off-stores", "Time Off: Stores", STORE_TEAMS),
    ("time-off", "time-off-operations", "Time Off: Distribution, Delivery and Head Office", OPS_TEAMS),
    ("sick-leave", "sick-leave", "Sickness Absence and Return to Work", None),
    ("scheduling", "scheduling-stores", "Scheduling and Overtime: Stores", STORE_TEAMS),
    ("scheduling", "scheduling-operations", "Scheduling and Overtime: Distribution, Delivery and Head Office", OPS_TEAMS),
    ("conduct", "conduct-stores", "Code of Conduct: Stores", STORE_TEAMS),
    ("conduct", "conduct-operations", "Code of Conduct: Distribution, Delivery and Head Office", OPS_TEAMS),
    ("separation", "separation", "Resignation, Dismissal and Offboarding", None),
    ("wellbeing", "wellbeing-allowance", "Northwind Wellbeing Allowance", None),
    ("other", "scope-and-benefits", "Policy Scope, Precedence and General Benefits", None),
]


def who_phrase(contract_label, team):
    return f"{contract_label} in {team}" if contract_label else f"members of {team}"


def capitalize(text):
    return text[0].upper() + text[1:]


def clause(rng, country, concept, team, team_heading):
    heading, contractors_ok, slots, templates = concept
    c = COUNTRIES[country]
    team = team.removesuffix(" team") + " " + c["group"]
    contracts = [k for k in c["contracts"] if contractors_ok or k != c["contractor"]]
    contract = rng.choice([None, None] + contracts)
    label = c["contracts"][contract] if contract else None
    values = {name: rng.choice(VALUES[kind][country] if isinstance(kind, str) else kind) for name, kind in slots.items()}
    appr = rng.choice(APPROVERS + [c["hrbp"]])
    who = who_phrase(label, team)
    text = rng.choice(templates).format(
        Who=capitalize(who), who=who, team=team, site=rng.choice(c["sites"]), cty=c["name"], cur=c["cur"],
        Appr=capitalize(appr), appr=appr, hrbp=c["hrbp"], **values)
    subject = f"{team_heading} {heading}"
    return subject, contract, capitalize(text)


def build_file(number, country, spec):
    topic, slug, title, teams = spec
    rng = random.Random(f"northwind-{country}-{slug}")
    c = COUNTRIES[country]
    all_teams = STORE_TEAMS + OPS_TEAMS
    used_contracts = set()
    sections = []
    for index, concept in enumerate(TOPICS[topic], start=1):
        section_teams = teams if teams else rng.sample(all_teams, 10)
        clauses = []
        for sub, (team_heading, team) in enumerate(section_teams, start=1):
            subject, contract, text = clause(rng, country, concept, team, team_heading)
            if contract:
                used_contracts.add(contract)
            clauses.append(f"{index}.{sub} **{subject}.** {text}")
        sections.append(f"## {index}. {capitalize(concept[0])}\n\n" + "\n\n".join(clauses))
    contract_list = [c["contracts"][k] for k in c["contracts"] if k in used_contracts]
    scope = (f"Scope: {capitalize(c['name'])} only. Applies to {', '.join(contract_list[:-1])} and {contract_list[-1]}; "
             "a clause that names one contract type applies to that type only.")
    title = title if title.startswith("Northwind") else f"Northwind Retail — {title}"
    header = (f"# {title} ({c['name'].removeprefix('the ')})\n\n{scope}\n\n"
              "SYNTHETIC DOCUMENT — fictional company for load testing. Not legal advice.")
    name = f"{number:02d}-{country.lower()}-{slug}.txt"
    (OUT / name).write_text(header + "\n\n" + "\n\n".join(sections) + "\n", encoding="utf-8")


def main():
    if OUT.exists():
        for old in OUT.glob("*.txt"):
            old.unlink()
    OUT.mkdir(parents=True, exist_ok=True)
    number = 1
    for country in COUNTRIES:
        for spec in FILES:
            build_file(number, country, spec)
            number += 1
    print(f"Wrote {number - 1} files to {OUT}")


if __name__ == "__main__":
    main()
