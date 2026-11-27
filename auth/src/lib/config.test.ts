import { getConfig, parseConfig } from "./config";

const common = {
  AUTH_URL: "http://localhost:3001",
  AUTH_COOKIE_NAME: "compass_access_token",
  AUTH_ALLOWED_ORIGINS: "http://localhost:3000/, https://compass.vox-a.ai",
};

const cognitoEnv = {
  ...common,
  AUTH_MODE: "cognito",
  AUTH_COOKIE_DOMAIN: ".compass.vox-a.ai",
  AUTH_COGNITO_ID: "client-1",
  AUTH_COGNITO_SECRET: "secret-1",
  AUTH_COGNITO_ISSUER: "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_pool",
  AUTH_COGNITO_DOMAIN: "https://login.compass.vox-a.ai/",
  AUTH_FEDERATED_DOMAINS: "Acme.com=Google-Acme, beta.io = Google-Beta",
};

describe("parseConfig", () => {
  it("reads dev mode without federation", () => {
    expect(parseConfig({ ...common, AUTH_MODE: "dev", AUTH_DEV_PASSWORD: "compass-demo", AUTH_COOKIE_DOMAIN: "" })).toEqual({
      mode: "dev",
      publicUrl: "http://localhost:3001",
      cookieName: "compass_access_token",
      cookieDomain: undefined,
      allowedOrigins: ["http://localhost:3000", "https://compass.vox-a.ai"],
      devPassword: "compass-demo",
      federatedDomains: {},
    });
  });

  it("reads cognito mode with federated domains", () => {
    expect(parseConfig(cognitoEnv)).toMatchObject({
      mode: "cognito",
      cookieDomain: ".compass.vox-a.ai",
      federatedDomains: { "acme.com": "Google-Acme", "beta.io": "Google-Beta" },
      cognito: {
        clientId: "client-1",
        clientSecret: "secret-1",
        issuer: cognitoEnv.AUTH_COGNITO_ISSUER,
        domain: "https://login.compass.vox-a.ai",
      },
    });
  });

  it("allows a public client and no federation", () => {
    const config = parseConfig({ ...cognitoEnv, AUTH_COGNITO_SECRET: "", AUTH_FEDERATED_DOMAINS: undefined });
    expect(config).toMatchObject({ federatedDomains: {}, cognito: { clientSecret: undefined } });
  });

  it.each([
    ["no mode", { ...common }],
    ["unknown mode", { ...common, AUTH_MODE: "prod" }],
    ["short dev password", { ...common, AUTH_MODE: "dev", AUTH_DEV_PASSWORD: "short" }],
    ["no allowed origins", { ...common, AUTH_MODE: "dev", AUTH_DEV_PASSWORD: "compass-demo", AUTH_ALLOWED_ORIGINS: " , " }],
    ["bad origin", { ...common, AUTH_MODE: "dev", AUTH_DEV_PASSWORD: "compass-demo", AUTH_ALLOWED_ORIGINS: "ftp://x" }],
    ["bad cookie name", { ...common, AUTH_MODE: "dev", AUTH_DEV_PASSWORD: "compass-demo", AUTH_COOKIE_NAME: "a;b" }],
    ["http issuer", { ...cognitoEnv, AUTH_COGNITO_ISSUER: "http://cognito" }],
    ["bad federation entry", { ...cognitoEnv, AUTH_FEDERATED_DOMAINS: "acme.com" }],
  ])("rejects %s, naming only the fields", (_, env) => {
    expect(() => parseConfig(env)).toThrow(/^Invalid auth configuration: /);
  });

  it("never echoes values in errors", () => {
    expect(() => parseConfig({ ...cognitoEnv, AUTH_COGNITO_ISSUER: "http://secret-value" })).toThrow(
      "Invalid auth configuration: AUTH_COGNITO_ISSUER",
    );
  });
});

describe("getConfig", () => {
  it("reads process.env once", () => {
    vi.stubEnv("AUTH_MODE", "dev");
    vi.stubEnv("AUTH_DEV_PASSWORD", "compass-demo");
    for (const [key, value] of Object.entries(common)) vi.stubEnv(key, value);
    expect(getConfig()).toBe(getConfig());
    vi.unstubAllEnvs();
  });
});
