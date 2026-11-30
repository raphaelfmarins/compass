"use client";

import { Copy, Flag, MoreHorizontal, ThumbsDown, ThumbsUp } from "lucide-react";
import { useTranslations } from "next-intl";
import { useState, useTransition } from "react";
import { rateMessage, reportMessage } from "@/app/[locale]/(manager)/actions";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import type { AssistantMessage, Rating } from "@/lib/api/types";
import { messageText } from "@/lib/manager";
import { cn } from "@/lib/utils";

/** A saved situation's reply takes Copy · Good · Bad · More (Report); a Preview reply, which is not stored, Copy only. */
export type ActionsMode = { situationId: string } | "copy-only";

const ICON = "flex size-8 items-center justify-center rounded-lg text-muted-foreground hover:bg-muted aria-pressed:bg-accent aria-pressed:text-primary";

export function MessageActions({ message, mode }: { message: AssistantMessage; mode: ActionsMode }) {
  const t = useTranslations("manager");
  const tc = useTranslations("common");
  const [rating, setRating] = useState<Rating>(message.feedback?.rating ?? "NONE");
  const [note, setNote] = useState<"copied" | "reported" | undefined>(message.feedback?.reported ? "reported" : undefined);
  const [error, setError] = useState(false);
  const [, startTransition] = useTransition();

  const copy = () =>
    void navigator.clipboard
      .writeText(
        messageText(message, {
          why: t("answer.why"),
          nextSteps: t("answer.nextSteps"),
          smallTalk: (code) => t(`smallTalk.${code}`),
        }),
      )
      .then(() => setNote("copied"));

  const rate = (next: Rating, situationId: string) => {
    const value = rating === next ? "NONE" : next;
    const before = rating;
    setRating(value);
    startTransition(async () => {
      const result = await rateMessage(situationId, message.id, value);
      setError(!!result.error);
      if (result.error) setRating(before);
    });
  };

  const report = (situationId: string) =>
    startTransition(async () => {
      const result = await reportMessage(situationId, message.id);
      setError(!!result.error);
      if (!result.error) setNote("reported");
    });

  return (
    <div role="group" aria-label={t("actions.label")} className="-ml-1.5 flex items-center gap-0.5">
      <button type="button" onClick={copy} aria-label={t("actions.copy")} title={t("actions.copy")} className={ICON}>
        <Copy className="size-4" aria-hidden />
      </button>
      {mode !== "copy-only" && (
        <>
          <button
            type="button"
            onClick={() => rate("GOOD", mode.situationId)}
            aria-pressed={rating === "GOOD"}
            aria-label={t("actions.good")}
            title={t("actions.good")}
            className={ICON}
          >
            <ThumbsUp className="size-4" aria-hidden />
          </button>
          <button
            type="button"
            onClick={() => rate("BAD", mode.situationId)}
            aria-pressed={rating === "BAD"}
            aria-label={t("actions.bad")}
            title={t("actions.bad")}
            className={ICON}
          >
            <ThumbsDown className="size-4" aria-hidden />
          </button>
          <DropdownMenu modal={false}>
            <DropdownMenuTrigger asChild>
              <button type="button" aria-label={t("actions.more")} title={t("actions.more")} className={cn(ICON, "aria-expanded:bg-accent")}>
                <MoreHorizontal className="size-4" aria-hidden />
              </button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="start" className="min-w-40 rounded-[10px] p-1">
              <DropdownMenuItem onSelect={() => report(mode.situationId)} className="min-h-10 gap-2 px-3 text-sm">
                <Flag className="size-4" aria-hidden />
                {t("actions.report")}
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </>
      )}
      <span aria-live="polite" className="ml-1.5 text-xs text-muted-foreground">
        {error ? tc("error") : note && t(`actions.${note}`)}
      </span>
    </div>
  );
}
