import "server-only";
import { getAccessToken, redirectToSignIn, requiredEnv } from "@/lib/auth";
import type { Problem } from "./types";

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly problem?: Problem,
  ) {
    super(problem?.detail ?? problem?.title ?? `API responded ${status}`);
  }
}

/** Calls the Compass API with the user's bearer token. Paths start after API_BASE_URL, e.g. "/admin/policy". */
export async function apiFetch(path: string, init: RequestInit = {}): Promise<Response> {
  const token = await getAccessToken();
  const headers = new Headers(init.headers);
  headers.set("Authorization", `Bearer ${token}`);
  if (typeof init.body === "string") headers.set("Content-Type", "application/json");

  const response = await fetch(`${requiredEnv("API_BASE_URL")}${path}`, { ...init, headers, cache: "no-store" });
  if (response.status === 401) redirectToSignIn();
  if (!response.ok && response.status !== 302) throw new ApiError(response.status, await readProblem(response));
  return response;
}

export async function apiJson<T>(path: string, init?: RequestInit): Promise<T> {
  return (await apiFetch(path, init)).json() as Promise<T>;
}

async function readProblem(response: Response): Promise<Problem | undefined> {
  try {
    return (await response.json()) as Problem;
  } catch {
    return undefined;
  }
}
