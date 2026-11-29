import { z } from "zod";
import { LANGUAGES } from "@/lib/api/types";
import { badRequest, parseBody, streamReply } from "@/lib/api/stream";

const versionId = z.uuid();
const previewRequest = z.object({
  location: z.string().regex(/^[A-Z]{2}-[A-Z0-9]{1,3}$/),
  language: z.enum(LANGUAGES),
  text: z.string().trim().min(1).max(4000),
  history: z
    .array(z.object({ role: z.enum(["MANAGER", "ASSISTANT"]), text: z.string().max(8000) }))
    .max(40)
    .optional(),
});

/** Admin preview of a version as a manager; stateless, nothing is saved. */
export async function POST(request: Request, { params }: { params: Promise<{ versionId: string }> }) {
  const id = versionId.safeParse((await params).versionId);
  const body = await parseBody(request, previewRequest);
  if (!id.success || !body) return badRequest();
  return streamReply(`/admin/policy/versions/${id.data}/preview`, body);
}
