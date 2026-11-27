/** Request header the proxy sets with the public URL of the page being requested. */
export const RETURN_TO_HEADER = "x-compass-return-to";

/** Internal query params Next adds to RSC requests; never part of a URL to come back to. */
const INTERNAL_PARAMS = ["_rsc"];

/** Sign-in URL of the auth service; `returnTo` brings the user back after signing in (auth/README.md). */
export function signInUrl(authUrl: string, returnTo?: string | null): string {
  const url = new URL(authUrl);
  if (returnTo) url.searchParams.set("returnTo", returnTo);
  return url.toString();
}

/** Public URL of a request, honouring the load balancer's forwarded host and protocol. */
export function publicUrl(requestUrl: string, headers: Headers): string {
  const url = new URL(requestUrl);
  const host = headers.get("x-forwarded-host")?.split(",")[0].trim();
  const proto = headers.get("x-forwarded-proto")?.split(",")[0].trim();
  if (host) {
    url.port = "";
    url.host = host;
  }
  if (proto) url.protocol = `${proto}:`;
  for (const param of INTERNAL_PARAMS) url.searchParams.delete(param);
  return url.toString();
}
