import type { PolicyOverview } from "./api/types";

export type CacheLife = { stale: number; revalidate: number; expire: number };

/**
 * Lifetime of cached BFF reads, in seconds. Mutations expire them by tag at once; the timers only bound changes made
 * outside this app. stale >= 5 min lets prefetched App Shells carry the data.
 */
export const BFF_CACHE_LIFE: CacheLife = { stale: 300, revalidate: 30, expire: 3600 };

/** Earliest scheduled country activation: a version goes live then without any event, so caches must not outlive it. */
export function nextActivation(overview: PolicyOverview): string | undefined {
  return overview.versions
    .flatMap((version) => version.countries)
    .filter((country) => country.state === "SCHEDULED" && country.activatesAt)
    .map((country) => country.activatesAt!)
    .sort((a, b) => Date.parse(a) - Date.parse(b))[0];
}

/** The default lifetime, shortened so nothing cached outlives `until` (at least one second). */
export function cacheLifeUntil(until: string | undefined, now: number): CacheLife {
  if (!until) return BFF_CACHE_LIFE;
  const seconds = Math.max(1, Math.ceil((Date.parse(until) - now) / 1000));
  return {
    stale: Math.min(BFF_CACHE_LIFE.stale, seconds),
    revalidate: Math.min(BFF_CACHE_LIFE.revalidate, seconds),
    expire: Math.min(BFF_CACHE_LIFE.expire, seconds),
  };
}
