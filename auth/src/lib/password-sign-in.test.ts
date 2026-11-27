import type { Config } from "./config";
import { authenticateWithPassword } from "./password-sign-in";

vi.mock("./cognito", () => ({ signInWithPassword: vi.fn(async () => ({ value: "cognito-jwt", expiresAt: 1 })) }));

const base = {
  publicUrl: "http://localhost:3001",
  cookieName: "c",
  allowedOrigins: ["http://localhost:3000"],
  federatedDomains: {},
};
const dev: Config = { ...base, mode: "dev", devPassword: "compass-demo" };
const cognito: Config = {
  ...base,
  mode: "cognito",
  cognito: { clientId: "c", issuer: "https://cognito-idp.us-east-1.amazonaws.com/p", domain: "https://d" },
};

describe("authenticateWithPassword", () => {
  it("signs a dev token for a demo account with the dev password", async () => {
    const token = await authenticateWithPassword(dev, { email: " Admin@Varanda.example", password: "compass-demo" });
    expect(token?.value.split(".")).toHaveLength(3);
  });

  it("rejects a wrong dev password", async () => {
    expect(await authenticateWithPassword(dev, { email: "admin@varanda.example", password: "nope" })).toBeNull();
  });

  it("rejects non-demo emails and malformed input", async () => {
    expect(await authenticateWithPassword(dev, { email: "ana@acme.com", password: "compass-demo" })).toBeNull();
    expect(await authenticateWithPassword(dev, { email: "admin@varanda.example" })).toBeNull();
    expect(await authenticateWithPassword(dev, undefined)).toBeNull();
  });

  it("asks Cognito in cognito mode", async () => {
    const token = await authenticateWithPassword(cognito, { email: "manager@varanda.example", password: "pw" });
    expect(token).toEqual({ value: "cognito-jwt", expiresAt: 1 });
  });
});
