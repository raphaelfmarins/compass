import { publicUrl, signInUrl } from "./sign-in-url";

describe("signInUrl", () => {
  it("appends returnTo, encoded", () => {
    expect(signInUrl("https://auth.compass.vox-a.ai", "https://compass.vox-a.ai/admin/policy?view=files&country=BR")).toBe(
      "https://auth.compass.vox-a.ai/?returnTo=https%3A%2F%2Fcompass.vox-a.ai%2Fadmin%2Fpolicy%3Fview%3Dfiles%26country%3DBR",
    );
  });

  it("keeps an existing path and query of AUTH_URL", () => {
    expect(signInUrl("http://localhost:3001/sign-in?x=1", "http://localhost:3000/admin/settings")).toBe(
      "http://localhost:3001/sign-in?x=1&returnTo=http%3A%2F%2Flocalhost%3A3000%2Fadmin%2Fsettings",
    );
  });

  it("omits returnTo when unknown", () => {
    expect(signInUrl("https://auth.compass.vox-a.ai", undefined)).toBe("https://auth.compass.vox-a.ai/");
  });
});

describe("publicUrl", () => {
  it("uses the request URL without forwarded headers", () => {
    expect(publicUrl("http://localhost:3000/admin/policy?v=1", new Headers())).toBe("http://localhost:3000/admin/policy?v=1");
  });

  it("uses the forwarded host and protocol behind a load balancer", () => {
    const headers = new Headers({ "x-forwarded-host": "compass.vox-a.ai", "x-forwarded-proto": "https" });
    expect(publicUrl("http://10.0.0.5:3000/admin/settings?page=2", headers)).toBe("https://compass.vox-a.ai/admin/settings?page=2");
  });

  it("drops the internal RSC param", () => {
    expect(publicUrl("http://localhost:3000/admin/policy?view=files&_rsc=abc", new Headers())).toBe(
      "http://localhost:3000/admin/policy?view=files",
    );
  });
});
