# Deploy and release

Production deploys and releases come only from `main`, run by GitHub Actions. Infrastructure details: [`infra/terraform/README.md`](../infra/terraform/README.md).

## Pipelines

Each pipeline runs on a push to `main` that touches its paths, after approval in the GitHub environment `production`.

| Workflow | Paths | Deploys |
|---|---|---|
| `deploy-backend.yml` | `backend/**` | One arm64 image to the ECS services `api` and `workers` |
| `deploy-web.yml` | `frontend/**` | `web`, smoke test `https://compass.vox-a.ai/health` |
| `deploy-auth.yml` | `auth/**` | `auth`, smoke test `https://auth.vox-a.ai/sign-in` |
| `infra.yml` | `infra/terraform/**` | `terraform plan -out`, approval, `terraform apply` of that saved plan |

The app workflows share `deploy-app.yml`: build the image once (buildx, GitHub Actions cache), push it to ECR tagged with the version and the commit SHA (immutable tags), register a task definition revision with it, update the services, wait until they are stable on the new revision (the ECS circuit breaker rolls back a failed deployment), smoke test, then tag and release.

`infra.yml` also plans pull requests into `main` that touch `infra/terraform/` and posts the summary as a PR comment.

## Versions and releases

- The version lives in the component manifest: `version` in `backend/build.gradle.kts`, `frontend/package.json`, `auth/package.json`. Bump it in the pull request.
- After a successful deploy the pipeline creates the tag `<component>/v<version>` (`backend`, `web`, `auth`) and a GitHub Release with generated notes. It fails before building if that tag already exists. Infrastructure has no version.

## Rollback

Run the component's workflow manually (Actions → Deploy backend/web/auth → Run workflow) with `version` set to a version already in ECR. It deploys that image to that component only; nothing is built or tagged. Leaving `version` empty releases the manifest version, like a push.

## Access

- AWS through GitHub OIDC only (no AWS keys in GitHub): `compass-github-deploy` (ECR push to the three repositories, ECS register/update for the compass services, `iam:PassRole` for their task and execution roles) and `compass-github-infra` (Terraform apply) trust only `repo:raphaelfmarins/compass:environment:production`; `compass-github-plan` (read-only) trusts `environment:infra-plan`.
- `production`: deployments from `main` only; required reviewer `raphaelfmarins`. Secrets `CLOUDFLARE_API_TOKEN` and `TEMPORAL_CLOUD_API_KEY` (the provider tokens `infra/terraform/scripts/tf.sh` reads from `.env`).
- `infra-plan`: no reviewer, the same two secrets, used by the plan job (also on pull requests). The apply job refuses to run while `production` has no required reviewer.
- Terraform state: S3 `compass-tfstate-696457893392` (versioned, SSE-KMS, native lockfile). Saved plans travel through `plans/` in the same bucket and are deleted after the apply.

## Branch protection

`main` accepts changes only through pull requests, with the CI checks `backend`, `frontend`, `auth`, `compose`, `images` and `web` required, no bypass (`enforce_admins`), 0 approvals, no force push and no deletion. Required reviewers and branch protection need GitHub Pro (or a public repository); once available:

```sh
gh api -X PUT repos/raphaelfmarins/compass/environments/production --input - <<'EOF'
{"reviewers":[{"type":"User","id":1062495}],"deployment_branch_policy":{"protected_branches":false,"custom_branch_policies":true}}
EOF
gh api -X PUT repos/raphaelfmarins/compass/branches/main/protection --input - <<'EOF'
{"required_status_checks":{"strict":false,"contexts":["backend","frontend","auth","compose","images","web"]},
 "enforce_admins":true,"required_pull_request_reviews":{"required_approving_review_count":0},
 "restrictions":null,"allow_force_pushes":false,"allow_deletions":false}
EOF
```
