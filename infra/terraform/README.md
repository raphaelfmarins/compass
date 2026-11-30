# Compass infrastructure (Terraform)

AWS us-east-1 (account 696457893392), DNS on Cloudflare, workflows on Temporal Cloud. One root configuration, one file per concern; state in S3.

## Layout

| Path | What |
|---|---|
| `bootstrap/` | S3 state bucket (versioned, SSE-KMS, TLS only), applied once with local state |
| `versions.tf` | Terraform, providers (pinned) and the S3 backend with native lockfile |
| `network.tf` | VPC `10.60.0.0/16` in 2 AZs, public + private subnets, NAT instance (t4g.nano), S3 gateway endpoint |
| `ecr.tf` | Repositories `compass/{api,web,auth,embeddings}` (immutable tags, scan on push); image digests read from SSM `/compass/images/<repo>`, or the placeholder tag `pending-first-deploy` until a new repository's first pipeline run |
| `ecs.tf` | Fargate ARM cluster, services `web`, `auth`, `api`, `workers`, `embeddings` (`max_tasks` per service), security groups, execution and task roles (Bedrock invoke for api and workers), CloudWatch logs |
| `history.tf` | Customer managed KMS key `alias/compass-history` that wraps each company's situation-history data key (encryption context `company_id`); api and workers may use it only with that context |
| `alb.tf` | ALB (ingress from Cloudflare only), ACM certificate, Cloudflare DNS and zone SSL mode |
| `autoscaling.tf` | Application Auto Scaling for every ECS service: target tracking on 60% average CPU, min 1 task, max `max_tasks` (web 4, api 4, auth 2, workers 3, embeddings 3) |
| `alerts.tf` | SNS topic `compass-alerts`, email subscription only when `alert_email` is set (off for now, `docs/deploy.md`), CloudWatch alarms: service at max tasks for 15 min, embeddings CPU > 90% for 10 min, ALB 5xx, ERROR log lines in api and workers |
| `database.tf` | RDS PostgreSQL 18, db.t4g.small, single-AZ, gp3 with storage autoscaling (20 → 100 GB), encrypted |
| `storage.tf` | Policy files bucket: private, SSE-KMS with a customer managed key, versioned, one prefix per company (`{companyId}/...`) |
| `file-security.tf` | GuardDuty Malware Protection for S3 on the policy files bucket (tags each object), Bedrock guardrail with the prompt-attack filter, Route 53 Resolver DNS Firewall on the VPC (AWS managed aggregate threat list → CNAME `blocked.compass.invalid`); the workers' env turns the checks on |
| `cognito.tf` | User pool (Essentials), Google IdP, app client for the auth service, groups, demo users, pre-token Lambda (`lambda/pre-token`) |
| `temporal.tf` | Temporal Cloud namespace (API key auth) and a namespace-scoped service account key for the services |
| `secrets.tf` | Secrets Manager entries injected into the tasks |
| `github.tf` | GitHub OIDC roles: `compass-github-deploy` (deploy jobs and rollback), `compass-github-infra` (`infra-apply` on main), both only for environment `production`; `compass-github-evals` (Bedrock inference profile only), only for environment `evals` |
| `scripts/` | `tf.sh` (terraform with tokens from `.env`), `load-secrets.sh`, `push-images.sh`, `deploy-service.sh`, `set-demo-passwords.sh`, `pause.sh` |

## Runtime shape

- `https://compass.vox-a.ai` → Cloudflare → ALB → `web` (3000); `https://auth.vox-a.ai` → Cloudflare → ALB → `auth` (3001). Both proxied (Universal SSL `*.vox-a.ai`, Free Managed Ruleset), zone SSL mode Full (strict) against the ACM certificate. The ALB security group accepts 80/443 from Cloudflare's IP ranges only.
- Cookies: the access token is set for `.vox-a.ai` (read by `web`); the refresh token stays host-only on `auth.vox-a.ai` with `Path=/session`.
- `api` has no public path: `web` reaches it at `http://api:8080` through ECS Service Connect; only `web`'s security group may connect.
- `workers` is the api image with `SPRING_PROFILES_ACTIVE=worker`; no inbound traffic.
- `embeddings` (voyage-4-nano, `embeddings/`) has no public path: api and workers reach it at `http://embeddings:8090` (`EMBEDDINGS_URL`) through Service Connect; only their security groups may connect. No secrets, no Bedrock access.
- Tasks run in private subnets and reach the internet (Cognito, Temporal Cloud, Bedrock, ECR) through the NAT instance; S3 goes through the gateway endpoint.
- Tokens: Cognito access tokens carry `custom:company_id`, `name` and `email` (pre-token Lambda, event V2_0); the demo users also carry `cognito:groups` (`ADMIN`/`MANAGER`). Federated users get their roles from their company's directory in the api.
- Customers (`customers.tf`): Terraform reads `config/customers/*.yml` for the pre-token Lambda's domain → company mapping and the auth service's `AUTH_FEDERATED_DOMAINS` (Google sign-in domains), and creates an empty Secrets Manager secret per customer with a Google directory (its `credentialsSecret`), readable only by the api and workers task roles. The customer's key is stored by hand (`docs/customer-onboarding.md`); it never reaches state. The old placeholder `compass/google-directory-credentials` is dropped from state but kept in AWS (delete it by hand).
- Logs: CloudWatch (`/ecs/compass/<service>`, 14 days). The self-hosted LGTM stack (Grafana, Prometheus, Loki, Tempo, Alloy) is a later step; until then CloudWatch alarms publish to SNS (`alerts.tf`); email delivery is off until an address is set (`docs/deploy.md`).

## Scaling

- Every service tracks 60% average CPU between 1 task and its `max_tasks` (ECS adds a task after ~3 minutes above target, removes one after ~15 minutes below). Scale-out waits 60 s between steps, scale-in 300 s; embeddings waits 300 s and 900 s, because a new task first pulls a multi-GB image (the model loads in seconds once it starts). Memory is not a signal: the JVM heap and the loaded model stay allocated when idle.
- workers scale on CPU, not on the Temporal task-queue backlog: Temporal Cloud exposes the backlog only through its metrics endpoint, which would need a collector publishing to CloudWatch. Revisit with the Alloy collector of the LGTM stack.
- Terraform sets `desired_count` only when it creates a service and ignores it afterwards, so an apply never undoes a scale-out. `running = false` sets min and max to 0, which scales every service in.
- Several tasks per service are safe: api, workers, auth and embeddings keep no per-task state (the api's per-company data key cache is read-only and identical in every task; Temporal schedules tolerate concurrent creation). Service Connect balances each request, so a streamed reply stays on one api task. No session affinity: `web` keeps no server-side cache of data that changes.
- RDS grows its storage automatically up to 100 GB (when free space drops below 10%; at most once every 6 hours).

## Secrets

Nothing secret is committed or passed on the command line.

| Secret | Source |
|---|---|
| `compass/google-oauth` | `scripts/load-secrets.sh` from `GOOGLE_CLIENT_ID`/`GOOGLE_CLIENT_SECRET` in `.env` |
| `compass/db` | Generated by Terraform with an ephemeral resource; set on RDS write-only (never in state) |
| `compass/auth-secret` | Generated, write-only (never in state) |
| `compass/auth-cognito-client-secret` | Cognito app client secret |
| `compass/temporal-api-key` | Temporal Cloud key of the namespace-scoped service account |
| `compass/demo-users` | `scripts/set-demo-passwords.sh` (never in state) |
| `compass/google-directory-credentials` | Placeholder, no value yet |
| `compass/anthropic-api-key` | `scripts/set-anthropic-key.sh` (from `ANTHROPIC_API_KEY` or a hidden prompt; never in state). No value yet; injected into api and workers as `ANTHROPIC_API_KEY` only with `anthropic_api_key_set = true`. Needed only if a model step's provider flag is `anthropic` (`backend/README.md`) |

The Cloudflare token and the Temporal Cloud owner key are read from `.env` by `scripts/tf.sh` into the provider environment variables only. The Cognito client secret, the Temporal service key and the Google client secret are in the (encrypted, private) state.

## First deployment

Requires Terraform 1.17.2, AWS CLI with credentials for the account, Docker (arm64 builds), `jq`, and the repo-root `.env` (optionally `ALERT_EMAIL`, the tech team's alert address).

```sh
cd infra/terraform
(cd bootstrap && terraform init && terraform apply)        # once: state bucket
scripts/load-secrets.sh                                     # Google OAuth client → Secrets Manager
scripts/tf.sh init
scripts/tf.sh apply -target=aws_ecr_repository.this         # repositories first
scripts/push-images.sh                                      # build, push, publish digests to SSM (first deploy only)
scripts/tf.sh plan -out=compass.tfplan && scripts/tf.sh apply compass.tfplan
scripts/set-demo-passwords.sh                               # demo passwords → Cognito + Secrets Manager
```

Service Connect gives a client task only the endpoints that exist when it starts. After the first apply (when `web` and `api` start together), restart web once: `aws ecs update-service --cluster compass --service web --force-new-deployment`. Likewise, once `embeddings` is first running, restart `api` and `workers` once so they see it.

On a fresh account the first full apply can stop at `ephemeral.aws_secretsmanager_secret_version.db` ("couldn't find resource"): the password is read back before its new secret version is visible. Run `scripts/tf.sh apply` again; it continues with RDS.

Register `terraform output -raw google_redirect_uri` as an authorized redirect URI in the Google Cloud OAuth client.

## Deploy a new version

GitHub Actions deploys from `main` only, each changed component after its tests (`docs/deploy.md`). Locally, for emergencies: `scripts/deploy-service.sh <registry>/compass/api@sha256:... api workers`.

Image ownership (no drift): Terraform owns the task shape (env, secrets, CPU, memory, roles, ports); the app pipelines own only the image. `scripts/deploy-service.sh` copies the service's current task definition with the new image, waits until the service is stable on that revision, then writes the image digest to SSM `/compass/images/<repo>`. Terraform builds the task definitions from that parameter, so an `apply` keeps the deployed image and an app deploy never needs Terraform. After an app deploy, the next infra plan re-registers the task definition with the same image (a harmless rolling restart). A deployment that fails is rolled back by the ECS circuit breaker and SSM is not updated.

Infrastructure changes go through `.github/workflows/ci.yml`: pull requests run only `fmt -check` and `validate` (no cloud credentials); after merge `infra-apply` plans, applies that saved plan as is and stops on deletes of stateful resources. Before the repository goes public, protect `main` and add required reviewers to the `production` environment (`docs/deploy.md`). The `evals` environment must accept deployments from `main` only. Locally: `scripts/tf.sh plan -out=compass.tfplan && scripts/tf.sh apply compass.tfplan`.

## Stop and start (cost)

```sh
scripts/pause.sh stop    # services to 0 tasks, NAT instance stopped, RDS stopped
scripts/pause.sh start   # RDS started, then services and NAT back
```

`stop` is `scripts/tf.sh apply -var running=false` (autoscaling min and max 0) plus `aws rds stop-db-instance`. RDS starts again by itself after 7 days. The ALB, storage, public IPv4 of the ALB and secrets keep billing (about US$ 30/month while stopped).

## Verify

```sh
curl -sI https://compass.vox-a.ai/health                    # 200 (web)
curl -sI https://auth.vox-a.ai/sign-in                      # 200 (auth)
aws ecs execute-command --cluster compass --task <web task> --container web --interactive \
  --command "/nodejs/bin/node -e \"fetch('http://api:8080/actuator/health').then(r=>r.text()).then(console.log)\""
```

## Monthly cost (running, us-east-1, approximate)

| Item | US$ |
|---|---|
| Fargate ARM: web 0.5 vCPU/1 GB, api 1/2, auth 0.25/0.5, workers 0.5/1, embeddings 1/3 (one task each when idle) | ~95 |
| ALB (incl. 2 public IPv4) | ~25 |
| RDS db.t4g.small + 20 GB gp3 + backups | ~26 |
| NAT instance t4g.nano + public IPv4 + 8 GB gp3 | ~8 |
| Secrets Manager (8), ECR, CloudWatch Logs, Cloud Map, S3 | ~7 |
| CloudWatch alarms (~20 incl. target tracking), 2 log metrics, SNS email | ~3 |
| Cognito Essentials (free tier up to 10k MAU), Cloudflare free | 0 |
| **AWS fixed** | **~165** |
| Temporal Cloud (usage) and Bedrock Claude Haiku (usage) | ~30 + ~40 at pilot volume |

Autoscaling leaves the idle cost unchanged (min 1 task). Each extra task bills only while it runs, per hour (per month if it ran all month): web US$ 0.020 (~14), api 0.040 (~29), auth 0.010 (~7), workers 0.020 (~14), embeddings 0.043 (~31). Every service pinned at its maximum all month would add about US$ 230. RDS storage beyond 20 GB: ~US$ 0.115 per GB-month, only once it grows.

Not deployed yet (later phases, see `docs/cost-estimate.md`): embeddings service, observability stack, evals runner.
