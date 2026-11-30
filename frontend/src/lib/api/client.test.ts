import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => ({
  redirect: vi.fn((path: string) => {
    throw new Error(`REDIRECT ${path}`);
  }),
}));
vi.mock("@/lib/auth", () => ({
  getAccessToken: vi.fn(async () => "token"),
  redirectToSignIn: vi.fn(() => {
    throw new Error("REDIRECT sign-in");
  }),
  requiredEnv: vi.fn(() => "http://api.test"),
}));

import { ApiError, apiManagerJson, getRoles } from "./client";

/** The API answers /me/roles with `roles` and every other path with `status` and `body`. */
const respond = (roles: string[], status: number, body: unknown) =>
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string) =>
      url.endsWith("/me/roles")
        ? new Response(JSON.stringify({ roles }), { status: 200 })
        : new Response(JSON.stringify(body), { status }),
    ),
  );

const calledPaths = () => vi.mocked(fetch).mock.calls.map(([url]) => String(url).replace("http://api.test", ""));

describe("getRoles", () => {
  beforeEach(() => vi.unstubAllGlobals());

  it("reads the roles from the API with the user's token", async () => {
    respond(["ADMIN", "MANAGER"], 200, {});

    await expect(getRoles()).resolves.toEqual(["ADMIN", "MANAGER"]);
    const [, init] = vi.mocked(fetch).mock.calls[0];
    expect(new Headers(init?.headers).get("Authorization")).toBe("Bearer token");
  });

  it("sends the user to sign in when the API answers 401", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => new Response("{}", { status: 401 })));

    await expect(getRoles()).rejects.toThrow("REDIRECT sign-in");
  });
});

describe("apiManagerJson", () => {
  beforeEach(() => vi.unstubAllGlobals());
  afterEach(() => vi.clearAllMocks());

  it("sends an admin who is not a manager to the Admin app without asking for the manager's data", async () => {
    respond(["ADMIN"], 200, {});

    await expect(apiManagerJson("/me")).rejects.toThrow("REDIRECT /admin/policy");
    expect(calledPaths()).toEqual(["/me/roles"]);
  });

  it("returns the manager's data", async () => {
    respond(["MANAGER"], 200, { onboarded: true });

    await expect(apiManagerJson("/me")).resolves.toEqual({ onboarded: true });
    expect(calledPaths()).toEqual(["/me/roles", "/me"]);
  });

  it("returns the data of a user with both roles", async () => {
    respond(["ADMIN", "MANAGER"], 200, { onboarded: false });

    await expect(apiManagerJson("/me")).resolves.toEqual({ onboarded: false });
  });

  it("keeps API errors as ApiError with their status", async () => {
    respond(["MANAGER"], 403, { title: "Forbidden", detail: "Not a manager of this company" });

    const error = await apiManagerJson("/me").catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect((error as ApiError).status).toBe(403);
  });

  it("sends an admin who is also a manager to the Admin app when the API refuses them as a manager", async () => {
    respond(["ADMIN", "MANAGER"], 403, { title: "Forbidden" });

    await expect(apiManagerJson("/me")).rejects.toThrow("REDIRECT /admin/policy");
  });

  it("sends the user to sign in when the API answers 401", async () => {
    respond(["MANAGER"], 401, {});

    await expect(apiManagerJson("/me")).rejects.toThrow("REDIRECT sign-in");
  });
});
