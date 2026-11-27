import { cognitoConfig, devConfig } from "@/test/configs";
import { DEMO_USERS } from "./demo-users";
import { signDevTokens } from "./dev-tokens";
import { devTokenSettings, refreshSession, revokeSession } from "./session";

const cognitoReply = (status: number, body: unknown) =>
  vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response(JSON.stringify(body), { status }));

afterEach(() => vi.restoreAllMocks());

describe("refreshSession with Cognito", () => {
  it("returns the rotated refresh token", async () => {
    cognitoReply(200, { AuthenticationResult: { AccessToken: "jwt-2", ExpiresIn: 3600, RefreshToken: "rt-2" } });
    expect(await refreshSession(cognitoConfig, "rt-1")).toMatchObject({ tokens: { accessToken: "jwt-2", refreshToken: "rt-2" } });
  });

  it("keeps the current refresh token when rotation is off", async () => {
    cognitoReply(200, { AuthenticationResult: { AccessToken: "jwt-2", ExpiresIn: 3600 } });
    expect(await refreshSession(cognitoConfig, "rt-1")).toMatchObject({ tokens: { refreshToken: "rt-1" } });
  });

  it("treats a replayed or revoked token as an ended session, not lost access", async () => {
    cognitoReply(400, { __type: "NotAuthorizedException", message: "Refresh Token has been revoked" });
    expect(await refreshSession(cognitoConfig, "rt-old")).toEqual({ error: "expired" });
  });

  it("reports lost access when the pre-token Lambda denies the user", async () => {
    cognitoReply(400, {
      __type: "UserLambdaValidationException",
      message: "PreTokenGeneration failed with error ACCESS_REVOKED.",
    });
    expect(await refreshSession(cognitoConfig, "rt")).toEqual({ error: "revoked" });
  });

  it("reports lost access for a disabled user", async () => {
    cognitoReply(400, { __type: "NotAuthorizedException", message: "User is disabled." });
    expect(await refreshSession(cognitoConfig, "rt")).toEqual({ error: "revoked" });
  });

  it("treats other Lambda failures and unreadable replies as an ended session", async () => {
    cognitoReply(400, { __type: "UserLambdaValidationException", message: "PreTokenGeneration failed with error timeout." });
    expect(await refreshSession(cognitoConfig, "rt")).toEqual({ error: "expired" });
    vi.spyOn(globalThis, "fetch").mockResolvedValue(new Response("not json", { status: 500 }));
    expect(await refreshSession(cognitoConfig, "rt")).toEqual({ error: "expired" });
    cognitoReply(200, {});
    expect(await refreshSession(cognitoConfig, "rt")).toEqual({ error: "expired" });
  });

  it("ends the session without a refresh token", async () => {
    expect(await refreshSession(cognitoConfig, null)).toEqual({ error: "expired" });
  });
});

describe("refreshSession in dev mode", () => {
  it("rotates dev tokens", async () => {
    const first = await signDevTokens(DEMO_USERS[0], devTokenSettings(devConfig));
    const next = await refreshSession(devConfig, first.refreshToken!);
    expect("tokens" in next && next.tokens.refreshToken).toBeTruthy();
    expect("tokens" in next && next.tokens.refreshToken).not.toBe(first.refreshToken);
  });

  it("ends the session for an invalid token", async () => {
    expect(await refreshSession(devConfig, "garbage")).toEqual({ error: "expired" });
  });
});

describe("revokeSession", () => {
  it("revokes the refresh token at Cognito", async () => {
    const fetchSpy = cognitoReply(200, {});
    await revokeSession(cognitoConfig, "rt");
    const [, init] = fetchSpy.mock.calls[0] as unknown as [string, RequestInit];
    expect((init.headers as Record<string, string>)["X-Amz-Target"]).toBe("AWSCognitoIdentityProviderService.RevokeToken");
  });

  it("does not fail sign-out when Cognito is unreachable, and logs no token", async () => {
    vi.spyOn(globalThis, "fetch").mockRejectedValue(new Error("network"));
    const warn = vi.spyOn(console, "warn").mockImplementation(() => {});
    await expect(revokeSession(cognitoConfig, "rt-secret")).resolves.toBeUndefined();
    expect(JSON.stringify(warn.mock.calls)).not.toContain("rt-secret");
  });

  it("does nothing without a token or in dev mode", async () => {
    const fetchSpy = vi.spyOn(globalThis, "fetch");
    await revokeSession(cognitoConfig, null);
    await revokeSession(devConfig, "rt");
    expect(fetchSpy).not.toHaveBeenCalled();
  });
});
