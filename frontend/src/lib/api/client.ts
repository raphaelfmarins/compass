import "server-only";
import { cacheLife, cacheTag } from "next/cache";
import { getAccessToken, redirectToSignIn, requiredEnv } from "@/lib/auth";
import { cacheLifeUntil } from "@/lib/cache-life";
import { redirect } from "next/navigation";
import { ADMIN_HOME, companyOf, rolesOf, subjectOf } from "@/lib/token";
import type { Problem } from "./types";

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem?: Problem,
  ) {
    super(problem?.detail ?? problem?.title ?? `API responded ${status}`);
  }
}

/** Cached reads are grouped per company and area; a mutation invalidates its area for the whole company. */
export type CacheArea = "policy" | "settings" | "insights";

export const areaTag = (company: string, area: CacheArea) => `company:${company}:${area}`;

/** Tag of an area for the signed-in user's company. */
export async function companyTag(area: CacheArea): Promise<string> {
  return areaTag(companyOf(await getAccessToken()), area);
}

/** A manager's own data (profile, situations) is private: grouped per user, not per company. */
export const userTag = (company: string, user: string) => `company:${company}:user:${user}:manager`;

/** Tag of the signed-in manager's data. */
export async function managerTag(): Promise<string> {
  const token = await getAccessToken();
  return userTag(companyOf(token), subjectOf(token));
}

/**
 * Cached GET of the signed-in manager's own data, keyed by their token and tagged per user. A user who is not a
 * manager (403) but an admin goes to the Admin app instead.
 */
export async function apiManagerCachedJson<T>(path: string): Promise<T> {
  const token = await getAccessToken();
  const roles = rolesOf(token);
  if (roles.includes("ADMIN") && !roles.includes("MANAGER")) redirect(ADMIN_HOME);
  try {
    return await signInOnUnauthorized(() => cachedJson<T>(token, path, userTag(companyOf(token), subjectOf(token))));
  } catch (error) {
    if (error instanceof ApiError && error.status === 403 && rolesOf(token).includes("ADMIN")) redirect(ADMIN_HOME);
    throw error;
  }
}

/** Calls the Compass API with the user's bearer token, uncached. Paths start after API_BASE_URL, e.g. "/admin/policy". */
export async function apiFetch(path: string, init: RequestInit = {}): Promise<Response> {
  return signInOnUnauthorized(async () => send(await getAccessToken(), path, init));
}

export async function apiJson<T>(path: string, init?: RequestInit): Promise<T> {
  return (await apiFetch(path, init)).json() as Promise<T>;
}

/**
 * Runs a cached read with the user's token and the company tag of an area. Cache entries are keyed by the token (a user
 * only ever reads what the API returned for their own token) and tagged for invalidation after mutations.
 * The token never leaves the server.
 */
export async function withCompanyCache<T>(area: CacheArea, read: (token: string, tag: string) => Promise<T>): Promise<T> {
  const token = await getAccessToken();
  return signInOnUnauthorized(() => read(token, areaTag(companyOf(token), area)));
}

/**
 * Cached GET; `until` (ISO date) caps the lifetime so the entry does not outlive it. A list with an item whose
 * `pendingFlag` is set (the API is still working on it) is kept for seconds only, so a later load shows the result.
 */
export async function apiCachedJson<T>(path: string, area: CacheArea, until?: string, pendingFlag?: string): Promise<T> {
  return withCompanyCache(area, (token, tag) => cachedJson<T>(token, path, tag, until, pendingFlag));
}

async function cachedJson<T>(token: string, path: string, tag: string, until?: string, pendingFlag?: string): Promise<T> {
  const result = await cachedResult<T>(token, path, tag, until, pendingFlag);
  if ("error" in result) throw new ApiError(result.error.status, result.error.problem);
  return result.value;
}

type CachedResult<T> = { value: T } | { error: { status: number; problem?: Problem } };

/**
 * Errors thrown inside a cached function lose their class when they cross the cache boundary, so API errors come back
 * as data and are rethrown as ApiError outside it. Error results are never stored: the cache lifetime is zero for them.
 */
async function cachedResult<T>(token: string, path: string, tag: string, until?: string, pendingFlag?: string): Promise<CachedResult<T>> {
  "use cache";
  cacheTag(tag);
  try {
    const value = (await (await send(token, path)).json()) as T;
    if (isPending(value, pendingFlag)) cacheLife("seconds");
    else cacheLife(cacheLifeUntil(until, Date.now()));
    return { value };
  } catch (error) {
    cacheLife("seconds");
    if (error instanceof ApiError) return { error: { status: error.status, problem: error.problem } };
    throw error;
  }
}

function isPending(value: unknown, pendingFlag?: string): boolean {
  return !!pendingFlag && Array.isArray(value) && value.some((item) => (item as Record<string, unknown>)?.[pendingFlag] === true);
}

/** Request with an explicit token, for use inside cached functions. */
export async function send(token: string, path: string, init: RequestInit = {}): Promise<Response> {
  const headers = new Headers(init.headers);
  headers.set("Authorization", `Bearer ${token}`);
  if (typeof init.body === "string") headers.set("Content-Type", "application/json");

  const response = await fetch(`${requiredEnv("API_BASE_URL")}${path}`, { ...init, headers, cache: "no-store" });
  if (!response.ok && response.status !== 302) throw new ApiError(response.status, await readProblem(response));
  return response;
}

async function signInOnUnauthorized<T>(run: () => Promise<T>): Promise<T> {
  try {
    return await run();
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return redirectToSignIn();
    throw error;
  }
}

async function readProblem(response: Response): Promise<Problem | undefined> {
  try {
    return (await response.json()) as Problem;
  } catch {
    return undefined;
  }
}
