# Compass auth (auth.compass.vox-a.ai)

Central sign-in for Compass and future products. Next.js App Router + Auth.js; Amazon Cognito is the identity provider (Google Workspace federated per customer, plus Cognito-native demo users). Products never handle credentials: they read one HTTP-only cookie and send the user here when it is missing.

## Flow

1. A product sends the user to `AUTH_URL/?returnTo=<url>`. `returnTo` must be on an origin in `AUTH_ALLOWED_ORIGINS`; anything else falls back to the first allowed origin.
2. Email first:
   - domain listed in `AUTH_FEDERATED_DOMAINS` → Cognito authorize with `identity_provider=<customer's Google IdP>` (Auth.js handles state, PKCE and nonce);
   - demo account (`admin@varanda.example`, `manager@varanda.example`) → password step (Cognito `InitiateAuth`, or the dev password in dev mode);
   - anything else → "Company not found".
3. `/continue` copies the access token from the Auth.js session into the shared cookie and redirects (303) to `returnTo`.
4. Sign-out: products POST a form to `AUTH_URL/signout` (field `returnTo`). The request's `Origin` must be allowed. Clears both cookies, then ends the Cognito session (`/logout`), which lands back on the sign-in page.

A user with a live session who is sent here again goes straight through `/continue` (single sign-on across products).

## The cookie

`AUTH_COOKIE_NAME` holds the **Cognito access token itself** (a JWT): `HttpOnly; Secure; SameSite=Lax; Path=/`, `Domain=AUTH_COOKIE_DOMAIN`, `Max-Age` = the token's remaining lifetime.

Why the token and not a session reference: the web BFF forwards the cookie as the bearer token to the api, which validates it statelessly against the issuer's JWKS. A reference would need a session store and a lookup on every request for no extra protection here: page scripts can't read the cookie (HttpOnly), it only travels over TLS (Secure), cross-site subrequests don't carry it (Lax), and it expires with the token. Cognito access tokens are about 1–1.5 KB, well under the cookie limit.

Auth.js keeps its own encrypted session (`authjs.*` cookies, host-only on the auth domain) holding just the token and its expiry; no profile or email. Its `/api/auth/session` endpoint is disabled so scripts can't read the token.

## Token claims (what the api reads)

| Claim | Value | api setting |
|---|---|---|
| `custom:company_id` | tenant id, e.g. `varanda` | `JWT_COMPANY_CLAIM` |
| `cognito:groups` | `["ADMIN"]` and/or `["MANAGER"]` | `JWT_ROLES_CLAIM` |
| `name` | display name | `JWT_NAME_CLAIM` |

How Cognito provides them (built later with Terraform, not here):

- Cognito groups `ADMIN` and `MANAGER`; the demo users are members of one each. Access tokens include `cognito:groups` natively.
- A **pre-token-generation Lambda (event V2_0, which can change access tokens; requires the Essentials feature plan)**: for every sign-in it sets `custom:company_id` and `name` in the access token, and for federated users overrides `cognito:groups` from the customer's Admin and Manager Google groups (looked up through the api's tenant mapping and the Directory API). A user who belongs to no enabled group is denied.
- App client: authorization code grant, `openid email profile` scopes, `USER_PASSWORD_AUTH` enabled (demo users), callback `AUTH_URL/api/auth/callback/cognito`, sign-out URL `AUTH_URL/`, one Google IdP per customer (named in `AUTH_FEDERATED_DOMAINS`).

## Dev mode

`AUTH_MODE=dev` needs no AWS: only the two demo accounts, password `AUTH_DEV_PASSWORD`. Tokens are RS256 JWTs with the claims above, `iss = AUTH_URL`, 1 h lifetime, signed by a key generated in memory at start-up and published at `/.well-known/jwks.json`. Point the api at it:

```sh
JWT_ISSUER_URI=http://localhost:3001
JWT_JWK_SET_URI=http://localhost:3001/.well-known/jwks.json   # http://auth:3001/... from inside Compose
```

Restarting the auth service invalidates issued dev tokens (sign in again).

## Run

Requires Node 26 LTS (`.nvmrc`). Same pinned versions as `frontend/`.

```sh
npm ci
cp .env.example .env.local   # set AUTH_SECRET (openssl rand -base64 32)
npm run dev                  # http://localhost:3001
```

Cookies ignore ports, so the host-only cookie set on `localhost:3001` reaches the web app on `localhost:3000`. Chrome and Firefox accept `Secure` cookies on `http://localhost`; Safari does not, so use one of those locally.

Scripts: `npm run lint`, `npm run typecheck`, `npm test`, `npm run test:coverage` (thresholds 85% on `src/lib`), `npm run build`.

## Environment

| Variable | Example | Purpose |
|---|---|---|
| `AUTH_MODE` | `dev` / `cognito` | Local signer or Cognito |
| `AUTH_SECRET` | random 32 bytes | Encrypts the Auth.js session (Auth.js) |
| `AUTH_URL` | `https://auth.compass.vox-a.ai` | Public URL of this service; dev token issuer |
| `AUTH_COOKIE_NAME` | `compass_access_token` | Shared cookie name (same value in the web app) |
| `AUTH_COOKIE_DOMAIN` | `.compass.vox-a.ai` | Cookie domain; empty = host-only (localhost) |
| `AUTH_ALLOWED_ORIGINS` | `https://compass.vox-a.ai` | Comma-separated origins for `returnTo` and sign-out; the first is the default |
| `AUTH_DEV_PASSWORD` | `compass-demo` | Dev mode: demo password (min. 8 chars) |
| `AUTH_COGNITO_ID` / `AUTH_COGNITO_SECRET` | | Cognito app client |
| `AUTH_COGNITO_ISSUER` | `https://cognito-idp.us-east-1.amazonaws.com/<pool id>` | User pool issuer |
| `AUTH_COGNITO_DOMAIN` | `https://<prefix>.auth.us-east-1.amazoncognito.com` | Hosted domain (authorize, logout) |
| `AUTH_FEDERATED_DOMAINS` | `acme.com=Google-Acme` | Email domain → Cognito IdP name, comma-separated |

Invalid configuration fails the first request with the names of the bad variables (never their values).

## Security

- Nonce-based CSP per request (`src/proxy.ts`), `frame-ancestors 'none'`, HSTS, `nosniff`, Permissions-Policy, COOP.
- CSRF: Server Actions accept only same-origin POSTs; the OAuth flow uses state + PKCE; `/signout` checks `Origin` against the allowlist.
- Inputs validated with Zod; open redirects blocked by the origin allowlist.
- Logs carry Auth.js error names only: no tokens, emails or passwords.

Products embedding a sign-out form must allow `AUTH_URL` (and the Cognito domain, which it redirects to) in their own `form-action`.

## Open points

- No token refresh: sessions last one access-token lifetime (1 h), then the user signs in again.
- The web app redirects to `AUTH_URL` without `returnTo`, so users land on the default origin.
- Domain → IdP mapping is configuration; it moves to the tenant mapping in the database with self-service onboarding.
