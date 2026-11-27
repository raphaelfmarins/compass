"use client";

import { CalendarDays } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { useState, useTransition } from "react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogTitle } from "@/components/ui/dialog";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { ActionResult } from "@/lib/action-result";
import type { Country } from "@/lib/api/types";
import { countryName, formatDate } from "@/lib/format";
import { defaultRolloutDates, isoDay, type RolloutDates } from "@/lib/rollout";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description: string;
  note?: string;
  summary?: React.ReactNode;
  confirmLabel: string;
  countries: Country[];
  onConfirm: (dates: RolloutDates) => Promise<ActionResult>;
};

/** Confirmation with one activation date per country (default "Now"); shared by Publish and Restore. */
export function RolloutDialog({ open, onOpenChange, title, description, note, summary, confirmLabel, countries, onConfirm }: Props) {
  const t = useTranslations("policy.rollout");
  const tc = useTranslations("common");
  const locale = useLocale();
  const [dates, setDates] = useState<RolloutDates>(() => defaultRolloutDates(countries));
  const [error, setError] = useState<string>();
  const [pending, startTransition] = useTransition();

  const confirm = () =>
    startTransition(async () => {
      const result = await onConfirm(dates);
      if (result.error) setError(tc("error"));
      else onOpenChange(false);
    });

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (next) {
          setDates(defaultRolloutDates(countries));
          setError(undefined);
        }
        onOpenChange(next);
      }}
    >
      <DialogContent className="max-w-[520px] gap-3.5 rounded-[18px] p-7">
        <DialogTitle className="font-heading text-2xl font-bold">{title}</DialogTitle>
        <DialogDescription className="text-[15px] leading-[22px] text-secondary-foreground">{description}</DialogDescription>
        {summary}
        {note && <p className="text-sm text-muted-foreground">{note}</p>}
        <div role="group" aria-labelledby="rollout-when" className="flex flex-col">
          <span className="flex items-center gap-1.5 pb-1.5 text-sm font-semibold">
            <span id="rollout-when">{t("when")}</span>
            <Tooltip>
              <TooltipTrigger asChild>
                <span
                  tabIndex={0}
                  aria-label={t("whenTip")}
                  className="inline-flex size-4 items-center justify-center rounded-full border border-muted-foreground text-[10px] font-bold text-muted-foreground"
                >
                  ?
                </span>
              </TooltipTrigger>
              <TooltipContent className="max-w-60">{t("whenTip")}</TooltipContent>
            </Tooltip>
          </span>
          {countries.map((country) => (
            <div key={country} className="flex items-center justify-between gap-3 border-t py-1.5 text-sm">
              <span>{countryName(country, locale)}</span>
              <DateField
                country={country}
                value={dates[country] ?? null}
                onChange={(value) => setDates((current) => ({ ...current, [country]: value }))}
              />
            </div>
          ))}
        </div>
        {error && (
          <p role="alert" className="text-sm text-removed-foreground">
            {error}
          </p>
        )}
        <DialogFooter>
          <Button variant="outline" size="lg" className="h-12 rounded-xl" onClick={() => onOpenChange(false)}>
            {tc("cancel")}
          </Button>
          <Button size="lg" className="h-12 rounded-xl" disabled={pending} onClick={confirm}>
            {confirmLabel}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function DateField({ country, value, onChange }: { country: Country; value: string | null; onChange: (value: string | null) => void }) {
  const t = useTranslations("policy.rollout");
  const locale = useLocale();
  const [editing, setEditing] = useState(false);
  const name = countryName(country, locale);
  const display = value ? formatDate(`${value}T00:00:00Z`, locale) : t("now");

  if (editing) {
    return (
      <input
        type="date"
        autoFocus
        min={isoDay(new Date())}
        value={value ?? ""}
        aria-label={t("dateLabel", { country: name, value: display })}
        onChange={(event) => onChange(event.target.value || null)}
        onBlur={() => setEditing(false)}
        className="min-h-9 rounded-lg border border-input px-3 text-sm"
      />
    );
  }

  return (
    <Button variant="outline" className="min-h-9 rounded-lg" aria-label={t("dateLabel", { country: name, value: display })} onClick={() => setEditing(true)}>
      <CalendarDays aria-hidden />
      {display}
    </Button>
  );
}
