const ID_SEGMENT = /^([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|\d+)$/i;

/** URL safe for telemetry: no query, hash or ids (version, file and group ids, emails live in the query or path). */
export function sanitizeUrl(raw: string): string {
  try {
    const url = new URL(raw);
    const path = url.pathname
      .split("/")
      .map((segment) => (ID_SEGMENT.test(segment) || segment.includes("@") || segment.includes("%40") ? ":id" : segment))
      .join("/");
    return `${url.origin}${path}`;
  } catch {
    return "";
  }
}
