# Run locally

Requires Docker with Compose v2. Optionally copy `.env.example` to `.env`; unset values fall back to local-only defaults.

```sh
docker compose up -d --wait                  # postgres, s3, temporal
docker compose --profile mock up -d --wait   # also api-mock
docker compose down                          # stop (add -v to wipe data)
```

| Service | Port | Purpose |
|---|---|---|
| `postgres` | 5432 | PostgreSQL 18 + pgvector, database `compass`, `vector` extension created on first start |
| `s3` | 8333 | S3-compatible storage (SeaweedFS) for original policy files; `s3-init` creates the private bucket `compass-policy-files` |
| `temporal` | 7233, UI 8233 | Temporal dev server (`temporal server start-dev`) |
| `api-mock` | 4010 | Prism 5.16.0 mock of `docs/api/openapi.yaml` (profile `mock`), run via `npx` on Node 26 LTS because no Prism image exists for 5.16.0 yet; paths have no `/api` prefix and need any `Authorization: Bearer` header |

Local only: production uses S3 and **Temporal Cloud** (decided), not these containers. MinIO is not used because its images are no longer published; LocalStack is not used because it now requires an auth token.

Upgrading from the PostgreSQL 16 volume: run `docker compose down -v` once (PostgreSQL 18 uses a new data layout).

The `api`, `workers` and `web` services are placeholders in `docker-compose.yml`, added by their owners.
