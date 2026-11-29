import { badRequest, newMessage, parseBody, streamReply } from "@/lib/api/stream";

/** Starts a situation; streams `situation`, `progress`, then `message` or `error`. */
export async function POST(request: Request) {
  const body = await parseBody(request, newMessage);
  return body ? streamReply("/situations", body) : badRequest();
}
