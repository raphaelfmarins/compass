import { exportJWK, generateKeyPair, SignJWT } from "jose";
import { NextRequest } from "next/server";
import { getAuth } from "@/auth";
import { decryptRefreshToken } from "@/lib/session-cookies";
import { handoffPath } from "@/lib/return-to";
import { cognitoConfig } from "@/test/configs";
import { GET } from "./[...all]/route";

vi.mock("@/lib/config", () => ({ getConfig: () => cognitoConfig }));

const AUTH = "http://localhost:3001";
const RETURN_TO = "http://localhost:3000/admin/policy";

/** `name=value` pairs from Set-Cookie headers, skipping deletions. */
const cookieHeader = (response: Response) =>
  response.headers
    .getSetCookie()
    .map((cookie) => cookie.split(";")[0])
    .filter((pair) => !pair.endsWith("="))
    .join("; ");

async function cognitoTokenEndpoint() {
  const { privateKey, publicKey } = await generateKeyPair("RS256");
  const jwk = { ...(await exportJWK(publicKey)), kid: "k1", alg: "RS256" };
  const now = Math.floor(Date.now() / 1000);
  const idToken = await new SignJWT({ email: "ana@acme.com", name: "Ana", email_verified: true })
    .setProtectedHeader({ alg: "RS256", kid: "k1" })
    .setIssuer(cognitoConfig.cognito.issuer)
    .setAudience(cognitoConfig.cognito.clientId)
    .setSubject("user-1")
    .setIssuedAt(now)
    .setExpirationTime(now + 3600)
    .sign(privateKey);

  return vi.spyOn(globalThis, "fetch").mockImplementation(async (input) => {
    const url = String(input instanceof Request ? input.url : input);
    if (url.endsWith("/oauth2/token")) {
      return Response.json({
        access_token: "cognito-access",
        refresh_token: "cognito-refresh",
        id_token: idToken,
        expires_in: 3600,
        token_type: "Bearer",
      });
    }
    if (url.endsWith("/.well-known/jwks.json")) return Response.json({ keys: [jwk] });
    return new Response(null, { status: 404 });
  });
}

afterEach(() => vi.restoreAllMocks());

describe("federated sign-in through Better Auth", () => {
  it("sends the user to the customer's Google via Cognito, then hands the tokens to the Compass cookies", async () => {
    const fetchSpy = await cognitoTokenEndpoint();

    const start = await getAuth().api.signInSocial({
      body: {
        provider: "cognito",
        callbackURL: handoffPath(RETURN_TO),
        additionalParams: { identity_provider: "Google-Acme", login_hint: "ana@acme.com" },
        disableRedirect: true,
      },
      headers: new Headers(),
      asResponse: true,
    });
    const authorize = new URL((await start.json()).url);
    expect(authorize.origin + authorize.pathname).toBe("https://login.compass.vox-a.ai/oauth2/authorize");
    expect(authorize.searchParams.get("identity_provider")).toBe("Google-Acme");
    expect(authorize.searchParams.get("login_hint")).toBe("ana@acme.com");
    expect(authorize.searchParams.get("code_challenge_method")).toBe("S256");

    const callback = await GET(
      new NextRequest(`${AUTH}/api/auth/callback/cognito?code=abc&state=${authorize.searchParams.get("state")}`, {
        headers: { cookie: cookieHeader(start) },
      }),
    );
    expect(callback.status).toBe(302);
    expect(fetchSpy.mock.calls.some(([input]) => String(input).endsWith("/oauth2/token"))).toBe(true);
    const handoffUrl = new URL(callback.headers.get("location")!, AUTH);
    expect(handoffUrl.pathname).toBe("/api/auth/handoff");

    const handoff = await GET(new NextRequest(handoffUrl, { headers: { cookie: cookieHeader(callback) } }));

    expect(handoff.status).toBe(302);
    expect(handoff.headers.get("location")).toBe(RETURN_TO);
    const cookies = handoff.headers.getSetCookie();
    expect(cookies.find((c) => c.startsWith("compass_access_token="))).toMatch(
      /^compass_access_token=cognito-access;.*Domain=\.compass\.vox-a\.ai/,
    );
    const refresh = cookies.find((c) => c.startsWith("compass_refresh_token="))!;
    expect(refresh).toMatch(/Path=\/session/);
    expect(await decryptRefreshToken(refresh.split(";")[0].split("=")[1], cognitoConfig.secret)).toBe("cognito-refresh");
    expect(cookies.filter((c) => c.startsWith("better-auth.")).every((c) => /Max-Age=0/.test(c))).toBe(true);
  });

  it("sends a handoff without Better Auth's account cookie to the sign-in page", async () => {
    const response = await GET(new NextRequest(`${AUTH}${handoffPath(RETURN_TO)}`));
    expect(new URL(response.headers.get("location")!).pathname).toBe("/sign-in");
  });

  it("exposes no other Better Auth endpoint", async () => {
    for (const path of ["/api/auth/get-session", "/api/auth/list-accounts", "/api/auth/get-access-token"]) {
      expect((await GET(new NextRequest(`${AUTH}${path}`))).status).toBe(404);
    }
  });
});
