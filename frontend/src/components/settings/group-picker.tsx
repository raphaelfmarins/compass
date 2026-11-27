"use client";

import { Plus } from "lucide-react";
import dynamic from "next/dynamic";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import type { ManagerGroup } from "@/lib/api/types";

/** The panel chunk loads on hover/focus of the trigger, so it is ready when clicked. */
const loadPanel = () => import("./group-picker-panel");
const GroupPickerPanel = dynamic(() => loadPanel().then((m) => m.GroupPickerPanel));

type Props = { enabled: string[]; onAdd: (groups: ManagerGroup[]) => void };

/** Searchable list of the customer's Google groups; already enabled groups show as added. */
export function GroupPicker({ enabled, onAdd }: Props) {
  const t = useTranslations("settings.groups");
  const [open, setOpen] = useState(false);

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <Button variant="outline" className="h-10 rounded-[10px] font-semibold" onPointerEnter={loadPanel} onFocus={loadPanel}>
          <Plus aria-hidden />
          {t("add")}
        </Button>
      </PopoverTrigger>
      <PopoverContent align="end" className="flex w-[340px] max-w-[calc(100vw-32px)] flex-col gap-2 p-2.5">
        <GroupPickerPanel
          enabled={enabled}
          onCancel={() => setOpen(false)}
          onAdd={(groups) => {
            setOpen(false);
            onAdd(groups);
          }}
        />
      </PopoverContent>
    </Popover>
  );
}
