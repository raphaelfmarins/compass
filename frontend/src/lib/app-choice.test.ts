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

  it("sends an admin who is not a manager to Admin", () => {
    expect(landingRedirect(["ADMIN"], undefined)).toBe("/admin/policy");
    expect(landingRedirect(["ADMIN"], "manager")).toBe("/admin/policy");
  });

  it("keeps managers and users without a role on the landing page", () => {
    expect(landingRedirect(["MANAGER"], undefined)).toBeUndefined();
    expect(landingRedirect(["MANAGER"], "admin")).toBeUndefined();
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
