import { createLocalJWKSet, decodeProtectedHeader, jwtVerify } from "jose";
import { DEMO_USERS } from "./demo-users";
import { devJwks, matchesDevPassword, signDevAccessToken } from "./dev-tokens";

const issuer = "http://localhost:3001";
const [admin, manager] = DEMO_USERS;

describe("dev access tokens", () => {
  it("verify against the published JWKS with the claims the api reads", async () => {
    const token = await signDevAccessToken(admin, issuer);
    const { payload } = await jwtVerify(token.value, createLocalJWKSet(await devJwks()), { issuer });

    expect(payload).toMatchObject({
      sub: "dev-admin",
      token_use: "access",
      "cognito:groups": ["ADMIN"],
      "custom:company_id": "varanda",
      name: "Demo admin",
    });
    expect(payload.exp).toBe(token.expiresAt);
    expect(payload).not.toHaveProperty("email");
  });

  it("carry the manager role for the manager", async () => {
    const token = await signDevAccessToken(manager, issuer);
    const { payload } = await jwtVerify(token.value, createLocalJWKSet(await devJwks()), { issuer });
    expect(payload["cognito:groups"]).toEqual(["MANAGER"]);
  });

  it("last one hour and name their key", async () => {
    const token = await signDevAccessToken(admin, issuer, 1000);
    expect(token.expiresAt).toBe(4600);
    const { keys } = await devJwks();
    expect(decodeProtectedHeader(token.value)).toEqual({ alg: "RS256", kid: keys[0].kid });
  });

  it("publish only the public key", async () => {
    const { keys } = await devJwks();
    expect(keys).toHaveLength(1);
    expect(keys[0]).toMatchObject({ kty: "RSA", alg: "RS256", use: "sig" });
    expect(keys[0]).not.toHaveProperty("d");
  });

  it("are rejected for another issuer", async () => {
    const token = await signDevAccessToken(admin, issuer);
    await expect(
      jwtVerify(token.value, createLocalJWKSet(await devJwks()), { issuer: "https://other" }),
    ).rejects.toThrow();
  });
});

describe("matchesDevPassword", () => {
  it("compares exactly", () => {
    expect(matchesDevPassword("compass-demo", "compass-demo")).toBe(true);
    expect(matchesDevPassword("compass-dem", "compass-demo")).toBe(false);
    expect(matchesDevPassword("", "compass-demo")).toBe(false);
  });
});
