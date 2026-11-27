/** Silent session refresh against the auth service (contract in auth/README.md, "Silent refresh"). */

export const REFRESH_LEAD_MS = 5 * 60_000;
export const MAX_JITTER_MS = 30_000;
export const RETRY_DELAY_MS = 10_000;

/** When to refresh: 5 minutes before expiry, minus up to 30 s of jitter so tabs don't refresh together. */
export function refreshDelay(expiresAt: number, now: number, random: number): number {
  return Math.max(0, expiresAt * 1000 - REFRESH_LEAD_MS - Math.floor(random * MAX_JITTER_MS) - now);
}

/** Top-level redirect that refreshes the session (or signs in) and comes back to `returnTo`. */
export function fallbackUrl(authUrl: string, returnTo: string): string {
  const url = new URL("/session/refresh", authUrl);
  url.searchParams.set("returnTo", returnTo);
  return url.toString();
}

export type SessionRefreshDeps = {
  authUrl: string;
  fetch: typeof fetch;
  now: () => number;
  random: () => number;
  setTimeout: (run: () => void, ms: number) => unknown;
  clearTimeout: (id: unknown) => void;
  /** Current page URL, for returnTo. */
  href: () => string;
  /** Top-level navigation. */
  assign: (url: string) => void;
  /** The user no longer has access: show the "no access" screen, never redirect. */
  onRevoked: () => void;
};

export type SessionRefresh = {
  /** Refreshes now when the refresh is due (e.g. the tab became visible again). */
  refreshIfDue: () => void;
  /** Call on in-app navigation: completes a refresh the background call could not do. */
  onNavigate: () => void;
  stop: () => void;
};

/**
 * Keeps the access cookie fresh: 200 schedules the next refresh, 401 redirects to the fallback, 403 reports revoked
 * access. A network failure is retried once after 10 s; if that fails too, the fallback runs on the next navigation.
 */
export function startSessionRefresh(expiresAt: number, deps: SessionRefreshDeps): SessionRefresh {
  let dueAt = 0;
  let timer: unknown;
  let fallbackPending = false;
  let stopped = false;

  const fallback = () => deps.assign(fallbackUrl(deps.authUrl, deps.href()));

  const schedule = (expiry: number, delay = refreshDelay(expiry, deps.now(), deps.random())) => {
    dueAt = deps.now() + delay;
    timer = deps.setTimeout(() => void refresh(), delay);
  };

  async function refresh(retried = false) {
    if (stopped) return;
    deps.clearTimeout(timer);
    let response: Response;
    try {
      response = await deps.fetch(new URL("/session/refresh", deps.authUrl).toString(), { method: "POST", credentials: "include" });
    } catch {
      if (retried) fallbackPending = true;
      else timer = deps.setTimeout(() => void refresh(true), RETRY_DELAY_MS);
      return;
    }
    if (stopped) return;
    if (response.status === 200) {
      const { expiresAt: next } = (await response.json()) as { expiresAt: number };
      schedule(next);
    } else if (response.status === 403) {
      stopped = true;
      deps.onRevoked();
    } else {
      stopped = true;
      fallback();
    }
  }

  schedule(expiresAt);

  return {
    refreshIfDue: () => {
      if (!stopped && !fallbackPending && deps.now() >= dueAt) void refresh();
    },
    onNavigate: () => {
      if (!stopped && fallbackPending) {
        stopped = true;
        fallback();
      }
    },
    stop: () => {
      stopped = true;
      deps.clearTimeout(timer);
    },
  };
}
