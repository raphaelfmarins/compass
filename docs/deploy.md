# Deploy and release

Production deploys and releases come only from `main`, run by GitHub Actions. `main` is changed only through pull requests (a convention, not enforced). Infrastructure details: [`infra/terraform/README.md`](../infra/terraform/README.md).

## Pipeline

One workflow, `ci.yml` ("CI"), runs pull requests and `main`. Its first job, `changes` (`.github/scripts/changes.sh`), lists the components a run touches (`backend/`, `frontend/`, `auth/`, `embeddings/`, `infra/terraform/`; `config/customers/` counts as both `backend/` and `infra/terraform/`, `docs/customer-onboarding.md`); a change to `.github/workflows/` or `.github/scripts/` tests every component but deploys none.

```text
changes ──► backend · frontend · auth · embeddings · compose · images · performance (PR) · terraform (PR) · infra-apply (main)
versions (PR) · security-review (PR)
evals (main) ◄── changes + infra-apply
deploy-<component> (main) ◄── changes + that component's tests + images + infra-apply (+ evals for backend)
summary ◄── every check
```

| Job | Runs when | Does |
|---|---|---|
| `backend`, `frontend`, `auth`, `embeddings` | Their directory (or the pipeline) changed | Build, tests, coverage; `frontend` also the JS budget per route |
| `performance` | Pull request, `frontend/` changed | Mobile performance budgets against the production build |
| `compose`, `images` | Any app component, `docker-compose.yml`, `.env.example` or the pipeline changed | Validate compose; build the four production images, run the stack on them and smoke-test it |
| `versions` | Pull request | Changed components bump their manifest version |
| `security-review` | Pull request | Advisory AI security review (below) |
| `terraform` | Pull request, `infra/terraform/` (or the pipeline) changed | `terraform fmt -check` and `terraform validate` (`init -backend=false`); no credentials, no plan |
| `infra-apply` | `main`, `infra/terraform/` changed; or a manual run | `terraform plan -out`, stateful-delete guard, `terraform apply` of that saved plan |
| `evals` | `main`, prompts, answer pipeline code, eval runner or `evals/` changed | Eval golden cases on Bedrock (below) |
| `deploy-backend` | `main`, `backend/` released files changed, after `backend` and `images` pass, and `evals` when it ran | One arm64 image to the ECS services `api` and `workers` |
| `deploy-web` | `main`, `frontend/`, after `frontend` and `images` | `web`, smoke test `https://compass.vox-a.ai/health` |
| `deploy-auth` | `main`, `auth/`, after `auth` and `images` | `auth`, smoke test `https://auth.vox-a.ai/sign-in` |
| `deploy-embeddings` | `main`, `embeddings/`, after `embeddings` and `images` | `embeddings` (internal; reached by api and workers over Service Connect) |

A merge to `main` deploys only the components whose files changed, with no approval step. Changes only to Markdown or tests (the same exemptions as the version check, `.github/scripts/release-exempt.sh`) are tested but not released. Deploys also wait for `infra-apply` when the same merge changes Terraform, and are skipped if it fails. Runs on `main` never cancel each other; a newer push cancels an older pull request run.

The deploy jobs call `deploy-app.yml`: build the image once per version (buildx, with the same GitHub Actions cache scopes as `images`, so on `main` the build reuses the layers just tested), push it to ECR tagged with the version and the commit SHA (immutable tags), register a task definition revision with it, update the services, wait until they are stable on the new revision (the ECS circuit breaker rolls back a failed deployment), smoke test, then tag and release. Each component deploys one at a time (`concurrency: deploy-<component>`, no cancel); Terraform applies one at a time (`concurrency: infra`).

`infra-apply` stops without applying when the plan deletes or replaces a stateful resource (RDS instance, S3 bucket, Cognito user pool, KMS key, Secrets Manager secret, ECR repository). To apply such a plan on purpose, run CI manually on `main` (Actions → CI → Run workflow) with `allow_destroy` checked; a manual run applies Terraform only.

Terraform is planned and applied only after merge: pull request jobs never get cloud credentials. The plan is in the `infra-apply` job summary on `main`; to preview it before merging, run `scripts/tf.sh plan` locally.

No pull request job has `id-token: write` (so none can assume an AWS role) or reads a secret, except the advisory security review's `ANTHROPIC_API_KEY`. GitHub withholds secrets from pull requests opened from forks, so on a fork pull request the review finds no key and skips its steps.

## Evals

The `evals` job of `ci.yml` runs the eval golden cases (`evals/README.md`) only on `main` after merge, when a push changes the prompts, the answer pipeline code (`assist/`, `situation/`, `policy/`, `Assist*`, `ChatModel*`, `HttpEmbeddings`, `RuleIndex*`, `ReplyTranslator`, `ModelSteps`, `BedrockConfig`, `SituationService`), the eval runner or `evals/`, after any `infra-apply` of the same merge. It runs in the `evals` environment, builds the embeddings image in the job (reusing the `images` cache), assumes `compass-github-evals` (Bedrock `InvokeModel*` on the app's inference profile, `bedrock_inference_profile` in `infra/terraform/variables.tf`, and its models, nothing else), runs every model step on that profile and runs `./gradlew eval`. It uploads `results.json` as the `eval-results` artifact and writes passed/total per category and the gate verdict (regressions, fixed, still failing, flaky, and each repeated case's runs) to its own job summary (not the quality table).

A regression, a critical case not in `evals/baseline.json` that fails in at least 2 of 3 runs (the eval command exits 1; 2 if the run itself fails; `evals/README.md`, "Baseline"), or a cancelled or timed-out run, holds `deploy-backend` of that run; when the push does not need evals, `deploy-backend` runs as before (evals that were needed but skipped, e.g. after a cancelled `infra-apply`, hold it). A model change (`bedrock_inference_profile`) goes live through `infra-apply` and is not evaluated in CI; evaluate it locally first. The gate is per run: a later merge that skips evals deploys whatever `main` holds, so fix or revert a failing change before merging more backend work.

Pull requests never run evals and get no path to their credentials. Before asking for merge approval of a prompt, model or retrieval change, run the evals locally (`evals/README.md`, "Running").

Setup (GitHub → Settings → Environments → `evals`): no required reviewers; deployment branches "Selected branches and tags" with only `main`. Create it before the first merge that runs evals, since GitHub creates a missing environment with no branch policy.

## Pull request checks

Each test job uploads a small `quality-*` artifact; the `summary` job renders them into one quality table (tests, coverage against 85%, JS budget, API types, performance p75/p95, versions, Terraform fmt/validate, the advisory security review's findings; skipped checks show ⏭️) in the job summary and in one sticky PR comment that each push updates.

The security review runs `anthropics/claude-code-security-review` (pinned to a commit) with Claude Haiku on the diff, with instructions loaded from `main` so a pull request cannot weaken its own review. It comments on lines, never fails the run (`continue-on-error`), and only this job receives `ANTHROPIC_API_KEY` and `pull-requests: write`.

### API performance

`PolicyAdminLatencyBenchmark` (opt-in: `COMPASS_BENCHMARK=true ./gradlew test --tests '*PolicyAdminLatencyBenchmark'`) times the calls Admin · Policy makes when the Admin switches version, against Testcontainers Postgres with a Varanda-sized policy (14 files, about 250 rules, three published versions and a draft), and prints p50/p95 and SQL statements per call. Two findings from December 2026, behind the BFF TTFB budget (P1):

- Every policy read loads the whole aggregate. Without batch fetching that was one query per file and per version collection (56 statements); `hibernate.default_batch_fetch_size` brings it to 8, whatever the policy's size. `PolicyAdminApiTest` checks that the count stays flat.
- A version's `RuleSet` is computed once per change instead of on every read: the rules endpoint used to rebuild it for each rule (140 ms p50, now 28 ms).

Search-param navigations (version cards, tabs, topics) keep the old screen until the new one is ready, so the clicked card spins and the body shows its skeleton meanwhile (`navigation-pending.tsx`).

## Versions and releases

- The version lives in the component manifest: `version` in `backend/build.gradle.kts`, `frontend/package.json`, `auth/package.json`, `embeddings/pyproject.toml`. Bump it in the pull request.
- CI (`versions` job) fails a pull request that changes `backend/` (or `config/customers/`, packaged into the backend image), `frontend/`, `auth/` or `embeddings/` without bumping that manifest's version against the base branch. Changes only to Markdown or tests are exempt.
- After a successful deploy the pipeline creates the tag `<component>/v<version>` (`backend`, `web`, `auth`, `embeddings`) and a GitHub Release with generated notes. It fails before building if that tag already exists. Infrastructure has no version.

## First deploy of a new component

Terraform creates the ECR repository and the ECS service; until the component's deploy has published `/compass/images/<repo>` to SSM, the task definition points at the placeholder tag `pending-first-deploy` and the service cannot start tasks. Merge the Terraform for the component with (or before) its first version: the component's deploy job waits for `infra-apply` of the same run, then deploys the image and publishes it to SSM, so later applies keep it.

## Running workflows

Temporal executions survive deploys and replay their history on the new code, so a deploy must not change what a running execution does.

- Any change to a workflow's steps (adding, removing, reordering or renaming activities, timers or their arguments) must be versioned with `Workflow.getVersion(changeId, DEFAULT_VERSION, n)`. Executions started before the change take the old branch; new ones take the new branch.
- Keep the activities that the old branch calls until no execution can still run them, then remove the old branch and those activities together.
- Record a history of the previous version under `backend/src/test/resources/workflow-histories/` and replay it in a test (`WorkflowReplayer`, see `PolicyFileProcessingReplayTest`).

## Rule translation backfill

Rules are translated while their file is processed, from the language most of their common words are in (so a short or mixed English/Portuguese rule is translated too), and the publish workflow translates the rules of the version it publishes that still miss a translation (up to 3 attempts within 30 minutes; it never blocks the publish). Rules of versions published before that step existed (backend 0.8.4), rules whose translation failed during processing (for example under Bedrock throttling while many files are processed at once) and again at publish, and short or mixed-language rules processed before backend 0.8.3 have no translation until the backfill runs or a later version with them is published (a rule kept at publish takes the translations of the rule it copies). `RuleTranslationBackfillWorkflow` translates every rule of every company that misses a translation into a UI language and stores it; translations already stored are kept, so it is safe to run again. It runs only when started by hand, on the workers' task queue:

```sh
temporal workflow start \
  --address "$TEMPORAL_ADDRESS" --namespace "$TEMPORAL_NAMESPACE" --api-key "$TEMPORAL_API_KEY" \
  --task-queue compass --type RuleTranslationBackfillWorkflow --workflow-id rule-translation-backfill
```

The fixed workflow id keeps a second start from running while one is in progress. Cost: about one Haiku call per missing translation (2 per rule). The Admin Rules list shows the new translations once its BFF cache entry expires.

## Rule embeddings backfill

Rule embeddings are computed while a file is processed (the file reaches 100% only once they are stored) and, for anything still missing, by the publish workflow. Rules whose indexing failed before indexing retried until done (for example the bulk re-upload of 2026-11-30) have no embedding: answers still find them, ranked last. `RuleIndexBackfillWorkflow` embeds every rule of every company that misses an embedding; rules that already have one are skipped, so it is safe to run again. It runs only when started by hand; its activity runs on the `compass-embeddings` task queue, one at a time, so managers' questions stay fast while it runs:

```sh
temporal workflow start \
  --address "$TEMPORAL_ADDRESS" --namespace "$TEMPORAL_NAMESPACE" --api-key "$TEMPORAL_API_KEY" \
  --task-queue compass --type RuleIndexBackfillWorkflow --workflow-id rule-index-backfill
```

The fixed workflow id keeps a second start from running while one is in progress. To check what is missing first (read-only):

```sql
SELECT company_id, count(*) FROM policy_rule WHERE embedding IS NULL GROUP BY company_id
UNION ALL SELECT company_id, count(*) FROM policy_version_rule WHERE embedding IS NULL GROUP BY company_id;
```

## Demo data

Two runbooks for the demo company (Varanda Retail Group, `company_id = 'varanda'`). Each one runs **only on the maintainer's explicit request**, never as part of a deploy: GitHub → Actions → **Demo data** → Run workflow on `main` → pick `cleanup` or `simulate-insights` (`.github/workflows/demo-data.yml`). Only people with write access to the repository can start it.

How it runs: the workflow assumes `compass-github-db-ops` (environment `production`, main only; it may only start the db-ops task and read its logs) and calls `scripts/db-ops.sh`, which runs the chosen file from `scripts/demo/` as a one-off ECS task (`compass-db-ops`, `infra/terraform/db-ops.tf`) and prints psql's output in the job log. The SQL runs in one transaction between two guards (`scripts/demo/guard-begin.sql`, `guard-end.sql`): if any other company's manager history or Insights rows changed, the guard fails and nothing is applied. Other customers are never touched.

### Demo cleanup

Empties the demo company's manager history (conversations and their messages) and its Insights situations and coverage gaps, so a demo starts from a clean state. Policies, rules, settings and every other company are untouched. It cannot be undone.

Expected output: `manager_situations_left`, `insights_situations_left`, `gap_questions_left` and `gap_topics_left` all 0.

### Demo Insights simulation

Insights hides any count that comes from fewer than 5 managers, so a demo with one shared manager account shows nothing. This runbook adds synthetic situations over the last 26 weeks: 8 managers in Brazil, 6 in the US and 5 in France, with growing weekly demand and the usual mix of categories and outcomes. It also adds 3 fictitious coverage gaps (Leave for blood donation in Brazil, Remote work for store staff in France, Bereavement leave in the US), asked over the last 8 weeks, each by every manager of its country; their texts are written in the SQL in en-US, pt-BR and fr-FR and they have no embedding, so a real question never joins them. The rows hold no conversation and no person; each manager is a `sim-<country>-<n>` label. Running it again replaces the previous simulation and leaves real situations alone. No model calls, no cost beyond the task.

Expected output: one line per country (BR, FR, US) with its number of situations and managers (8, 5, 6). Then one line per gap: 28, 19 and 14 questions from 8, 5 and 6 managers. Insights shows them once its BFF cache entry expires. Order before a demo: cleanup, then simulation.

## Alerts

CloudWatch alarms (`infra/terraform/alerts.tf`) publish to the SNS topic `compass-alerts`: a service at its maximum task count for 15 minutes, embeddings CPU above 90% for 10 minutes, 5xx on the ALB, ERROR log lines in api or workers. Each alarm notifies when it fires and when it clears.

**Delivery is off for now:** the Terraform variable `alert_email` is empty by default, so the topic has no subscriber; the alarms still change state in the CloudWatch console. The address is never in code (prefer a team list over a personal address). To turn email delivery on:

1. GitHub → Settings → Environments → `production` → add the secret `ALERT_EMAIL` (`infra-apply` passes it as `TF_VAR_alert_email`).
2. Locally, set `ALERT_EMAIL=` in the repo-root `.env` (`scripts/tf.sh` passes it to Terraform), so local applies keep the subscription.
3. Apply (a merge that touches `infra/terraform/`, or a manual CI run on `main`), then confirm the subscription from the email AWS sends; nothing is delivered until then.

To change the address, update both, apply, and confirm the new subscription (Terraform replaces the old one). Emptying both turns delivery off again.

## Operational alerts

Errors the Admin cannot fix retry until they succeed and log at ERROR with a stable `event` and only ids (never rule text or personal data), so an alert can fire on them:

| Event | Logged by | Meaning |
|---|---|---|
| `rule_indexing_stuck` | workers | A file's rule indexing has kept failing for about 5 minutes (it keeps retrying; the file stays processing) |
| `policy_publish_stuck` | workers | A publish step (indexing or the switch) has kept failing for about 5 minutes (it keeps retrying; the draft shows Publishing) |
| `rule_index_backfill_stuck` | workers | The embeddings backfill has kept failing for about 5 minutes |
| `policy_file_processing_failed` | workers | A file failed for a reason the Admin cannot fix (`PROCESSING_FAILED`) |
| `policy_publish_start_failed` | api | Publishing could not start (Temporal unreachable); the Admin sees `PUBLISH_UNAVAILABLE` and can retry |
| `coverage_gap_failed` | api | A "not covered" reply's coverage gap could not be recorded (model, embeddings or database); the manager got the reply, this one question is missing from the Insights gaps. Not retried |

Earlier attempts log `<event>_retry` at WARN. The logs reach CloudWatch (`/ecs/compass/<service>`), where any ERROR line of api or workers fires the `compass-<service>-error-logs` alarm to the alerts SNS topic (`infra/terraform/alerts.tf`); search the log group for the event to see which one fired.

## Rollback

Run `rollback.yml` (Actions → Rollback → Run workflow) with the `component` (backend, web, auth, embeddings) and a `version` already in ECR. It deploys that image to that component only through `deploy-app.yml`; nothing is built or tagged. To release the manifest version again, re-run the failed deploy job of the `main` run.

## Access

- AWS through GitHub OIDC only (no AWS keys in GitHub), roles in `infra/terraform/github.tf`, trust by the immutable subject `repo:raphaelfmarins@1062495/compass@1473056530:…`:
  - `compass-github-deploy` and `compass-github-infra` trust only `…:environment:production`. Deploy: ECR push to the compass repositories, ECS register/update for the compass services, `iam:PassRole` for their task and execution roles. Infra: PowerUserAccess plus IAM on the `compass-*` roles.
  - `compass-github-evals` trusts only `…:environment:evals` (and no other role trusts it): Bedrock `InvokeModel*` on the app's inference profile and its models.
- Environment `production`: no reviewer, deployments from `main` only. Secrets `CLOUDFLARE_API_TOKEN` and `TEMPORAL_CLOUD_API_KEY` (the provider tokens `infra/terraform/scripts/tf.sh` reads from `.env`), and `ALERT_EMAIL` (below).
- Environment `evals`: no reviewer, deployments from `main` only, no secrets (Evals, above).
- Repository secret: `ANTHROPIC_API_KEY` (security review only).
- Terraform state: S3 `compass-tfstate-696457893392` (versioned, SSE-KMS, native lockfile).

Before the repository goes public: protect `main` (changes only through pull requests with a green CI) and add required reviewers to the `production` environment, so that neither a direct push nor an unreviewed run can reach the production roles and secrets.
