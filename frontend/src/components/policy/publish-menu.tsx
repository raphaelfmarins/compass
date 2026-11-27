"use client";

import { Check, ChevronDown, X } from "lucide-react";
import { useTranslations } from "next-intl";
import { useState, useTransition } from "react";
import { discardDraft, publishDraft } from "@/app/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogTitle } from "@/components/ui/dialog";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import type { Country } from "@/lib/api/types";
import type { ChangeTotals } from "@/lib/policy";
import { RolloutDialog } from "./rollout-dialog";

type Props = { countries: Country[]; canPublish: boolean; changes?: ChangeTotals };

/** Publish split button: Publish opens the rollout confirmation, ▾ holds Discard. */
export function PublishMenu({ countries, canPublish, changes }: Props) {
  const t = useTranslations("policy");
  const [dialog, setDialog] = useState<"publish" | "discard" | null>(null);

  return (
    <div className="flex">
      <Button
        className="h-10 rounded-l-[10px] rounded-r-none"
        disabled={!canPublish}
        title={canPublish ? undefined : t("publish.notReady")}
        onClick={() => setDialog("publish")}
      >
        <Check aria-hidden />
        {t("publish.action")}
      </Button>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button className="h-10 w-9 rounded-l-none rounded-r-[10px] border-l border-white/35" aria-label={t("publish.more")}>
            <ChevronDown aria-hidden />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" className="min-w-44">
          <DropdownMenuItem className="text-removed-foreground" onSelect={() => setDialog("discard")}>
            <X aria-hidden className="text-removed-foreground" />
            {t("discard.action")}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>

      <RolloutDialog
        open={dialog === "publish"}
        onOpenChange={(open) => setDialog(open ? "publish" : null)}
        title={t("publish.title")}
        description={t("publish.description")}
        confirmLabel={t("publish.confirm")}
        countries={countries}
        summary={changes && <ChangeChips changes={changes} />}
        onConfirm={publishDraft}
      />
      <DiscardDialog open={dialog === "discard"} onOpenChange={(open) => setDialog(open ? "discard" : null)} />
    </div>
  );
}

function ChangeChips({ changes }: { changes: ChangeTotals }) {
  const t = useTranslations("policy.publish");
  return (
    <div className="flex flex-wrap gap-2 text-[13px] font-semibold">
      <span className="rounded-[10px] bg-accent px-2.5 py-1 text-primary">{t("added", { count: changes.added })}</span>
      <span className="rounded-[10px] bg-draft-soft px-2.5 py-1 text-draft-foreground">{t("changed", { count: changes.changed })}</span>
      <span className="rounded-[10px] bg-removed-soft px-2.5 py-1 text-removed-foreground">{t("removed", { count: changes.removed })}</span>
    </div>
  );
}

function DiscardDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const t = useTranslations("policy.discard");
  const tc = useTranslations("common");
  const [pending, startTransition] = useTransition();
  const [error, setError] = useState<string>();

  const discard = () =>
    startTransition(async () => {
      const result = await discardDraft();
      if (result.error) setError(tc("error"));
      else onOpenChange(false);
    });

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-[520px] gap-3.5 rounded-[18px] p-7">
        <DialogTitle className="font-heading text-2xl font-bold">{t("title")}</DialogTitle>
        <DialogDescription className="text-[15px] text-secondary-foreground">{t("description")}</DialogDescription>
        {error && (
          <p role="alert" className="text-sm text-removed-foreground">
            {error}
          </p>
        )}
        <DialogFooter>
          <Button variant="outline" size="lg" className="h-12 rounded-xl" onClick={() => onOpenChange(false)}>
            {tc("cancel")}
          </Button>
          <Button variant="destructive" size="lg" className="h-12 rounded-xl" disabled={pending} onClick={discard}>
            {t("confirm")}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
