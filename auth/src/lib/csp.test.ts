import { contentSecurityPolicy } from "./csp";

describe("contentSecurityPolicy", () => {
  it("allows only nonce scripts and blocks framing in production", () => {
    const csp = contentSecurityPolicy({ nonce: "abc", development: false, formActionOrigins: [] });
    expect(csp).toContain("script-src 'self' 'nonce-abc' 'strict-dynamic';");
    expect(csp).toContain("frame-ancestors 'none'");
    expect(csp).toContain("form-action 'self';");
    expect(csp).not.toContain("unsafe-eval");
  });

  it("adds eval for the dev server and the identity provider origins to form-action", () => {
    const csp = contentSecurityPolicy({
      nonce: "abc",
      development: true,
      formActionOrigins: ["https://login.compass.vox-a.ai", "https://accounts.google.com"],
    });
    expect(csp).toContain("'unsafe-eval'");
    expect(csp).toContain("form-action 'self' https://login.compass.vox-a.ai https://accounts.google.com;");
  });
});
