import { createHmac } from "node:crypto";
import { logoutUrl, secretHash, signInWithPassword } from "./cognito";

const config = {
  clientId: "client-1",
  clientSecret: "secret-1",
  issuer: "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_pool",
  domain: "https://login.compass.vox-a.ai",
};

const respond = (status: number, body: unknown) => vi.fn(async () => new Response(JSON.stringify(body), { status }));

describe("signInWithPassword", () => {
  it("calls InitiateAuth with USER_PASSWORD_AUTH and the secret hash", async () => {
    const fetchFn = respond(200, { AuthenticationResult: { AccessToken: "jwt", ExpiresIn: 3600 } });

    const token = await signInWithPassword(config, "admin@varanda.example", "pw", fetchFn, 100);

    expect(token).toEqual({ value: "jwt", expiresAt: 3700 });
    const [url, init] = fetchFn.mock.calls[0] as unknown as [string, RequestInit];
    expect(url).toBe("https://cognito-idp.us-east-1.amazonaws.com/");
    expect(init.headers).toMatchObject({ "X-Amz-Target": "AWSCognitoIdentityProviderService.InitiateAuth" });
    expect(JSON.parse(init.body as string)).toEqual({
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
    await signInWithPassword({ ...config, clientSecret: undefined }, "a@b.io", "pw", fetchFn);
    const [, init] = fetchFn.mock.calls[0] as unknown as [string, RequestInit];
    expect(JSON.parse(init.body as string).AuthParameters).not.toHaveProperty("SECRET_HASH");
  });

  it("returns null when Cognito rejects the credentials", async () => {
    expect(await signInWithPassword(config, "a@b.io", "bad", respond(400, { __type: "NotAuthorizedException" }))).toBeNull();
  });

  it("returns null when a challenge is required instead of tokens", async () => {
    expect(await signInWithPassword(config, "a@b.io", "pw", respond(200, { ChallengeName: "NEW_PASSWORD_REQUIRED" }))).toBeNull();
  });
});

describe("secretHash", () => {
  it("is base64 HMAC-SHA256 of username + client id", () => {
    expect(secretHash("u", "c", "s")).toBe(createHmac("sha256", "s").update("uc").digest("base64"));
  });
});

describe("logoutUrl", () => {
  it("targets the hosted domain logout endpoint", () => {
    expect(logoutUrl(config, "https://auth.compass.vox-a.ai/")).toBe(
      "https://login.compass.vox-a.ai/logout?client_id=client-1&logout_uri=https%3A%2F%2Fauth.compass.vox-a.ai%2F",
    );
  });
});
