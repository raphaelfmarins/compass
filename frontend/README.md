# Compass web (Manager and Admin)

Next.js App Router app that serves the Manager app (`/`: New situation, situations, All situations, Preferences, Welcome, source documents) and the Admin screens (`/admin`: Policy with 10e Preview and its source view, Insights, Settings). It is a server-side BFF: Server Components, Server Actions and route handlers call the API with the user's bearer token; the browser never calls the API directly.

## Run

Requires Node 26 LTS (`nvm use`, pinned in `.nvmrc`).

Versions are the latest stable, pinned exactly, except TypeScript: it stays on 5.9.3 because `openapi-typescript` (peer `^5`) and `typescript-eslint` (peer `<6.1`) do not support TypeScript 6/7 yet. `eslint-config-next` plugins still declare an ESLint 9 peer; ESLint 10 works with them (npm prints an override warning).

```sh
npm ci
cp .env.example .env.local   # then adjust
npm run dev                  # http://localhost:3000 (Manager) and /admin/policy (Admin)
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

The app has no auth code: `getAccessToken()` (`src/lib/auth.ts`) reads the cookie and redirects to `AUTH_URL?returnTo=<current page>` when it is missing or the API answers 401. The proxy (`src/proxy.ts`) passes the public page URL (honouring `X-Forwarded-Host`/`-Proto`) to Server Components for `returnTo`. On the landing page `/` it also reads `/me/roles` and redirects admins to `/admin/policy` before any HTML is sent (`landingRedirect` in `src/lib/app-choice.ts`); it gives up after 1 s, logs each lookup's duration and outcome (info), and on failure logs a warning and lets the page's own gates take over.

Roles come from the API (`GET /me/roles`, computed from the company's directory; `getRoles` in `src/lib/api/client.ts`), only to route: a manager-only user lands on the Manager app at `/`; an admin-only user is sent from it to `/admin/policy`; a user with both roles lands in Admin and switches between Admin and Manager from the account menu (sidebar footer, phone drawer or sheet). The choice is a session cookie (`compass_app`, a UI preference only), so the landing page `/` keeps them in Manager once they chose it; deep links to other Manager pages are not redirected, except to Admin for someone who has neither chosen Manager nor finished Welcome. A manager-only user who opens `/admin` is sent to `/`. The API enforces roles. A manager whose profile is not `onboarded` is sent to `/welcome` (Language → Location → Ready).

Session refresh (contract in `auth/README.md`): the admin and manager layouts render renders only the access token's expiry for `SessionControls`, which loads `src/lib/session-refresh.ts` after hydration and calls `POST AUTH_URL/session/refresh` 5 minutes before expiry (plus jitter, and when the tab becomes visible past that point). 200 schedules the next refresh; 401 redirects to `AUTH_URL/session/refresh?returnTo=<page>`; 403 shows a "no access" screen without redirecting; a network failure is retried once after 10 s, then the redirect runs on the next navigation. Sign out posts a form to `AUTH_URL/session/signout`. A future CSP must allow `connect-src AUTH_URL`.

## Performance

Budgets (`docs/architecture-decisions.md`, "Frontend performance"), mid-range phone over 4G: LCP and in-app navigation (content ready) target p75 < 500 ms and fail at p95 > 800 ms; INP target 100 ms, fail 200 ms; BFF TTFB target 200 ms, fail 400 ms.

- **Rendering:** Cache Components / Partial Prerendering. Layout and nav are the prerendered static shell; each data section (policy header, policy body, manager groups, managers, recents, situation lists, a situation) streams into its own Suspense boundary.
- **Languages:** en-US, pt-BR and fr-FR. The manager's language is the `compass_locale` cookie (set with Welcome and Preferences, and from the profile on a new device); the proxy rewrites every page to a hidden `[locale]` root segment (`src/app/[locale]`), so each locale keeps its own static shell and URLs carry no locale. `messages/pt-BR.json` and `fr-FR.json` translate the Manager app and shared strings; other namespaces (Admin) fall back to en-US. Skeletons appear only when data takes longer than 120 ms (`src/components/skeleton.tsx`).
- **BFF:** stateless, so any web task serves any request (no session affinity). Nothing that changes is cached on the server (no `"use cache"` for API data): each section reads the API on every request (`cache: "no-store"`), in parallel, deduplicated only within the request (React `cache`). Only the static shell is prerendered. Every Server Action that changes data, and the draft poller while files are processed, calls `revalidateScreens()` (`src/lib/revalidate.ts`), which re-renders the current screen and makes the browser drop prefetched screens (read-your-own-writes). Tokens stay on the server.
- **Client:** links prefetch the App Shell (Partial Prefetching); nav links and version cards use `prefetch` to include URL data. Secondary UI (Add files drawer, publish/restore/discard dialogs, group picker) loads with `next/dynamic` on first use and preloads on hover/focus. Assistant replies stream: the BFF route handlers `POST /api/situations`, `/api/situations/[id]/messages`, `/api/situations/[id]/context` (the pencil, a `PUT` upstream) and `/api/preview/[versionId]` validate the body with Zod and pipe the API's server-sent events (`progress`, then `message`) to the browser, which shows each pipeline step. Pin, rename, mark as done, reopen and delete, remove file, enable/disable group and publish/restore update optimistically (`useOptimistic`) and roll back with an error message.
- **CI** (`perf` job of `.github/workflows/ci.yml`, pull requests that change `frontend/`; `budget:js` runs in the `frontend` job): build, then `test:perf`: Chromium with 4x CPU throttling and DevTools "Fast 4G", API mocked at a fixed 80 ms (`e2e/mock-api.mjs`), 20 runs per scenario (`PERF_RUNS`). It measures LCP and TTFB on `/admin/policy`, `/admin/settings`, `/admin/insights`, `/`, `/situations` and a situation, navigation between admin screens, policy tabs, Insights countries and from All situations to a situation, and INP (the mock serves manager data from `e2e/mock-manager.mjs`, streaming replies as events); warns when p75 is above target and fails when p95 is above the fail threshold. The report is uploaded as the `perf-report` artifact.
- **Production:** Grafana Faro sends Web Vitals only (no user meta; URLs without query and ids). Grafana alert: p95 LCP > 800 ms over 1 h, evaluated only with at least 100 sessions in the window.

To raise a JS budget, first trim the route or lazy-load secondary UI; then update `bundle-budget.json` deliberately in the same PR.

## Running against the API mock

The Prism mock of `docs/api/openapi.yaml` runs from the root `docker-compose.yml` (see `docs/local-run.md`):

```sh
docker compose --profile mock up -d --wait api-mock   # http://localhost:4010, no /api prefix
```

Set `API_BASE_URL=http://localhost:4010`. Prism only checks that a bearer token is present, so set any value for the auth cookie in the browser (DevTools → Application → Cookies → `compass_access_token=dev`) before opening `/admin/policy`.

## Structure

- `src/app/[locale]/(manager)/*` — Manager app routes and Server Actions; `src/app/[locale]/welcome`, `src/app/[locale]/sources` — outside the app frame.
- `src/app/[locale]/admin/*` — Admin routes, Server Actions (`actions.ts`) and the file download route handler.
- `src/app/api/*` — streaming reply route handlers.
- `src/components/manager`, `src/components/policy`, `src/components/settings` — screen components; `src/components/ui` — shadcn/ui.
- `src/lib` — pure logic (timeline, rollout form, polling, formatting, situation lists, reply stream) with unit tests; `src/lib/api` — server-only API client.
- `messages/<locale>.json` — UI strings (next-intl); `src/i18n/request.ts` picks the locale from the root segment.
