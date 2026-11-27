import { cognitoConfig, devConfig } from "@/test/configs";
import { authenticateWithPassword } from "./password-sign-in";

vi.mock("./cognito", () => ({ signInWithPassword: vi.fn(async () => ({ accessToken: "cognito-jwt", expiresAt: 1 })) }));

describe("authenticateWithPassword", () => {
  it("signs dev tokens for a demo account with the dev password", async () => {
    const tokens = await authenticateWithPassword(devConfig, { email: " Admin@Varanda.example", password: "compass-demo" });
    expect(tokens?.accessToken.split(".")).toHaveLength(3);
    expect(tokens?.refreshToken).toBeTruthy();
  });

  it("rejects a wrong dev password", async () => {
    expect(await authenticateWithPassword(devConfig, { email: "admin@varanda.example", password: "nope" })).toBeNull();
  });

  it("rejects non-demo emails and malformed input", async () => {
    expect(await authenticateWithPassword(devConfig, { email: "ana@acme.com", password: "compass-demo" })).toBeNull();
    expect(await authenticateWithPassword(devConfig, { email: "admin@varanda.example" })).toBeNull();
    expect(await authenticateWithPassword(devConfig, undefined)).toBeNull();
  });

  it("asks Cognito in cognito mode", async () => {
    const tokens = await authenticateWithPassword(cognitoConfig, { email: "manager@varanda.example", password: "pw" });
    expect(tokens).toEqual({ accessToken: "cognito-jwt", expiresAt: 1 });
  });
});
