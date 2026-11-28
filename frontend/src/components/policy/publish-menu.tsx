"use client";

import { Check, ChevronDown, X } from "lucide-react";
import dynamic from "next/dynamic";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { publishDraft } from "@/app/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { useOptimisticAction } from "@/hooks/use-optimistic-action";
import type { Country, CoverageGap } from "@/lib/api/types";
import { gapFixFor, type ChangeTotals, type GapChoice } from "@/lib/policy";

/** Dialog chunks load on hover/focus of their trigger, so they are ready when clicked. */
const loadRolloutDialog = () => import("./rollout-dialog");
const RolloutDialog = dynamic(() => loadRolloutDialog().then((m) => m.RolloutDialog));
const loadGapFix = () => import("./gap-fix");
const GapFixFields = dynamic(() => loadGapFix().then((m) => m.GapFixFields));
const loadDiscardDialog = () => import("./discard-dialog");
const DiscardDialog = dynamic(() => loadDiscardDialog().then((m) => m.DiscardDialog));

type Props = {
  countries: Country[];
  canPublish: boolean;
  blockedFiles?: number;
  changes?: ChangeTotals;
  /** Publishing needs one of its fixes; the fix is applied and the draft published in one step. */
  gap?: CoverageGap;
  /** Where "Upload a file" opens the Add files drawer. */
  uploadHref?: string;
};
type DialogName = "publish" | "discard";

/** Publish split button: Publish opens the rollout confirmation, ▾ holds Discard. Dialogs load on first use. */
export function PublishMenu({ countries, canPublish, blockedFiles = 0, changes, gap, uploadHref = "" }: Props) {
  const t = useTranslations("policy");
  const [dialog, setDialog] = useState<DialogName | null>(null);
  const [opened, setOpened] = useState<DialogName[]>([]);
  const [choice, setChoice] = useState<GapChoice>();
  const [contact, setContact] = useState("");
  const publish = useOptimisticAction();
  const open = (name: DialogName) => {
    setOpened((current) => (current.includes(name) ? current : [...current, name]));
    if (name === "publish") {
      setChoice(undefined);
      setContact("");
    }
    setDialog(name);
  };
  const onOpenChange = (name: DialogName) => (next: boolean) => setDialog(next ? name : null);
  const preload = () => {
    loadRolloutDialog();
    if (gap) loadGapFix();
  };
  const hint = blockedFiles > 0 ? t("publish.blocked") : canPublish ? undefined : t("publish.notReady");
  const gapFix = gapFixFor(choice, contact);

  return (
    <div className="flex flex-col items-end gap-1">
      <div className="flex">
        <Button
          className="h-10 rounded-l-[10px] rounded-r-none"
          disabled={!canPublish || blockedFiles > 0 || publish.running}
          title={hint}
          onPointerEnter={preload}
          onFocus={preload}
          onClick={() => open("publish")}
        >
          <Check aria-hidden />
          {publish.running ? t("publish.publishing") : t("publish.action")}
        </Button>
        <DropdownMenu onOpenChange={(next) => next && loadDiscardDialog()}>
          <DropdownMenuTrigger asChild>
            <Button className="h-10 w-9 rounded-l-none rounded-r-[10px] border-l border-white/35" aria-label={t("publish.more")}>
              <ChevronDown aria-hidden />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" className="min-w-44">
            <DropdownMenuItem className="text-removed-foreground" onSelect={() => open("discard")}>
              <X aria-hidden className="text-removed-foreground" />
              {t("discard.action")}
            </DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>
      {publish.error && (
        <p role="alert" className="text-sm text-removed-foreground">
          {publish.error}
        </p>
      )}

      {opened.includes("publish") && (
        <RolloutDialog
          open={dialog === "publish"}
          onOpenChange={onOpenChange("publish")}
          title={t("publish.title")}
          description={t("publish.description")}
          confirmLabel={gap ? t("publish.confirmGap") : t("publish.confirm")}
          confirmDisabled={!!gap && !gapFix}
          countries={countries}
          extra={
            gap && (
              <GapFixFields
                gap={gap}
                choice={choice}
                contact={contact}
                onChoice={setChoice}
                onContact={setContact}
                uploadHref={uploadHref}
                onUpload={() => setDialog(null)}
              />
            )
          }
          summary={changes && <ChangeChips changes={changes} />}
          onConfirm={(dates) => publish.run(() => publishDraft(dates, gap ? gapFix : undefined))}
        />
      )}
      {opened.includes("discard") && <DiscardDialog open={dialog === "discard"} onOpenChange={onOpenChange("discard")} />}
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
