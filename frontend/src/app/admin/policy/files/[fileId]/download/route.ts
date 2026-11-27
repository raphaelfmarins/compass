import { downloadFile } from "@/lib/api/policy";

/** Proxies the download so the browser never calls the API: follows the API redirect to the presigned URL. */
export async function GET(_request: Request, { params }: { params: Promise<{ fileId: string }> }) {
  const { fileId } = await params;
  const response = await downloadFile(fileId);
  const location = response.headers.get("Location");
  if (location) return Response.redirect(location, 302);
  return new Response(response.body, { status: response.status, headers: { "Content-Type": "application/octet-stream" } });
}
