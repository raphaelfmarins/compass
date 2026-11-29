import "server-only";
import { cookies } from "next/headers";
import { z } from "zod";
import { requiredEnv } from "@/lib/auth";

export const newMessage = z.object({ text: z.string().trim().min(1).max(4000) });
export const situationId = z.uuid();
export const location = z.string().regex(/^[A-Z]{2}-[A-Z0-9]{1,3}$/);

/**
 * Forwards a reply request to the API asking for server-sent events and pipes the stream to the browser unchanged.
 * The token stays on the server; the browser only sees the events.
 */
export async function streamReply(path: string, body: unknown, method: "POST" | "PUT" = "POST"): Promise<Response> {
  const token = (await cookies()).get(requiredEnv("AUTH_COOKIE_NAME"))?.value;
  if (!token) return new Response(null, { status: 401 });
  const response = await fetch(`${requiredEnv("API_BASE_URL")}${path}`, {
    method,
    headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json", Accept: "text/event-stream" },
    body: JSON.stringify(body),
    cache: "no-store",
  });
  if (!response.ok || !response.body) return new Response(null, { status: response.status === 401 ? 401 : 502 });
  // A server (or mock) that ignores Accept answers JSON; the browser handles both.
  return new Response(response.body, {
    headers: {
      "Content-Type": response.headers.get("Content-Type") ?? "text/event-stream",
      "Cache-Control": "no-cache, no-transform",
      "X-Accel-Buffering": "no",
    },
  });
}

/** Parses a JSON body with a schema; undefined when it does not match. */
export async function parseBody<T>(request: Request, schema: z.ZodType<T>): Promise<T | undefined> {
  const parsed = schema.safeParse(await request.json().catch(() => undefined));
  return parsed.success ? parsed.data : undefined;
}

export const badRequest = () => new Response(null, { status: 400 });
