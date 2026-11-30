"use client";

import { useTranslations } from "next-intl";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogTitle } from "@/components/ui/dialog";
import { OUTCOMES, type Outcome } from "@/lib/api/types";
import { cn } from "@/lib/utils";

/** Centered dialog on desktop, bottom sheet with a grabber on phones. */
export const RESPONSIVE_DIALOG =
  "max-w-[520px] gap-3.5 rounded-[18px] bg-card p-7 max-md:top-auto max-md:bottom-0 max-md:max-w-none max-md:translate-y-0 max-md:rounded-b-none max-md:px-5 max-md:pt-3 max-md:pb-6";

export function Grabber() {
  return <div aria-hidden className="mb-1 h-[5px] w-10 justify-self-center rounded-full bg-input md:hidden" />;
}

type OpenProps = { open: boolean; onOpenChange: (open: boolean) => void };

/** Mark as done: one tap on how it ended. The same everywhere it is offered. */
export function DoneDialog({ open, onOpenChange, onPick }: OpenProps & { onPick: (outcome: Outcome) => void }) {
  const t = useTranslations("manager");
  const tc = useTranslations("common");
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent showCloseButton={false} className={RESPONSIVE_DIALOG}>
        <Grabber />
        <DialogTitle className="font-heading text-2xl font-bold">{t("done.title")}</DialogTitle>
        <DialogDescription className="text-[15px] text-secondary-foreground">{t("done.question")}</DialogDescription>
        <div role="group" aria-label={t("done.outcome")} className="flex flex-wrap gap-2">
          {OUTCOMES.map((outcome) => (
            <button
              key={outcome}
              type="button"
              onClick={() => {
                onPick(outcome);
                onOpenChange(false);
              }}
              className={cn(CHIP, outcome === "NO_OUTCOME" && "text-muted-foreground")}
            >
              {t(`outcomes.${outcome}`)}
            </button>
          ))}
        </div>
        <DialogFooter>
          <Button variant="outline" size="lg" className="h-12 rounded-xl" onClick={() => onOpenChange(false)}>
            {tc("cancel")}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

export function RenameDialog({ open, onOpenChange, title, onRename }: OpenProps & { title: string; onRename: (title: string) => void }) {
  const t = useTranslations("manager.rename");
  const tc = useTranslations("common");
  const [value, setValue] = useState(title);
  const trimmed = value.trim();
  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (next) setValue(title);
        onOpenChange(next);
      }}
    >
      <DialogContent showCloseButton={false} aria-describedby={undefined} className={RESPONSIVE_DIALOG}>
        <Grabber />
        <form
          className="grid gap-3.5"
          onSubmit={(event) => {
            event.preventDefault();
            if (!trimmed) return;
            if (trimmed !== title) onRename(trimmed);
            onOpenChange(false);
          }}
        >
          <DialogTitle className="font-heading text-2xl font-bold">{t("title")}</DialogTitle>
          <label className="flex flex-col gap-1.5 text-[13px] font-semibold text-secondary-foreground">
            {t("label")}
            <input
              autoFocus
              autoComplete="off"
              value={value}
              maxLength={120}
              onChange={(event) => setValue(event.target.value)}
              className="h-12 rounded-[10px] border border-input bg-card px-3 text-[15px] font-normal text-foreground"
            />
          </label>
          <DialogFooter>
            <Button type="button" variant="outline" size="lg" className="h-12 rounded-xl" onClick={() => onOpenChange(false)}>
              {tc("cancel")}
            </Button>
            <Button type="submit" size="lg" className="h-12 rounded-xl" disabled={!trimmed}>
              {t("save")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}

export function DeleteDialog({ open, onOpenChange, onDelete }: OpenProps & { onDelete: () => void }) {
  const t = useTranslations("manager.delete");
  const tc = useTranslations("common");
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent showCloseButton={false} className={RESPONSIVE_DIALOG}>
        <Grabber />
        <DialogTitle className="font-heading text-2xl font-bold">{t("title")}</DialogTitle>
        <DialogDescription className="text-[15px] text-secondary-foreground">{t("body")}</DialogDescription>
        <DialogFooter>
          <Button variant="outline" size="lg" className="h-12 rounded-xl" onClick={() => onOpenChange(false)}>
            {tc("cancel")}
          </Button>
          <Button
            variant="destructive"
            size="lg"
            className="h-12 rounded-xl"
            onClick={() => {
              onDelete();
              onOpenChange(false);
            }}
          >
            {t("confirm")}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

export const CHIP =
  "min-h-10 rounded-full border border-input bg-card px-4 text-sm text-foreground hover:bg-muted aria-pressed:border-primary aria-pressed:bg-primary aria-pressed:text-primary-foreground";
