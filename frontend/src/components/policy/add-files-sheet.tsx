"use client";

import { Upload, X } from "lucide-react";
import { useTranslations } from "next-intl";
import { useEffect, useOptimistic, useRef, useState, useTransition } from "react";
import { removeFile, uploadFiles } from "@/app/[locale]/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { SheetContent, SheetDescription, SheetFooter, SheetTitle } from "@/components/ui/sheet";
import { useErrorMessage } from "@/hooks/use-error-message";
import type { PolicyFile, RejectedFile } from "@/lib/api/types";
import { formatBytes } from "@/lib/format";
import { ACCEPTED_FILES, canPublish, draftProgress } from "@/lib/policy";
import { FileProgress, ProgressBar } from "./progress";

type Rejected = RejectedFile & { key: string };

/**
 * Drawer content of "Add files"; loaded on demand. Removing a file hides it at once and rolls back on error.
 * Rejected uploads are not stored: they stay as rows with the reason until removed here.
 */
export function AddFilesSheet({ files, dropped, onDone }: { files: PolicyFile[]; dropped?: File[]; onDone: () => void }) {
  const t = useTranslations("policy.upload");
  const errorMessage = useErrorMessage();
  const input = useRef<HTMLInputElement>(null);
  const [pending, startTransition] = useTransition();
  const [error, setError] = useState<string>();
  const [rejected, setRejected] = useState<Rejected[]>([]);
  const [shown, hide] = useOptimistic(files, (list, id: string) => list.filter((file) => file.id !== id));
  const progress = draftProgress(shown);
  const ready = canPublish(shown);

  const run = (action: () => Promise<{ error?: string }>) =>
    startTransition(async () => {
      setError(undefined);
      const result = await action();
      if (result.error) setError(errorMessage(result.error));
    });

  const upload = (list: ArrayLike<File> | null) => {
    if (!list || list.length === 0) return;
    const form = new FormData();
    for (const file of Array.from(list)) form.append("files", file);
    run(async () => {
      const result = await uploadFiles(form);
      const added = result.rejected.map((file) => ({ ...file, key: crypto.randomUUID() }));
      if (added.length > 0) setRejected((current) => [...current, ...added]);
      return result;
    });
    if (input.current) input.current.value = "";
  };

  /** Files dropped outside the drawer (first access) are uploaded once, as if dropped here. */
  const uploaded = useRef<File[]>(undefined);
  useEffect(() => {
    if (!dropped || uploaded.current === dropped) return;
    uploaded.current = dropped;
    upload(dropped);
  });

  const remove = (id: string) =>
    run(() => {
      hide(id);
      return removeFile(id);
    });

  return (
    <SheetContent className="w-[460px] max-w-full gap-4 p-6 sm:max-w-[460px]">
      <SheetTitle className="font-heading text-[22px] font-bold">{t("add")}</SheetTitle>
      <div
        onDragOver={(event) => event.preventDefault()}
        onDrop={(event) => {
          event.preventDefault();
          upload(event.dataTransfer.files);
        }}
        className="flex flex-col items-center gap-1.5 rounded-2xl border-2 border-dashed border-pending p-6 text-center"
      >
        <Upload className="size-7 text-primary" aria-hidden />
        <p className="text-[15px] font-semibold">{t("drop")}</p>
        <Button variant="outline" disabled={pending} onClick={() => input.current?.click()}>
          {t("choose")}
        </Button>
        <input
          ref={input}
          type="file"
          multiple
          accept={ACCEPTED_FILES}
          className="hidden"
          data-testid="upload-input"
          onChange={(event) => upload(event.target.files)}
        />
        <SheetDescription className="text-xs">{t("hint")}</SheetDescription>
      </div>
      {error && (
        <p role="alert" className="text-sm text-removed-foreground">
          {error}
        </p>
      )}
      {shown.length > 0 && (
        <div className="flex flex-col gap-1.5">
          <div className="flex justify-between text-sm font-semibold">
            <span>{ready ? t("draftReady") : t("processing", progress)}</span>
            <span className="tabular-nums">{progress.percent}%</span>
          </div>
          <ProgressBar value={progress.percent} label={t("processing", progress)} done={ready} className="h-1.5" />
        </div>
      )}
      <ul className="flex flex-1 flex-col overflow-y-auto">
        {shown.map((file) => (
          <li key={file.id} className="flex items-center gap-3 border-b py-2.5">
            <span className="flex min-w-0 flex-1 flex-col gap-0.5">
              <span className="truncate text-sm font-medium">{file.name}</span>
              <span className="text-xs text-muted-foreground">{formatBytes(file.sizeBytes)}</span>
            </span>
            <FileProgress file={file} />
            <RemoveButton label={t("removeFile", { name: file.name })} disabled={pending} onClick={() => remove(file.id)} />
          </li>
        ))}
        {rejected.map((file) => (
          <li key={file.key} className="flex items-center gap-3 border-b py-2.5">
            <span className="flex min-w-0 flex-1 flex-col gap-0.5">
              <span className="truncate text-sm font-medium">{file.name}</span>
              <span className="text-xs font-semibold text-removed-foreground">
                {t("notAccepted", { reason: t(`reasons.${file.reason}`) })}
              </span>
            </span>
            <RemoveButton
              label={t("removeFile", { name: file.name })}
              onClick={() => setRejected((current) => current.filter((item) => item.key !== file.key))}
            />
          </li>
        ))}
      </ul>
      <SheetFooter className="flex-col gap-1.5 p-0">
        <Button size="lg" className="h-12 rounded-xl" onClick={onDone}>
          {rejected.length > 0 ? t("addCount", { count: shown.length }) : t("done")}
        </Button>
        <span className="text-center text-xs text-muted-foreground">{t("note")}</span>
      </SheetFooter>
    </SheetContent>
  );
}

function RemoveButton({ label, disabled, onClick }: { label: string; disabled?: boolean; onClick: () => void }) {
  return (
    <Button variant="ghost" size="icon-sm" className="rounded-full text-muted-foreground" aria-label={label} disabled={disabled} onClick={onClick}>
      <X aria-hidden />
    </Button>
  );
}
