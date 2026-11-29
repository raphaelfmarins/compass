import { accountOf, companyOf, expiryOf, rolesOf, subjectOf } from "./token";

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

describe("subjectOf", () => {
  it("reads sub, falling back when missing", () => {
    expect(subjectOf(jwt({ sub: "u-1" }))).toBe("u-1");
    expect(subjectOf(jwt({}))).toBe("unknown");
  });
});

const jwt = (payload: unknown) =>
  ["{}", JSON.stringify(payload), "sig"].map((part) => Buffer.from(part).toString("base64url")).join(".");

describe("companyOf", () => {
  it("reads the company claim", () => {
    expect(companyOf(jwt({ "custom:company_id": "varanda" }))).toBe("varanda");
  });

  it("falls back when the claim is missing or empty", () => {
    expect(companyOf(jwt({ sub: "1" }))).toBe("unknown");
    expect(companyOf(jwt({ "custom:company_id": "" }))).toBe("unknown");
  });

  it("falls back when the token is not a JWT", () => {
    expect(companyOf("dev")).toBe("unknown");
    expect(companyOf("a.!!!.c")).toBe("unknown");
    expect(companyOf(jwt(null))).toBe("unknown");
  });
});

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
  });
});
