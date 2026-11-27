import { getConfig, parseConfig } from "./config";

const secret = "test-secret-that-is-at-least-32-characters";

const common = {
  AUTH_SECRET: secret,
  AUTH_URL: "http://localhost:3001",
  AUTH_COOKIE_NAME: "compass_access_token",
  AUTH_ALLOWED_ORIGINS: "http://localhost:3000/, https://compass.vox-a.ai",
};

const devEnv = { ...common, AUTH_MODE: "dev", AUTH_DEV_PASSWORD: "compass-demo" };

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
  it("reads dev mode with default lifetimes and no federation", () => {
    expect(parseConfig({ ...devEnv, AUTH_COOKIE_DOMAIN: "" })).toEqual({
      mode: "dev",
      secret,
      publicUrl: "http://localhost:3001",
      cookieName: "compass_access_token",
      cookieDomain: undefined,
      allowedOrigins: ["http://localhost:3000", "https://compass.vox-a.ai"],
      refreshTokenTtlSeconds: 604_800,
      accessTokenTtlSeconds: 3600,
      devPassword: "compass-demo",
      federatedDomains: {},
    });
  });

  it("reads configured lifetimes", () => {
    expect(
      parseConfig({ ...devEnv, AUTH_ACCESS_TOKEN_TTL_MINUTES: "15", AUTH_REFRESH_TOKEN_TTL_DAYS: "1" }),
    ).toMatchObject({ accessTokenTtlSeconds: 900, refreshTokenTtlSeconds: 86_400 });
  });

  it("reads cognito mode, deriving region and pool from the issuer", () => {
    expect(parseConfig(cognitoEnv)).toMatchObject({
      mode: "cognito",
      cookieDomain: ".compass.vox-a.ai",
      federatedDomains: { "acme.com": "Google-Acme", "beta.io": "Google-Beta" },
      cognito: {
        clientId: "client-1",
        clientSecret: "secret-1",
        issuer: cognitoEnv.AUTH_COGNITO_ISSUER,
        region: "us-east-1",
        userPoolId: "us-east-1_pool",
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
    ["short secret", { ...devEnv, AUTH_SECRET: "short" }],
    ["short dev password", { ...devEnv, AUTH_DEV_PASSWORD: "short" }],
    ["zero lifetime", { ...devEnv, AUTH_REFRESH_TOKEN_TTL_DAYS: "0" }],
    ["no allowed origins", { ...devEnv, AUTH_ALLOWED_ORIGINS: " , " }],
    ["bad origin", { ...devEnv, AUTH_ALLOWED_ORIGINS: "ftp://x" }],
    ["bad cookie name", { ...devEnv, AUTH_COOKIE_NAME: "a;b" }],
    ["non-Cognito issuer", { ...cognitoEnv, AUTH_COGNITO_ISSUER: "https://example.com/pool" }],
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
    for (const [key, value] of Object.entries(devEnv)) vi.stubEnv(key, value);
    expect(getConfig()).toBe(getConfig());
    vi.unstubAllEnvs();
  });
});
