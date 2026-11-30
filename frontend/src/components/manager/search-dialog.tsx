"use client";

import { Search } from "lucide-react";
import { useRouter } from "next/navigation";
import { useLocale, useNow, useTranslations } from "next-intl";
import { useEffect, useId, useState } from "react";
import { searchSituations } from "@/app/[locale]/(manager)/actions";
import { Dialog, DialogContent, DialogTitle } from "@/components/ui/dialog";
import type { SituationSummary } from "@/lib/api/types";
import { situationPath } from "@/lib/manager";
import { moveIndex } from "@/lib/move-index";
import { relativeTime } from "@/lib/relative-time";
import { cn } from "@/lib/utils";
import { RouteMark } from "./route-mark";
import { useSummaryMeta } from "./situation-meta";

const DEBOUNCE_MS = 150;
const RECENT_COUNT = 6;

type Props = { open: boolean; onOpenChange: (open: boolean) => void };

/** ⌘K search: recent situations until the manager types, then matches. ↑↓ move, Enter opens, Esc closes. */
export function SearchDialog({ open, onOpenChange }: Props) {
  const t = useTranslations("manager.search");
  const locale = useLocale();
  const router = useRouter();
  const meta = useSummaryMeta();
  const listId = useId();
  const now = useNow();
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<SituationSummary[]>();
  const [active, setActive] = useState(0);
  const term = query.trim();
  const shown = term ? (results ?? []) : (results ?? []).slice(0, RECENT_COUNT);

  useEffect(() => {
    if (!open) return;
    let stale = false;
    const timer = setTimeout(
      () =>
        void searchSituations(term).then((found) => {
          if (stale) return;
          setResults(found);
          setActive(0);
        }),
      term ? DEBOUNCE_MS : 0,
    );
    return () => {
      stale = true;
      clearTimeout(timer);
    };
  }, [open, term]);

  const go = (situation: SituationSummary | undefined) => {
    if (!situation) return;
    onOpenChange(false);
    router.push(situationPath(situation.id));
  };

  const onKeyDown = (event: React.KeyboardEvent) => {
    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      setActive((index) => moveIndex(index, event.key === "ArrowDown" ? 1 : -1, shown.length));
    } else if (event.key === "Enter") {
      event.preventDefault();
      go(shown[active]);
    }
  };

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) setQuery("");
        onOpenChange(next);
      }}
    >
      <DialogContent
        showCloseButton={false}
        aria-describedby={undefined}
        className="top-[12vh] max-w-[640px] translate-y-0 gap-0 overflow-hidden rounded-[18px] bg-card p-0 sm:max-w-[640px] max-md:inset-0 max-md:top-0 max-md:h-dvh max-md:max-w-none max-md:translate-x-0 max-md:rounded-none"
      >
        <DialogTitle className="sr-only">{t("label")}</DialogTitle>
        <div className="flex items-center gap-2.5 border-b px-4 py-3">
          <label className="flex min-w-0 flex-1 items-center gap-2.5">
            <Search className="size-[18px] shrink-0 text-muted-foreground" aria-hidden />
            <span className="sr-only">{t("label")}</span>
            <input
              type="search"
              autoComplete="off"
              autoFocus
              role="combobox"
              aria-expanded
              aria-controls={listId}
              aria-activedescendant={shown[active] ? `${listId}-${active}` : undefined}
              value={query}
              placeholder={t("label")}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={onKeyDown}
              className="h-10 min-w-0 flex-1 bg-transparent text-base outline-none"
            />
          </label>
          <kbd className="rounded-md border bg-background px-1.5 text-xs text-muted-foreground max-md:hidden">Esc</kbd>
          <button type="button" onClick={() => onOpenChange(false)} className="min-h-11 px-2 text-[15px] font-medium text-primary md:hidden">
            {t("cancel")}
          </button>
        </div>
        <div className="flex max-h-[60vh] flex-col gap-0.5 overflow-y-auto p-2 max-md:max-h-none max-md:flex-1">
          <span className="px-2.5 py-1.5 text-xs font-semibold tracking-wider text-muted-foreground uppercase">
            {term ? t("results") : t("recent")}
          </span>
          <ul id={listId} role="listbox" aria-label={term ? t("results") : t("recent")}>
            {shown.map((situation, index) => (
              <li
                key={situation.id}
                id={`${listId}-${index}`}
                role="option"
                aria-selected={index === active}
                onMouseEnter={() => setActive(index)}
                onClick={() => go(situation)}
                className={cn("flex min-h-[52px] cursor-pointer items-center gap-3 rounded-[10px] px-2.5 py-1.5", index === active && "bg-accent")}
              >
                <RouteMark route={situation.route} />
                <span className="flex min-w-0 flex-col">
                  <span className="truncate text-sm font-semibold">{situation.title}</span>
                  <span className="truncate text-[13px] text-muted-foreground">
                    {[meta(situation), relativeTime(situation.lastActivityAt, now.getTime(), locale)].filter(Boolean).join(" · ")}
                  </span>
                </span>
              </li>
            ))}
          </ul>
          {term && results && shown.length === 0 && <p className="px-2.5 py-3 text-sm text-muted-foreground">{t("noMatch")}</p>}
        </div>
        <div className="flex gap-4 border-t px-4 py-2.5 text-xs text-muted-foreground max-md:hidden">
          <span>↵ {t("open")}</span>
          <span>↑↓ {t("move")}</span>
          <span>Esc {t("close")}</span>
        </div>
      </DialogContent>
    </Dialog>
  );
}
