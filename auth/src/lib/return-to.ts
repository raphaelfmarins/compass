/** Accepts only absolute http(s) URLs on an allowed origin; anything else falls back to the first allowed origin. */
export function resolveReturnTo(value: unknown, allowedOrigins: readonly string[]): string {
  if (typeof value === "string" && value) {
    const url = URL.parse(value);
    if (url && !url.username && !url.password && allowedOrigins.includes(url.origin)) return url.href;
  }
  return new URL(allowedOrigins[0]).href;
}

export function isAllowedOrigin(origin: string | null, allowedOrigins: readonly string[]): boolean {
  return origin !== null && allowedOrigins.includes(origin);
}

/**
 * Top-level GETs from the product apps are same-site (compass.vox-a.ai → auth.compass.vox-a.ai; ports do not
 * count on localhost). Browsers that send no Fetch Metadata are let through: the endpoint only rotates the
 * caller's own tokens and redirects to an allowed origin.
 */
export function isCrossSiteRequest(headers: Headers): boolean {
  return headers.get("sec-fetch-site") === "cross-site";
}

export const SIGN_IN_PATH = "/sign-in";
export const REFRESH_PATH = "/session/refresh";

const withReturnTo = (path: string, returnTo: string) => `${path}?${new URLSearchParams({ returnTo })}`;

export const signInPath = (returnTo: string) => withReturnTo(SIGN_IN_PATH, returnTo);
export const refreshPath = (returnTo: string) => withReturnTo(REFRESH_PATH, returnTo);
/** Better Auth sends the browser here after the Cognito callback (see `src/auth.ts`). */
export const handoffPath = (returnTo: string) => withReturnTo("/api/auth/handoff", returnTo);
