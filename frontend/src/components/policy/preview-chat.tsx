"use client";

import { Eye, X } from "lucide-react";
import Link from "next/link";
import { useLocale, useTranslations } from "next-intl";
import { useState } from "react";
import { Logo } from "@/components/logo";
import { Conversation } from "@/components/manager/conversation";
import { AssistantReply, type SourceHref } from "@/components/manager/thread";
import { useReply } from "@/hooks/use-reply";
import type { AssistantMessage, Language, Location, Message, PreviewLocation } from "@/lib/api/types";
import { countryName } from "@/lib/format";
import { isLocale } from "@/lib/locale";
import { countryOf, placeName } from "@/lib/locations";
import { previewHistory } from "@/lib/manager";
import { adminSourceHref } from "@/lib/policy-url";

/** Sources open in the admin source view, in a new tab so the preview conversation (browser only) is kept. */
const sourceHref: SourceHref = (source) =>
  source.fileId ? { href: adminSourceHref(source.fileId, source.section), newTab: true } : undefined;

type Props = { versionId: string; versionLabel: string; closeHref: string; locations: PreviewLocation[] };

/**
 * 10e Preview: the manager chat against one version, inside the Admin layout. Asks the location first (chips) and
 * confirms it (UI copy, no model call), then keeps the conversation in the browser only; nothing is saved or counted
 * in Insights. Replies offer Copy only.
 */
export function PreviewChat({ versionId, versionLabel, closeHref, locations }: Props) {
  const t = useTranslations("policy.preview");
  const tm = useTranslations("manager");
  const locale = useLocale();
  const language: Language = isLocale(locale) ? locale : "en-US";
  const [location, setLocation] = useState<Location>();
  const [messages, setMessages] = useState<Message[]>([]);
  const { reply, send } = useReply();

  const chosen = locations.find((item) => item.location === location);

  const question: AssistantMessage = {
    id: "location",
    role: "ASSISTANT",
    kind: "CLARIFY",
    createdAt: "",
    clarify: { field: "LOCATION", question: t("location"), options: locations.map((item) => ({ label: item.label, value: item.location })) },
  };

  const sendText = async (text: string) => {
    if (!location) return false;
    const history = previewHistory(messages, { why: tm("answer.why"), nextSteps: tm("answer.nextSteps"), smallTalk: (code) => tm(`smallTalk.${code}`) });
    const result = await send(`/api/preview/${versionId}`, { location, language, text, history });
    if (!result.message) return false;
    const asked: Message = { id: `${result.message.id}-q`, role: "MANAGER", text, createdAt: result.message.createdAt };
    setMessages((all) => [...all, asked, result.message!]);
    return true;
  };

  return (
    <div className="flex flex-1 flex-col">
      <div className="flex flex-wrap items-center gap-2 rounded-xl border-2 border-draft bg-draft-soft px-3.5 py-2 text-sm text-draft-foreground">
        <Eye className="size-4" aria-hidden />
        <span className="font-semibold">{t("strip", { version: versionLabel })}</span>
        {chosen && (
          <>
            <span aria-hidden>·</span>
            <span>{chosen.label}</span>
          </>
        )}
        <Link href={closeHref} className="ml-auto flex min-h-8 items-center gap-1 rounded-lg px-2 font-semibold hover:bg-card">
          <X className="size-4" aria-hidden />
          {t("close")}
        </Link>
      </div>
      <Conversation
        messages={messages}
        send={sendText}
        step={reply?.step}
        sourceHref={sourceHref}
        actions="copy-only"
        composerLabel={chosen && messages.length === 0 ? t("describe") : undefined}
        focusComposer={!!chosen}
      >
        <AssistantReply
          message={question}
          sourceHref={sourceHref}
          actions="copy-only"
          chosen={chosen?.label}
          onChoose={(label) => setLocation(locations.find((item) => item.label === label)?.location)}
        />
        {chosen && (
          <div className="flex items-start gap-3">
            <Logo size={24} />
            <p role="status" className="pt-px text-[15px] leading-[23px]">
              {t("ready", { place: placeName(chosen.name, countryName(countryOf(chosen.location), locale)) })}
            </p>
          </div>
        )}
      </Conversation>
    </div>
  );
}
