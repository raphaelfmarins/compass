import { handoffPath, isAllowedOrigin, isCrossSiteRequest, refreshPath, resolveReturnTo, signInPath } from "./return-to";

const allowed = ["https://compass.vox-a.ai", "http://localhost:3000"];

describe("resolveReturnTo", () => {
  it.each(["https://compass.vox-a.ai/admin/policy?tab=draft", "http://localhost:3000/"])("keeps %s", (url) => {
    expect(resolveReturnTo(url, allowed)).toBe(url);
  });

  it.each([
    ["missing", undefined],
    ["empty", ""],
    ["not a string", 42],
    ["relative", "/admin/policy"],
    ["protocol-relative", "//evil.example/"],
    ["other origin", "https://evil.example/"],
    ["look-alike subdomain", "https://compass.vox-a.ai.evil.example/"],
    ["other scheme", "http://compass.vox-a.ai/"],
    ["other port", "http://localhost:3001/"],
    ["javascript", "javascript:alert(1)"],
    ["credentials trick", "https://compass.vox-a.ai@evil.example/"],
    ["credentials on allowed host", "https://user:pass@compass.vox-a.ai/"],
    ["garbage", "not a url"],
  ])("falls back to the first allowed origin when %s", (_, value) => {
    expect(resolveReturnTo(value, allowed)).toBe("https://compass.vox-a.ai/");
  });
});

describe("isAllowedOrigin", () => {
  it("accepts listed origins only", () => {
    expect(isAllowedOrigin("https://compass.vox-a.ai", allowed)).toBe(true);
    expect(isAllowedOrigin("https://evil.example", allowed)).toBe(false);
    expect(isAllowedOrigin("null", allowed)).toBe(false);
    expect(isAllowedOrigin(null, allowed)).toBe(false);
  });
});

describe("isCrossSiteRequest", () => {
  it("rejects only explicit cross-site requests", () => {
    expect(isCrossSiteRequest(new Headers({ "sec-fetch-site": "cross-site" }))).toBe(true);
    expect(isCrossSiteRequest(new Headers({ "sec-fetch-site": "same-site" }))).toBe(false);
    expect(isCrossSiteRequest(new Headers({ "sec-fetch-site": "none" }))).toBe(false);
    expect(isCrossSiteRequest(new Headers())).toBe(false);
  });
});

describe("paths", () => {
  it("encode returnTo", () => {
    const encoded = "returnTo=https%3A%2F%2Fcompass.vox-a.ai%2Fa%3Fb%3D1";
    expect(signInPath("https://compass.vox-a.ai/a?b=1")).toBe(`/sign-in?${encoded}`);
    expect(refreshPath("https://compass.vox-a.ai/a?b=1")).toBe(`/session/refresh?${encoded}`);
    expect(handoffPath("https://compass.vox-a.ai/a?b=1")).toBe(`/api/auth/handoff?${encoded}`);
  });
});
