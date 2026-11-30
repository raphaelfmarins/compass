import { accountOf, expiryOf } from "./token";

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
