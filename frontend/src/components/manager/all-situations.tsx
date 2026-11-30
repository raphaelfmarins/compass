"use client";

import { Check, Pin, RotateCcw, Search } from "lucide-react";
import Link from "next/link";
import { useLocale, useNow, useTranslations } from "next-intl";
import { useEffect, useState, useTransition } from "react";
import { loadSituations, searchSituations } from "@/app/[locale]/(manager)/actions";
import { useLongPress } from "@/hooks/use-long-press";
import { ROUTES, type Route, type SituationPage, type SituationSummary } from "@/lib/api/types";
import { ROUTE_DOT, situationPath, situationsHref } from "@/lib/manager";
import { relativeTime } from "@/lib/relative-time";
import { applySituationAction, groupSituations } from "@/lib/situations";
import { cn } from "@/lib/utils";
import { RouteMark } from "./route-mark";
import { type RowCommand, SituationMenu, useRowCommands } from "./situation-menu";
import { useSummaryMeta } from "./situation-meta";

const COUNT_KEY = { SELF_SERVICE: "selfService", HR_ALIGNMENT: "hrAlignment", HR_ESCALATION: "hrEscalation" } as const;
const SEARCH_DEBOUNCE_MS = 200;

type Props = { page: SituationPage; route?: Route };

/** All situations: search, route tabs, then Pinned, Open and Done by last activity, 20 at a time. */
export function AllSituations({ page, route }: Props) {
  const t = useTranslations("manager.all");
  const [more, setMore] = useState<SituationSummary[]>([]);
  const [cursor, setCursor] = useState(page.nextCursor);
  const [loading, startLoading] = useTransition();
  const [query, setQuery] = useState("");
  const [found, setFound] = useState<SituationSummary[]>();
  const term = query.trim();

  const listed = term ? (found ?? []).filter((s) => !route || s.route === route) : [...page.items, ...more];
  const { items, command, dialogs, error } = useRowCommands(listed, (action) => {
    setMore((rows) => applySituationAction(rows, action));
    setFound((rows) => rows && applySituationAction(rows, action));
  });
  const groups = groupSituations(items);

  useEffect(() => {
    if (!term) return;
    let stale = false;
    const timer = setTimeout(() => void searchSituations(term).then((rows) => !stale && setFound(rows)), SEARCH_DEBOUNCE_MS);
    return () => {
      stale = true;
      clearTimeout(timer);
    };
  }, [term]);

  const loadMore = () =>
    cursor &&
    startLoading(async () => {
      const next = await loadSituations(route, cursor);
      setMore((rows) => [...rows, ...next.items]);
      setCursor(next.nextCursor);
    });

  const section = (key: "pinned" | "open" | "done", rows: SituationSummary[]) =>
    rows.length > 0 && (
      <section key={key} className="flex flex-col">
        <h2 className="pt-5 pb-1.5 text-xs font-semibold tracking-wider text-muted-foreground uppercase">{t(key)}</h2>
        <ul>
          {rows.map((situation) => (
            <Row key={situation.id} situation={situation} onCommand={(kind) => command(situation, kind)} />
          ))}
        </ul>
      </section>
    );

  return (
    <div className="flex flex-col">
      <label className="flex h-12 items-center gap-2.5 rounded-xl border border-input bg-card px-3.5">
        <Search className="size-[18px] shrink-0 text-muted-foreground" aria-hidden />
        <span className="sr-only">{t("search")}</span>
        <input
          type="search"
          autoComplete="off"
          value={query}
          placeholder={t("search")}
          onChange={(event) => setQuery(event.target.value)}
          className="h-full min-w-0 flex-1 bg-transparent text-[15px] outline-none"
        />
      </label>
      <RouteTabs counts={page.counts} route={route} />
      {items.length === 0 && !loading && <p className="py-8 text-center text-sm text-muted-foreground">{t("empty")}</p>}
      {section("pinned", groups.pinned)}
      {section("open", groups.open)}
      {section("done", groups.done)}
      {error && (
        <p role="alert" className="pt-3 text-sm text-removed-foreground">
          {error}
        </p>
      )}
      {!term && items.length > 0 && (
        <div className="flex items-center justify-between gap-3 pt-5">
          <span className="text-[13px] text-muted-foreground">{t("showing", { shown: items.length, total: page.total })}</span>
          {cursor && (
            <button
              type="button"
              onClick={loadMore}
              disabled={loading}
              className="h-10 rounded-[10px] border border-input bg-card px-4 text-sm font-semibold disabled:opacity-60"
            >
              {t("loadMore")}
            </button>
          )}
        </div>
      )}
      {dialogs}
    </div>
  );
}

function RouteTabs({ counts, route }: { counts: SituationPage["counts"]; route?: Route }) {
  const t = useTranslations("manager");
  const tab = (key: Route | undefined, label: string, count: number) => {
    const selected = key === route;
    return (
      <Link
        key={key ?? "all"}
        href={situationsHref(key)}
        aria-current={selected ? "page" : undefined}
        className={cn(
          "-mb-px flex min-h-11 shrink-0 items-center gap-2 border-b-[3px] px-4 text-[15px]",
          selected ? "border-primary font-bold text-accent-foreground" : "border-transparent font-medium text-muted-foreground",
        )}
      >
        {key && <span aria-hidden className={cn("size-2 rounded-full", ROUTE_DOT[key])} />}
        {label}
        <span className={cn("rounded-lg px-1.5 text-xs font-semibold text-secondary-foreground", selected ? "bg-accent" : "bg-muted")}>
          {count}
        </span>
      </Link>
    );
  };
  return (
    <nav aria-label={t("all.routeTabs")} className="mt-3 flex overflow-x-auto border-b">
      {tab(undefined, t("all.all"), counts.all)}
      {ROUTES.map((key) => tab(key, t(`routes.${key}`), counts[COUNT_KEY[key]]))}
    </nav>
  );
}

const SHORTCUT =
  "flex size-9 items-center justify-center rounded-lg text-muted-foreground opacity-0 hover:bg-muted group-hover:opacity-100 group-focus-within:opacity-100 focus-visible:opacity-100 max-md:hidden";

function Row({ situation, onCommand }: { situation: SituationSummary; onCommand: (kind: RowCommand) => void }) {
  const t = useTranslations("manager.row");
  const locale = useLocale();
  const meta = useSummaryMeta();
  const [sheet, setSheet] = useState(false);
  const longPress = useLongPress(() => setSheet(true));
  const now = useNow();
  const when = relativeTime(situation.lastActivityAt, now.getTime(), locale);
  const done = situation.status === "DONE";

  return (
    <li className="group flex items-center gap-2.5 border-t border-muted py-3 pr-2.5">
      <RouteMark route={situation.route} className="ml-1" />
      {done && <Check className="size-4 shrink-0 text-muted-foreground" aria-hidden />}
      <Link href={situationPath(situation.id)} {...longPress} className="flex min-w-0 flex-1 flex-col gap-0.5 [-webkit-touch-callout:none]">
        <span className="flex items-center gap-2">
          {situation.pinned && !done && <Pin role="img" aria-label={t("pinned")} className="size-3.5 shrink-0 text-muted-foreground md:hidden" />}
          <span className={cn("min-w-0 flex-1 truncate text-[15px] font-semibold", done && "font-medium text-secondary-foreground")}>
            {situation.title}
          </span>
          <span className="shrink-0 text-[13px] text-muted-foreground md:hidden">{when}</span>
        </span>
        <span className="truncate text-[13px] text-muted-foreground">{done ? [meta(situation), when].filter(Boolean).join(" · ") : meta(situation)}</span>
      </Link>
      {!done && <span className="w-[90px] shrink-0 text-[13px] text-muted-foreground max-md:hidden">{when}</span>}
      {done ? (
        <button type="button" onClick={() => onCommand("reopen")} aria-label={t("reopen")} title={t("reopen")} className={SHORTCUT}>
          <RotateCcw className="size-4" aria-hidden />
        </button>
      ) : (
        <>
          <button
            type="button"
            onClick={() => onCommand("pin")}
            aria-label={situation.pinned ? t("unpin") : t("pin")}
            title={situation.pinned ? t("unpin") : t("pin")}
            className={cn(SHORTCUT, situation.pinned && "text-foreground opacity-100")}
          >
            <Pin className={cn("size-4", situation.pinned && "fill-current")} aria-hidden />
          </button>
          <button type="button" onClick={() => onCommand("done")} aria-label={t("markDone")} title={t("markDone")} className={SHORTCUT}>
            <Check className="size-4" aria-hidden />
          </button>
        </>
      )}
      <SituationMenu situation={situation} onCommand={onCommand} sheetOpen={sheet} onSheetOpenChange={setSheet} />
    </li>
  );
}
