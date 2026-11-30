"use client";

import { Search } from "lucide-react";
import { useTranslations } from "next-intl";
import { useEffect, useState } from "react";
import { searchAvailableGroups } from "@/app/[locale]/admin/settings/actions";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import type { AvailableGroup, ManagerGroup } from "@/lib/api/types";

const SEARCH_DELAY_MS = 250;

type Props = { enabled: string[]; onAdd: (groups: ManagerGroup[]) => void; onCancel: () => void };

/** Content of the group picker; loaded on demand and unmounted on close, which resets the search. */
export function GroupPickerPanel({ enabled, onAdd, onCancel }: Props) {
  const t = useTranslations("settings.groups");
  const tc = useTranslations("common");
  const [query, setQuery] = useState("");
  const [results, setResults] = useState<AvailableGroup[]>([]);
  const [selected, setSelected] = useState<string[]>([]);
  const [error, setError] = useState<string>();

  useEffect(() => {
    const id = setTimeout(() => {
      searchAvailableGroups(query).then(setResults, () => setError(tc("error")));
    }, SEARCH_DELAY_MS);
    return () => clearTimeout(id);
  }, [query, tc]);

  const toggle = (email: string, on: boolean) =>
    setSelected((current) => (on ? [...current, email] : current.filter((e) => e !== email)));

  return (
    <>
      <label className="flex h-10 items-center gap-2 rounded-[10px] border border-input px-2.5 text-muted-foreground">
        <Search className="size-4" aria-hidden />
        <input
          type="search"
          autoComplete="off"
          autoFocus
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder={t("search")}
          aria-label={t("search")}
          className="min-w-0 flex-1 bg-transparent text-sm text-foreground outline-none"
        />
      </label>
      <ul className="flex max-h-64 flex-col overflow-y-auto">
        {results.length === 0 && <li className="px-2.5 py-2 text-sm text-muted-foreground">{t("none")}</li>}
        {results.map((group) => {
          const added = enabled.includes(group.email);
          return (
            <li key={group.email}>
              <label className="flex min-h-10 items-center gap-2.5 rounded-lg px-2.5 text-sm hover:bg-muted">
                <Checkbox
                  checked={added || selected.includes(group.email)}
                  disabled={added}
                  onCheckedChange={(checked) => toggle(group.email, checked === true)}
                />
                <span className="min-w-0 flex-1 truncate" title={group.name}>
                  {group.email}
                </span>
                <span className="text-xs text-muted-foreground">{added ? t("added") : t("members", { count: group.memberCount })}</span>
              </label>
            </li>
          );
        })}
      </ul>
      {error && (
        <p role="alert" className="px-2.5 text-sm text-removed-foreground">
          {error}
        </p>
      )}
      <div className="flex justify-end gap-2">
        <Button variant="ghost" onClick={onCancel}>
          {tc("cancel")}
        </Button>
        <Button disabled={selected.length === 0} onClick={() => onAdd(results.filter((group) => selected.includes(group.email)))}>
          {t("confirm")}
        </Button>
      </div>
    </>
  );
}
