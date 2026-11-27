import { NextRequest } from "next/server";
import type { Config } from "@/lib/config";
import { encryptRefreshToken } from "@/lib/session-cookies";
import { cognitoConfig } from "@/test/configs";
import { GET, POST } from "./refresh/route";
import { POST as signOut } from "./signout/route";

let config: Config = cognitoConfig;
vi.mock("@/lib/config", () => ({ getConfig: () => config }));

const AUTH = "http://localhost:3001";
const WEB = "http://localhost:3000";

const cognitoReply = (status: number, body: unknown) =>
  vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(JSON.stringify(body), { status }));

async function request(path: string, init: { method?: string; headers?: Record<string, string>; refreshToken?: string; body?: BodyInit } = {}) {
  const headers = new Headers(init.headers);
  if (init.refreshToken) headers.set("cookie", `compass_refresh_token=${await encryptRefreshToken(init.refreshToken, config.secret)}`);
  return new NextRequest(`${AUTH}${path}`, { method: init.method ?? "GET", headers, body: init.body });
}

const setCookies = (response: Response) => response.headers.getSetCookie();
const sentBody = (spy: ReturnType<typeof cognitoReply>) =>
  JSON.parse((spy.mock.calls[0] as unknown as [string, RequestInit])[1].body as string);

beforeEach(() => {
  config = cognitoConfig;
});
afterEach(() => vi.restoreAllMocks());

describe("POST /session/refresh (background)", () => {
  it("rotates the tokens, sets both cookies and answers the allowed origin", async () => {
    const spy = cognitoReply(200, { AuthenticationResult: { AccessToken: "jwt-2", ExpiresIn: 3600, RefreshToken: "rt-2" } });

    const response = await POST(await request("/session/refresh", { method: "POST", headers: { origin: WEB }, refreshToken: "rt-1" }));

    expect(response.status).toBe(200);
    expect(sentBody(spy).RefreshToken).toBe("rt-1");
    expect((await response.json()).expiresAt).toBeGreaterThan(Date.now() / 1000);
    expect(response.headers.get("access-control-allow-origin")).toBe(WEB);
    expect(response.headers.get("access-control-allow-credentials")).toBe("true");
    const [access, refresh] = setCookies(response);
    expect(access).toMatch(/^compass_access_token=jwt-2; Path=\/; .*Domain=\.compass\.vox-a\.ai/);
    expect(access).toMatch(/Max-Age=3600; .*Secure; HttpOnly; SameSite=lax/);
    expect(refresh).toMatch(/^compass_refresh_token=[^;]+; Path=\/session; .*Max-Age=604800; .*Secure; HttpOnly; SameSite=lax/);
    expect(refresh).not.toContain("Domain");
    expect(refresh).not.toContain("rt-2");
  });

  it("answers 401 session_expired and keeps the cookies (another tab may have rotated them)", async () => {
    cognitoReply(400, { __type: "NotAuthorizedException", message: "Invalid Refresh Token" });
    const response = await POST(await request("/session/refresh", { method: "POST", headers: { origin: WEB }, refreshToken: "rt-old" }));
    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({ error: "session_expired" });
    expect(setCookies(response)).toEqual([]);
  });

  it("answers 401 without a refresh cookie, without calling Cognito", async () => {
    const spy = vi.spyOn(globalThis, "fetch");
    const response = await POST(await request("/session/refresh", { method: "POST", headers: { origin: WEB } }));
    expect(response.status).toBe(401);
    expect(spy).not.toHaveBeenCalled();
  });

  it("answers 403 access_revoked when the user lost access", async () => {
    cognitoReply(400, { __type: "UserLambdaValidationException", message: "PreTokenGeneration failed with error ACCESS_REVOKED." });
    const response = await POST(await request("/session/refresh", { method: "POST", headers: { origin: WEB }, refreshToken: "rt" }));
    expect(response.status).toBe(403);
    expect(await response.json()).toEqual({ error: "access_revoked" });
  });

  it.each([["another origin", { origin: "https://evil.example" }], ["no origin", {}]])("rejects %s", async (_, headers) => {
    const spy = vi.spyOn(globalThis, "fetch");
    const response = await POST(await request("/session/refresh", { method: "POST", headers, refreshToken: "rt" }));
    expect(response.status).toBe(403);
    expect(response.headers.get("access-control-allow-origin")).toBeNull();
    expect(spy).not.toHaveBeenCalled();
  });
});

describe("GET /session/refresh (top-level fallback)", () => {
  it("goes back to returnTo with fresh cookies", async () => {
    cognitoReply(200, { AuthenticationResult: { AccessToken: "jwt-2", ExpiresIn: 3600, RefreshToken: "rt-2" } });
    const response = await GET(
      await request(`/session/refresh?returnTo=${encodeURIComponent(`${WEB}/admin/policy`)}`, {
        headers: { "sec-fetch-site": "same-site" },
        refreshToken: "rt-1",
      }),
    );
    expect(response.status).toBe(303);
    expect(response.headers.get("location")).toBe(`${WEB}/admin/policy`);
    expect(setCookies(response)).toHaveLength(2);
  });

  it("sends an ended session to the sign-in page, keeping returnTo", async () => {
    const response = await GET(await request(`/session/refresh?returnTo=${encodeURIComponent(`${WEB}/x`)}`));
    expect(response.headers.get("location")).toBe(`${AUTH}/sign-in?returnTo=${encodeURIComponent(`${WEB}/x`)}`);
  });

  it("sends a revoked user to the no-access message, not a sign-in loop", async () => {
    cognitoReply(400, { __type: "NotAuthorizedException", message: "User is disabled." });
    const response = await GET(await request("/session/refresh", { refreshToken: "rt" }));
    expect(new URL(response.headers.get("location")!).searchParams.get("error")).toBe("access_revoked");
  });

  it("refuses cross-site navigations", async () => {
    const response = await GET(await request("/session/refresh", { headers: { "sec-fetch-site": "cross-site" } }));
    expect(response.status).toBe(403);
  });
});

describe("POST /session/signout", () => {
  const form = () => new URLSearchParams({ returnTo: `${WEB}/` });

  it("revokes the refresh token at Cognito, clears both cookies and ends the Cognito session", async () => {
    const spy = cognitoReply(200, {});

    const response = await signOut(
      await request("/session/signout", {
        method: "POST",
        headers: { origin: WEB, "content-type": "application/x-www-form-urlencoded" },
        refreshToken: "rt",
        body: form(),
      }),
    );

    expect(sentBody(spy)).toMatchObject({ Token: "rt", ClientId: "client-1" });
    expect(response.headers.get("location")).toBe(
      `https://login.compass.vox-a.ai/logout?client_id=client-1&logout_uri=${encodeURIComponent(`${AUTH}/sign-in`)}`,
    );
    const [access, refresh] = setCookies(response);
    expect(access).toMatch(/^compass_access_token=; Path=\/; .*Max-Age=0/);
    expect(refresh).toMatch(/^compass_refresh_token=; Path=\/session; .*Max-Age=0/);
  });

  it("returns to the sign-in page in dev mode", async () => {
    const { devConfig } = await import("@/test/configs");
    config = devConfig;
    const response = await signOut(
      await request("/session/signout", {
        method: "POST",
        headers: { origin: AUTH, "content-type": "application/x-www-form-urlencoded" },
        body: form(),
      }),
    );
    expect(response.headers.get("location")).toBe(`${AUTH}/sign-in?returnTo=${encodeURIComponent(`${WEB}/`)}`);
  });

  it("rejects other origins", async () => {
    const response = await signOut(await request("/session/signout", { method: "POST", headers: { origin: "https://evil.example" } }));
    expect(response.status).toBe(403);
  });
});
