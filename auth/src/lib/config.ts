import { z } from "zod";

const list = (value: string) =>
  value
    .split(",")
    .map((item) => item.trim())
    .filter(Boolean);

const origin = z.url({ protocol: /^https?$/ }).transform((value) => new URL(value).origin);

const positiveInt = (fallback: number) => z.coerce.number().int().positive().default(fallback);

/** `acme.com=Google-Acme,beta.io=Google-Beta`: email domain → Cognito identity provider name. */
const federatedDomains = z
  .string()
  .default("")
  .transform((value, ctx) => {
    const entries = list(value).map((entry) => entry.split("=").map((part) => part.trim()));
    if (entries.some((parts) => parts.length !== 2 || !parts[0] || !parts[1])) {
      ctx.addIssue({ code: "custom", message: "Use domain=IdentityProvider pairs separated by commas" });
      return z.NEVER;
    }
    return Object.fromEntries(entries.map(([domain, provider]) => [domain.toLowerCase(), provider]));
  });

/** `https://cognito-idp.<region>.amazonaws.com/<user pool id>` */
const cognitoIssuer = /^https:\/\/cognito-idp\.([a-z0-9-]+)\.amazonaws\.com\/([\w-]+)$/;

const common = z.object({
  AUTH_SECRET: z.string().min(32),
  AUTH_URL: origin,
  AUTH_COOKIE_NAME: z.string().regex(/^[A-Za-z0-9_-]+$/),
  AUTH_COOKIE_DOMAIN: z.string().optional(),
  AUTH_ALLOWED_ORIGINS: z.string().transform(list).pipe(z.array(origin).min(1)),
  AUTH_REFRESH_TOKEN_TTL_DAYS: positiveInt(7),
});

const dev = common.extend({
  AUTH_MODE: z.literal("dev"),
  AUTH_DEV_PASSWORD: z.string().min(8),
  AUTH_ACCESS_TOKEN_TTL_MINUTES: positiveInt(60),
});

const cognito = common.extend({
  AUTH_MODE: z.literal("cognito"),
  AUTH_COGNITO_ID: z.string().min(1),
  AUTH_COGNITO_SECRET: z.string().optional(),
  AUTH_COGNITO_ISSUER: z.string().regex(cognitoIssuer),
  AUTH_COGNITO_DOMAIN: origin,
  AUTH_FEDERATED_DOMAINS: federatedDomains,
});

const schema = z.discriminatedUnion("AUTH_MODE", [dev, cognito]);

export type CognitoConfig = {
  clientId: string;
  clientSecret?: string;
  issuer: string;
  region: string;
  userPoolId: string;
  domain: string;
};

export type Config = {
  secret: string;
  publicUrl: string;
  cookieName: string;
  cookieDomain?: string;
  allowedOrigins: string[];
  refreshTokenTtlSeconds: number;
  federatedDomains: Record<string, string>;
} & (
  | { mode: "dev"; devPassword: string; accessTokenTtlSeconds: number }
  | { mode: "cognito"; cognito: CognitoConfig }
);

export function parseConfig(env: Record<string, string | undefined>): Config {
  const parsed = schema.safeParse(env);
  if (!parsed.success) {
    const fields = parsed.error.issues.map((issue) => issue.path.join(".")).join(", ");
    throw new Error(`Invalid auth configuration: ${fields}`);
  }
  const value = parsed.data;
  const base = {
    secret: value.AUTH_SECRET,
    publicUrl: value.AUTH_URL,
    cookieName: value.AUTH_COOKIE_NAME,
    cookieDomain: value.AUTH_COOKIE_DOMAIN || undefined,
    allowedOrigins: value.AUTH_ALLOWED_ORIGINS,
    refreshTokenTtlSeconds: value.AUTH_REFRESH_TOKEN_TTL_DAYS * 86_400,
  };
  if (value.AUTH_MODE === "dev") {
    return {
      ...base,
      mode: "dev",
      devPassword: value.AUTH_DEV_PASSWORD,
      accessTokenTtlSeconds: value.AUTH_ACCESS_TOKEN_TTL_MINUTES * 60,
      federatedDomains: {},
    };
  }
  const [, region, userPoolId] = cognitoIssuer.exec(value.AUTH_COGNITO_ISSUER)!;
  return {
    ...base,
    mode: "cognito",
    federatedDomains: value.AUTH_FEDERATED_DOMAINS,
    cognito: {
      clientId: value.AUTH_COGNITO_ID,
      clientSecret: value.AUTH_COGNITO_SECRET || undefined,
      issuer: value.AUTH_COGNITO_ISSUER,
      region,
      userPoolId,
      domain: value.AUTH_COGNITO_DOMAIN,
    },
  };
}

let cached: Config | undefined;

/** Read lazily so `next build` does not need runtime configuration. */
export function getConfig(): Config {
  cached ??= parseConfig(process.env);
  return cached;
}
