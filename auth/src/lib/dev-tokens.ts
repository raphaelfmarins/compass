import { createHash, timingSafeEqual } from "node:crypto";
import { exportJWK, generateKeyPair, jwtVerify, SignJWT, type JWK } from "jose";
import { DEMO_COMPANY_ID, DEMO_USERS, type DemoUser } from "./demo-users";
import type { TokenSet } from "./session-cookies";

const ALGORITHM = "RS256";

export type DevTokenSettings = {
  issuer: string;
  accessTokenTtlSeconds: number;
  refreshTokenTtlSeconds: number;
};

type SigningKey = { privateKey: CryptoKey; publicKey: CryptoKey; publicJwk: JWK };

const globalForKeys = globalThis as typeof globalThis & { compassDevSigningKey?: Promise<SigningKey> };

async function createSigningKey(): Promise<SigningKey> {
  const { privateKey, publicKey } = await generateKeyPair(ALGORITHM, { extractable: true });
  const jwk = await exportJWK(publicKey);
  return { privateKey, publicKey, publicJwk: { ...jwk, kid: crypto.randomUUID(), alg: ALGORITHM, use: "sig" } };
}

/** One key per process, generated in memory: dev tokens die with the process and no key material is configured. */
function signingKey(): Promise<SigningKey> {
  globalForKeys.compassDevSigningKey ??= createSigningKey();
  return globalForKeys.compassDevSigningKey;
}

const subjectOf = (user: DemoUser) => `dev-${user.email.split("@")[0]}`;

async function sign(claims: Record<string, unknown>, user: DemoUser, issuer: string, now: number, ttl: number) {
  const { privateKey, publicJwk } = await signingKey();
  return new SignJWT(claims)
    .setProtectedHeader({ alg: ALGORITHM, kid: publicJwk.kid })
    .setIssuer(issuer)
    .setSubject(subjectOf(user))
    .setIssuedAt(now)
    .setExpirationTime(now + ttl)
    .setJti(crypto.randomUUID())
    .sign(privateKey);
}

/** Access token with the claims a Cognito access token carries after the pre-token-generation Lambda (see README). */
export async function signDevTokens(
  user: DemoUser,
  settings: DevTokenSettings,
  now = Math.floor(Date.now() / 1000),
): Promise<TokenSet> {
  const accessToken = await sign(
    {
      token_use: "access",
      "cognito:groups": user.roles,
      "custom:company_id": DEMO_COMPANY_ID,
      name: user.name,
      email: user.email,
    },
    user,
    settings.issuer,
    now,
    settings.accessTokenTtlSeconds,
  );
  const refreshToken = await sign({ token_use: "refresh" }, user, settings.issuer, now, settings.refreshTokenTtlSeconds);
  return { accessToken, expiresAt: now + settings.accessTokenTtlSeconds, refreshToken };
}

/** Rotates a dev refresh token. Unlike Cognito there is no reuse detection: dev tokens only need to expire. */
export async function refreshDevTokens(refreshToken: string, settings: DevTokenSettings): Promise<TokenSet | null> {
  try {
    const { payload } = await jwtVerify(refreshToken, (await signingKey()).publicKey, {
      issuer: settings.issuer,
      algorithms: [ALGORITHM],
    });
    const user = DEMO_USERS.find((candidate) => subjectOf(candidate) === payload.sub);
    return payload.token_use === "refresh" && user ? signDevTokens(user, settings) : null;
  } catch {
    return null;
  }
}

export async function devJwks(): Promise<{ keys: JWK[] }> {
  return { keys: [(await signingKey()).publicJwk] };
}

/** Constant-time comparison of the shared dev password. */
export function matchesDevPassword(candidate: string, expected: string): boolean {
  const digest = (value: string) => createHash("sha256").update(value).digest();
  return timingSafeEqual(digest(candidate), digest(expected));
}
