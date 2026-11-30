import { useTranslations } from "next-intl";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { useFileIssue } from "@/hooks/use-file-issue";
import type { PolicyFile } from "@/lib/api/types";
import { cn } from "@/lib/utils";

type BarProps = { value: number; label: string; done: boolean; failed?: boolean; className?: string };

export function ProgressBar({ value, label, done, failed, className }: BarProps) {
  return (
    <span
      role="progressbar"
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={value}
      aria-label={label}
      className={cn("block h-1 overflow-hidden rounded-full bg-muted", className)}
    >
      <span
        className={cn("block h-full rounded-full", failed ? "bg-destructive" : done ? "bg-primary" : "bg-pending")}
        style={{ width: `${failed ? 100 : value}%` }}
      />
    </span>
  );
}

/** Bar plus percentage for one file; a failed file shows "!" with the reason in a tooltip, a blocked one "Blocked". */
export function FileProgress({ file }: { file: PolicyFile }) {
  const t = useTranslations("policy.files");
  const issue = useFileIssue();
  const failed = file.status === "FAILED";
  const blocked = file.status === "BLOCKED";
  const done = file.status === "PROCESSED";
  const label = blocked
    ? t("blocked")
    : failed
      ? t("failed")
      : done
        ? t("ready")
        : file.status === "QUEUED"
          ? t("queued")
          : t("processing", { percent: file.progress });
  const pct = (
    <span
      className={cn(
        "text-right text-xs tabular-nums",
        blocked ? "w-[52px] font-bold text-removed-foreground" : "w-10 font-semibold",
        failed ? "text-removed-foreground" : done ? "text-primary" : !blocked && "text-muted-foreground",
      )}
    >
      {blocked ? t("blocked") : failed ? "!" : `${file.progress}%`}
    </span>
  );

  return (
    <span className="flex w-[150px] items-center gap-2">
      <ProgressBar
        value={failed || blocked ? 0 : file.progress}
        label={label}
        done={done}
        failed={failed || blocked}
        className="flex-1"
      />
      {failed ? (
        <Tooltip>
          <TooltipTrigger asChild>{pct}</TooltipTrigger>
          <TooltipContent>{issue(file)}</TooltipContent>
        </Tooltip>
      ) : (
        pct
      )}
    </span>
  );
}
