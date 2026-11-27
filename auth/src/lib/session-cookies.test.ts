import { cognitoConfig, devConfig } from "@/test/configs";
import {
  clearedSessionCookies,
  decryptRefreshToken,
  encryptRefreshToken,
  isBetterAuthCookie,
  sessionCookies,
} from "./session-cookies";

const now = 1_000_000;
const tokens = { accessToken: "jwt", expiresAt: now + 3600, refreshToken: "rt" };

describe("sessionCookies", () => {
  it("shares the access token on the configured domain for exactly its lifetime", async () => {
    const [access] = await sessionCookies(cognitoConfig, tokens, now);
    expect(access).toEqual({
      name: "compass_access_token",
      value: "jwt",
      options: { httpOnly: true, secure: true, sameSite: "lax", path: "/", domain: ".compass.vox-a.ai", maxAge: 3600 },
    });
  });

  it("keeps the refresh token encrypted, host-only and on the session path for the refresh lifetime", async () => {
    const [, refresh] = await sessionCookies(cognitoConfig, tokens, now);
    expect(refresh.name).toBe("compass_refresh_token");
    expect(refresh.options).toEqual({ httpOnly: true, secure: true, sameSite: "lax", path: "/session", maxAge: 604_800 });
    expect(refresh.value).not.toContain("rt");
    expect(await decryptRefreshToken(refresh.value, cognitoConfig.secret)).toBe("rt");
  });

  it("omits the domain on localhost, the refresh cookie when there is no refresh token, and negative ages", async () => {
    const cookies = await sessionCookies(devConfig, { accessToken: "jwt", expiresAt: now - 10 }, now);
    expect(cookies).toHaveLength(1);
    expect(cookies[0].options).not.toHaveProperty("domain");
    expect(cookies[0].options.maxAge).toBe(0);
  });

  it("clears both cookies with matching attributes", () => {
    expect(clearedSessionCookies(cognitoConfig)).toEqual([
      {
        name: "compass_access_token",
        value: "",
        options: { httpOnly: true, secure: true, sameSite: "lax", path: "/", domain: ".compass.vox-a.ai", maxAge: 0 },
      },
      {
        name: "compass_refresh_token",
        value: "",
        options: { httpOnly: true, secure: true, sameSite: "lax", path: "/session", maxAge: 0 },
      },
    ]);
  });

  it("uses the current time by default", async () => {
    const [access] = await sessionCookies(devConfig, { accessToken: "jwt", expiresAt: Math.floor(Date.now() / 1000) + 600 });
    expect(access.options.maxAge).toBeGreaterThan(590);
  });
});

describe("refresh token encryption", () => {
  it("rejects another secret, tampering, missing and garbage values", async () => {
    const encrypted = await encryptRefreshToken("rt", devConfig.secret);
    expect(await decryptRefreshToken(encrypted, "another-secret-that-is-32-characters-long")).toBeNull();
    expect(await decryptRefreshToken(`${encrypted.slice(0, -2)}xx`, devConfig.secret)).toBeNull();
    expect(await decryptRefreshToken(undefined, devConfig.secret)).toBeNull();
    expect(await decryptRefreshToken("garbage", devConfig.secret)).toBeNull();
  });

  it("produces a different ciphertext each time", async () => {
    expect(await encryptRefreshToken("rt", devConfig.secret)).not.toBe(await encryptRefreshToken("rt", devConfig.secret));
  });
});

describe("isBetterAuthCookie", () => {
  it.each(["better-auth.state", "__Secure-better-auth.account_data.0", "better-auth.session_token"])("matches %s", (name) => {
    expect(isBetterAuthCookie(name)).toBe(true);
  });

  it("leaves the Compass cookies alone", () => {
    expect(isBetterAuthCookie("compass_access_token")).toBe(false);
    expect(isBetterAuthCookie("compass_refresh_token")).toBe(false);
  });
});
