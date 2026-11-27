import { accessTokenCookie, clearedAccessTokenCookie, isAuthJsCookie, isUsable } from "./access-cookie";

const now = 1_000_000;

describe("accessTokenCookie", () => {
  it("is HTTP-only, Secure, SameSite=Lax and lives as long as the token", () => {
    const cookie = accessTokenCookie(
      { cookieName: "compass_access_token", cookieDomain: ".compass.vox-a.ai" },
      { value: "jwt", expiresAt: now + 3600 },
      now,
    );
    expect(cookie).toEqual({
      name: "compass_access_token",
      value: "jwt",
      options: { httpOnly: true, secure: true, sameSite: "lax", path: "/", domain: ".compass.vox-a.ai", maxAge: 3600 },
    });
  });

  it("is host-only without a domain and never has a negative age", () => {
    const cookie = accessTokenCookie({ cookieName: "c" }, { value: "jwt", expiresAt: now - 10 }, now);
    expect(cookie.options).not.toHaveProperty("domain");
    expect(cookie.options.maxAge).toBe(0);
  });

  it("clears with the same attributes", () => {
    expect(clearedAccessTokenCookie({ cookieName: "c", cookieDomain: ".compass.vox-a.ai" })).toEqual({
      name: "c",
      value: "",
      options: { httpOnly: true, secure: true, sameSite: "lax", path: "/", domain: ".compass.vox-a.ai", maxAge: 0 },
    });
  });
});

describe("isUsable", () => {
  it("needs a value and more than a minute left", () => {
    expect(isUsable({ value: "jwt", expiresAt: now + 61 }, now)).toBe(true);
    expect(isUsable({ value: "jwt", expiresAt: now + 60 }, now)).toBe(false);
    expect(isUsable({ value: "", expiresAt: now + 3600 }, now)).toBe(false);
    expect(isUsable({ value: "jwt" }, now)).toBe(false);
    expect(isUsable(undefined, now)).toBe(false);
  });

  it("uses the current time by default", () => {
    expect(isUsable({ value: "jwt", expiresAt: Math.floor(Date.now() / 1000) + 3600 })).toBe(true);
  });
});

describe("isAuthJsCookie", () => {
  it.each(["authjs.session-token", "__Secure-authjs.session-token.0", "__Host-authjs.csrf-token"])("matches %s", (name) => {
    expect(isAuthJsCookie(name)).toBe(true);
  });

  it("leaves other cookies alone", () => {
    expect(isAuthJsCookie("compass_access_token")).toBe(false);
  });
});
