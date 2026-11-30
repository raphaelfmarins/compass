import { useTranslations } from "next-intl";
import type { PolicyFile } from "@/lib/api/types";
import { draftProgress, stripState } from "@/lib/policy";
import { cn } from "@/lib/utils";

/**
 * The draft's status above the view tabs: processing, ready to publish, or ready with blocked files; files without
 * rules are counted. While the draft is being published, its publishing progress instead.
 */
export function StatusStrip({ files, publishProgress }: { files: PolicyFile[]; publishProgress?: number }) {
  const t = useTranslations("policy.progress");
  if (publishProgress !== undefined) {
    const label = t("publishing");
    return (
      <Strip label={t("label")}>
        <span className="shrink-0 text-sm font-semibold">{label}</span>
        <PercentBar label={label} percent={publishProgress} />
      </Strip>
    );
  }

  const progress = draftProgress(files);
  const state = stripState(progress);
  const { ready, blocked, noRules, total, percent } = progress;
  const label =
    state === "processing"
      ? t("processing", { ready, total })
      : state === "ready"
        ? t("readyToPublish", { total })
        : t("ready", { ready, total });

  return (
    <Strip label={t("label")}>
      <span className="shrink-0 text-sm font-semibold">
        {label}
        {state !== "processing" && noRules > 0 && (
          <>
            {" · "}
            <span className="text-draft-foreground">{t("noRules", { count: noRules })}</span>
          </>
        )}
        {blocked > 0 && (
          <>
            {" · "}
            <span className="text-removed-foreground">{t("blocked", { count: blocked })}</span>
          </>
        )}
      </span>
      {state === "blocked" ? (
        <span
          role="progressbar"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={Math.round((ready / total) * 100)}
          aria-label={t("blockedBar", { ready, total, blocked })}
          className="flex h-1.5 min-w-20 flex-auto gap-0.5 overflow-hidden rounded-full bg-muted"
        >
          <span className="block h-full bg-primary" style={{ width: `${Math.round((ready / total) * 100)}%` }} />
          <span className="block h-full flex-auto bg-destructive" />
        </span>
      ) : (
        <PercentBar label={label} percent={percent} done={state === "ready"} />
      )}
    </Strip>
  );
}

function Strip({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <section aria-label={label} className="flex min-h-11 items-center gap-4 rounded-xl border bg-card px-4 py-2">
      {children}
    </section>
  );
}

function PercentBar({ label, percent, done = false }: { label: string; percent: number; done?: boolean }) {
  return (
    <>
      <span
        role="progressbar"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        aria-label={label}
        className="block h-1.5 min-w-20 flex-auto overflow-hidden rounded-full bg-muted"
      >
        <span className={cn("block h-full rounded-full", done ? "bg-primary" : "bg-pending")} style={{ width: `${percent}%` }} />
      </span>
      <span className={cn("shrink-0 text-sm font-bold tabular-nums", done ? "text-primary" : "text-muted-foreground")}>{percent}%</span>
    </>
  );
}
