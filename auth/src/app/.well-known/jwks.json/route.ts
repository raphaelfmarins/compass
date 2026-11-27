import { getConfig } from "@/lib/config";
import { devJwks } from "@/lib/dev-tokens";

// The key lives in process memory, so this must never be prerendered.
export const dynamic = "force-dynamic";

/** Dev mode only: the public key the api uses to validate locally signed tokens (`JWT_JWK_SET_URI`). */
export async function GET() {
  if (getConfig().mode !== "dev") return new Response(null, { status: 404 });
  return Response.json(await devJwks(), { headers: { "Cache-Control": "public, max-age=300" } });
}
