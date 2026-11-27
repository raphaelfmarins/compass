# Compass web (Admin)

Next.js App Router app that serves the Admin screens (Policy, Settings). It is a server-side BFF: Server Components, Server Actions and route handlers call the API with the user's bearer token; the browser never calls the API directly.

## Run

Requires Node 26 LTS (`nvm use`, pinned in `.nvmrc`).

Versions are the latest stable, pinned exactly, except TypeScript: it stays on 5.9.3 because `openapi-typescript` (peer `^5`) and `typescript-eslint` (peer `<6.1`) do not support TypeScript 6/7 yet. `eslint-config-next` plugins still declare an ESLint 9 peer; ESLint 10 works with them (npm prints an override warning).

```sh
npm ci
cp .env.example .env.local   # then adjust
npm run dev                  # http://localhost:3000/admin/policy
```

| Script | Purpose |
|---|---|
| `npm run lint` / `npm run typecheck` / `npm test` | ESLint, `tsc --noEmit`, Vitest |
| `npm run test:coverage` | Vitest with coverage of `src/lib` |
| `npm run api:types` | Regenerate `src/lib/api/schema.d.ts` from `docs/api/openapi.yaml` |
| `npm run build` / `npm start` | Production build (standalone output) |

## Environment

| Variable | Example | Purpose |
|---|---|---|
| `API_BASE_URL` | `http://localhost:4010` | API base URL **including any path prefix**; the app appends `/admin/...`. The real API serves under `/api` (e.g. `http://api:8080/api`); the Prism mock has no prefix. |
| `AUTH_COOKIE_NAME` | `compass_access_token` | HTTP-only cookie holding the access token, set by the separate auth service. |
| `AUTH_URL` | `https://auth.compass.vox-a.ai` | Where users are sent when the cookie is missing or the API answers 401. |

The app has no auth code: `getAccessToken()` (`src/lib/auth.ts`) reads the cookie and redirects to `AUTH_URL` when it is missing.

## Running against the API mock

The Prism mock of `docs/api/openapi.yaml` runs from the root `docker-compose.yml` (see `docs/local-run.md`):

```sh
docker compose --profile mock up -d --wait api-mock   # http://localhost:4010, no /api prefix
```

Set `API_BASE_URL=http://localhost:4010`. Prism only checks that a bearer token is present, so set any value for the auth cookie in the browser (DevTools → Application → Cookies → `compass_access_token=dev`) before opening `/admin/policy`.

## Structure

- `src/app/admin/*` — routes, Server Actions (`actions.ts`) and the file download route handler.
- `src/components/policy`, `src/components/settings` — screen components; `src/components/ui` — shadcn/ui.
- `src/lib` — pure logic (timeline, rollout form, polling, formatting) with unit tests; `src/lib/api` — server-only API client.
- `messages/en-US.json` — UI strings (next-intl). Add `pt-BR.json` / `fr-FR.json` and list them in `src/i18n/request.ts`.
