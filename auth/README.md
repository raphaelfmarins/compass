# Compass auth (auth.vox-a.ai)

Central sign-in for Compass and future products. Next.js App Router + Better Auth (stateless, no database); Amazon Cognito is the identity provider (Google Workspace federated per customer, plus Cognito-native demo users). Products never handle credentials or refresh tokens: they read one HTTP-only cookie and call this service to renew it.

## Flow

1. A product sends the user to `AUTH_URL/?returnTo=<url>`. `returnTo` must be on an origin in `AUTH_ALLOWED_ORIGINS`; anything else falls back to the first allowed origin.
2. `/` tries a silent refresh (`GET /session/refresh`). Only when that fails does the user see `/sign-in`.
3. Email first on `/sign-in`:
   - domain listed in `AUTH_FEDERATED_DOMAINS` → Better Auth starts the Cognito authorization code flow (state + PKCE) with `identity_provider=<customer's Google IdP>` and `login_hint`;
   - demo account (`admin@varanda.example`, `manager@varanda.example`) → password step (Cognito `InitiateAuth`, or the dev password in dev mode);
   - anything else → "Company not found".
4. After the Cognito callback, `/api/auth/handoff` moves the tokens from Better Auth's short-lived encrypted account cookie into the Compass cookies, deletes Better Auth's cookies and redirects to `returnTo`. The password step sets the same cookies directly.
5. Sign-out: products POST a form (top-level navigation) to `AUTH_URL/session/signout` with field `returnTo`. The request's `Origin` must be allowed. It revokes the refresh token at Cognito (`RevokeToken`), clears both cookies and ends the Cognito browser session (`/logout`), which lands on `/sign-in`.

Only `/api/auth/callback/cognito` and `/api/auth/handoff` of Better Auth are exposed; its session, account and token endpoints answer 404.

## Cookies

| Cookie | Holds | Attributes |
|---|---|---|
| `AUTH_COOKIE_NAME` (e.g. `compass_access_token`) | Cognito access token (JWT) | `HttpOnly; Secure; SameSite=Lax; Path=/; Domain=AUTH_COOKIE_DOMAIN`; `Max-Age` = token lifetime |
| `compass_refresh_token` | Refresh token, encrypted (JWE `dir`/A256GCM, key derived from `AUTH_SECRET`) | `HttpOnly; Secure; SameSite=Lax; Path=/session`; **no Domain** (auth host only); `Max-Age` = `AUTH_REFRESH_TOKEN_TTL_DAYS` |

The access cookie holds the token itself rather than a session reference: the web BFF forwards it as the bearer token and the api validates it statelessly against the issuer's JWKS, so a reference would only add a session store. Page scripts can't read either cookie, and product hosts never receive the refresh cookie.

## Silent refresh: contract for the web app

Access tokens live 60 minutes, refresh tokens 7 days. The user only sees the sign-in page when the refresh token is gone (expired, signed out, revoked) and then comes back to `returnTo`.

**Background refresh (preferred, invisible)**

```js
const response = await fetch(`${AUTH_URL}/session/refresh`, { method: "POST", credentials: "include" });
```

- When: 5 minutes before the access token expires (add up to 30 s of random jitter so tabs don't refresh together). The BFF knows the expiry server-side (`exp` of the JWT in the cookie) and renders it for the client script; after each refresh use `expiresAt` from the response. Also refresh on `visibilitychange` when the tab becomes visible past that point.
- A simple CORS request (no custom headers, no body), so no preflight. The auth service answers the calling origin with `Access-Control-Allow-Origin: <origin>` and `Access-Control-Allow-Credentials: true`; other origins get 403 without CORS headers. The web app's CSP needs `connect-src AUTH_URL`.
- Responses (`Cache-Control: no-store`):

| Status | Body | Cookies | Web app does |
|---|---|---|---|
| 200 | `{ "expiresAt": <epoch seconds> }` | both renewed | schedule the next refresh |
| 401 | `{ "error": "session_expired" }` | untouched | top-level redirect to the fallback |
| 403 | `{ "error": "access_revoked" }` | untouched | show the "no access" screen (with a sign-in link); no redirect |
| network error | — | — | retry once after 10 s, then the fallback |

**Fallback (quick top-level redirect)**: `location.assign(`${AUTH_URL}/session/refresh?returnTo=${encodeURIComponent(location.href)}`)`. It returns to `returnTo` with fresh cookies, or shows `/sign-in` (with a "No access to Compass" message for revoked users). Server-side, when a request arrives without the access cookie or the api answers 401, the BFF redirects to `AUTH_URL/?returnTo=<current URL>`, which takes the same path.

**Concurrent tabs**: a refresh token rotated by one tab is rejected for the other (401). Failed refreshes never clear cookies, so the other tab's fallback redirect uses the newest cookie and succeeds silently. A Cognito retry grace period (`RetryGracePeriodSeconds`, e.g. 60) keeps most of these races at 200.

## Cognito setup (Terraform later; not built here)

- App client: authorization code grant, scopes `openid email profile`, `USER_PASSWORD_AUTH` enabled (demo users), callback `AUTH_URL/api/auth/callback/cognito`, sign-out URL `AUTH_URL/sign-in`, one Google IdP per customer (named in `AUTH_FEDERATED_DOMAINS`).
- Token lifetimes: access 60 min, refresh 7 days (keep `AUTH_REFRESH_TOKEN_TTL_DAYS` equal to the refresh validity).
- **Refresh token rotation** enabled (`RefreshTokenRotation.Feature = ENABLED`, grace period ≤ 60 s). Refresh uses `GetTokensFromRefreshToken`, which returns a new refresh token and invalidates the old one after the grace period, so a replayed token is rejected. Any rejected refresh ends the session here.
- Groups `ADMIN` and `MANAGER`; the demo users are members of one each. Access tokens include `cognito:groups` natively.
- **Pre-token-generation Lambda** (event V2_0, which can change access tokens; needs the Essentials feature plan). It runs on sign-in and on every refresh: sets `custom:company_id` (for federated users from their email domain, mapped by Terraform from `config/customers`), `name` and `email`. Federated users carry no `cognito:groups`: the api reads their Admin and Manager roles from the customer's directory (`docs/customer-onboarding.md`). For a user without access it throws an error whose message contains `ACCESS_REVOKED`; Cognito then fails the sign-in or refresh, and this service maps it to `access_revoked`.

### Token claims (what the api reads)

| Claim | Value | api setting |
|---|---|---|
| `custom:company_id` | tenant id, e.g. `varanda` | `JWT_COMPANY_CLAIM` |
| `cognito:groups` | `["ADMIN"]` and/or `["MANAGER"]`, demo users only | `JWT_ROLES_CLAIM` (trusted only for companies with the configured directory) |
| `name` | display name | `JWT_NAME_CLAIM` |
| `email` | the user's email | `JWT_EMAIL_CLAIM`; the web BFF also shows it, with `name`, in the account menu |

### When access sync revokes a manager

An access token stays valid until it expires (up to 60 minutes), so revocation has three parts:

1. **api, per request**: deny users whose status is `REVOKED` (it reads the manager status on each request), so access ends immediately even with a valid token.
2. **workers (hook in `ManagerAccessService` when a manager becomes `REVOKED`)**: call Cognito `AdminDisableUser` (refresh and sign-in now fail with "User is disabled.", reported as `access_revoked`) and `AdminUserGlobalSignOut` (revokes every refresh token). Call `AdminEnableUser` when access is restored. Needs IAM `cognito-idp:AdminDisableUser`, `AdminEnableUser`, `AdminUserGlobalSignOut` for the workers' role.
3. **Pre-token Lambda**: denies with `ACCESS_REVOKED` as the backstop.

A revoked refresh token alone (global sign-out without disabling) is reported as `session_expired`, not `access_revoked`, because a token replayed by a second tab looks the same and must not lock anyone out. The user then reaches `/sign-in`, where the Lambda's denial shows "No access to Compass".

## Dev mode

`AUTH_MODE=dev` needs no AWS: only the two demo accounts, password `AUTH_DEV_PASSWORD`. Access and refresh tokens are RS256 JWTs (`iss = AUTH_URL`, lifetimes from `AUTH_ACCESS_TOKEN_TTL_MINUTES` / `AUTH_REFRESH_TOKEN_TTL_DAYS`) signed by a key generated in memory at start-up and published at `/.well-known/jwks.json`. Refresh rotates both tokens; there is no reuse detection or revocation in dev. Point the api at it:

```sh
JWT_ISSUER_URI=http://localhost:3001
JWT_JWK_SET_URI=http://localhost:3001/.well-known/jwks.json   # http://auth:3001/... from inside Compose
```

Restarting the auth service invalidates dev tokens (sign in again).

## Run

Requires Node 26 LTS (`.nvmrc`). Same pinned versions as `frontend/`; Better Auth pinned to the latest stable release.

```sh
npm ci
cp .env.example .env.local   # set AUTH_SECRET (openssl rand -base64 32)
npm run dev                  # http://localhost:3001
```

Cookies ignore ports, so the host-only cookies set on `localhost:3001` reach the web app on `localhost:3000`, and `localhost:3000 → 3001` is same-site. Chrome and Firefox accept `Secure` cookies on `http://localhost`; Safari does not, so use one of those locally.

Scripts: `npm run lint`, `npm run typecheck`, `npm test`, `npm run test:coverage` (thresholds 85% on `src/lib`), `npm run build`. Route tests cover refresh, rotation, revocation and sign-out with a mocked Cognito, and the federated flow end to end through Better Auth.

## Environment

| Variable | Example | Purpose |
|---|---|---|
| `AUTH_MODE` | `dev` / `cognito` | Local signer or Cognito |
| `AUTH_SECRET` | random 32 bytes | Better Auth secret; encrypts the refresh cookie (min. 32 chars) |
| `AUTH_URL` | `https://auth.vox-a.ai` | Public URL of this service; dev token issuer |
| `AUTH_COOKIE_NAME` | `compass_access_token` | Shared access cookie name (same value in the web app) |
| `AUTH_COOKIE_DOMAIN` | `.vox-a.ai` | Access cookie domain; empty = host-only (localhost) |
| `AUTH_ALLOWED_ORIGINS` | `https://compass.vox-a.ai` | Comma-separated origins for `returnTo`, refresh (CORS) and sign-out; the first is the default |
| `AUTH_REFRESH_TOKEN_TTL_DAYS` | `7` | Refresh cookie lifetime (dev: refresh token lifetime) |
| `AUTH_ACCESS_TOKEN_TTL_MINUTES` | `60` | Dev mode: access token lifetime |
| `AUTH_DEV_PASSWORD` | `compass-demo` | Dev mode: demo password (min. 8 chars) |
| `AUTH_COGNITO_ID` / `AUTH_COGNITO_SECRET` | | Cognito app client |
| `AUTH_COGNITO_ISSUER` | `https://cognito-idp.us-east-1.amazonaws.com/<pool id>` | User pool issuer (region and pool id are read from it) |
| `AUTH_COGNITO_DOMAIN` | `https://<prefix>.auth.us-east-1.amazoncognito.com` | Hosted domain (authorize, token, logout) |
| `AUTH_FEDERATED_DOMAINS` | `acme.com=Google-Acme` | Email domain → Cognito IdP name, comma-separated (Terraform builds it from `config/customers`) |

Invalid configuration fails the first request with the names of the bad variables (never their values).

## Security

- Nonce-based CSP per request (`src/proxy.ts`), `frame-ancestors 'none'`, HSTS, `nosniff`, Permissions-Policy, COOP.
- CSRF: Server Actions accept only same-origin POSTs; the OAuth flow uses state + PKCE; `POST /session/refresh` and `/session/signout` check `Origin` against the allowlist; `GET /session/refresh` rejects `Sec-Fetch-Site: cross-site`.
- Inputs validated with Zod; open redirects blocked by the origin allowlist.
- No tokens, emails or passwords in logs (Better Auth logs its message only, never the extra arguments).

Products embedding the sign-out form must allow `AUTH_URL` and the Cognito domain in their own `form-action`.

## Open points

- The web app still has to implement the refresh contract above and a sign-out form.
- Domain → IdP mapping comes from the customer files (`config/customers`) until a customer admin UI exists (P3).
- `AdminDisableUser`/`AdminUserGlobalSignOut` hook in the workers and the pre-token Lambda come with the Terraform phase.
