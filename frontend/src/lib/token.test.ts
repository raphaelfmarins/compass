import { accountOf, expiryOf, rolesOf } from "./token";

describe("rolesOf", () => {
  it("reads the known roles from the Cognito groups claim", () => {
    expect(rolesOf(jwt({ "cognito:groups": ["MANAGER", "other"] }))).toEqual(["MANAGER"]);
    expect(rolesOf(jwt({ "cognito:groups": ["MANAGER", "ADMIN"] }))).toEqual(["ADMIN", "MANAGER"]);
  });

  it("is empty without a groups array or a JWT", () => {
    expect(rolesOf(jwt({ "cognito:groups": "ADMIN" }))).toEqual([]);
    expect(rolesOf("dev")).toEqual([]);
  });
});

const jwt = (payload: unknown) =>
  ["{}", JSON.stringify(payload), "sig"].map((part) => Buffer.from(part).toString("base64url")).join(".");

describe("expiryOf", () => {
  it("reads exp in epoch seconds", () => {
    expect(expiryOf(jwt({ exp: 1_800_000_000 }))).toBe(1_800_000_000);
  });

  it("is undefined without a numeric exp or a JWT", () => {
    expect(expiryOf(jwt({ exp: "soon" }))).toBeUndefined();
    expect(expiryOf("dev")).toBeUndefined();
  });
});

describe("accountOf", () => {
  it("reads name and email", () => {
    expect(accountOf(jwt({ name: "Helena Souza", email: "helena@varanda.example" }))).toEqual({
      name: "Helena Souza",
      email: "helena@varanda.example",
    });
  });

  it("leaves out missing, empty or non-string claims", () => {
    expect(accountOf(jwt({ name: "", email: 3 }))).toEqual({});
    expect(accountOf("dev")).toEqual({});
    expect(accountOf("a.!!!.c")).toEqual({});
    expect(accountOf(jwt(null))).toEqual({});
  });
});
