# Compass — Monthly Cost Estimate

Status: proposed. Rough estimate for planning, AWS us-east-1, cost-optimized choices. Prices are approximate and must be checked in the AWS Pricing Calculator before any commitment.

## Cost-optimization choices

- Fargate on **Graviton (ARM)** for every service (~20% cheaper than x86).
- **Fargate Spot** for interruptible work: observability stack, evals runner, GrowthBook.
- Tasks in **private subnets with a NAT instance** (t4g.nano) instead of a NAT Gateway or one public IPv4 per task.
- **RDS t4g.small, single-AZ**, gp3 storage.
- One ALB for all public hosts; Cloudflare free plan for DNS, proxy and WAF. `auth.compass.vox-a.ai` is DNS-only (TLS at the ALB): free Universal SSL covers one subdomain level; proxying it needs Advanced Certificate Manager (~US$ 10/month).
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
| Bedrock · Claude Haiku (answers) | ~16k calls/month incl. 20% sampling and shadow | ~20 |
| Bedrock · evals judge | PR + nightly runs | ~20 |
| workers · Temporal | 0.5 vCPU / 1 GB, ARM | ~14 |
| Temporal Cloud | pay-as-you-go, no minimum; ~0.5M actions at ~US$ 50 per million, plus storage and 10% support | ~30 |
| S3 · original files | KMS, per company | ~1 |
| **Total** | | **~255** |

LLM assumptions: ~6 situations per manager per month, ~4 model calls per situation, ~8k input and ~600 output tokens per call, Claude Haiku at about US$ 0.10 / 0.50 per million input / output tokens (Anthropic list price; Bedrock pricing may differ).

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
| P1 | ~255 |
| P2 | ~270 |
| P3 | ~285–305 |

Totals exclude production hardening (Multi-AZ, two tasks per service).

## What moves the number

- **LLM volume** grows with active managers; it stays small with Haiku, and prompt caching lowers it further.
- **Embeddings** is the largest fixed compute line; the Voyage 4 API would be cheaper at pilot scale but sends text outside AWS.
- **Production hardening** (Multi-AZ, 2 tasks per service) roughly doubles fixed compute.
