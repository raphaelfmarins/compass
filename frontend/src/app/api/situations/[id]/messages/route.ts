import { z } from "zod";
import { badRequest, newMessage, parseBody, streamReply } from "@/lib/api/stream";

const id = z.uuid();

/** Follow-up or chip label; streams `progress`, then `message` or `error`. */
export async function POST(request: Request, { params }: { params: Promise<{ id: string }> }) {
  const situationId = id.safeParse((await params).id);
  const body = await parseBody(request, newMessage);
  if (!situationId.success || !body) return badRequest();
  return streamReply(`/situations/${situationId.data}/messages`, body);
}
