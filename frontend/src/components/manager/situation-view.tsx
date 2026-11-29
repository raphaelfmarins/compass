"use client";

import dynamic from "next/dynamic";
import { useTranslations } from "next-intl";
import { useRef, useState } from "react";
import { refreshManager } from "@/app/[locale]/(manager)/actions";
import { useReply } from "@/hooks/use-reply";
import { useSituationActions } from "@/hooks/use-situation-actions";
import type { ContextUpdate, CountryLocations, SituationDetail } from "@/lib/api/types";
import { sourcePath } from "@/lib/manager";
import { Conversation, type ConversationHandle } from "./conversation";
import { TopBar } from "./manager-shell";
import { RouteMark } from "./route-mark";
import { DoneDialog } from "./situation-dialogs";
import { useContextLine } from "./situation-meta";
import { EditContextButton, type SourceHref } from "./thread";

/** Secondary UI (with the location select): its JS loads when the pencil is first used. */
const ContextDialog = dynamic(() => import("./context-dialog").then((m) => m.ContextDialog));

const sourceHref: SourceHref = (source) => (source.fileId ? { href: sourcePath(source.fileId, source.section) } : undefined);

/** A situation: header (route, title, who and where, Mark as done), the conversation and the follow-up composer. */
export function SituationView({ situation, locations }: { situation: SituationDetail; locations: CountryLocations[] }) {
  const t = useTranslations("manager");
  const contextLine = useContextLine();
  const { reply: streaming, send } = useReply();
  const { items, run } = useSituationActions([situation]);
  const current = items[0] ?? situation;
  const [doneOpen, setDoneOpen] = useState(false);
  const [contextOpen, setContextOpen] = useState(false);
  const conversation = useRef<ConversationHandle>(null);
  const done = current.status === "DONE";
  const context = contextLine(situation.context);

  const reply = async (path: string, body: unknown) => {
    const result = await send(`/api/situations/${situation.id}/${path}`, body);
    await refreshManager();
    return !result.error;
  };

  const sendText = (text: string) => reply("messages", { text });
  const editContext = () => setContextOpen(true);
  const saveContext = (update: ContextUpdate, shown: string) => void conversation.current?.run(shown, () => reply("context", update));

  const doneButton = (
    <button
      type="button"
      disabled={done}
      onClick={() => setDoneOpen(true)}
      className="ml-auto flex h-10 shrink-0 items-center rounded-[10px] border border-input bg-card px-3.5 text-sm font-semibold disabled:text-muted-foreground"
    >
      {done ? t("situation.done") : t("situation.markDone")}
    </button>
  );

  return (
    <>
      <TopBar action={doneButton}>
        <RouteMark route={current.route} />
        <span className="truncate text-base font-semibold">{current.title}</span>
      </TopBar>
      <main className="flex flex-1 flex-col">
        <header className="flex flex-wrap items-center gap-3 border-b bg-card px-8 py-3.5 max-md:hidden">
          <RouteMark route={current.route} className="h-[38px] w-1 rounded-sm" />
          <div className="flex min-w-0 flex-col gap-0.5">
            <h1 className="font-heading text-lg font-bold">{current.title}</h1>
            <span className="flex items-center gap-1 text-[13px] text-muted-foreground">
              {context}
              <EditContextButton onClick={editContext} />
            </span>
          </div>
          {doneButton}
        </header>
        <Conversation
          ref={conversation}
          messages={situation.messages}
          send={sendText}
          step={streaming?.step}
          sourceHref={sourceHref}
          actions={{ situationId: situation.id }}
          onEditContext={editContext}
        />
      </main>
      {contextOpen && (
        <ContextDialog open onOpenChange={setContextOpen} context={situation.context} locations={locations} onSave={saveContext} />
      )}
      <DoneDialog open={doneOpen} onOpenChange={setDoneOpen} onPick={(outcome) => run({ type: "done", id: situation.id, outcome })} />
    </>
  );
}
