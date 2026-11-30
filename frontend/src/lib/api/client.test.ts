import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const token = vi.hoisted(() => ({ value: "" }));

vi.mock("next/cache", () => ({ cacheLife: vi.fn(), cacheTag: vi.fn() }));
vi.mock("next/navigation", () => ({
  redirect: vi.fn((path: string) => {
    throw new Error(`REDIRECT ${path}`);
  }),
}));
vi.mock("@/lib/auth", () => ({
  getAccessToken: vi.fn(async () => token.value),
  redirectToSignIn: vi.fn(() => {
    throw new Error("REDIRECT sign-in");
  }),
  requiredEnv: vi.fn(() => "http://api.test"),
}));

import { cacheLife } from "next/cache";
import { BFF_CACHE_LIFE } from "@/lib/cache-life";
import { ApiError, apiCachedJson, apiManagerCachedJson } from "./client";

const jwt = (groups: string[]) =>
  `x.${Buffer.from(JSON.stringify({ sub: "u1", "custom:company_id": "c1", "cognito:groups": groups })).toString("base64url")}.y`;

const respond = (status: number, body: unknown) =>
  vi.stubGlobal("fetch", vi.fn(async () => new Response(JSON.stringify(body), { status })));

describe("apiManagerCachedJson", () => {
  beforeEach(() => vi.unstubAllGlobals());
  afterEach(() => vi.clearAllMocks());

  it("sends an admin who is not a manager to the Admin app without calling the API", async () => {
    token.value = jwt(["ADMIN"]);
    respond(200, {});

    await expect(apiManagerCachedJson("/me")).rejects.toThrow("REDIRECT /admin/policy");
    expect(fetch).not.toHaveBeenCalled();
  });

  it("returns the manager's data", async () => {
    token.value = jwt(["MANAGER"]);
    respond(200, { onboarded: true });

    await expect(apiManagerCachedJson("/me")).resolves.toEqual({ onboarded: true });
  });

  it("keeps API errors as ApiError with their status", async () => {
    token.value = jwt(["MANAGER"]);
    respond(403, { title: "Forbidden", detail: "Not a manager of this company" });

    const error = await apiManagerCachedJson("/me").catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).status).toBe(403);
  });

  it("sends an admin who is also a manager to the Admin app when the API refuses them as a manager", async () => {
    token.value = jwt(["ADMIN", "MANAGER"]);
    respond(403, { title: "Forbidden" });

    await expect(apiManagerCachedJson("/me")).rejects.toThrow("REDIRECT /admin/policy");
  });
});

describe("apiCachedJson", () => {
  beforeEach(() => vi.unstubAllGlobals());
  afterEach(() => vi.clearAllMocks());

  it("keeps a list for seconds only while an item says work on it is pending", async () => {
    token.value = jwt(["ADMIN"]);
    respond(200, [{ id: "r1" }, { id: "r2", translationPending: true }]);

    await apiCachedJson("/rules", "policy", undefined, "translationPending");

    expect(cacheLife).toHaveBeenCalledWith("seconds");
  });

  it("keeps a settled list for the default lifetime", async () => {
    token.value = jwt(["ADMIN"]);
    respond(200, [{ id: "r1" }]);

    await apiCachedJson("/rules", "policy", undefined, "translationPending");

    expect(cacheLife).toHaveBeenCalledWith(BFF_CACHE_LIFE);
  });
});
