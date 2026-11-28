import { createLocalJWKSet, decodeJwt, decodeProtectedHeader, jwtVerify } from "jose";
import { DEMO_USERS } from "./demo-users";
import { devJwks, matchesDevPassword, refreshDevTokens, signDevTokens } from "./dev-tokens";

const settings = { issuer: "http://localhost:3001", accessTokenTtlSeconds: 3600, refreshTokenTtlSeconds: 7 * 86_400 };
const [admin, manager] = DEMO_USERS;

const verify = async (token: string, issuer = settings.issuer) =>
  (await jwtVerify(token, createLocalJWKSet(await devJwks()), { issuer })).payload;

describe("signDevTokens", () => {
  it("issues an access token with the claims the api and the account menu read", async () => {
    const tokens = await signDevTokens(admin, settings);
    const payload = await verify(tokens.accessToken);

    expect(payload).toMatchObject({
      sub: "dev-admin",
      token_use: "access",
      "cognito:groups": ["ADMIN"],
      "custom:company_id": "varanda",
      name: "Demo admin",
      email: "admin@varanda.example",
    });
    expect(payload.exp).toBe(tokens.expiresAt);
  });

  it("carries the manager role for the manager", async () => {
    expect((await verify((await signDevTokens(manager, settings)).accessToken))["cognito:groups"]).toEqual(["MANAGER"]);
  });

  it("uses the configured lifetimes", async () => {
    const tokens = await signDevTokens(admin, settings, 1000);
    expect(tokens.expiresAt).toBe(4600);
    expect(decodeJwt(tokens.refreshToken!)).toMatchObject({ token_use: "refresh", exp: 1000 + 7 * 86_400 });
    const { keys } = await devJwks();
    expect(decodeProtectedHeader(tokens.accessToken)).toEqual({ alg: "RS256", kid: keys[0].kid });
  });

  it("publishes only the public key", async () => {
    const { keys } = await devJwks();
    expect(keys).toHaveLength(1);
    expect(keys[0]).toMatchObject({ kty: "RSA", alg: "RS256", use: "sig" });
    expect(keys[0]).not.toHaveProperty("d");
  });

  it("is rejected for another issuer", async () => {
    const tokens = await signDevTokens(admin, settings);
    await expect(verify(tokens.accessToken, "https://other")).rejects.toThrow();
  });
});

describe("refreshDevTokens", () => {
  it("rotates: new access and refresh tokens for the same user", async () => {
    const first = await signDevTokens(manager, settings);
    const second = await refreshDevTokens(first.refreshToken!, settings);

    expect(second?.refreshToken).not.toBe(first.refreshToken);
    expect((await verify(second!.accessToken)).sub).toBe("dev-manager");
  });

  it("rejects an access token, an expired token, another issuer and garbage", async () => {
    const tokens = await signDevTokens(admin, settings);
    const expired = await signDevTokens(admin, settings, 1000);
    expect(await refreshDevTokens(tokens.accessToken, settings)).toBeNull();
    expect(await refreshDevTokens(expired.refreshToken!, settings)).toBeNull();
    expect(await refreshDevTokens(tokens.refreshToken!, { ...settings, issuer: "https://other" })).toBeNull();
    expect(await refreshDevTokens("garbage", settings)).toBeNull();
  });
});

describe("matchesDevPassword", () => {
  it("compares exactly", () => {
    expect(matchesDevPassword("compass-demo", "compass-demo")).toBe(true);
    expect(matchesDevPassword("compass-dem", "compass-demo")).toBe(false);
    expect(matchesDevPassword("", "compass-demo")).toBe(false);
  });
});
