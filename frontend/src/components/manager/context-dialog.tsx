"use client";

import { useLocale, useTranslations } from "next-intl";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogFooter, DialogTitle } from "@/components/ui/dialog";
import type { ContextUpdate, CountryLocations, SituationContext } from "@/lib/api/types";
import { countryName } from "@/lib/format";
import { locationLabel } from "@/lib/locations";
import { initialLocation, LocationPicker, type LocationValue } from "./location-picker";
import { Grabber, RESPONSIVE_DIALOG } from "./situation-dialogs";

type Props = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  context: SituationContext;
  locations: CountryLocations[];
  /** The changed fields and how they read in the conversation ("CLT · São Paulo, Brazil"). */
  onSave: (update: ContextUpdate, shown: string) => void;
};

/** The pencil: correct the contract or location Compass resolved; the last question is answered again. */
export function ContextDialog({ open, onOpenChange, context, locations, onSave }: Props) {
  const t = useTranslations("manager.situation");
  const tc = useTranslations("common");
  const locale = useLocale();
  const [contract, setContract] = useState(context.contractType ?? "");
  const [place, setPlace] = useState<LocationValue>(initialLocation(locations, context.location));

  const contractType = contract.trim() && contract.trim() !== context.contractType ? contract.trim() : undefined;
  const location = place.location && place.location !== context.location ? place.location : undefined;
  const update: ContextUpdate = { ...(contractType && { contractType }), ...(location && { location }) };
  const shown = [contractType, location && locationLabel(locations, location, (c) => countryName(c, locale))].filter(Boolean).join(" · ");

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent showCloseButton={false} aria-describedby={undefined} className={RESPONSIVE_DIALOG}>
        <Grabber />
        <form
          className="grid gap-3.5"
          onSubmit={(event) => {
            event.preventDefault();
            if (!shown) return;
            onSave(update, shown);
            onOpenChange(false);
          }}
        >
          <DialogTitle className="font-heading text-2xl font-bold">{t("contextTitle")}</DialogTitle>
          <label className="flex flex-col gap-1.5 text-[13px] font-semibold text-secondary-foreground">
            {t("contract")}
            <input
              autoComplete="off"
              value={contract}
              maxLength={60}
              onChange={(event) => setContract(event.target.value)}
              className="h-12 rounded-[10px] border border-input bg-card px-3 text-[15px] font-normal text-foreground"
            />
          </label>
          <LocationPicker locations={locations} value={place} onChange={setPlace} />
          <DialogFooter>
            <Button type="button" variant="outline" size="lg" className="h-12 rounded-xl" onClick={() => onOpenChange(false)}>
              {tc("cancel")}
            </Button>
            <Button type="submit" size="lg" className="h-12 rounded-xl" disabled={!shown}>
              {t("answerAgain")}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  );
}
