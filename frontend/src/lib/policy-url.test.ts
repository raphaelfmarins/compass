import { adminSourceHref, ALL_COUNTRIES, policyHref, previewHref } from "./policy-url";

describe("previewHref", () => {
  it("opens the preview of a version", () => {
    expect(previewHref("v1")).toBe("/admin/policy/preview?v=v1");
  });

  it("opens a cited file in the admin source view", () => {
    expect(adminSourceHref("f1")).toBe("/admin/policy/source?file=f1");
    expect(adminSourceHref("f1", "3.2")).toBe("/admin/policy/source?file=f1&section=3.2");
  });
});

describe("policyHref", () => {
  it("merges the patch into current params", () => {
    expect(policyHref({ v: "v1", country: "BR" }, { view: "files" })).toBe("/admin/policy?v=v1&country=BR&view=files");
  });

  it("drops params patched to undefined", () => {
    expect(policyHref({ v: "v1", topic: "TIME_OFF", type: "ADDED" }, { topic: undefined, type: undefined })).toBe(
      "/admin/policy?v=v1",
    );
    expect(policyHref({}, {})).toBe("/admin/policy");
  });

  it("selects the All tab of the changes view", () => {
    expect(policyHref({ v: "v1", view: "changes", country: "FR", topic: "TIME_OFF" }, { country: ALL_COUNTRIES, topic: undefined })).toBe(
      "/admin/policy?v=v1&view=changes&country=all",
    );
  });
});
