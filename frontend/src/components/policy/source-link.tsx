import type { Rule } from "@/lib/api/types";
import { sourceLabel } from "@/lib/format";

export function downloadHref(fileId: string) {
  return `/admin/policy/files/${fileId}/download`;
}

export function SourceLink({ source }: { source: Rule["source"] }) {
  return (
    <a
      href={downloadHref(source.fileId)}
      className="rounded-lg border border-input bg-background px-2 py-0.5 text-xs font-medium text-primary no-underline hover:underline"
    >
      {sourceLabel(source)}
    </a>
  );
}
