import "server-only";
import { getAccessToken, redirectToSignIn, requiredEnv } from "@/lib/auth";
import { redirect } from "next/navigation";
import { ADMIN_HOME, rolesOf } from "@/lib/token";
import type { Problem } from "./types";

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem?: Problem,
  ) {
    super(problem?.code ?? `API responded ${status}`);
  }
}

/** GET of the signed-in manager's own data. A user who is not a manager (403) but an admin goes to the Admin app instead. */
export async function apiManagerJson<T>(path: string): Promise<T> {
  const token = await getAccessToken();
  const roles = rolesOf(token);
  if (roles.includes("ADMIN") && !roles.includes("MANAGER")) redirect(ADMIN_HOME);
  try {
    return await signInOnUnauthorized(async () => (await send(token, path)).json() as Promise<T>);
  } catch (error) {
    if (error instanceof ApiError && error.status === 403 && roles.includes("ADMIN")) redirect(ADMIN_HOME);
    throw error;
  }
}

/**
 * Calls the Compass API with the user's bearer token. Paths start after API_BASE_URL, e.g. "/admin/policy".
 * The BFF is stateless: nothing is cached on the server, so any web task serves any request.
 */
export async function apiFetch(path: string, init: RequestInit = {}): Promise<Response> {
  return signInOnUnauthorized(async () => send(await getAccessToken(), path, init));
}

export async function apiJson<T>(path: string, init?: RequestInit): Promise<T> {
  return (await apiFetch(path, init)).json() as Promise<T>;
}

/** Request with an explicit token. The token never leaves the server. */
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
