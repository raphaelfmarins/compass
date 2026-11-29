import { z } from "zod";
import { badRequest, location, parseBody, situationId as id, streamReply } from "@/lib/api/stream";

const contextUpdate = z
  .object({ contractType: z.string().trim().min(1).max(60).optional(), location: location.optional() })
  .refine((update) => update.contractType !== undefined || update.location !== undefined);

/** The pencil: corrects contract or location, then streams the re-answer like a follow-up. */
export async function POST(request: Request, { params }: { params: Promise<{ id: string }> }) {
  const situation = id.safeParse((await params).id);
  const body = await parseBody(request, contextUpdate);
  if (!situation.success || !body) return badRequest();
  return streamReply(`/situations/${situation.data}/context`, body, "PUT");
}
