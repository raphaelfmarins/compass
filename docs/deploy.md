# Deploy and release

Production deploys and releases come only from `main`, run by GitHub Actions. `main` is changed only through pull requests (a convention, not enforced). Infrastructure details: [`infra/terraform/README.md`](../infra/terraform/README.md).

## Pipelines

A merge to `main` deploys only the components whose files changed, with no approval step.

| Workflow | Paths | Deploys |
|---|---|---|
| `deploy-backend.yml` | `backend/**` | One arm64 image to the ECS services `api` and `workers` |
| `deploy-web.yml` | `frontend/**` | `web`, smoke test `https://compass.vox-a.ai/health` |
| `deploy-auth.yml` | `auth/**` | `auth`, smoke test `https://auth.vox-a.ai/sign-in` |
| `deploy-embeddings.yml` | `embeddings/**` | `embeddings` (internal; reached by api and workers over Service Connect) |
| `infra.yml` | `infra/terraform/**` | `terraform plan -out`, summary in the job summary, `terraform apply` of that saved plan |

The app workflows share `deploy-app.yml`: build the image once (buildx, GitHub Actions cache), push it to ECR tagged with the version and the commit SHA (immutable tags), register a task definition revision with it, update the services, wait until they are stable on the new revision (the ECS circuit breaker rolls back a failed deployment), smoke test, then tag and release.

`infra.yml` stops without applying when the plan deletes or replaces a stateful resource (RDS instance, S3 bucket, Cognito user pool, KMS key, Secrets Manager secret, ECR repository). To apply such a plan on purpose, run the workflow manually with `allow_destroy` checked.

## Pull request checks

`ci.yml` runs on every pull request: `versions`, `backend`, `frontend` (including the JS budget per route), `auth`, `perf` (the mobile performance budgets, pull requests only), `compose` and `images`. Each job uploads a small `quality-*` artifact; the `summary` job renders them into one quality table (tests, coverage against 85%, JS budget, API types, perf p75/p95, versions, plus the advisory security review's findings or a link to its run) in the job summary and in one sticky PR comment that each push updates.

## Versions and releases

- The version lives in the component manifest: `version` in `backend/build.gradle.kts`, `frontend/package.json`, `auth/package.json`, `embeddings/pyproject.toml`. Bump it in the pull request.
- CI (`versions` job) fails a pull request that changes `backend/`, `frontend/`, `auth/` or `embeddings/` without bumping that manifest's version against the base branch. Changes only to Markdown or tests are exempt.
- After a successful deploy the pipeline creates the tag `<component>/v<version>` (`backend`, `web`, `auth`, `embeddings`) and a GitHub Release with generated notes. It fails before building if that tag already exists. Infrastructure has no version.

## First deploy of a new component

Terraform creates the ECR repository and the ECS service; until the component's pipeline has published `/compass/images/<repo>` to SSM, the task definition points at the placeholder tag `pending-first-deploy` and the service cannot start tasks. On the merge that adds the component, `infra.yml` and the component's pipeline run in parallel: if the component's pipeline fails because the repository or the service does not exist yet, re-run it (Actions → Deploy <component> → Run workflow) once `infra.yml` has applied. It then deploys the image and publishes it to SSM, so later applies keep it.

## Running workflows

Temporal executions survive deploys and replay their history on the new code, so a deploy must not change what a running execution does.

- Any change to a workflow's steps (adding, removing, reordering or renaming activities, timers or their arguments) must be versioned with `Workflow.getVersion(changeId, DEFAULT_VERSION, n)`. Executions started before the change take the old branch; new ones take the new branch.
- Keep the activities that the old branch calls until no execution can still run them, then remove the old branch and those activities together.
- Record a history of the previous version under `backend/src/test/resources/workflow-histories/` and replay it in a test (`WorkflowReplayer`, see `PolicyFileProcessingReplayTest`).

## Rollback

Run the component's workflow manually (Actions → Deploy backend/web/auth/embeddings → Run workflow) with `version` set to a version already in ECR. It deploys that image to that component only; nothing is built or tagged. Leaving `version` empty releases the manifest version, like a push.

## Access

- AWS through GitHub OIDC only (no AWS keys in GitHub). Both roles trust only `repo:raphaelfmarins/compass:environment:production`: `compass-github-deploy` (ECR push to the compass repositories, ECS register/update for the compass services, `iam:PassRole` for their task and execution roles) and `compass-github-infra` (Terraform: PowerUserAccess plus IAM on the `compass-*` roles).
- Environment `production`: no reviewer, deployments from `main` only. Secrets `CLOUDFLARE_API_TOKEN` and `TEMPORAL_CLOUD_API_KEY` (the provider tokens `infra/terraform/scripts/tf.sh` reads from `.env`).
- Terraform state: S3 `compass-tfstate-696457893392` (versioned, SSE-KMS, native lockfile).
