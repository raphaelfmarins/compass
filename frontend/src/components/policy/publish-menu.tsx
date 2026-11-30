"use client";

import { Check, ChevronDown, X } from "lucide-react";
import dynamic from "next/dynamic";
import { useTranslations } from "next-intl";
import { useState, useTransition } from "react";
import { publishDraft, uploadFiles } from "@/app/[locale]/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import { useOptimisticAction } from "@/hooks/use-optimistic-action";
import type { Country, CoverageGap, PolicyFile } from "@/lib/api/types";
import { canConfirmGap, gapFixFor, gapUploadState, type ChangeTotals, type GapChoice, type GapUpload } from "@/lib/policy";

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
  /** Draft files, refreshed while processing, so a file uploaded from the dialog shows its progress. */
  files?: PolicyFile[];
  /** The draft is being published in the background; the page stays usable meanwhile. */
  publishing?: boolean;
};
type DialogName = "publish" | "discard";

const MORE_CLASS = "h-10 w-9 rounded-l-none rounded-r-[10px] border-l border-white/35";

/** Publish split button: Publish opens the rollout confirmation, ▾ holds Discard. Dialogs load on first use. */
export function PublishMenu({ countries, canPublish, blockedFiles = 0, changes, gap, files = [], publishing = false }: Props) {
  const t = useTranslations("policy");
  const [dialog, setDialog] = useState<DialogName | null>(null);
  const [opened, setOpened] = useState<DialogName[]>([]);
  // The gap shown when the dialog opened: it stays while a file uploaded here is processed and covers it.
  const [shownGap, setShownGap] = useState<CoverageGap>();
  const [choice, setChoice] = useState<GapChoice>();
  const [contact, setContact] = useState("");
  const [upload, setUpload] = useState<GapUpload>({});
  const [, startUpload] = useTransition();
  const publish = useOptimisticAction();
  const open = (name: DialogName) => {
    setOpened((current) => (current.includes(name) ? current : [...current, name]));
    if (name === "publish") {
      setShownGap(gap);
      setChoice(undefined);
      setContact("");
      setUpload({});
    }
    setDialog(name);
  };
  const onOpenChange = (name: DialogName) => (next: boolean) => setDialog(next ? name : null);
  const preload = () => {
    loadRolloutDialog();
    if (gap) loadGapFix();
  };
  const hint = blockedFiles > 0 ? t("publish.blocked") : canPublish ? undefined : t("publish.notReady");
  const uploadState = gapUploadState(upload, files, gap);
  const uploadedFile = files.find((file) => file.id === upload.fileId);

  const uploadGapFile = (file: File) => {
    setChoice("UPLOAD");
    setUpload({ uploading: true });
    startUpload(async () => {
      const form = new FormData();
      form.append("files", file);
      const result = await uploadFiles(form);
      if (result.error) setUpload({ failed: true });
      else if (result.rejected.length > 0) setUpload({ rejected: result.rejected[0].reason });
      else setUpload({ fileId: result.accepted[0] });
    });
  };

  return (
    <div className="flex flex-col items-end gap-1">
      <div className="flex">
        <Button
          className="h-10 rounded-l-[10px] rounded-r-none"
          disabled={!canPublish || blockedFiles > 0 || publish.running || publishing}
          title={publishing ? t("publish.publishing") : hint}
          onPointerEnter={preload}
          onFocus={preload}
          onClick={() => open("publish")}
        >
          <Check aria-hidden />
          {publish.running || publishing ? t("publish.publishing") : t("publish.action")}
        </Button>
        {publishing ? (
          <Tooltip>
            <TooltipTrigger asChild>
              <span tabIndex={0} className="inline-flex">
                <Button disabled className={MORE_CLASS} aria-label={t("publish.more")}>
                  <ChevronDown aria-hidden />
                </Button>
              </span>
            </TooltipTrigger>
            <TooltipContent>{t("publish.afterPublishing")}</TooltipContent>
          </Tooltip>
        ) : (
          <DropdownMenu onOpenChange={(next) => next && loadDiscardDialog()}>
            <DropdownMenuTrigger asChild>
              <Button className={MORE_CLASS} aria-label={t("publish.more")}>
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
        )}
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
          confirmLabel={shownGap ? t("publish.confirmGap") : t("publish.confirm")}
          confirmDisabled={!!shownGap && !canConfirmGap(choice, contact, uploadState)}
          countries={countries}
          extra={
            shownGap && (
              <GapFixFields
                gap={shownGap}
                choice={choice}
                contact={contact}
                onChoice={setChoice}
                onContact={setContact}
                upload={upload}
                uploadState={uploadState}
                uploadedFile={uploadedFile}
                onUpload={uploadGapFile}
              />
            )
          }
          summary={changes && <ChangeChips changes={changes} />}
          // A covering upload closed the gap in the API, so no fix is sent for it.
          onConfirm={(dates) => publish.run(() => publishDraft(dates, shownGap && choice !== "UPLOAD" ? gapFixFor(choice, contact) : undefined))}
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
