import NextAuth from "next-auth";
import Cognito from "next-auth/providers/cognito";
import Credentials from "next-auth/providers/credentials";
import { getConfig } from "@/lib/config";
import { authenticateWithPassword } from "@/lib/password-sign-in";

declare module "next-auth" {
  interface User {
    accessToken?: string;
    expiresAt?: number;
  }
  interface Session {
    accessToken?: string;
    expiresAt?: number;
  }
}

declare module "@auth/core/jwt" {
  interface JWT {
    accessToken?: string;
    expiresAt?: number;
  }
}

/** Session lifetime matches the access token's; there is no refresh yet. */
const SESSION_MAX_AGE_SECONDS = 3600;

export const { handlers, auth, signIn } = NextAuth(() => {
  const config = getConfig();
  return {
    trustHost: true,
    session: { strategy: "jwt", maxAge: SESSION_MAX_AGE_SECONDS },
    pages: { signIn: "/", error: "/" },
    providers: [
      Credentials({
        id: "password",
        credentials: { email: {}, password: {} },
        async authorize(credentials) {
          const token = await authenticateWithPassword(config, credentials);
          return token ? { accessToken: token.value, expiresAt: token.expiresAt } : null;
        },
      }),
      ...(config.mode === "cognito"
        ? [
            Cognito({
              clientId: config.cognito.clientId,
              clientSecret: config.cognito.clientSecret,
              issuer: config.cognito.issuer,
            }),
          ]
        : []),
    ],
    callbacks: {
      // Keep only the token in the (encrypted) session: no profile, email or picture.
      jwt({ token, user, account }) {
        if (account?.provider === "cognito") {
          return { sub: token.sub, accessToken: account.access_token, expiresAt: account.expires_at };
        }
        if (user) return { sub: token.sub, accessToken: user.accessToken, expiresAt: user.expiresAt };
        return token;
      },
      session({ session, token }) {
        return { expires: session.expires, accessToken: token.accessToken, expiresAt: token.expiresAt } as typeof session;
      },
    },
    // Error names only: Auth.js errors can carry emails or tokens in their details.
    logger: {
      error: (error) => console.error(`[auth] ${error.name}`),
      warn: (code) => console.warn(`[auth] ${code}`),
      debug: () => {},
    },
  };
});
