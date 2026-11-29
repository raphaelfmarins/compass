"use client";

import { RotateCcw } from "lucide-react";
import dynamic from "next/dynamic";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { restoreVersion } from "@/app/[locale]/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { useOptimisticAction } from "@/hooks/use-optimistic-action";
import type { Country } from "@/lib/api/types";

/** The dialog chunk loads on hover/focus of the button, so it is ready when clicked. */
const loadRolloutDialog = () => import("./rollout-dialog");
const RolloutDialog = dynamic(() => loadRolloutDialog().then((m) => m.RolloutDialog));

type Props = { versionId: string; countries: Country[]; rolloutPending: boolean };

export function RestoreButton({ versionId, countries, rolloutPending }: Props) {
  const t = useTranslations("policy.restore");
  const [open, setOpen] = useState(false);
  const [opened, setOpened] = useState(false);
  const restore = useOptimisticAction();

  return (
    <div className="flex flex-col items-end gap-1">
      <Button
        className="h-10 rounded-[10px]"
        disabled={restore.running}
        onPointerEnter={loadRolloutDialog}
        onFocus={loadRolloutDialog}
        onClick={() => {
          setOpened(true);
          setOpen(true);
        }}
      >
        <RotateCcw aria-hidden />
        {restore.running ? t("restoring") : t("action")}
      </Button>
      {restore.error && (
        <p role="alert" className="text-sm text-removed-foreground">
          {restore.error}
        </p>
      )}
      {opened && (
        <RolloutDialog
          open={open}
          onOpenChange={setOpen}
          title={t("title")}
          description={t("description")}
          note={rolloutPending ? t("rolloutNote") : undefined}
          confirmLabel={t("confirm")}
          countries={countries}
          onConfirm={(dates) => restore.run(() => restoreVersion(versionId, dates))}
        />
      )}
    </div>
  );
}
