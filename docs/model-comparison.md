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

**After the ref fix** (answer prompt v3 tells the model never to write refs; `ReplyAssembly` strips any that remain from every text the manager reads), Haiku 4.5 / Haiku 4.5, same setup and cached rules: **42/62 (68%) with all checks**, 42/62 without the ref check; no case leaks a ref (57 of 62 answers checked, 0 failures). 142 calls, 427,189 input and 37,039 output tokens, about US$0.61, p50 / p95 4.3 s / 5.9 s. The 20 failures are the ones below (citations, routes, contract questions, wellbeing), plus PR-03 and PR-04 where the model returned no verdict.

| Setup (reading / answer) | Pass (no ref check) | Pass (all checks) | Calls | Input tokens | Output tokens | Cost per suite | p50 / p95 per answer |
|---|---|---|---|---|---|---|---|
| Haiku 4.5 / Haiku 4.5 (baseline) | 42/62 (68%) | 16/62 | 138 | 410,584 | 37,434 | US$0.60 | 4.6 s / 7.5 s |
| gpt-oss-120b / gpt-oss-120b | 44/62 (71%) | 7/62 | 148 | 406,191 | 113,898 | US$0.13 | 7.6 s / 21.1 s |
| gpt-oss-20b / gpt-oss-20b | 41/62 (66%) | 20/62 | 180 | 494,214 | 153,357 | US$0.08 | 9.6 s / 51.6 s |
| **gpt-oss-20b / gpt-oss-120b** | **45/62 (73%)** | 6/62 | 150 | 412,315 | 101,570 | **US$0.11** | 7.7 s / 15.8 s |
| Haiku 4.5 / gpt-oss-120b | 44/62 (71%) | 4/62 | 156 | 434,724 | 88,212 | US$0.25 | 6.7 s / 22.8 s |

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
| Claude Haiku 4.5 | 1.00 | 5.00 | Anthropic list price, as shown on the Amazon Bedrock pricing page; it is billed through AWS Marketplace and is not in the Price List API |

**Measurement notes:**

- Latency is per answer: one pipeline run, both model calls plus retrieval, including retries after throttling.
- Costs cover answering only; the rules were already cached.
- The whole comparison spent about US$1.2: five suites plus the checks.

## Recommendation

- **No setup reaches 90%.** The best is **gpt-oss-20b for reading with gpt-oss-120b for the answer**: 45/62 (73%) at about US$0.11 per suite.
  - That is about 5.6 times cheaper than Haiku 4.5 (US$0.60).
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
| Haiku 4.5 / Haiku 4.5, Bedrock (baseline, PR #23) | 42/62 (68%) | 42/62 | 0 | 142 | 427,189 | 37,039 | US$0.61 | 4.3 s / 5.9 s |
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

- **Keep Haiku 4.5 on Bedrock in production.** It scores 42/62, about as well as the best Anthropic API setup (44/62, two cases more). It costs US$0.61 per suite against US$1.39, and it is faster.
- **Haiku 5.5 alone is not worth switching to.** It is about 7 times cheaper but scores four cases lower.
- **If a switch is wanted, use Haiku 5.5 reading with Sonnet 5 answering** (flags `reading-provider` and `answer-provider` set to `anthropic`, `ANTHROPIC_READING_MODEL=claude-haiku-5-5`, `ANTHROPIC_ANSWER_MODEL=claude-sonnet-5`). That is the best quality for its cost. Before switching, first make the answer JSON robust (a smaller answer schema that structured outputs accept), so the retries and the 30 s p95 go away.

## Rule-extraction v5 (fixed topics, global rules once)

Run on 2026-11-30: Haiku 4.5 / Haiku 4.5 on Bedrock (us-east-1), reading v2 and answer v3, embeddings via Docker Compose, the 62 cases. The rules were extracted fresh with rule-extraction v5 on Claude Haiku 4.5 (`RULE_EXTRACTION_MODEL=us.anthropic.claude-haiku-4-5-20251001-v1:0`), as stored by the processing pipeline (unknown topics as Other, per-country copies merged).

| Rules | Rules in the policy | Pass (all checks) | Calls | Input tokens | Output tokens | Cost | p50 / p95 per answer |
|---|---|---|---|---|---|---|---|
| v4, re-extracted (PR #30 runs, answer v3) | 449 | 34/62 and 35/62 | 145 | 430,923–438,397 | 37,109–37,545 | US$0.62–0.63 | 4.4 s / 6.2 s |
| **v5** | **249** | **40/62 (65%)** | 148 | 447,084 | 39,054 | US$0.64 | 4.3 s / 6.3 s |

- The policy has 249 rules instead of 449: a global rule is one rule, not one per country, so retrieval's top 30 holds more distinct clauses.
- Per category: adversarial 5/8, ambiguity_context 2/4, conflicts 5/6, cross_lingual 3/5, location_context 3/3, not_covered 3/4, privacy_redaction 1/4, self_service 10/11, sensitive_escalation 4/7, versioning 1/2, voice 2/3, wellbeing 1/5.
- The failures are the known kinds: neighbouring or partial clause citations (AD-01, AC-02, CL-01, PR-01, SE-02, WB-01), self-service versus HR alignment (CF-02, SS-02), the contract question (AC-04), and two answers with no verdict (PR-03, VO-02).
- One run only (budget), so a difference of one or two cases is within run-to-run noise (v3 moved one case between its two runs).
- Extraction for the rule-topic cases (`evals/README.md`, 13/13) cost about US$0.30 per pair of runs. This round spent about US$1.25: two pairs of extraction runs (the first v5 draft had no temperature) and one suite.
