"use client";

import { ChevronDown, ChevronRight, FileText, Hash, Heart, Link2, Mail, Pencil } from "lucide-react";
import Link from "next/link";
import { useLocale, useTranslations } from "next-intl";
import { useState } from "react";
import { Logo } from "@/components/logo";
import { TranslationNote } from "@/components/translation-note";
import type { AssistantMessage, PolicyCheck, Source, Trace } from "@/lib/api/types";
import { formatDate } from "@/lib/format";
import type { ProgressStep } from "@/lib/manager";
import { cn } from "@/lib/utils";
import { CHIP } from "./situation-dialogs";
import { MessageActions, type ActionsMode } from "./message-actions";
import { useContextLine } from "./situation-meta";

export function ManagerBubble({ text }: { text: string }) {
  return (
    <p className="max-w-[82%] self-end rounded-[16px_16px_4px_16px] bg-primary px-3.5 py-3 text-[15px] leading-[22px] whitespace-pre-wrap text-primary-foreground">
      {text}
    </p>
  );
}

/**
 * While the reply streams: one line with the current pipeline step, replaced by the next step and then by the
 * answer. The pulse stops for prefers-reduced-motion.
 */
export function Progress({ step = "CONTEXT" }: { step?: ProgressStep }) {
  const t = useTranslations("manager.progress");
  return (
    <div className="flex items-center gap-3" role="status" aria-live="polite">
      <Logo size={24} />
      <span key={step} className="animate-pulse text-sm text-muted-foreground motion-reduce:animate-none">
        {t(step)}
      </span>
    </div>
  );
}

/** Where a source chip leads: the manager's source page, or the admin file download in Preview. */
export type SourceLink = { href: string; newTab?: boolean };
export type SourceHref = (source: Source) => SourceLink | undefined;

type ReplyProps = {
  message: AssistantMessage;
  sourceHref: SourceHref;
  actions: ActionsMode;
  /** Chip label already sent as the answer to this question. */
  chosen?: string;
  onChoose?: (label: string) => void;
  onEditContext?: () => void;
};

/** An assistant reply: small talk, a clarifying question with chips, or the structured answer. Actions sit under it. */
export function AssistantReply({ message, sourceHref, actions, chosen, onChoose, onEditContext }: ReplyProps) {
  const t = useTranslations("manager");
  return (
    <div className="flex items-start gap-3">
      <Logo size={24} />
      <div className="flex min-w-0 flex-1 flex-col gap-2.5 pt-px text-[15px] leading-[23px]">
        {message.kind === "SMALL_TALK" && message.smallTalk ? (
          <p>{t(`smallTalk.${message.smallTalk}`)}</p>
        ) : message.kind === "CLARIFY" && message.clarify ? (
          <>
            <p>{message.clarify.question}</p>
            <Translated original={originalOf(message, "CLARIFY_QUESTION")} />
            <div role="group" aria-label={t("situation.quickReplies")} className="flex flex-wrap gap-2">
              {message.clarify.options.map((option) => (
                <button
                  key={option.value}
                  type="button"
                  aria-pressed={chosen === option.label}
                  disabled={chosen !== undefined || !onChoose}
                  onClick={() => onChoose?.(option.label)}
                  className={cn(CHIP, "font-medium disabled:cursor-default")}
                >
                  {option.label}
                </button>
              ))}
            </div>
          </>
        ) : (
          <Answer message={message} sourceHref={sourceHref} onEditContext={onEditContext} />
        )}
        <MessageActions message={message} mode={actions} />
      </div>
    </div>
  );
}

function Answer({ message, sourceHref, onEditContext }: Omit<ReplyProps, "actions" | "chosen" | "onChoose">) {
  const t = useTranslations("manager.answer");
  const contact = message.hrContact;
  const trace = message.trace && (
    <TraceToggle trace={message.trace} originalOf={(field, index) => originalOf(message, field, index)} sourceHref={sourceHref} onEditContext={onEditContext} />
  );
  if (message.notCovered) {
    // Nothing to answer from: a plain message, its sources and HR's contact, without the answer sections.
    return (
      <>
        <p>{message.verdict}</p>
        <Translated original={originalOf(message, "VERDICT")} />
        <Sources sources={message.sources} sourceHref={sourceHref} />
        {contact && (
          <div>
            <p>
              {contact.text} <ContactChips contact={contact} />
            </p>
            <Translated original={originalOf(message, "HR_CONTACT")} />
          </div>
        )}
        {trace}
      </>
    );
  }
  const hasSteps = (message.nextSteps?.length ?? 0) > 0 || contact;
  return (
    <>
      <p>
        <strong>{message.verdict}</strong>
      </p>
      <Translated original={originalOf(message, "VERDICT")} />
      {message.why && (
        <p>
          <strong>{t("why")}</strong> {message.why}
        </p>
      )}
      <Translated original={originalOf(message, "WHY")} />
      <Sources sources={message.sources} sourceHref={sourceHref} />
      {hasSteps && (
        <>
          <p className="font-semibold">{t("nextSteps")}</p>
          <ul className="flex list-disc flex-col gap-1.5 pl-5">
            {contact && (
              <li>
                {contact.text} <ContactChips contact={contact} />
                <Translated original={originalOf(message, "HR_CONTACT")} />
              </li>
            )}
            {message.nextSteps?.map((step, index) => (
              <li key={step}>
                {step}
                <Translated original={originalOf(message, "NEXT_STEP", index)} />
              </li>
            ))}
          </ul>
        </>
      )}
      {message.wellbeing && (
        <p className="flex gap-2 text-sm leading-[21px] text-[#2c365f]">
          <Heart className="mt-0.5 size-4 shrink-0" aria-hidden />
          {message.wellbeing}
        </p>
      )}
      <Translated original={originalOf(message, "WELLBEING")} />
      {message.hrMessage && <HrMessage text={message.hrMessage} />}
      <Translated original={originalOf(message, "HR_MESSAGE")} />
      {trace}
    </>
  );
}

type Original = NonNullable<AssistantMessage["originals"]>[number];
type OriginalOf = (field: Original["field"], index?: number) => Original | undefined;

/** The original of a reply text Compass translated into the manager's language; [index] for a text in a list. */
function originalOf(message: AssistantMessage, field: Original["field"], index?: number): Original | undefined {
  return message.originals?.find((original) => original.field === field && (original.index ?? undefined) === index);
}

function Translated({ original }: { original?: Original }) {
  return original ? <TranslationNote from={original.from} original={original.text} /> : null;
}

function Sources({ sources, sourceHref }: { sources?: Source[]; sourceHref: SourceHref }) {
  if (!sources?.length) return null;
  return (
    <div className="flex flex-wrap gap-2">
      {sources.map((source) => (
        <SourceChip key={source.label} source={source} link={sourceHref(source)} />
      ))}
    </div>
  );
}

function ContactChips({ contact }: { contact: NonNullable<AssistantMessage["hrContact"]> }) {
  return (
    <span>
      {contact.emails?.map((email) => (
        <a key={email} href={`mailto:${email}`} className={cn(CONTACT_CHIP, "mr-1.5")}>
          <Mail className="size-3.5" aria-hidden />
          {email}
        </a>
      ))}
      {contact.links?.map((link) => (
        <a key={link} href={link} target="_blank" rel="noopener noreferrer" className={cn(CONTACT_CHIP, "mr-1.5")}>
          <Link2 className="size-3.5" aria-hidden />
          {linkLabel(link)}
        </a>
      ))}
      {contact.channels?.map((channel) => (
        <span key={channel} className={cn(CONTACT_CHIP, "mr-1.5 text-secondary-foreground")}>
          <Hash className="size-3.5" aria-hidden />
          {channel.replace(/^#/, "")}
        </span>
      ))}
    </span>
  );
}

const CONTACT_CHIP =
  "inline-flex min-h-7 items-center gap-1.5 rounded-lg border border-input bg-background px-2.5 align-middle text-[13px] font-medium text-primary";

/** Host and path of a contact link, e.g. "chat.example/people-br". */
function linkLabel(link: string): string {
  try {
    const url = new URL(link);
    return `${url.host}${url.pathname === "/" ? "" : url.pathname}`;
  } catch {
    return link;
  }
}

export function SourceChip({ source, link }: { source: Source; link?: SourceLink }) {
  const className =
    "flex min-h-8 items-center gap-1.5 rounded-lg border border-input bg-background px-2.5 text-[13px] font-medium text-primary";
  const content = (
    <>
      <FileText className="size-3.5 shrink-0" aria-hidden />
      {source.label}
    </>
  );
  return link ? (
    <Link
      href={link.href}
      prefetch={false}
      {...(link.newTab && { target: "_blank", rel: "noopener" })}
      className={cn(className, "hover:bg-muted")}
    >
      {content}
    </Link>
  ) : (
    <span className={className}>{content}</span>
  );
}

function HrMessage({ text }: { text: string }) {
  const t = useTranslations("manager.answer");
  const [copied, setCopied] = useState(false);
  return (
    <div className="flex flex-col overflow-hidden rounded-xl border bg-background">
      <div className="flex items-center justify-between gap-2 border-b bg-muted py-1 pr-1.5 pl-3">
        <span className="text-xs font-semibold text-secondary-foreground">{t("hrMessage")}</span>
        <button
          type="button"
          onClick={() => void navigator.clipboard.writeText(text).then(() => setCopied(true))}
          className="flex h-[30px] items-center gap-1.5 rounded-lg px-2.5 text-[13px] font-semibold text-primary hover:bg-card"
        >
          {copied ? t("copied") : t("copy")}
        </button>
      </div>
      <pre className="p-3 font-mono text-[13px] leading-5 whitespace-pre-wrap">{text}</pre>
    </div>
  );
}

const STEP_LABEL = "text-xs font-semibold tracking-wider text-muted-foreground uppercase";

const STATUS_STYLE: Record<PolicyCheck["status"], string> = {
  APPLIED: "bg-accent text-primary",
  OVERRIDDEN: "bg-[#eceff8] text-[#3c4a86]",
  NOT_APPLICABLE: "bg-muted text-secondary-foreground",
};

/** "How Compass got here": collapsed traceability under the answer. */
function TraceToggle({
  trace,
  originalOf,
  sourceHref,
  onEditContext,
}: {
  trace: Trace;
  originalOf: OriginalOf;
  sourceHref: SourceHref;
  onEditContext?: () => void;
}) {
  const t = useTranslations("manager");
  const locale = useLocale();
  const contextLine = useContextLine();
  const [open, setOpen] = useState(false);
  const Chevron = open ? ChevronDown : ChevronRight;
  const rule = trace.ruleApplied;
  const ruleMeta = [
    rule?.versionNumber !== undefined && rule.effectiveAt
      ? t("trace.ruleMeta", { version: rule.versionNumber, date: formatDate(rule.effectiveAt, locale) })
      : undefined,
    rule?.language && t("source.original", { language: rule.language }),
  ].filter(Boolean);
  return (
    <div className="flex flex-col gap-2.5 border-t border-muted pt-1">
      <button
        type="button"
        aria-expanded={open}
        onClick={() => setOpen(!open)}
        className="flex min-h-11 items-center gap-1 self-start text-sm font-semibold text-primary"
      >
        {t("trace.toggle")}
        <Chevron className="size-4" aria-hidden />
      </button>
      {open && (
        <ol className="flex flex-col gap-3.5">
          {trace.appliesTo && (
            <li className="flex flex-col gap-1">
              <span className={STEP_LABEL}>{t("trace.appliesTo")}</span>
              <span className="flex items-center gap-1 text-sm">
                {contextLine(trace.appliesTo)}
                {onEditContext && <EditContextButton onClick={onEditContext} />}
              </span>
            </li>
          )}
          <li className="flex flex-col gap-1.5">
            <span className={STEP_LABEL}>{t("trace.checked")}</span>
            {trace.policiesChecked.map((check, index) => (
              <div key={check.label} className="flex flex-col gap-1">
                <div className="flex items-start justify-between gap-2.5 text-sm">
                  <SourceChip source={check.source ?? { label: check.label }} link={check.source && sourceHref(check.source)} />
                  <span className={cn("shrink-0 rounded-[10px] px-2 py-0.5 text-xs font-semibold", STATUS_STYLE[check.status])}>
                    {t(`trace.status.${check.status}`)}
                    {check.note && ` · ${check.note}`}
                  </span>
                </div>
                <Translated original={originalOf("OVERRIDDEN_BECAUSE", index)} />
              </div>
            ))}
          </li>
          {rule && (
            <li className="flex flex-col gap-1.5">
              <span className={STEP_LABEL}>{t("trace.rule")}</span>
              <p lang={rule.language} className="border-l-[3px] border-[#9fd3c2] pl-2.5 text-sm leading-[21px] text-secondary-foreground italic">
                “{rule.quote}”
              </p>
              {ruleMeta.length > 0 && <span className="text-[13px] text-muted-foreground">{ruleMeta.join(" · ")}</span>}
              <div className="flex">
                <SourceChip source={rule.source} link={sourceHref(rule.source)} />
              </div>
            </li>
          )}
          {trace.assumptions.length > 0 && (
            <li className="flex flex-col gap-1">
              <span className={STEP_LABEL}>{t("trace.assumed")}</span>
              {trace.assumptions.map((assumption, index) => (
                <div key={assumption} className="flex flex-col gap-1">
                  <span className="text-sm">{assumption}</span>
                  <Translated original={originalOf("ASSUMPTION", index)} />
                </div>
              ))}
            </li>
          )}
        </ol>
      )}
    </div>
  );
}

export function EditContextButton({ onClick }: { onClick: () => void }) {
  const t = useTranslations("manager.situation");
  return (
    <button
      type="button"
      onClick={onClick}
      aria-label={t("editContext")}
      title={t("editContext")}
      className="flex size-8 shrink-0 items-center justify-center rounded-lg text-muted-foreground hover:bg-muted"
    >
      <Pencil className="size-4" aria-hidden />
    </button>
  );
}
