"use client";

import { useTranslations } from "next-intl";
import { useState, useTransition } from "react";
import { discardDraft } from "@/app/[locale]/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogTitle } from "@/components/ui/dialog";
import { useErrorMessage } from "@/hooks/use-error-message";

export function DiscardDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const t = useTranslations("policy.discard");
  const errorMessage = useErrorMessage();
  const tc = useTranslations("common");
  const [pending, startTransition] = useTransition();
  const [error, setError] = useState<string>();

  const discard = () =>
    startTransition(async () => {
      const result = await discardDraft();
      if (result.error) setError(errorMessage(result.error));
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
