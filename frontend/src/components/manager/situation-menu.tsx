"use client";

import { Check, MoreHorizontal, Pencil, Pin, RotateCcw, Trash2 } from "lucide-react";
import { usePathname, useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import { useState } from "react";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { Sheet, SheetClose, SheetContent, SheetTitle } from "@/components/ui/sheet";
import { useIsPhone } from "@/hooks/use-is-phone";
import { useSituationActions } from "@/hooks/use-situation-actions";
import type { SituationSummary } from "@/lib/api/types";
import { situationPath } from "@/lib/manager";
import type { SituationAction } from "@/lib/situations";
import { cn } from "@/lib/utils";
import { DeleteDialog, DoneDialog, RenameDialog } from "./situation-dialogs";

export type RowCommand = "pin" | "rename" | "done" | "reopen" | "delete";

const ITEM = "flex min-h-10 w-full items-center gap-2 rounded-lg px-3 text-sm";

function commandsOf(situation: SituationSummary): RowCommand[] {
  return ["pin", "rename", situation.status === "DONE" ? "reopen" : "done", "delete"];
}

function CommandLabel({ command, situation }: { command: RowCommand; situation: SituationSummary }) {
  const t = useTranslations("manager.row");
  const Icon = { pin: Pin, rename: Pencil, done: Check, reopen: RotateCcw, delete: Trash2 }[command];
  const label = command === "pin" ? (situation.pinned ? t("unpin") : t("pin")) : t(command === "done" ? "markDone" : command);
  return (
    <>
      <Icon className="size-4" aria-hidden />
      {label}
    </>
  );
}

type MenuProps = {
  situation: SituationSummary;
  onCommand: (command: RowCommand) => void;
  sheetOpen: boolean;
  onSheetOpenChange: (open: boolean) => void;
  className?: string;
};

/** "…" row menu: a dropdown on desktop, a bottom sheet on phones (also opened by long-press on the row). */
export function SituationMenu({ situation, onCommand, sheetOpen, onSheetOpenChange, className }: MenuProps) {
  const t = useTranslations("manager.row");
  const phone = useIsPhone();
  const trigger = (
    <button
      type="button"
      aria-label={t("more")}
      title={t("more")}
      onClick={phone ? () => onSheetOpenChange(true) : undefined}
      className={cn("flex size-8 items-center justify-center rounded-md text-secondary-foreground hover:bg-muted", className)}
    >
      <MoreHorizontal className="size-4" aria-hidden />
    </button>
  );

  return (
    <>
      {phone ? (
        trigger
      ) : (
        <DropdownMenu modal={false}>
          <DropdownMenuTrigger asChild>{trigger}</DropdownMenuTrigger>
          <DropdownMenuContent align="end" aria-label={t("menu")} className="min-w-[180px] rounded-[10px] p-1">
            {commandsOf(situation).map((command) => (
              <DropdownMenuItem
                key={command}
                onSelect={() => onCommand(command)}
                className={cn(ITEM, command === "delete" && "text-removed-foreground focus:text-removed-foreground")}
              >
                <CommandLabel command={command} situation={situation} />
              </DropdownMenuItem>
            ))}
          </DropdownMenuContent>
        </DropdownMenu>
      )}
      <Sheet open={sheetOpen} onOpenChange={onSheetOpenChange}>
        <SheetContent side="bottom" showCloseButton={false} aria-describedby={undefined} className="gap-1 rounded-t-[22px] px-5 pt-3 pb-6">
          <div aria-hidden className="mb-2 h-[5px] w-10 self-center rounded-full bg-input" />
          <SheetTitle className="truncate px-3 pb-1 text-sm font-semibold text-muted-foreground">{situation.title}</SheetTitle>
          <div role="menu" aria-label={t("menu")}>
            {commandsOf(situation).map((command) => (
              <button
                key={command}
                type="button"
                role="menuitem"
                onClick={() => {
                  onSheetOpenChange(false);
                  onCommand(command);
                }}
                className={cn(ITEM, "min-h-12 text-[15px] hover:bg-muted", command === "delete" && "text-removed-foreground")}
              >
                <CommandLabel command={command} situation={situation} />
              </button>
            ))}
          </div>
          <SheetClose className="flex min-h-11 items-center self-center px-3 text-[15px] font-medium text-primary">{t("close")}</SheetClose>
        </SheetContent>
      </Sheet>
    </>
  );
}

type Dialog = { kind: "rename" | "done" | "delete"; situation: SituationSummary };

/**
 * Optimistic list actions plus their dialogs (rename, mark as done, delete confirm). Deleting the open situation goes
 * back to New situation.
 */
export function useRowCommands(situations: SituationSummary[], onApplied?: (action: SituationAction) => void) {
  const { items, run, error } = useSituationActions(situations, onApplied);
  const [dialog, setDialog] = useState<Dialog>();
  const router = useRouter();
  const pathname = usePathname();

  const command = (situation: SituationSummary, kind: RowCommand) => {
    const id = situation.id;
    if (kind === "pin") run({ type: "pin", id, pinned: !situation.pinned });
    else if (kind === "reopen") run({ type: "reopen", id });
    else setDialog({ kind, situation });
  };

  const close = (open: boolean) => !open && setDialog(undefined);
  const target = dialog?.situation;
  const dialogs = (
    <>
      <DoneDialog
        open={dialog?.kind === "done"}
        onOpenChange={close}
        onPick={(outcome) => target && run({ type: "done", id: target.id, outcome })}
      />
      <RenameDialog
        open={dialog?.kind === "rename"}
        onOpenChange={close}
        title={target?.title ?? ""}
        onRename={(title) => target && run({ type: "rename", id: target.id, title })}
      />
      <DeleteDialog
        open={dialog?.kind === "delete"}
        onOpenChange={close}
        onDelete={() => {
          if (!target) return;
          const leaving = pathname === situationPath(target.id);
          run({ type: "delete", id: target.id }, leaving ? () => router.replace("/") : undefined);
        }}
      />
    </>
  );

  return { items, command, dialogs, error };
}
