"use client";

import { RotateCcw } from "lucide-react";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { restoreVersion } from "@/app/admin/policy/actions";
import { Button } from "@/components/ui/button";
import type { Country } from "@/lib/api/types";
import { RolloutDialog } from "./rollout-dialog";

type Props = { versionId: string; countries: Country[]; rolloutPending: boolean };

export function RestoreButton({ versionId, countries, rolloutPending }: Props) {
  const t = useTranslations("policy.restore");
  const [open, setOpen] = useState(false);

  return (
    <>
      <Button className="h-10 rounded-[10px]" onClick={() => setOpen(true)}>
        <RotateCcw aria-hidden />
        {t("action")}
      </Button>
      <RolloutDialog
        open={open}
        onOpenChange={setOpen}
        title={t("title")}
        description={t("description")}
        note={rolloutPending ? t("rolloutNote") : undefined}
        confirmLabel={t("confirm")}
        countries={countries}
        onConfirm={(dates) => restoreVersion(versionId, dates)}
      />
    </>
  );
}
