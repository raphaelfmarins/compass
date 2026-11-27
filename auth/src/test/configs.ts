import type { Config } from "@/lib/config";

const base = {
  secret: "test-secret-that-is-at-least-32-characters",
  publicUrl: "http://localhost:3001",
  cookieName: "compass_access_token",
  allowedOrigins: ["http://localhost:3000"],
  refreshTokenTtlSeconds: 7 * 86_400,
  federatedDomains: {},
};

export const devConfig: Extract<Config, { mode: "dev" }> = {
  ...base,
  mode: "dev",
  devPassword: "compass-demo",
  accessTokenTtlSeconds: 3600,
};

export const cognitoConfig: Extract<Config, { mode: "cognito" }> = {
  ...base,
  cookieDomain: ".compass.vox-a.ai",
  mode: "cognito",
  cognito: {
    clientId: "client-1",
    clientSecret: "secret-1",
    issuer: "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_pool",
    region: "us-east-1",
    userPoolId: "us-east-1_pool",
    domain: "https://login.compass.vox-a.ai",
  },
};
