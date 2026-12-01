import { Clock, Eye } from "lucide-react";
import Link from "next/link";
import { getLocale, getTranslations } from "next-intl/server";
import { LinkPending } from "@/components/policy/navigation-pending";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { PolicyFile, PolicyVersion } from "@/lib/api/types";
import { countryName, formatDay } from "@/lib/format";
import { draftProgress, isSettled, rolloutStatus, type Timeline } from "@/lib/policy";
import { policyHref, previewHref } from "@/lib/policy-url";
import { cn } from "@/lib/utils";

type Props = { timeline: Timeline; selectedId: string; draftFiles: PolicyFile[] };

export async function VersionTimeline({ timeline, selectedId, draftFiles }: Props) {
  const t = await getTranslations("policy.timeline");
  const locale = await getLocale();
  const day = (iso: string) => formatDay(iso, locale);
  const { previous, live, draft } = timeline;
  const published = (version: PolicyVersion, plain: "published" | "since") => {
    const date = day(version.publishedAt ?? version.createdAt);
    return version.publishedBy ? t(`${plain}By`, { date, name: version.publishedBy }) : t(plain, { date });
  };

  const progress = draftProgress(draftFiles);
  const lastEdited = draftFiles.map((f) => f.uploadedAt).sort().at(-1) ?? draft?.createdAt;

  return (
    <nav aria-label={t("label")} className="flex flex-wrap items-stretch gap-2">
      {previous && (
        <Card version={previous} selected={previous.id === selectedId} tone="previous" label={t("previous")}>
          {published(previous, "published")}
        </Card>
      )}
      {previous && <Arrow />}
      {live && (
        <Card
          version={live}
          selected={live.id === selectedId}
          tone="live"
          label={t("live")}
          status={live.status === "ROLLING_OUT" ? <RolloutState version={live} locale={locale} /> : undefined}
        >
          {published(live, "since")}
        </Card>
      )}
      {live && <Arrow />}
      {draft ? (
        <Card
          version={draft}
          selected={draft.id === selectedId}
          tone="draft"
          label={t("draft")}
          status={
            draft.publishProgress !== undefined ? (
              <Hint tip={t("publishingTip", { percent: draft.publishProgress })}>{t("publishing")}</Hint>
            ) : isSettled(progress) ? (
              t("ready")
            ) : (
              <Hint tip={t("processingTip", progress)}>{t("processing")}</Hint>
            )
          }
        >
          {lastEdited && t("edited", { date: day(lastEdited) })}
        </Card>
      ) : (
        <div className="flex min-w-0 flex-[1_1_180px] flex-col gap-0.5 rounded-xl border border-dashed border-pending px-3.5 py-2.5 text-muted-foreground">
          <span className="text-xs font-semibold tracking-wider uppercase">{t("draft")}</span>
          <span className="text-sm">{t("noDraft")}</span>
        </div>
      )}
    </nav>
  );
}

const TONES = {
  previous: "border-2 border-previous bg-muted",
  live: "border-2 border-primary bg-accent text-accent-foreground",
  draft: "border-2 border-draft bg-draft-soft text-draft-foreground",
};

type CardProps = {
  version: PolicyVersion;
  selected: boolean;
  tone: keyof typeof TONES;
  label: string;
  status?: React.ReactNode;
  children: React.ReactNode;
};

async function Card({ version, selected, tone, label, status, children }: CardProps) {
  const t = await getTranslations("policy.preview");
  return (
    <div className="relative flex min-w-0 flex-[1_1_180px]">
      <Link
        href={policyHref({}, { v: version.id })}
        prefetch
        aria-current={selected ? "page" : undefined}
        className={cn(
          "flex min-w-0 flex-1 flex-col gap-0.5 rounded-xl py-2.5 pr-11 pl-3.5 transition-shadow hover:shadow-[0_0_0_3px_rgba(22,33,28,0.10)]",
          selected ? TONES[tone] : "border bg-card",
        )}
      >
        <span className={cn("flex items-center gap-1.5 text-xs tracking-wider uppercase", selected ? "font-bold" : "font-semibold text-muted-foreground")}>
          {label}
          {status && <> · {status}</>}
          {!selected && <LinkPending spinner />}
        </span>
        <span className={cn("text-sm", selected && "font-semibold")}>{children}</span>
      </Link>
      <Tooltip>
        <TooltipTrigger asChild>
          <Link
            href={previewHref(version.id)}
            aria-label={`${t("open")} · ${label}`}
            className="absolute top-1.5 right-1.5 flex size-8 items-center justify-center rounded-lg text-muted-foreground hover:bg-card hover:text-foreground"
          >
            <Eye className="size-4" aria-hidden />
          </Link>
        </TooltipTrigger>
        <TooltipContent>{t("open")}</TooltipContent>
      </Tooltip>
    </div>
  );
}

async function RolloutState({ version, locale }: { version: PolicyVersion; locale: string }) {
  const t = await getTranslations("policy.timeline");
  const status = rolloutStatus(version);
  const lines = version.countries.map((c) =>
    c.state === "SCHEDULED" && c.activatesAt
      ? t("countryScheduled", { country: countryName(c.country, locale), date: formatDay(c.activatesAt, locale) })
      : t("countryLive", { country: countryName(c.country, locale) }),
  );
  return (
    <Hint tip={lines.join("\n")}>
      <Clock className="size-3.5" aria-hidden />
      {t("rollingOut", { live: status.live, total: status.total })}
    </Hint>
  );
}

function Hint({ tip, children }: { tip: string; children: React.ReactNode }) {
  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <span className="inline-flex cursor-help items-center gap-1 underline decoration-dotted underline-offset-3">
          {children}
          <span className="sr-only">{tip}</span>
        </span>
      </TooltipTrigger>
      <TooltipContent className="max-w-64 whitespace-pre-line normal-case tracking-normal">{tip}</TooltipContent>
    </Tooltip>
  );
}

function Arrow() {
  return (
    <span aria-hidden className="self-center text-pending max-sm:hidden">
      →
    </span>
  );
}
