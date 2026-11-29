"use client";

import { ArrowUp } from "lucide-react";
import { useTranslations } from "next-intl";
import { useImperativeHandle, useRef, useState } from "react";
import type { Message } from "@/lib/api/types";
import type { ProgressStep } from "@/lib/manager";
import type { ActionsMode } from "./message-actions";
import { AssistantReply, ManagerBubble, Progress, type SourceHref } from "./thread";

export type ConversationHandle = { prefill: (text: string) => void };

type Props = {
  messages: Message[];
  /** Sends a follow-up or a chip label; resolves false when the reply failed. */
  send: (text: string) => Promise<boolean>;
  step?: ProgressStep;
  sourceHref: SourceHref;
  actions: ActionsMode;
  onEditContext?: () => void;
  ref?: React.Ref<ConversationHandle>;
  children?: React.ReactNode;
};

/**
 * Messages, oldest first, with the reply in progress and the follow-up composer. Shared by situations and the
 * Admin preview. `children` renders before the messages (the preview's location question).
 */
export function Conversation({ messages, send, step, sourceHref, actions, onEditContext, ref, children }: Props) {
  const t = useTranslations("manager");
  const [text, setText] = useState("");
  const [pending, setPending] = useState<string>();
  const [failed, setFailed] = useState(false);
  const input = useRef<HTMLInputElement>(null);

  useImperativeHandle(ref, () => ({
    prefill: (value) => {
      setText(value);
      input.current?.focus();
    },
  }));

  const submit = async (value: string) => {
    const trimmed = value.trim();
    if (!trimmed || pending) return;
    setFailed(false);
    setPending(trimmed);
    setText("");
    const ok = await send(trimmed);
    setPending(undefined);
    if (!ok) {
      setFailed(true);
      setText(trimmed);
    }
  };

  const chosenAfter = (index: number) => {
    const next = messages[index + 1];
    return next?.role === "MANAGER" ? next.text : index === messages.length - 1 ? pending : undefined;
  };

  return (
    <>
      <div className="flex flex-1 justify-center px-4 py-5 md:px-8 md:py-7">
        <div className="flex w-full max-w-[760px] flex-col gap-4">
          {children}
          {messages.map((message, index) =>
            message.role === "MANAGER" ? (
              <ManagerBubble key={message.id} text={message.text} />
            ) : (
              <AssistantReply
                key={message.id}
                message={message}
                sourceHref={sourceHref}
                actions={actions}
                chosen={chosenAfter(index)}
                onChoose={index === messages.length - 1 ? (label) => void submit(label) : undefined}
                onEditContext={onEditContext}
              />
            ),
          )}
          {pending && (
            <>
              <ManagerBubble text={pending} />
              <Progress step={step} />
            </>
          )}
          {failed && (
            <p role="alert" className="text-sm text-removed-foreground">
              {t("progress.error")}
            </p>
          )}
        </div>
      </div>
      <div className="sticky bottom-0 flex justify-center bg-background px-4 pt-2 pb-4 md:px-8 md:pb-6">
        <form
          onSubmit={(event) => {
            event.preventDefault();
            void submit(text);
          }}
          className="flex w-full max-w-[760px] items-center gap-2"
        >
          <label htmlFor="followup" className="sr-only">
            {t("situation.followUp")}
          </label>
          <input
            ref={input}
            id="followup"
            type="text"
            value={text}
            maxLength={4000}
            placeholder={t("situation.followUp")}
            onChange={(event) => setText(event.target.value)}
            className="h-[46px] min-w-0 flex-1 rounded-full border border-input bg-card px-4 text-[15px]"
          />
          <button
            type="submit"
            aria-label={t("situation.send")}
            title={t("situation.send")}
            disabled={!text.trim() || !!pending}
            className="flex size-[46px] shrink-0 items-center justify-center rounded-full bg-primary text-primary-foreground disabled:opacity-50"
          >
            <ArrowUp className="size-5" aria-hidden />
          </button>
        </form>
      </div>
    </>
  );
}
