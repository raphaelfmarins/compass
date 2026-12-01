# Case heavy — load-test policies

SYNTHETIC DATA — fictional company for load testing. Not legal advice.

30 policy files of the fictional Northwind Retail (Brazil, the United States and France) that extract as about
**3,000 distinct rules**, to load-test policy processing, review and publishing. Upload them in Admin · Policy · Add
files.

- 10 files per country, one country per file: time off, scheduling and conduct (each split into stores and
  operations), sickness absence, separation, the Northwind Wellbeing Allowance, and scope and general benefits.
  Together they cover all 7 rule topics.
- Each file has 10 numbered sections with 10 clauses each (100 rules). Every clause has a bold heading
  (team + subject, for example "Bakery overtime approval") that is unique in its country and topic, so no rule
  replaces another one.
- Values differ by country (notice days, overtime caps and premiums, currency), and clauses name contract types
  (CLT, PJ, CDI, contractor, temporary, part-time).

Do not edit these files by hand: change `scripts/build-load-policies.py` and run

```sh
python3 scripts/build-load-policies.py
```

The script uses only the Python standard library and is seeded, so every run gives the same files.

## Where to upload

Use a separate test company, never the Varanda demo company: these rules would mix with the demo policy and change
its answers.

## Cost and time

Processing extracts about 3,000 rules and makes about 6,000 translations. With the current Bedrock quota
(50 requests per minute) processing takes hours. Estimated cost: US$15–25 on Claude Haiku 4.5.
