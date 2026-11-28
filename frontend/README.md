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
| `npm run build` / `npm start` | Production build (standalone output; container image in `Dockerfile`, health at `GET /health`) |
| `npm run budget:js` | Per-route initial JS budget (gzip) from `bundle-budget.json`; run after `build` |
| `npm run test:perf` | Playwright performance budgets against the production build; run after `build` (`npx playwright install chromium` once) |

## Environment

| Variable | Example | Purpose |
|---|---|---|
| `API_BASE_URL` | `http://localhost:4010` | API base URL **including any path prefix**; the app appends `/admin/...`. The real API serves under `/api` (e.g. `http://api:8080/api`); the Prism mock has no prefix. |
| `AUTH_COOKIE_NAME` | `compass_access_token` | HTTP-only cookie holding the access token, set by the separate auth service. |
| `AUTH_URL` | `https://auth.vox-a.ai` | Where users are sent when the cookie is missing or the API answers 401. |
| `FARO_URL` | `https://faro-collector.example/collect/<key>` | Optional. Grafana Faro collector; Web Vitals are sent only when set. |

The app has no auth code: `getAccessToken()` (`src/lib/auth.ts`) reads the cookie and redirects to `AUTH_URL?returnTo=<current page>` when it is missing or the API answers 401. The proxy (`src/proxy.ts`) passes the public page URL (honouring `X-Forwarded-Host`/`-Proto`) to Server Components for `returnTo`.

Session refresh (contract in `auth/README.md`): the admin layout renders only the access token's expiry for `SessionControls`, which loads `src/lib/session-refresh.ts` after hydration and calls `POST AUTH_URL/session/refresh` 5 minutes before expiry (plus jitter, and when the tab becomes visible past that point). 200 schedules the next refresh; 401 redirects to `AUTH_URL/session/refresh?returnTo=<page>`; 403 shows a "no access" screen without redirecting; a network failure is retried once after 10 s, then the redirect runs on the next navigation. Sign out posts a form to `AUTH_URL/session/signout`. A future CSP must allow `connect-src AUTH_URL`.

## Performance

Budgets (`docs/architecture-decisions.md`, "Frontend performance"), mid-range phone over 4G: LCP and in-app navigation (content ready) target p75 < 500 ms and fail at p95 > 800 ms; INP target 100 ms, fail 200 ms; BFF TTFB target 200 ms, fail 400 ms.

- **Rendering:** Cache Components / Partial Prerendering. Layout and nav are the prerendered static shell; each data section (policy header, policy body, manager groups, managers) streams into its own Suspense boundary. Skeletons appear only when data takes longer than 120 ms (`src/components/skeleton.tsx`).
- **BFF:** each section makes one parallel fetch after the policy overview; reads are deduplicated per request (React `cache`) and cached with `"use cache"`, keyed by the user's token and tagged `company:<id>:policy|settings`. Every mutation calls `updateTag` for its area (read-your-own-writes); the draft poller does the same while files are processed. Policy reads never outlive the next scheduled country activation (`src/lib/cache-life.ts`). Tokens stay on the server. The in-memory Next cache is per task; P1 runs one web task, so a shared cache handler is needed before scaling web to more than one task.
- **Client:** links prefetch the App Shell (Partial Prefetching); nav links and version cards use `prefetch` to include URL data. Secondary UI (Add files drawer, publish/restore/discard dialogs, group picker) loads with `next/dynamic` on first use and preloads on hover/focus. Remove file, enable/disable group and publish/restore update optimistically (`useOptimistic`) and roll back with an error message.
- **CI** (`.github/workflows/perf.yml`): build, `budget:js`, then `test:perf`: Chromium with 4x CPU throttling and DevTools "Fast 4G", API mocked at a fixed 80 ms (`e2e/mock-api.mjs`), 20 runs per scenario (`PERF_RUNS`). It measures LCP and TTFB on `/admin/policy`, `/admin/settings` and `/admin/insights`, navigation between them, between policy tabs and between Insights countries, and INP; warns when p75 is above target and fails when p95 is above the fail threshold. The report is uploaded as the `perf-report` artifact.
- **Production:** Grafana Faro sends Web Vitals only (no user meta; URLs without query and ids). Grafana alert: p95 LCP > 800 ms over 1 h, evaluated only with at least 100 sessions in the window.

To raise a JS budget, first trim the route or lazy-load secondary UI; then update `bundle-budget.json` deliberately in the same PR.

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
