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
