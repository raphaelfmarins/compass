import { policyHref, uploadHref } from "./policy-url";

describe("policyHref", () => {
  it("merges the patch into current params", () => {
    expect(policyHref({ v: "v1", country: "BR" }, { view: "files" })).toBe("/admin/policy?v=v1&country=BR&view=files");
  });

  it("drops params patched to undefined", () => {
    expect(policyHref({ v: "v1", topic: "Time off", type: "ADDED" }, { topic: undefined, type: undefined })).toBe(
      "/admin/policy?v=v1",
    );
    expect(policyHref({}, {})).toBe("/admin/policy");
  });
});

it("opens the Add files drawer on the files view", () => {
  expect(uploadHref({ v: "v-draft", view: "rules", country: "BR", topic: "pto" })).toBe("/admin/policy?v=v-draft&view=files&upload=1");
});
