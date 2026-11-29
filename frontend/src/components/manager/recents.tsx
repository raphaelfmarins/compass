"use client";

import { Pin } from "lucide-react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { useLongPress } from "@/hooks/use-long-press";
import type { SituationSummary } from "@/lib/api/types";
import { situationPath } from "@/lib/manager";
import { recentSituations } from "@/lib/situations";
import { cn } from "@/lib/utils";
import { RouteMark } from "./route-mark";
import { type RowCommand, SituationMenu, useRowCommands } from "./situation-menu";

/** Sidebar recents: up to four open situations, pinned first, with the "…" menu on hover (long-press on phones). */
export function Recents({ situations }: { situations: SituationSummary[] }) {
  const t = useTranslations("manager.nav");
  const { items, command, dialogs, error } = useRowCommands(situations);
  const recents = recentSituations(items);

  return (
    <>
      {recents.length === 0 ? (
        <p className="mx-2.5 text-[13px] leading-[19px] text-muted-foreground">{t("recentsEmpty")}</p>
      ) : (
        <ul className="flex flex-col gap-0.5">
          {recents.map((situation) => (
            <RecentRow key={situation.id} situation={situation} onCommand={(kind) => command(situation, kind)} />
          ))}
        </ul>
      )}
      {error && (
        <p role="alert" className="mx-2.5 text-xs text-removed-foreground">
          {error}
        </p>
      )}
      {dialogs}
    </>
  );
}

function RecentRow({ situation, onCommand }: { situation: SituationSummary; onCommand: (kind: RowCommand) => void }) {
  const t = useTranslations("manager.row");
  const [sheet, setSheet] = useState(false);
  const longPress = useLongPress(() => setSheet(true));
  const current = usePathname() === situationPath(situation.id);
  return (
    <li className="group relative">
      <Link
        href={situationPath(situation.id)}
        title={situation.title}
        aria-current={current ? "page" : undefined}
        {...longPress}
        className={cn(
          "flex min-h-10 items-center gap-2.5 rounded-lg py-0 pr-[34px] pl-2.5 text-sm [-webkit-touch-callout:none] hover:bg-muted",
          current && "bg-accent font-semibold text-accent-foreground",
        )}
      >
        <RouteMark route={situation.route} />
        <span className="min-w-0 flex-1 truncate">{situation.title}</span>
        {situation.pinned && <Pin role="img" aria-label={t("pinned")} className="size-3.5 shrink-0 text-muted-foreground" />}
      </Link>
      <SituationMenu
        situation={situation}
        onCommand={onCommand}
        sheetOpen={sheet}
        onSheetOpenChange={setSheet}
        className="absolute top-1 right-1 opacity-0 group-focus-within:opacity-100 group-hover:opacity-100 aria-expanded:opacity-100 max-md:hidden"
      />
    </li>
  );
}
