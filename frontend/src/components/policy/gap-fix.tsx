"use client";

import { TriangleAlert } from "lucide-react";
import Link from "next/link";
import { useTranslations } from "next-intl";
import type { CoverageGap } from "@/lib/api/types";
import { gapNote, type GapChoice } from "@/lib/policy";
import { cn } from "@/lib/utils";

const CONTACT_MAX_LENGTH = 500;

type Props = {
  gap: CoverageGap;
  choice?: GapChoice;
  contact: string;
  onChoice: (choice: GapChoice) => void;
  onContact: (contact: string) => void;
  /** Opens the Add files drawer; the dialog closes. */
  uploadHref: string;
  onUpload: () => void;
};

/** The three fixes for the draft's coverage gap, shown in the publish dialog. */
export function GapFixFields({ gap, choice, contact, onChoice, onContact, uploadHref, onUpload }: Props) {
  const t = useTranslations("policy.gap");
  return (
    <div
      role="radiogroup"
      aria-labelledby="gap-title"
      className="flex flex-col gap-1.5 rounded-xl border border-[#E3C987] bg-draft-soft p-3"
    >
      <span id="gap-title" className="flex items-center gap-2 pb-0.5 text-sm font-bold text-draft-foreground">
        <TriangleAlert className="size-4" aria-hidden />
        {t("title")}
      </span>
      {gap.previousContact && (
        <Option value="KEEP_PREVIOUS" choice={choice} onChoice={onChoice}>
          <span className="flex flex-wrap items-center gap-1.5 text-sm font-semibold text-foreground">
            {t("keep")}
            <span className="rounded-full bg-primary px-2 py-px text-[11px] font-semibold text-primary-foreground">{t("recommended")}</span>
          </span>
          <span className="text-[13px] leading-[18px] text-secondary-foreground">{t("previousContact", { contact: gap.previousContact })}</span>
        </Option>
      )}
      <Option value="UPLOAD" choice={choice} onChoice={onChoice}>
        <span className="text-sm font-semibold text-foreground">{t("upload")}</span>
        <span className="text-[13px] text-secondary-foreground">
          {t("uploadHint")}{" "}
          <Link href={uploadHref} scroll={false} onClick={onUpload} className="font-semibold text-primary">
            {t("chooseFile")}
          </Link>
        </span>
      </Option>
      <Option value="SET_HERE" choice={choice} onChoice={onChoice}>
        <span className="text-sm font-semibold text-foreground">{t("set")}</span>
        <input
          type="text"
          aria-label={t("contact")}
          placeholder={t("contact")}
          maxLength={CONTACT_MAX_LENGTH}
          value={contact}
          onFocus={() => onChoice("SET_HERE")}
          onChange={(event) => onContact(event.target.value)}
          className="h-[34px] rounded-lg border border-input bg-card px-2.5 text-[13px] text-foreground"
        />
      </Option>
      <span role="status" className="pt-0.5 text-[13px] text-draft-foreground">
        {t(`notes.${gapNote(choice, contact)}`)}
      </span>
    </div>
  );
}

type OptionProps = { value: GapChoice; choice?: GapChoice; onChoice: (choice: GapChoice) => void; children: React.ReactNode };

function Option({ value, choice, onChoice, children }: OptionProps) {
  const checked = value === choice;
  return (
    <label
      className={cn(
        "grid cursor-pointer grid-cols-[20px_minmax(0,1fr)] items-start gap-2.5 rounded-[10px] bg-card px-3 py-2.5",
        checked ? "border-2 border-primary" : "border border-[#E3C987]",
      )}
    >
      <input
        type="radio"
        name="gap-fix"
        value={value}
        checked={checked}
        onChange={() => onChoice(value)}
        className="mt-px size-[18px] accent-primary"
      />
      <span className="flex min-w-0 flex-col gap-1">{children}</span>
    </label>
  );
}
