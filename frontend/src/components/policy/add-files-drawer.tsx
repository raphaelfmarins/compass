"use client";

import { Plus, Upload, X } from "lucide-react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useTranslations } from "next-intl";
import { useRef, useState, useTransition } from "react";
import { removeFile, uploadFiles } from "@/app/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetDescription, SheetFooter, SheetTitle } from "@/components/ui/sheet";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { PolicyFile } from "@/lib/api/types";
import { formatBytes } from "@/lib/format";
import { canPublish, draftProgress } from "@/lib/policy";
import { ProgressBar, FileProgress } from "./progress";

export const ACCEPTED_FILES = ".pdf,.docx,.txt";
const UPLOAD_PARAM = "upload";

type Props = { files: PolicyFile[]; blocked: boolean };

/** The drawer state lives in the URL so it stays open when the first upload creates the draft and the page re-renders. */
export function AddFilesButton({ files, blocked }: Props) {
  const t = useTranslations("policy.upload");
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const open = searchParams.has(UPLOAD_PARAM);
  const setOpen = (next: boolean) => {
    const query = new URLSearchParams(searchParams);
    if (next) query.set(UPLOAD_PARAM, "1");
    else query.delete(UPLOAD_PARAM);
    const qs = query.toString();
    router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false });
  };

  if (blocked) {
    return (
      <Tooltip>
        <TooltipTrigger asChild>
          <span tabIndex={0} className="inline-flex">
            <Button disabled size="lg" className="rounded-xl">
              <Plus aria-hidden />
              {t("add")}
            </Button>
          </span>
        </TooltipTrigger>
        <TooltipContent>{t("blocked")}</TooltipContent>
      </Tooltip>
    );
  }

  return (
    <>
      <Button size="lg" className="h-11 shrink-0 rounded-xl" onClick={() => setOpen(true)}>
        <Plus aria-hidden />
        {t("add")}
      </Button>
      <Sheet open={open} onOpenChange={setOpen}>
        <AddFilesDrawer files={files} onDone={() => setOpen(false)} />
      </Sheet>
    </>
  );
}

function AddFilesDrawer({ files, onDone }: { files: PolicyFile[]; onDone: () => void }) {
  const t = useTranslations("policy.upload");
  const tc = useTranslations("common");
  const input = useRef<HTMLInputElement>(null);
  const [pending, startTransition] = useTransition();
  const [error, setError] = useState<string>();
  const progress = draftProgress(files);
  const ready = canPublish(files);

  const run = (action: () => Promise<{ error?: string }>) =>
    startTransition(async () => {
      const result = await action();
      setError(result.error && tc("error"));
    });

  const upload = (list: FileList | null) => {
    if (!list || list.length === 0) return;
    const form = new FormData();
    for (const file of Array.from(list)) form.append("files", file);
    run(() => uploadFiles(form));
    if (input.current) input.current.value = "";
  };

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
      {files.length > 0 && (
        <div className="flex flex-col gap-1.5">
          <div className="flex justify-between text-sm font-semibold">
            <span>{ready ? t("draftReady") : t("processing", progress)}</span>
            <span className="tabular-nums">{progress.percent}%</span>
          </div>
          <ProgressBar value={progress.percent} label={t("processing", progress)} done={ready} className="h-1.5" />
        </div>
      )}
      <ul className="flex flex-1 flex-col overflow-y-auto">
        {files.map((file) => (
          <li key={file.id} className="flex items-center gap-3 border-b py-2.5">
            <span className="flex min-w-0 flex-1 flex-col gap-0.5">
              <span className="truncate text-sm font-medium">{file.name}</span>
              <span className="text-xs text-muted-foreground">{formatBytes(file.sizeBytes)}</span>
            </span>
            <FileProgress file={file} />
            <Button
              variant="ghost"
              size="icon-sm"
              className="rounded-full text-muted-foreground"
              aria-label={t("removeFile", { name: file.name })}
              disabled={pending}
              onClick={() => run(() => removeFile(file.id))}
            >
              <X aria-hidden />
            </Button>
          </li>
        ))}
      </ul>
      <SheetFooter className="flex-col gap-1.5 p-0">
        <Button size="lg" className="h-12 rounded-xl" onClick={onDone}>
          {t("done")}
        </Button>
        <span className="text-center text-xs text-muted-foreground">{t("note")}</span>
      </SheetFooter>
    </SheetContent>
  );
}
