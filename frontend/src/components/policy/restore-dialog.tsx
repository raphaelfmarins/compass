"use client";

import { useTranslations } from "next-intl";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogTitle } from "@/components/ui/dialog";

type Props = { open: boolean; onOpenChange: (open: boolean) => void; onConfirm: () => void };

/** Confirms that restoring discards the current draft; closes at once and the caller shows progress or errors. */
export function RestoreDialog({ open, onOpenChange, onConfirm }: Props) {
  const t = useTranslations("policy.restore");
  const tc = useTranslations("common");

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-[520px] gap-3.5 rounded-[18px] p-7">
        <DialogTitle className="font-heading text-2xl font-bold">{t("title")}</DialogTitle>
        <DialogDescription className="text-[15px] text-secondary-foreground">{t("description")}</DialogDescription>
        <DialogFooter>
          <Button variant="outline" size="lg" className="h-12 rounded-xl" onClick={() => onOpenChange(false)}>
            {tc("cancel")}
          </Button>
          <Button
            variant="destructive"
            size="lg"
            className="h-12 rounded-xl"
            onClick={() => {
              onConfirm();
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
