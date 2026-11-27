# Deploy and release

Production deploys and releases come only from `main`, run by GitHub Actions. `main` is changed only through pull requests (a convention, not enforced). Infrastructure details: [`infra/terraform/README.md`](../infra/terraform/README.md).

## Pipelines

A merge to `main` deploys only the components whose files changed, with no approval step.

| Workflow | Paths | Deploys |
|---|---|---|
| `deploy-backend.yml` | `backend/**` | One arm64 image to the ECS services `api` and `workers` |
| `deploy-web.yml` | `frontend/**` | `web`, smoke test `https://compass.vox-a.ai/health` |
| `deploy-auth.yml` | `auth/**` | `auth`, smoke test `https://auth.vox-a.ai/sign-in` |
| `infra.yml` | `infra/terraform/**` | `terraform plan -out`, summary in the job summary, `terraform apply` of that saved plan |

The app workflows share `deploy-app.yml`: build the image once (buildx, GitHub Actions cache), push it to ECR tagged with the version and the commit SHA (immutable tags), register a task definition revision with it, update the services, wait until they are stable on the new revision (the ECS circuit breaker rolls back a failed deployment), smoke test, then tag and release.

`infra.yml` stops without applying when the plan deletes or replaces a stateful resource (RDS instance, S3 bucket, Cognito user pool, KMS key, Secrets Manager secret, ECR repository). To apply such a plan on purpose, run the workflow manually with `allow_destroy` checked.

## Versions and releases

- The version lives in the component manifest: `version` in `backend/build.gradle.kts`, `frontend/package.json`, `auth/package.json`. Bump it in the pull request.
- After a successful deploy the pipeline creates the tag `<component>/v<version>` (`backend`, `web`, `auth`) and a GitHub Release with generated notes. It fails before building if that tag already exists. Infrastructure has no version.

## Rollback

Run the component's workflow manually (Actions → Deploy backend/web/auth → Run workflow) with `version` set to a version already in ECR. It deploys that image to that component only; nothing is built or tagged. Leaving `version` empty releases the manifest version, like a push.

## Access

- AWS through GitHub OIDC only (no AWS keys in GitHub). Both roles trust only `repo:raphaelfmarins/compass:environment:production`: `compass-github-deploy` (ECR push to the three repositories, ECS register/update for the compass services, `iam:PassRole` for their task and execution roles) and `compass-github-infra` (Terraform: PowerUserAccess plus IAM on the `compass-*` roles).
- Environment `production`: no reviewer, deployments from `main` only. Secrets `CLOUDFLARE_API_TOKEN` and `TEMPORAL_CLOUD_API_KEY` (the provider tokens `infra/terraform/scripts/tf.sh` reads from `.env`).
- Terraform state: S3 `compass-tfstate-696457893392` (versioned, SSE-KMS, native lockfile).
