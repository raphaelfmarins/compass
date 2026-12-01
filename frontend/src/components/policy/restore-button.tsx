"use client";

import { RotateCcw } from "lucide-react";
import dynamic from "next/dynamic";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { restoreVersion } from "@/app/[locale]/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { useOptimisticAction } from "@/hooks/use-optimistic-action";
import { policyHref } from "@/lib/policy-url";

/** The dialog chunk loads on hover/focus of the button, so it is ready when clicked. */
const loadRestoreDialog = () => import("./restore-dialog");
const RestoreDialog = dynamic(() => loadRestoreDialog().then((m) => m.RestoreDialog));

type Props = { versionId: string; draftId?: string; rolloutPending: boolean; publishing: boolean };

/** Starts a draft from this version and opens its changes vs live; an existing draft is replaced after confirmation. */
export function RestoreButton({ versionId, draftId, rolloutPending, publishing }: Props) {
  const t = useTranslations("policy");
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [opened, setOpened] = useState(false);
  const restore = useOptimisticAction();

  if (rolloutPending || publishing) {
    return (
      <Tooltip>
        <TooltipTrigger asChild>
          <span tabIndex={0} className="inline-flex">
            <Button disabled className="h-10 rounded-[10px]">
              <RotateCcw aria-hidden />
              {t("restore.action")}
            </Button>
          </span>
        </TooltipTrigger>
        <TooltipContent>{publishing ? t("publish.afterPublishing") : t("upload.blocked")}</TooltipContent>
      </Tooltip>
    );
  }

  const run = () =>
    restore.run(async () => {
      const result = await restoreVersion(versionId, draftId);
      if (result.draftId) router.push(policyHref({}, { v: result.draftId, view: "changes" }));
      return result;
    });
  const preload = draftId ? loadRestoreDialog : undefined;

  return (
    <div className="flex flex-col items-end gap-1">
      <Button
        className="h-10 rounded-[10px]"
        disabled={restore.running}
        onPointerEnter={preload}
        onFocus={preload}
        onClick={() => {
          if (!draftId) return run();
          setOpened(true);
          setOpen(true);
        }}
      >
        <RotateCcw aria-hidden />
        {restore.running ? t("restore.restoring") : t("restore.action")}
      </Button>
      {restore.error && (
        <p role="alert" className="text-sm text-removed-foreground">
          {restore.error}
        </p>
      )}
      {opened && <RestoreDialog open={open} onOpenChange={setOpen} onConfirm={run} />}
    </div>
  );
}
