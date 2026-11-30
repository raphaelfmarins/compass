"use client";

import { X } from "lucide-react";
import { useTranslations } from "next-intl";
import { useOptimistic, useState, useTransition } from "react";
import { disableManagerGroup, enableManagerGroups } from "@/app/[locale]/admin/settings/actions";
import { useErrorMessage } from "@/hooks/use-error-message";
import type { ActionResult } from "@/lib/action-result";
import type { ManagerGroup } from "@/lib/api/types";
import { groupLabel } from "@/lib/format";
import { applyGroupChange, visibleGroups, type GroupChange } from "@/lib/groups";
import { GroupPicker } from "./group-picker";

/** Enabling and disabling show at once (optimistic) and roll back with an error message if the API refuses. */
export function ManagerGroups({ groups }: { groups: ManagerGroup[] }) {
  const t = useTranslations("settings.groups");
  const errorMessage = useErrorMessage();
  const [expanded, setExpanded] = useState(false);
  const [shownGroups, apply] = useOptimistic(groups, applyGroupChange);
  const [error, setError] = useState<string>();
  const [, startTransition] = useTransition();
  const { shown, hidden } = visibleGroups(shownGroups, expanded);

  const change = (optimistic: GroupChange, action: () => Promise<ActionResult>) =>
    startTransition(async () => {
      setError(undefined);
      apply(optimistic);
      const result = await action();
      if (result.error) setError(errorMessage(result.error));
    });

  const enable = (added: ManagerGroup[]) =>
    change({ enable: added }, () => enableManagerGroups(added.map((group) => group.email)));

  return (
    <section className="flex flex-col gap-5">
      <div className="flex items-center justify-between gap-3">
        <h2 className="text-[13px] font-semibold tracking-wider text-muted-foreground uppercase">{t("label")}</h2>
        <GroupPicker enabled={shownGroups.map((g) => g.email)} onAdd={enable} />
      </div>
      {error && (
        <p role="alert" className="text-sm text-removed-foreground">
          {error}
        </p>
      )}
      <div role="group" aria-label={t("label")} className="flex flex-wrap items-center gap-2">
        {shown.map((group) => {
          const name = groupLabel(group.name);
          return (
            <span
              key={group.email}
              title={group.email}
              className="group inline-flex h-8 items-center gap-1.5 rounded-full border bg-card pr-1.5 pl-3 text-[13px] font-medium"
            >
              {name}
              <span className="text-muted-foreground">· {group.memberCount}</span>
              <button
                type="button"
                aria-label={t("remove", { name })}
                onClick={() => change({ disable: group.email }, () => disableManagerGroup(group.email))}
                className="inline-flex size-[22px] items-center justify-center rounded-full text-muted-foreground opacity-0 group-focus-within:opacity-100 group-hover:opacity-100 hover:bg-muted"
              >
                <X className="size-3.5" aria-hidden />
              </button>
            </span>
          );
        })}
        {hidden > 0 && <ChipToggle onClick={() => setExpanded(true)}>{t("more", { count: hidden })}</ChipToggle>}
        {expanded && <ChipToggle onClick={() => setExpanded(false)}>{t("less")}</ChipToggle>}
      </div>
    </section>
  );
}

function ChipToggle({ onClick, children }: { onClick: () => void; children: React.ReactNode }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="inline-flex h-8 items-center rounded-full bg-muted px-3 text-[13px] font-semibold text-secondary-foreground"
    >
      {children}
    </button>
  );
}
