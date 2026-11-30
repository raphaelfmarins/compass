# Compass — Monthly Cost Estimate

Status: proposed. Rough estimate for planning, AWS us-east-1, cost-optimized choices. Prices are approximate and must be checked in the AWS Pricing Calculator before any commitment.

## Cost-optimization choices

- Fargate on **Graviton (ARM)** for every service (~20% cheaper than x86).
- **Fargate Spot** for interruptible work: observability stack, evals runner, GrowthBook.
- Tasks in **private subnets with a NAT instance** (t4g.nano) instead of a NAT Gateway or one public IPv4 per task.
- **RDS t4g.small, single-AZ**, gp3 storage.
- One ALB for all public hosts; Cloudflare free plan for DNS, proxy and WAF. `compass.vox-a.ai` and `auth.vox-a.ai` are both covered by the free Universal SSL (`*.vox-a.ai`).
- Deployed P1 infrastructure and its running cost: [`infra/terraform/README.md`](../infra/terraform/README.md).
- Cognito free tier (demo users in P1).
- Compute Savings Plan once usage is stable (P2+).

## P1 · MVP (pilot scale: ~500 managers)

| Item | Sizing | US$/month |
|---|---|---|
| web · Next.js | 0.5 vCPU / 1 GB, ARM | ~14 |
| api · Kotlin | 1 vCPU / 2 GB, ARM | ~29 |
| auth service | 0.25 vCPU / 0.5 GB, ARM | ~7 |
| embeddings · voyage-4-nano | 1 vCPU / 3 GB, ARM | ~32 |
| evals runner | scheduled task, Spot | ~2 |
| Observability (Grafana, Prometheus, Loki, Tempo, Alloy) | 5 tasks, Spot | ~24 |
| ALB | 1 load balancer | ~22 |
| RDS PostgreSQL + pgvector | t4g.small, 20 GB gp3 | ~26 |
| NAT instance + public IP | t4g.nano | ~8 |
| EFS + S3 | Prometheus, Loki, Tempo storage | ~3 |
| Secrets Manager, ECR, CloudWatch | | ~6 |
| Cognito | free tier | 0 |
| Cloudflare | free plan | 0 |
| Bedrock · Claude Haiku 4.5 (answers) | ~3,000 situations × 3 answers, +20% sampling and shadow | ~117 |
| Bedrock · evals | ~30 nightly + ~10 PR suite runs | ~27 |
| workers · Temporal | 0.5 vCPU / 1 GB, ARM | ~14 |
| Temporal Cloud | pay-as-you-go, no minimum; ~0.5M actions at ~US$ 50 per million, plus storage and 10% support | ~30 |
| S3 · original files | KMS, per company | ~1 |
| **Total** | | **~362** |

LLM assumptions:

- **Price:** Claude Haiku 4.5 on Bedrock, US cross-region inference profile (`us.anthropic.claude-haiku-4-5-20251001-v1:0`, the one in `infra/terraform/variables.tf`), called from us-east-1: **US$ 1.10 / 5.50 per million input / output tokens**. Source: AWS Price List API (`AmazonBedrockFoundationModels`, Claude Haiku 4.5, us-east-1, effective 2026-11-01), read on 2026-11-30. The global profile costs US$ 1.00 / 5.00.
- **Tokens:** from the measured eval suite (`docs/model-comparison.md`, Haiku 4.5 baseline): 142 calls, 427,189 input and 37,039 output tokens for 62 answers, so ~2.3 calls per answer (reading and answer, retries included) of ~3.0k input and ~260 output tokens each.
- **Per answer:** US$ 0.674 per suite / 62 ≈ **US$ 0.011**. **Per situation** (~3 answers): ≈ **US$ 0.033**.
- **Volume:** ~500 managers × ~6 situations per month = ~3,000 situations; +20% for sampling and shadow runs.
- **Evals:** one suite costs ~US$ 0.67; LLM-judge calls are not built yet and are not included.
- **Check against measurement:** the evals first reported about US$ 0.01 per answer (US$ 0.61 per suite), priced at US$ 1.00 / 5.00 (the global profile); the deployed `us.` profile costs 10% more, so the same tokens give US$ 0.011 per answer, as `docs/model-comparison.md` now shows. The earlier figure (US$ 0.10 / 0.50) was the Haiku 5.5 Anthropic API price, not Haiku 4.5 on Bedrock.

## Added in later phases

| Phase | Item | US$/month |
|---|---|---|
| P2 | GrowthBook + MongoDB (self-hosted, Spot) | ~15 |
| P2 | Wellbeing usage integration | ~0 (batch job) |
| P3 | MCP server (0.5 vCPU / 1 GB, ARM) | ~14 |
| P3 | API gateway (AWS, ~US$ 1 per million requests) | ~1–20 |
| P2+ | RDS Multi-AZ for production SLA | +~26 |

## Cumulative totals

| Phase | Total US$/month |
|---|---|
| P1 | ~362 |
| P2 | ~377 |
| P3 | ~392–411 |

Totals are the sum of the itemised rows above and exclude production hardening (Multi-AZ, two tasks per service).

## What moves the number

- **LLM volume** is the largest variable line and grows linearly with situations (~US$ 0.033 each). Prompt caching does not help yet: calls average ~3k input tokens, under Haiku 4.5's 4,096-token minimum per cache checkpoint on Bedrock.
- **Embeddings** is the largest fixed compute line; the Voyage 4 API would be cheaper at pilot scale but sends text outside AWS.
- **Production hardening** (Multi-AZ, 2 tasks per service) roughly doubles fixed compute.
