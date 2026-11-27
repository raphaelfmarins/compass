import { sanitizeUrl } from "./telemetry-url";

describe("sanitizeUrl", () => {
  it("drops query and hash", () => {
    expect(sanitizeUrl("https://compass.vox-a.ai/admin/policy?v=123&topic=Leave#x")).toBe("https://compass.vox-a.ai/admin/policy");
  });

  it("replaces uuid, numeric and email segments", () => {
    expect(sanitizeUrl("https://compass.vox-a.ai/admin/policy/files/0f8fad5b-d9cb-469f-a165-70867728950e/download")).toBe(
      "https://compass.vox-a.ai/admin/policy/files/:id/download",
    );
    expect(sanitizeUrl("https://compass.vox-a.ai/a/42/b/ana%40varanda.example")).toBe("https://compass.vox-a.ai/a/:id/b/:id");
  });

  it("returns an empty string for invalid URLs", () => {
    expect(sanitizeUrl("not a url")).toBe("");
  });
});
