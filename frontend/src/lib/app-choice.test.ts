import { hasBothRoles, isApp, landingRedirect } from "./app-choice";

describe("landingRedirect", () => {
  it("sends a user with both roles to Admin by default", () => {
    expect(landingRedirect(["ADMIN", "MANAGER"], undefined)).toBe("/admin/policy");
    expect(landingRedirect(["ADMIN", "MANAGER"], "admin")).toBe("/admin/policy");
    expect(landingRedirect(["MANAGER", "ADMIN"], "unknown")).toBe("/admin/policy");
  });

  it("keeps a user with both roles on the Manager app when they chose it", () => {
    expect(landingRedirect(["ADMIN", "MANAGER"], "manager")).toBeUndefined();
  });

  it("leaves users with a single role or none to the existing routing", () => {
    expect(landingRedirect(["MANAGER"], undefined)).toBeUndefined();
    expect(landingRedirect(["MANAGER"], "admin")).toBeUndefined();
    expect(landingRedirect(["ADMIN"], undefined)).toBeUndefined();
    expect(landingRedirect([], undefined)).toBeUndefined();
  });
});

describe("hasBothRoles", () => {
  it("is true only with ADMIN and MANAGER", () => {
    expect(hasBothRoles(["ADMIN", "MANAGER"])).toBe(true);
    expect(hasBothRoles(["ADMIN"])).toBe(false);
    expect(hasBothRoles(["MANAGER"])).toBe(false);
    expect(hasBothRoles([])).toBe(false);
  });
});

describe("isApp", () => {
  it("accepts only the two apps", () => {
    expect(isApp("admin")).toBe(true);
    expect(isApp("manager")).toBe(true);
    expect(isApp("ADMIN")).toBe(false);
    expect(isApp(undefined)).toBe(false);
  });
});
