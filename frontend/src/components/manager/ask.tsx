"use client";

import { ArrowUp } from "lucide-react";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import { useEffect, useState, useTransition } from "react";
import { refreshManager } from "@/app/[locale]/(manager)/actions";
import { useReply } from "@/hooks/use-reply";
import { dayPeriod, situationPath } from "@/lib/manager";
import { ManagerBubble, Progress } from "./thread";

/** "Good morning, Ana" in the manager's own clock (the server only knows UTC). */
export function Greeting({ name }: { name: string }) {
  const t = useTranslations("manager.ask");
  return (
    <h1 suppressHydrationWarning className="text-center font-heading text-2xl leading-tight font-bold md:text-[30px]">
      {t("greeting", { period: dayPeriod(new Date().getHours()), name })}
    </h1>
  );
}

/** New situation: one centered composer. Sending starts the situation and opens it once the reply is in. */
export function AskComposer() {
  const t = useTranslations("manager.ask");
  const tp = useTranslations("manager.progress");
  const router = useRouter();
  const { reply, send, reset } = useReply();
  const [text, setText] = useState("");
  const [sent, setSent] = useState<string>();
  const [, startTransition] = useTransition();

  // Next keeps this route mounted but hidden after leaving it (Cache Components): leaving stops the reply and clears
  // the composer, so coming back always starts a new situation.
  useEffect(
    () => () => {
      reset();
      setSent(undefined);
      setText("");
    },
    [reset],
  );

  const submit = async () => {
    const value = text.trim();
    if (!value || sent) return;
    setSent(value);
    const result = await send("/api/situations", { text: value });
    if (result.aborted) return;
    // Once the situation exists it opens, even if the reply failed: the manager can send again from there.
    const id = result.situationId;
    if (id) {
      startTransition(async () => {
        await refreshManager();
        router.push(situationPath(id));
      });
    } else {
      setSent(undefined);
    }
  };

  if (sent) {
    return (
      <div className="flex flex-col gap-4">
        <ManagerBubble text={sent} />
        <Progress step={reply?.step} />
      </div>
    );
  }

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        void submit();
      }}
      className="flex w-full flex-col gap-2 rounded-3xl border bg-card py-3 pr-3.5 pl-[18px] shadow-[0_4px_18px_rgba(22,33,28,0.06)]"
    >
      <label htmlFor="situation" className="sr-only">
        {t("label")}
      </label>
      <textarea
        id="situation"
        rows={5}
        autoComplete="off"
        autoFocus
        value={text}
        maxLength={4000}
        placeholder={t("placeholder")}
        onChange={(event) => {
          setText(event.target.value);
          if (reply?.error) reset();
        }}
        onKeyDown={(event) => {
          if (event.key === "Enter" && !event.shiftKey && !event.nativeEvent.isComposing) {
            event.preventDefault();
            void submit();
          }
        }}
        className="resize-none bg-transparent pt-1 text-base leading-6 outline-none max-md:min-h-36"
      />
      {reply?.error && (
        <p role="alert" className="text-sm text-removed-foreground">
          {tp("error")}
        </p>
      )}
      <button
        type="submit"
        aria-label={t("send")}
        title={t("send")}
        disabled={!text.trim()}
        className="flex size-10 items-center justify-center self-end rounded-full bg-primary text-primary-foreground disabled:opacity-50"
      >
        <ArrowUp className="size-5" aria-hidden />
      </button>
    </form>
  );
}
