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

/** Where Auth.js sends the browser after a successful sign-in. */
export function continuePath(returnTo: string): string {
  return `/continue?${new URLSearchParams({ returnTo })}`;
}

export function signInPath(returnTo: string): string {
  return `/?${new URLSearchParams({ returnTo })}`;
}
