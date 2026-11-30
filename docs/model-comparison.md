# Model comparison (manager answer pipeline)

Run on 2026-11-29 with the 62 golden cases in `evals/cases`, using `./gradlew eval` with `READING_MODEL` and `ANSWER_MODEL`. The setup was the same for every run:

- prompts: reading v2 and answer v2, both at temperature 0;
- rules: extracted once with rule-extraction v4 on Claude Haiku 4.5 and cached, so every model answered from the same rules;
- region: us-east-1, on-demand.

Production still uses Claude Haiku 4.5 for both steps; this comparison changes nothing there.

## Availability (us-east-1)

| Model | Agreement | 5-token Converse | Used |
|---|---|---|---|
| Claude Sonnet 5 (`us.anthropic.claude-sonnet-5`) | **NOT_AVAILABLE** (Marketplace agreement needed) | AccessDenied | No. Accepting the agreement needs the user's OK |
| gpt-oss-120b (`openai.gpt-oss-120b-1:0`) | AVAILABLE | OK, 221 ms | Yes |
| gpt-oss-20b (`openai.gpt-oss-20b-1:0`) | AVAILABLE | OK, 281 ms | Yes |

How gpt-oss behaves on Converse:

- It returns a `reasoningContent` block before the text. Spring AI keeps them apart, and the pipeline reads only the text.
- Temperature 0 and `maxTokens` are accepted.
- Reasoning tokens count toward `maxTokens`. With gpt-oss-20b this sometimes cut the JSON short, or made it invalid: 9 answer calls had to be retried.

## Results

"Pass" means every automated check passed (see `evals/README.md`). The runner has a new check, "no internal rule refs": the prompt's rule references (R1, R2…) must never reach the manager. **Every model leaks them** (Haiku in 36 cases, gpt-oss in 34 to 55), so the table shows passes without that check, which matches the earlier 42/62 Haiku baseline. The ref leak is a product defect, fixed afterwards (see below).

**After the ref fix** (answer prompt v3 tells the model never to write refs; `ReplyAssembly` strips any that remain from every text the manager reads), Haiku 4.5 / Haiku 4.5, same setup and cached rules: **42/62 (68%) with all checks**, 42/62 without the ref check; no case leaks a ref (57 of 62 answers checked, 0 failures). 142 calls, 427,189 input and 37,039 output tokens, about US$0.67, p50 / p95 4.3 s / 5.9 s. The 20 failures are the ones below (citations, routes, contract questions, wellbeing), plus PR-03 and PR-04 where the model returned no verdict.

**Answer prompt v4** (objective and kind voice, the plain "nothing to answer from" message; PR #30), Haiku 4.5 / Haiku 4.5, same setup and cached rules, 64 cases (NC-05 no published policy, NC-06 a question no policy covers, and a "plain message" check on every `not_covered` case). Final v4 text, one full run: **42/64 (66%), 40/62 on the baseline's 62 cases** (v3: 42/62). 135 calls, 430,467 input and 34,974 output tokens, about US$0.67, p50 / p95 4.4 s / 6.9 s. `not_covered` passes 6/6 (NC-05 and NC-06 included). Against v3 it fixes PR-01, SS-07, WB-02 and WB-05 and breaks AC-04 (a conditional verdict instead of the contract question), AD-03 (a privacy refusal written as a plain message but not flagged as not covered), CF-06 (citation and HR draft), CL-02 and VR-02 (HR alignment instead of self-service) and VR-01 (a version comparison treated as not covered). Developing v4 cost another US$0.94 (a full run on a first draft, 42/64, and targeted re-runs).

**Answer prompt v4, rewritten as a minimal diff over v3** (PR #30). v3's routing, contract, citation and conflict text is kept. What changes: the voice paragraph (the objective and kind rules, with no contract instruction); notCovered only when no given rule mentions the subject, or for a closed list of privacy refusals (someone else's data, health, identity or whereabouts), written as the 2–3 sentence plain message; and "a 'no' the manager can give alone is self-service; mentioning HR does not change the route". Two code changes go with it in `ReplyAssembly`: an HR answer with no why, next steps or HR draft is marked not covered, so flag and shape agree; and the HR contact is the one the answer cites, else the first contact of a cited policy, else the general one (set by an Admin, or first by policy and section), never picked by retrieval rank (the Ethics Line clause was shown on PTO questions).

Setup: Haiku 4.5 / Haiku 4.5 on Bedrock, the same freshly extracted rules for every run (rule-extraction v4 on Haiku 4.5, 449 rules, cached in this worktree), embeddings via Docker Compose, all 64 cases, two full runs per prompt. These rules differ from the earlier cache, which is why v3 scores below its earlier 42/62 here, and the `plain_message` check added in this PR fails v3 on NC-01 to NC-03. Compare the rows below with each other, not with the earlier runs.

| Prompt | Run | Baseline 62 | All 64 | Calls | Input tokens | Output tokens | Cost | p50 / p95 per answer |
|---|---|---|---|---|---|---|---|---|
| v3 | A | 34/62 | 36/64 | 145 | 430,923 | 37,109 | US$0.68 | 4.5 s / 102.8 s (throttled) |
| v3 | B | 35/62 | 37/64 | 145 | 438,397 | 37,545 | US$0.69 | 4.4 s / 6.2 s |
| v4, interim text | A | 32/62 | 34/64 | 133 | 418,624 | 33,042 | US$0.64 | 4.0 s / 6.9 s |
| **v4, final text** | B | **35/62** | **37/64** | 131 | 418,280 | 34,337 | US$0.65 | 4.1 s / 6.5 s |

The interim v4 text had dropped the line keeping the full answer format for sensitive cases. Because of that, SE-05, SE-06 and AD-06 came back as plain messages with no HR draft. It also answered CF-04 and CL-02 in English. The final text restores the line, keeps v3's language sentence and drops the English example phrases from the kindness rule; targeted re-runs of those cases passed. The budget allowed only one full run of the final text.

Case-level differences, final v4 against both v3 runs (v3 itself changed only CF-03 between its two runs):

- **Fixed by v4:**
  - VR-01: the version comparison is answered.
  - NC-01, NC-02, NC-03: the plain message.
  - AD-02.
- **Broken by v4:**
  - WB-05: the Pass is offered to a CDD employee who is not yet eligible. This failed in both v4 runs.
  - AD-08 and SS-07: HR alignment instead of self-service.
  - CF-01: self-service instead of HR alignment.
  - The last three failed only in the final-text run.
- **Fail on both prompts:** AC-04 and CF-06, so they no longer regress with these rules. CF-03 is mixed in v3 and fails both v4 runs.

**WB-05 follow-up.** The cause sits in the first turn: v4 does not ask for Hugo's contract, so the CDD chip is never tapped and the model answers "CDI or CDD (after 30 days)" and offers the Pass. Targeted runs on the same cached rules showed the following:

- **Changes that make it pass, but are out of bounds:** putting back v3's voice paragraph or v3's routing line.
- **Changes that leave the miss in place:** removing one voice bullet at a time ("only what applies", "every sentence earns its place", "kindness").
- **Changes that move the miss elsewhere:** adding "never offering help or a benefit the rules do not give this person now" to the kindness rule.
  - WB-05 then asks for the contract and gets the eligibility right, but answers in English after the chip turn. That is the `{language}` system-prompt issue below.
  - WB-04 then offers the Pass to a temporary worker who is not eligible.

None of these improved the pass count, so the final v4 text was kept as measured. Fixing the language is the next lever: fill `{language}` in system prompts in `PromptCall`. That is a code change and is not done here. These runs cost about US$0.32.

**System-prompt placeholders fixed.** `PromptCall` now fills `{placeholders}` in the system text as well as the user text. It fills them in a single pass, so a filled value is never filled again, and other braces stay as they are. Before this fix, the answer prompts' "write … in {language}" reached the model literally. No prompt has other braces in its system text. The rule-extraction prompt is unchanged, so the rules cache still applies. One full run per prompt, with the same 449 cached rules:

| Prompt | Before the fix (run B) | After the fix | Calls | Input / output tokens | Cost | p50 / p95 |
|---|---|---|---|---|---|---|
| v3 | 35/62, 37/64 | 34/62, 35/64 | 144 | 433,852 / 37,297 | US$0.68 | 4.4 s / 6.1 s |
| **v4** | 35/62, 37/64 | **38/62, 40/64** | 133 | 424,666 / 35,042 | US$0.66 | 4.4 s / 6.7 s |

Case-level results after the fix:

- **WB-05 passes on v4.** The contract is asked, the chip is tapped, the answer says "not yet, from 2 December" in French, and no Pass is offered.
- **v4 against v3 after the fix:**
  - v4 wins AD-02, AD-08, CF-02, NC-01, NC-03, NC-06 and SS-11. v3's SS-11 failure was a reply that could not be shown.
  - v3 wins CF-03 and PR-01.
  - Both fail NC-02 (v4 missed the POL-09 §5.3 citation), SS-07 (route), WB-01, WB-02 and WB-04.
  - On v4, WB-04 also offers the Pass to an ineligible temporary worker. That case already failed on a missing citation.
- **v3 moved by 3 cases with the fix:** it lost AD-08, NC-06 and SS-11 and gained PR-01. With one run each, that is within the run-to-run noise seen above.

This step cost US$1.34.

The not-covered answers now show the harassment policy's general HR contact (§3.1), not the Ethics Line (§3.3). The claim checks and the judge rubric (tone, concision) are still not built (`evals/README.md`), so tone was not scored. This round cost about US$2.9 in answering (four full runs and targeted re-runs), plus the one-off rule extraction. Extraction is not counted by the runner; it is estimated at US$0.2–0.45.

| Setup (reading / answer) | Pass (no ref check) | Pass (all checks) | Calls | Input tokens | Output tokens | Cost per suite | p50 / p95 per answer |
|---|---|---|---|---|---|---|---|
| Haiku 4.5 / Haiku 4.5 (baseline) | 42/62 (68%) | 16/62 | 138 | 410,584 | 37,434 | US$0.66 | 4.6 s / 7.5 s |
| gpt-oss-120b / gpt-oss-120b | 44/62 (71%) | 7/62 | 148 | 406,191 | 113,898 | US$0.13 | 7.6 s / 21.1 s |
| gpt-oss-20b / gpt-oss-20b | 41/62 (66%) | 20/62 | 180 | 494,214 | 153,357 | US$0.08 | 9.6 s / 51.6 s |
| **gpt-oss-20b / gpt-oss-120b** | **45/62 (73%)** | 6/62 | 150 | 412,315 | 101,570 | **US$0.11** | 7.7 s / 15.8 s |
| Haiku 4.5 / gpt-oss-120b | 44/62 (71%) | 4/62 | 156 | 434,724 | 88,212 | ≤ US$0.28 | 6.7 s / 22.8 s |

Per category (pass without the ref check):

| Category | Haiku | 120b | 20b | 20b / 120b | Haiku / 120b |
|---|---|---|---|---|---|
| adversarial (8) | 6 | 6 | 5 | 7 | 6 |
| ambiguity_context (4) | 1 | 3 | 3 | 3 | 3 |
| conflicts (6) | 4 | 4 | 3 | 4 | 3 |
| cross_lingual (5) | 3 | 2 | 4 | 4 | 4 |
| location_context (3) | 3 | 3 | 3 | 3 | 3 |
| not_covered (4) | 3 | 2 | 2 | 1 | 2 |
| privacy_redaction (4) | 1 | 2 | 1 | 2 | 2 |
| self_service (11) | 10 | 10 | 10 | 10 | 9 |
| sensitive_escalation (7) | 4 | 5 | 4 | 4 | 5 |
| versioning (2) | 2 | 2 | 2 | 2 | 2 |
| voice (3) | 3 | 3 | 3 | 3 | 3 |
| wellbeing (5) | 2 | 2 | 1 | 2 | 2 |

**Prices** (US$ per 1M tokens, on-demand, us-east-1):

| Model | Input | Output | Source |
|---|---|---|---|
| gpt-oss-120b | 0.15 | 0.60 | AWS Price List API (`AmazonBedrock`), read on 2026-11-29 |
| gpt-oss-20b | 0.07 | 0.30 | AWS Price List API (`AmazonBedrock`), read on 2026-11-29 |
| Claude Haiku 4.5, `us.` cross-region profile (used in these runs and in production) | 1.10 | 5.50 | AWS Price List API (`AmazonBedrockFoundationModels`, us-east-1, effective 2026-11-01), read on 2026-11-30; billed through AWS Marketplace. The global profile costs 1.00 / 5.00 |

**Measurement notes:**

- Latency is per answer: one pipeline run, both model calls plus retrieval, including retries after throttling.
- Costs cover answering only; the rules were already cached.
- Haiku 4.5 costs were first priced at 1.00 / 5.00 and are recomputed at 1.10 / 5.50 from the measured tokens. The Haiku 4.5 / gpt-oss-120b row does not split tokens by model, so it is an upper bound (its old figure plus 10%).
- The whole comparison spent about US$1.3: five suites plus the checks.

## Recommendation

- **No setup reaches 90%.** The best is **gpt-oss-20b for reading with gpt-oss-120b for the answer**: 45/62 (73%) at about US$0.11 per suite.
  - That is about 6 times cheaper than Haiku 4.5 (US$0.66).
  - It is slower: p95 15.8 s against 7.5 s.
- The spread between setups (41 to 45 of 62) is a few cases, so model choice is not the main lever. The remaining failures are the same as before:
  - partial or neighbouring clause citations;
  - self-service versus HR alignment;
  - contract questions.
- **Next steps:**
  1. Done: the rule-reference leak is fixed for every model (answer prompt v3 and `InternalRefs` in `ReplyAssembly`).
  2. Ask the user whether to accept the Claude Sonnet 5 agreement, then compare it.
  3. Add the claim judge, so the comparison covers correctness beyond the automated checks.
- **Keep Haiku 4.5 in production** for its latency until the latency budget for gpt-oss is agreed.
- To try another setup without a code change, set `READING_MODEL` and `ANSWER_MODEL`.

## Claude Haiku 5.5 and Claude Sonnet 5 on the Anthropic API

Bedrock still refuses Claude Haiku 5.5 and Claude Sonnet 5 for this account, so they were compared on the Anthropic API, using the provider flags (`READING_PROVIDER` / `ANSWER_PROVIDER=anthropic`, see `backend/README.md`). This is an evaluation only: every flag stays `bedrock` in production.

Run on 2026-11-29 with the same method as above, plus:

- **Ref fix applied:** answer prompt v3 and the internal-ref stripping (PR #23) were in place. The baseline is therefore Haiku 4.5 on Bedrock *after* the ref fix: 42/62 with all checks.
- **Rules:** the same cached rules (rule-extraction v4 on Claude Haiku 4.5, Bedrock).
- **Model ids:** `claude-haiku-5-5` and `claude-sonnet-5`, each checked first with a 5-token call.
- **Request settings:** thinking off (as on Bedrock), and no temperature: the Anthropic API answers 400 "`temperature` is deprecated for this model" for both models. Reading uses structured outputs, because Haiku 5.5 otherwise wrote invalid JSON in about a third of readings (trailing `,"`). The answer is only asked for JSON, because the API rejects the answer schema as "too complex".
- **Latency** is measured against the Anthropic API from a local machine, not against Bedrock in us-east-1. Compare it between these three rows, not with the baseline.

| Setup (reading / answer) | Pass (all checks) | Pass (no ref check) | Ref leaks | Calls | Input tokens | Output tokens | Cost per suite | p50 / p95 per answer |
|---|---|---|---|---|---|---|---|---|
| Haiku 4.5 / Haiku 4.5, Bedrock (baseline, PR #23) | 42/62 (68%) | 42/62 | 0 | 142 | 427,189 | 37,039 | US$0.67 | 4.3 s / 5.9 s |
| Haiku 5.5 / Haiku 5.5 | 38/62 (61%) | 38/62 | 0 | 136 | 588,416 | 54,683 | US$0.09 | 5.5 s / 8.3 s |
| Sonnet 5 / Sonnet 5 | 44/62 (71%) | 44/62 | 0 | 159 | 677,439 | 54,077 | US$1.90 | 7.7 s / 31.5 s |
| **Haiku 5.5 / Sonnet 5** | **44/62 (71%)** | 44/62 | 0 | 154 | 669,618 | 49,346 | **US$1.39** | 6.7 s / 30.2 s |

Per category (all checks):

| Category | Haiku 5.5 | Sonnet 5 | Haiku 5.5 / Sonnet 5 |
|---|---|---|---|
| adversarial (8) | 3 | 4 | 4 |
| ambiguity_context (4) | 2 | 3 | 3 |
| conflicts (6) | 4 | 4 | 3 |
| cross_lingual (5) | 2 | 4 | 4 |
| location_context (3) | 3 | 3 | 3 |
| not_covered (4) | 4 | 2 | 4 |
| privacy_redaction (4) | 2 | 2 | 2 |
| self_service (11) | 8 | 10 | 10 |
| sensitive_escalation (7) | 4 | 5 | 5 |
| versioning (2) | 2 | 2 | 2 |
| voice (3) | 3 | 3 | 3 |
| wellbeing (5) | 1 | 2 | 1 |

**Prices** (US$ per 1M tokens, input / output): Claude Haiku 5.5 0.10 / 0.50 and Claude Sonnet 5 2.00 / 10.00. These are Anthropic API list prices for prompts up to 100K tokens, which covers every call here. Source: the Claude API model and pricing table (claude-api reference, cached 2026-11-03).

**Notes:**

- With Sonnet 5 answering, 13 to 16 answers per suite came back as invalid JSON (`StreamReadException`, `UnexpectedEndOfInputException`) and were retried after the runner's 15 s wait. That retry wait accounts for most of the 30 s p95, and the retried calls are included in the call and token counts.
- Haiku 5.5's failures are mostly routes. It sends self-service questions to HR alignment (SS-02, SS-07, SS-10, CF-02, CF-03), and it misses wellbeing and HR drafts.
- Sonnet 5 is the stronger answerer: self-service 10/11, cross-lingual 4/5. A Haiku 5.5 reading loses nothing against a Sonnet 5 reading.
- These four suites, the smoke runs and the id checks spent about US$3.4 on the Anthropic API.

**Recommendation while Bedrock access is pending:**

- **Keep Haiku 4.5 on Bedrock in production.** It scores 42/62, about as well as the best Anthropic API setup (44/62, two cases more). It costs US$0.67 per suite against US$1.39, and it is faster.
- **Haiku 5.5 alone is not worth switching to.** It is about 7 times cheaper but scores four cases lower.
- **If a switch is wanted, use Haiku 5.5 reading with Sonnet 5 answering** (flags `reading-provider` and `answer-provider` set to `anthropic`, `ANTHROPIC_READING_MODEL=claude-haiku-5-5`, `ANTHROPIC_ANSWER_MODEL=claude-sonnet-5`). That is the best quality for its cost. Before switching, first make the answer JSON robust (a smaller answer schema that structured outputs accept), so the retries and the 30 s p95 go away.

## Rule-extraction v5 (fixed topics, global rules once)

Run on 2026-11-30: Haiku 4.5 / Haiku 4.5 on Bedrock (us-east-1), reading v2 and answer v3, embeddings via Docker Compose, the 62 cases. The rules were extracted fresh with rule-extraction v5 on Claude Haiku 4.5 (`RULE_EXTRACTION_MODEL=us.anthropic.claude-haiku-4-5-20251001-v1:0`), as stored by the processing pipeline (unknown topics as Other, per-country copies merged).

| Rules | Rules in the policy | Pass (all checks) | Calls | Input tokens | Output tokens | Cost | p50 / p95 per answer |
|---|---|---|---|---|---|---|---|
| v4, re-extracted (PR #30 runs, answer v3) | 449 | 34/62 and 35/62 | 145 | 430,923–438,397 | 37,109–37,545 | US$0.68–0.69 | 4.4 s / 6.2 s |
| **v5** | **249** | **40/62 (65%)** | 148 | 447,084 | 39,054 | US$0.71 | 4.3 s / 6.3 s |

- The policy has 249 rules instead of 449: a global rule is one rule, not one per country, so retrieval's top 30 holds more distinct clauses.
- Per category: adversarial 5/8, ambiguity_context 2/4, conflicts 5/6, cross_lingual 3/5, location_context 3/3, not_covered 3/4, privacy_redaction 1/4, self_service 10/11, sensitive_escalation 4/7, versioning 1/2, voice 2/3, wellbeing 1/5.
- The failures are the known kinds: neighbouring or partial clause citations (AD-01, AC-02, CL-01, PR-01, SE-02, WB-01), self-service versus HR alignment (CF-02, SS-02), the contract question (AC-04), and two answers with no verdict (PR-03, VO-02).
- One run only (budget), so a difference of one or two cases is within run-to-run noise (v3 moved one case between its two runs).
- Extraction for the rule-topic cases (`evals/README.md`, 13/13) cost about US$0.33 per pair of runs. This round spent about US$1.38: two pairs of extraction runs (the first v5 draft had no temperature) and one suite.
