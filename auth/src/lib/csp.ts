type CspOptions = {
  nonce: string;
  development: boolean;
  /** Extra origins a sign-in form may end up at (Cognito hosted domain, Google). */
  formActionOrigins: readonly string[];
};

export function contentSecurityPolicy({ nonce, development, formActionOrigins }: CspOptions): string {
  return [
    "default-src 'self'",
    `script-src 'self' 'nonce-${nonce}' 'strict-dynamic'${development ? " 'unsafe-eval'" : ""}`,
    `style-src 'self' 'nonce-${nonce}'`,
    "img-src 'self' data:",
    "font-src 'self'",
    "connect-src 'self'",
    "object-src 'none'",
    "base-uri 'none'",
    ["form-action 'self'", ...formActionOrigins].join(" "),
    "frame-ancestors 'none'",
  ].join("; ");
}

export const GOOGLE_ACCOUNTS_ORIGIN = "https://accounts.google.com";
