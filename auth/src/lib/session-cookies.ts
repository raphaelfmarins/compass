import { hkdfSync } from "node:crypto";
import { compactDecrypt, CompactEncrypt } from "jose";
import type { Config } from "./config";

export type TokenSet = {
  accessToken: string;
  /** Access token expiry in epoch seconds. */
  expiresAt: number;
  refreshToken?: string;
};

export type Cookie = {
  name: string;
  value: string;
  options: {
    httpOnly: true;
    secure: true;
    sameSite: "lax";
    path: string;
    domain?: string;
    maxAge: number;
  };
};

/** The refresh cookie is only sent to the session endpoints on the auth host. */
export const SESSION_PATH = "/session";
export const REFRESH_COOKIE_NAME = "compass_refresh_token";

type Settings = Pick<Config, "secret" | "cookieName" | "cookieDomain" | "refreshTokenTtlSeconds">;

const nowSeconds = () => Math.floor(Date.now() / 1000);

const encryptionKey = (secret: string) =>
  new Uint8Array(hkdfSync("sha256", secret, "compass-auth", "refresh-token-cookie", 32));

export async function encryptRefreshToken(refreshToken: string, secret: string): Promise<string> {
  return new CompactEncrypt(new TextEncoder().encode(refreshToken))
    .setProtectedHeader({ alg: "dir", enc: "A256GCM" })
    .encrypt(encryptionKey(secret));
}

/** Null for anything that was not encrypted with this secret (tampered, rotated secret, garbage). */
export async function decryptRefreshToken(value: string | undefined, secret: string): Promise<string | null> {
  if (!value) return null;
  try {
    const { plaintext } = await compactDecrypt(value, encryptionKey(secret), { keyManagementAlgorithms: ["dir"] });
    return new TextDecoder().decode(plaintext);
  } catch {
    return null;
  }
}

/** Shared with the product apps (Domain from config); lives exactly as long as the access token. */
function accessCookie(settings: Settings, value: string, maxAge: number): Cookie {
  return {
    name: settings.cookieName,
    value,
    options: {
      httpOnly: true,
      secure: true,
      sameSite: "lax",
      path: "/",
      ...(settings.cookieDomain ? { domain: settings.cookieDomain } : {}),
      maxAge,
    },
  };
}

/** Host-only (no Domain): product apps never receive it. */
function refreshCookie(value: string, maxAge: number): Cookie {
  return {
    name: REFRESH_COOKIE_NAME,
    value,
    options: { httpOnly: true, secure: true, sameSite: "lax", path: SESSION_PATH, maxAge },
  };
}

export async function sessionCookies(settings: Settings, tokens: TokenSet, now = nowSeconds()): Promise<Cookie[]> {
  const cookies = [accessCookie(settings, tokens.accessToken, Math.max(tokens.expiresAt - now, 0))];
  if (tokens.refreshToken) {
    const encrypted = await encryptRefreshToken(tokens.refreshToken, settings.secret);
    cookies.push(refreshCookie(encrypted, settings.refreshTokenTtlSeconds));
  }
  return cookies;
}

export function clearedSessionCookies(settings: Settings): Cookie[] {
  return [accessCookie(settings, "", 0), refreshCookie("", 0)];
}

/** Better Auth's own transient cookies (OAuth state, stateless session and account data). */
export function isBetterAuthCookie(name: string): boolean {
  return /^(__Secure-)?better-auth\./.test(name);
}
