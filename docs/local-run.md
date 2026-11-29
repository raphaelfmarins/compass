# Run locally

Requires Docker with Compose v2. Optionally copy `.env.example` to `.env`; unset values fall back to local-only defaults.

```sh
docker compose up -d --build --wait         # whole product: infra, auth, api, workers, web
docker compose --profile mock up -d --wait   # also api-mock
docker compose down                          # stop (add -v to wipe data)
```

Then open `http://localhost:3000/admin/policy` and sign in as `admin@varanda.example` / `compass-demo`.

API requests: `docs/api/compass.postman_collection.json` (set `token` to the `compass_access_token` cookie after signing in).

| Service | Port | Purpose |
|---|---|---|
| `postgres` | 5432 | PostgreSQL 18 + pgvector, database `compass`, `vector` extension created on first start |
| `s3` | 8333 | S3-compatible storage (SeaweedFS) for original policy files; `s3-init` creates the private bucket `compass-policy-files` |
| `temporal` | 7233, UI 8233 | Temporal dev server (`temporal server start-dev`) |
| `auth` | 3001 | Sign-in service (`auth/`) in dev mode: demo accounts `admin@varanda.example` and `manager@varanda.example`, password `compass-demo` (`AUTH_DEV_PASSWORD`). Sets the `compass_access_token` cookie (plus a host-only refresh cookie) and returns to `http://localhost:3000`; silent refresh at `/session/refresh`. JWKS at `/.well-known/jwks.json` for the api (`JWT_ISSUER_URI=http://localhost:3001`, `JWT_JWK_SET_URI=http://auth:3001/.well-known/jwks.json` inside Compose). See `auth/README.md` |
| `api` | 8080 | REST API (`backend/`), image `compass/api:local`. Validates the auth service's dev tokens (`JWT_ISSUER_URI=http://localhost:3001`, keys from `http://auth:3001/.well-known/jwks.json`). Runs with the `demo-data` profile, which seeds two years of synthetic Insights situations for the demo company `varanda` on first start (never active in AWS). Health: `GET /actuator/health` |
| `workers` | — | Temporal workers: the api image with `SPRING_PROFILES_ACTIVE=worker`. Rule extraction calls Bedrock, so pass `AWS_ACCESS_KEY_ID`/`AWS_SECRET_ACCESS_KEY`/`AWS_SESSION_TOKEN` through `.env` to process files |
| `embeddings` | 8090 | Embeddings service (`embeddings/`): voyage-4-nano (1024 dimensions) on CPU, baked into the image and run offline. `POST /embed`, health `GET /health` (up once the model is loaded, about 30 s). api and workers reach it at `EMBEDDINGS_URL=http://embeddings:8090` |
| `web` | 3000 | Manager and Admin web app and BFF (`frontend/`), image `compass/web:local`, calling `http://api:8080/api`. Health: `GET /health` |
| `api-mock` | 4010 | Prism 5.16.0 mock of `docs/api/openapi.yaml` (profile `mock`), run via `npx` on Node 26 LTS because no Prism image exists for 5.16.0 yet; paths have no `/api` prefix and need any `Authorization: Bearer` header |

File security checks that need AWS (GuardDuty malware scan, Bedrock Guardrails, DNS Firewall) are off locally: files count as clean and links as safe; upload checks run as in production.

Local only: production uses S3 and **Temporal Cloud** (decided), not these containers. MinIO is not used because its images are no longer published; LocalStack is not used because it now requires an auth token.

Upgrading from the PostgreSQL 16 volume: run `docker compose down -v` once (PostgreSQL 18 uses a new data layout).

## Claude Code language servers

`.claude/settings.json` enables the `kotlin-lsp`, `typescript-lsp` and `pr-review-toolkit` plugins from the official marketplace. The two LSP plugins need their language servers on the `PATH`:

```sh
brew install JetBrains/utils/kotlin-lsp                          # Kotlin LSP 271.3588.0 at the time of writing; the tap only ships the latest
npm install -g typescript-language-server@6.1.0 typescript@5.9.3 # TypeScript pinned to the version frontend/ and auth/ use
```

Accept the workspace trust dialog the first time Claude Code opens the repository so it registers the marketplace and offers to install the plugins.

## Images

`api`, `workers`, `web` and `auth` run the production images (`backend/Dockerfile`, `frontend/Dockerfile`, `auth/Dockerfile`): multi-stage builds for linux/arm64 on distroless `nonroot` runtimes pinned by digest (`java25-debian13`, `nodejs26-debian13` with Next.js standalone output). They are built on first start; rebuild after changes with `docker compose up -d --build --wait`. No secrets are baked in: everything comes from the environment.

Distroless images have no shell or curl, so `auth` and `web` health checks run `fetch` with the image's own Node runtime, and `api`/`workers` have no Compose health check (probe `GET http://localhost:8080/actuator/health` from the host). Health endpoints: api `/actuator/health`, web `/health`, auth `/.well-known/jwks.json`, embeddings `/health`.

`embeddings` runs on Python slim (`embeddings/Dockerfile`, pinned by digest, non-root): the CPU torch wheels need the CPython version they were built for, which distroless Python images do not ship. Its health check uses the image's Python.

Situation history is encrypted per company. Locally there is no KMS: the api derives the key-encryption key from `HISTORY_LOCAL_KEY` (a local-only default applies when it is empty). In AWS, `HISTORY_KMS_KEY_ARN` is set and KMS wraps each company's data key.
