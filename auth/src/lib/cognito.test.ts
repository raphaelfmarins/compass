import { createHmac } from "node:crypto";
import { cognitoConfig as config } from "@/test/configs";
import { logoutUrl, refreshTokens, revokeToken, secretHash, signInWithPassword } from "./cognito";

const cognitoConfig = config.cognito;

const respond = (status: number, body: unknown) => vi.fn(async () => new Response(JSON.stringify(body), { status }));

function request(fetchFn: ReturnType<typeof respond>) {
  const [url, init] = fetchFn.mock.calls[0] as unknown as [string, RequestInit];
  return { url, target: (init.headers as Record<string, string>)["X-Amz-Target"], body: JSON.parse(init.body as string) };
}

describe("signInWithPassword", () => {
  it("calls InitiateAuth with USER_PASSWORD_AUTH and the secret hash", async () => {
    const fetchFn = respond(200, { AuthenticationResult: { AccessToken: "jwt", ExpiresIn: 3600, RefreshToken: "rt" } });

    const tokens = await signInWithPassword(cognitoConfig, "admin@varanda.example", "pw", fetchFn, 100);

    expect(tokens).toEqual({ accessToken: "jwt", expiresAt: 3700, refreshToken: "rt" });
    const { url, target, body } = request(fetchFn);
    expect(url).toBe("https://cognito-idp.us-east-1.amazonaws.com/");
    expect(target).toBe("AWSCognitoIdentityProviderService.InitiateAuth");
    expect(body).toEqual({
      AuthFlow: "USER_PASSWORD_AUTH",
      ClientId: "client-1",
      AuthParameters: {
        USERNAME: "admin@varanda.example",
        PASSWORD: "pw",
        SECRET_HASH: secretHash("admin@varanda.example", "client-1", "secret-1"),
      },
    });
  });

  it("omits the secret hash for a public client", async () => {
    const fetchFn = respond(200, { AuthenticationResult: { AccessToken: "jwt", ExpiresIn: 3600 } });
    await signInWithPassword({ ...cognitoConfig, clientSecret: undefined }, "a@b.io", "pw", fetchFn);
    expect(request(fetchFn).body.AuthParameters).not.toHaveProperty("SECRET_HASH");
  });

  it("returns null when Cognito rejects the credentials", async () => {
    expect(await signInWithPassword(cognitoConfig, "a@b.io", "bad", respond(400, { __type: "NotAuthorizedException" }))).toBeNull();
  });

  it("returns null when a challenge is required instead of tokens", async () => {
    expect(await signInWithPassword(cognitoConfig, "a@b.io", "pw", respond(200, { ChallengeName: "NEW_PASSWORD_REQUIRED" }))).toBeNull();
  });
});

describe("refreshTokens", () => {
  it("calls GetTokensFromRefreshToken and returns the rotated refresh token", async () => {
    const fetchFn = respond(200, { AuthenticationResult: { AccessToken: "new-jwt", ExpiresIn: 3600, RefreshToken: "rt-2" } });

    const tokens = await refreshTokens(cognitoConfig, "rt-1", fetchFn, 100);

    expect(tokens).toEqual({ tokens: { accessToken: "new-jwt", expiresAt: 3700, refreshToken: "rt-2" } });
    const { target, body } = request(fetchFn);
    expect(target).toBe("AWSCognitoIdentityProviderService.GetTokensFromRefreshToken");
    expect(body).toEqual({ RefreshToken: "rt-1", ClientId: "client-1", ClientSecret: "secret-1" });
  });

  it("reports an ended session for a replayed, revoked or expired refresh token", async () => {
    expect(await refreshTokens(cognitoConfig, "rt-old", respond(400, { __type: "NotAuthorizedException" }))).toEqual({
      error: "expired",
    });
  });

  it("omits the client secret for a public client", async () => {
    const fetchFn = respond(200, { AuthenticationResult: { AccessToken: "jwt", ExpiresIn: 3600 } });
    expect(await refreshTokens({ ...cognitoConfig, clientSecret: undefined }, "rt", fetchFn, 0)).toEqual({
      tokens: { accessToken: "jwt", expiresAt: 3600 },
    });
    expect(request(fetchFn).body).not.toHaveProperty("ClientSecret");
  });
});

describe("revokeToken", () => {
  it("calls RevokeToken with the refresh token", async () => {
    const fetchFn = respond(200, {});
    expect(await revokeToken(cognitoConfig, "rt", fetchFn)).toBe(true);
    const { target, body } = request(fetchFn);
    expect(target).toBe("AWSCognitoIdentityProviderService.RevokeToken");
    expect(body).toEqual({ Token: "rt", ClientId: "client-1", ClientSecret: "secret-1" });
  });

  it("reports a failure", async () => {
    expect(await revokeToken(cognitoConfig, "rt", respond(400, {}))).toBe(false);
  });
});

describe("secretHash", () => {
  it("is base64 HMAC-SHA256 of username + client id", () => {
    expect(secretHash("u", "c", "s")).toBe(createHmac("sha256", "s").update("uc").digest("base64"));
  });
});

describe("logoutUrl", () => {
  it("targets the hosted domain logout endpoint", () => {
    expect(logoutUrl(cognitoConfig, "https://auth.compass.vox-a.ai/sign-in")).toBe(
      "https://login.compass.vox-a.ai/logout?client_id=client-1&logout_uri=https%3A%2F%2Fauth.compass.vox-a.ai%2Fsign-in",
    );
  });
});
