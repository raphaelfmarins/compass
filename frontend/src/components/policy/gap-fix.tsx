"use client";

import { TriangleAlert } from "lucide-react";
import { useTranslations } from "next-intl";
import { useRef } from "react";
import { useFileIssue } from "@/hooks/use-file-issue";
import type { CoverageGap, PolicyFile } from "@/lib/api/types";
import { ACCEPTED_FILES, gapNote, type GapChoice, type GapUpload, type GapUploadState } from "@/lib/policy";
import { cn } from "@/lib/utils";

const CONTACT_MAX_LENGTH = 500;

type Props = {
  gap: CoverageGap;
  choice?: GapChoice;
  contact: string;
  onChoice: (choice: GapChoice) => void;
  onContact: (contact: string) => void;
  upload: GapUpload;
  uploadState: GapUploadState;
  /** The draft file uploaded here, once the page has it. */
  uploadedFile?: PolicyFile;
  /** Uploads the chosen file into the draft; the dialog stays open while it is processed. */
  onUpload: (file: File) => void;
};

/** The three fixes for the draft's coverage gap, shown in the publish dialog. */
export function GapFixFields({ gap, choice, contact, onChoice, onContact, upload, uploadState, uploadedFile, onUpload }: Props) {
  const t = useTranslations("policy.gap");
  const input = useRef<HTMLInputElement>(null);
  const busy = uploadState === "uploading" || uploadState === "processing";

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
          <button
            type="button"
            disabled={busy}
            onClick={() => input.current?.click()}
            className="font-semibold text-primary underline-offset-2 hover:underline disabled:text-muted-foreground"
          >
            {t("chooseFile")}
          </button>
        </span>
        <input
          ref={input}
          type="file"
          accept={ACCEPTED_FILES}
          className="hidden"
          data-testid="gap-upload-input"
          onChange={(event) => {
            const file = event.target.files?.[0];
            if (file) onUpload(file);
            event.target.value = "";
          }}
        />
        <UploadStatus state={uploadState} upload={upload} file={uploadedFile} />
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
        {t(`notes.${gapNote(choice, contact, uploadState)}`)}
      </span>
    </div>
  );
}

/** One line under "Upload a file": progress, the outcome, or why the file can't close the gap. */
function UploadStatus({ state, upload, file }: { state: GapUploadState; upload: GapUpload; file?: PolicyFile }) {
  const t = useTranslations("policy");
  const issue = useFileIssue();
  const line = (() => {
    switch (state) {
      case "uploading":
        return { text: t("gap.uploading"), error: false };
      case "processing":
        return { text: t("gap.processing", { percent: file?.progress ?? 0 }), error: false };
      case "covered":
        return { text: t("gap.covered"), error: false };
      case "notCovering":
        return { text: t("gap.notCovering"), error: true };
      case "blocked":
        return { text: (file && issue(file)) ?? t("files.blocked"), error: true };
      case "failed":
        return { text: (file && issue(file)) ?? t("files.failed"), error: true };
      case "rejected":
        return { text: t("upload.notAccepted", { reason: t(`upload.reasons.${upload.rejected!}`) }), error: true };
      case "error":
        return { text: t("gap.uploadError"), error: true };
      default:
        return undefined;
    }
  })();
  if (!line) return null;
  return (
    <span
      aria-live="polite"
      className={cn("text-[13px] tabular-nums", line.error ? "font-semibold text-removed-foreground" : "text-secondary-foreground")}
    >
      {line.text}
    </span>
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
