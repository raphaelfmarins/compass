import { useTranslations } from "next-intl";
import type { PolicyFile } from "@/lib/api/types";
import { canPublish, draftProgress } from "@/lib/policy";
import { cn } from "@/lib/utils";
import { ProgressBar } from "./progress";

export function DraftProgressBar({ files }: { files: PolicyFile[] }) {
  const t = useTranslations("policy.progress");
  const progress = draftProgress(files);
  const ready = canPublish(files);
  const label = ready ? t("ready", progress) : t("processing", progress);

  return (
    <section className="flex min-w-0 flex-auto flex-col gap-2 rounded-xl border bg-card px-4 py-3.5">
      <div className="flex flex-wrap items-baseline justify-between gap-2 text-sm">
        <span className="font-semibold">{label}</span>
        <span className={cn("font-bold tabular-nums", ready ? "text-primary" : "text-muted-foreground")}>{progress.percent}%</span>
      </div>
      <ProgressBar value={progress.percent} label={label} done={ready} className="h-1.5" />
    </section>
  );
}
