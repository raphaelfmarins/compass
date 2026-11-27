/** Liveness probe for the load balancer and the container smoke test; needs no session. */
export function GET() {
  return new Response("ok");
}
