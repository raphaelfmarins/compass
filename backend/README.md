# Compass backend

Kotlin + Spring Boot REST API implementing the Admin contract in [`docs/api/openapi.yaml`](../docs/api/openapi.yaml).

## Layers

| Package | Responsibility |
|---|---|
| `domain` | Pure business rules: policy versions, drafts, file processing, rule precedence, per-country rollouts (`policy`); manager access via Google groups (`access`). No framework code. |
| `service` | Use cases, transactions and ports (`FileStorage`, `PolicyFileProcessing`, `DirectoryGroups`). |
| `controller` | REST endpoints under `/api/admin/**`, DTOs and RFC 9457 problem responses. |
| `repository` | PostgreSQL via Spring Data JPA (maps domain ↔ entities), S3 storage, the configured directory stub. |
| `config` | Security, storage clients and typed properties. |

Each aggregate (a company's policy, a company's manager access) is loaded, changed in the domain and saved inside one transaction, serialised per company with a Postgres advisory lock. Every table carries `company_id`.

## Integration points

- **Processing workers** (Temporal, next): uploads call `PolicyFileProcessing.start(companyId, fileId)` after commit; today a logging adapter. Workers report back through `PolicyProcessingService` (`reportProgress`, `complete` with extracted rules, `fail`); a `NotFoundException` means the file left the draft.
- **Membership sync**: `ManagerAccessService.syncMembership(companyId)`, scheduled every `ACCESS_SYNC_INTERVAL` by the workers. Enabling a group also syncs right away.
- **Directory**: `DirectoryGroups` is served by `ConfiguredDirectoryGroups`, which returns the demo groups in `application.yml` until the Google Directory API adapter exists.
- **Original files**: S3 key `{companyId}/policy-files/{fileId}`; downloads are 302 redirects to a 5-minute presigned URL. `S3_ENDPOINT` points to S3-compatible local storage.

## Security

JWT resource server. `JWT_ISSUER_URI` and `JWT_JWK_SET_URI` are required (Cognito in production). The company id, roles and display name come from the claims named by `JWT_COMPANY_CLAIM` (default `custom:company_id`), `JWT_ROLES_CLAIM` (default `cognito:groups`) and `JWT_NAME_CLAIM` (default `name`). Every `/api/admin/**` endpoint requires the `ADMIN` role (case-insensitive). Only `/actuator/health` is public.

## Configuration

See the API section of the root [`.env.example`](../.env.example). Local defaults match `docker-compose.yml` (Postgres on 5432, SeaweedFS S3 on 8333 with `S3_ENDPOINT=http://localhost:8333`).

## Build and test

Requires JDK 17+ to run Gradle; the Java 25 toolchain is downloaded automatically. Integration tests need Docker (Testcontainers: `pgvector/pgvector:0.8.7-pg18`, `chrislusf/seaweedfs:4.55`).

```bash
./gradlew build                     # tests + 85% line coverage verification
./gradlew koverHtmlReport           # report at build/reports/kover/html/index.html
```
