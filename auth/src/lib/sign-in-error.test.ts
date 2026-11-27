import { signInError } from "./sign-in-error";

describe("signInError", () => {
  it("is empty without an error", () => {
    expect(signInError(undefined, undefined)).toBeUndefined();
  });

  it.each([
    ["access_revoked", undefined],
    ["invalid_request", "PreTokenGeneration failed with error ACCESS_REVOKED."],
    ["invalid_request", "User is disabled."],
  ])("reports lost access for %s / %s", (error, description) => {
    expect(signInError(error, description)).toBe("access_revoked");
  });

  it("reports any other failure generically", () => {
    expect(signInError("access_denied", "User cancelled")).toBe("failed");
    expect(signInError("1", ["array"])).toBe("failed");
  });
});
