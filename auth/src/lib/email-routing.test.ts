import { emailSchema, routeEmail } from "./email-routing";

const federated = { "acme.com": "Google-Acme" };

describe("emailSchema", () => {
  it("normalises case and whitespace", () => {
    expect(emailSchema.parse("  Admin@Varanda.Example ")).toBe("admin@varanda.example");
  });

  it.each(["", "not-an-email", "a@", `${"a".repeat(250)}@b.io`, 42])("rejects %s", (value) => {
    expect(emailSchema.safeParse(value).success).toBe(false);
  });
});

describe("routeEmail", () => {
  it("sends demo accounts to the password step", () => {
    expect(routeEmail("admin@varanda.example", federated)).toEqual({ kind: "password" });
    expect(routeEmail("manager@varanda.example", federated)).toEqual({ kind: "password" });
  });

  it("sends a federated domain to its identity provider", () => {
    expect(routeEmail("ana@acme.com", federated)).toEqual({ kind: "federated", identityProvider: "Google-Acme" });
  });

  it("does not match subdomains or other domains", () => {
    expect(routeEmail("ana@eu.acme.com", federated)).toEqual({ kind: "unknown" });
    expect(routeEmail("ana@gmail.com", federated)).toEqual({ kind: "unknown" });
    expect(routeEmail("other@varanda.example", federated)).toEqual({ kind: "unknown" });
  });

  it("ignores inherited object keys", () => {
    expect(routeEmail("ana@constructor", federated)).toEqual({ kind: "unknown" });
  });
});
