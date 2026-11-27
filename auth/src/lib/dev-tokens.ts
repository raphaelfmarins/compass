import { createHash, timingSafeEqual } from "node:crypto";
import { exportJWK, generateKeyPair, SignJWT, type JWK } from "jose";
import type { AccessToken } from "./access-cookie";
import { DEMO_COMPANY_ID, type DemoUser } from "./demo-users";

const ALGORITHM = "RS256";
const TOKEN_LIFETIME_SECONDS = 3600;

type SigningKey = { privateKey: CryptoKey; publicJwk: JWK };

const globalForKeys = globalThis as typeof globalThis & { compassDevSigningKey?: Promise<SigningKey> };

async function createSigningKey(): Promise<SigningKey> {
  const { privateKey, publicKey } = await generateKeyPair(ALGORITHM, { extractable: true });
  const jwk = await exportJWK(publicKey);
  return { privateKey, publicJwk: { ...jwk, kid: crypto.randomUUID(), alg: ALGORITHM, use: "sig" } };
}

/** One key per process, generated in memory: dev tokens die with the process and no key material is configured. */
function signingKey(): Promise<SigningKey> {
  globalForKeys.compassDevSigningKey ??= createSigningKey();
  return globalForKeys.compassDevSigningKey;
}

/** Same claims a Cognito access token carries after the pre-token-generation Lambda (see README). */
export async function signDevAccessToken(user: DemoUser, issuer: string, now = Math.floor(Date.now() / 1000)): Promise<AccessToken> {
  const { privateKey, publicJwk } = await signingKey();
  const expiresAt = now + TOKEN_LIFETIME_SECONDS;
  const value = await new SignJWT({
    token_use: "access",
    "cognito:groups": user.roles,
    "custom:company_id": DEMO_COMPANY_ID,
    name: user.name,
  })
    .setProtectedHeader({ alg: ALGORITHM, kid: publicJwk.kid })
    .setIssuer(issuer)
    .setSubject(`dev-${user.email.split("@")[0]}`)
    .setIssuedAt(now)
    .setExpirationTime(expiresAt)
    .setJti(crypto.randomUUID())
    .sign(privateKey);
  return { value, expiresAt };
}

export async function devJwks(): Promise<{ keys: JWK[] }> {
  return { keys: [(await signingKey()).publicJwk] };
}

/** Constant-time comparison of the shared dev password. */
export function matchesDevPassword(candidate: string, expected: string): boolean {
  const digest = (value: string) => createHash("sha256").update(value).digest();
  return timingSafeEqual(digest(candidate), digest(expected));
}
