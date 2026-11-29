import { z } from "zod";
import type { Route } from "./api/types";
import { ROUTES } from "./api/types";

export type SituationsQuery = { route?: string | string[]; cursor?: string | string[] };

const situationsQuery = z.object({
  route: z.enum(ROUTES).optional().catch(undefined),
  cursor: z.string().optional().catch(undefined),
});

/**
 * All situations' URL params; anything unknown falls back to all routes and the first page. Server-side only, so Zod
 * stays out of the client bundle.
 */
export function parseSituationsQuery(query: SituationsQuery): { route?: Route; cursor?: string } {
  const { route, cursor } = situationsQuery.parse(query);
  return { ...(route && { route }), ...(cursor && { cursor }) };
}
