export type AccessToken = {
  value: string;
  /** Expiry in epoch seconds. */
  expiresAt: number;
};

export type CookieOptions = {
  httpOnly: true;
  secure: true;
  sameSite: "lax";
  path: "/";
  domain?: string;
  maxAge: number;
};

type CookieSettings = { cookieName: string; cookieDomain?: string };

/** Tokens this close to expiry are treated as expired, so apps never receive one that dies mid-request. */
const EXPIRY_SKEW_SECONDS = 60;

const nowSeconds = () => Math.floor(Date.now() / 1000);

export function isUsable(token: Partial<AccessToken> | undefined, now = nowSeconds()): token is AccessToken {
  return !!token?.value && typeof token.expiresAt === "number" && token.expiresAt - EXPIRY_SKEW_SECONDS > now;
}

function options(settings: CookieSettings, maxAge: number): CookieOptions {
  return {
    httpOnly: true,
    secure: true,
    sameSite: "lax",
    path: "/",
    ...(settings.cookieDomain ? { domain: settings.cookieDomain } : {}),
    maxAge,
  };
}

/** The shared cookie read by product apps (e.g. the web BFF); it lives exactly as long as the token. */
export function accessTokenCookie(settings: CookieSettings, token: AccessToken, now = nowSeconds()) {
  return { name: settings.cookieName, value: token.value, options: options(settings, Math.max(token.expiresAt - now, 0)) };
}

export function clearedAccessTokenCookie(settings: CookieSettings) {
  return { name: settings.cookieName, value: "", options: options(settings, 0) };
}

/** Auth.js keeps its own session in `authjs.*` cookies (prefixed with `__Secure-` on https, chunked when large). */
export function isAuthJsCookie(name: string): boolean {
  return /^(__Secure-|__Host-)?authjs\./.test(name);
}
