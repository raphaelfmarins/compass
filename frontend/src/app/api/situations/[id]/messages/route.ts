import { badRequest, newMessage, parseBody, situationId as id, streamReply } from "@/lib/api/stream";

/** Follow-up or chip label; streams `progress`, then `message` or `error`. */
export async function POST(request: Request, { params }: { params: Promise<{ id: string }> }) {
  const situation = id.safeParse((await params).id);
  const body = await parseBody(request, newMessage);
  if (!situation.success || !body) return badRequest();
  return streamReply(`/situations/${situation.data}/messages`, body);
}
