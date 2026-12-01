"use client";

import { ChevronRight, Download, Info, Pencil, ShieldAlert, Trash2, Upload } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { useOptimistic, useRef, useState, useTransition } from "react";
import { listFileRules, removeFile, replaceFile } from "@/app/[locale]/admin/policy/actions";
import { Button } from "@/components/ui/button";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { useErrorMessage } from "@/hooks/use-error-message";
import { useFileIssue } from "@/hooks/use-file-issue";
import { COUNTRIES, type Country, type PolicyFile, type Rule } from "@/lib/api/types";
import { countriesLabel, ruleScope } from "@/lib/format";
import { ACCEPTED_FILES, hasNoRules } from "@/lib/policy";
import { TranslationNote } from "@/components/translation-note";
import { cn } from "@/lib/utils";
import { FileProgress } from "./progress";
import { downloadHref } from "./source-link";

const GRID = "grid items-center gap-3 px-4";
const COLUMNS = "grid-cols-[32px_minmax(0,1fr)_56px_150px_40px]";
const COLUMNS_WITH_COUNTRY = "grid-cols-[32px_minmax(0,2.4fr)_1fr_56px_150px_40px]";

type Props = {
  files: PolicyFile[];
  versionId: string;
  editable: boolean;
  country?: Country;
  /** The draft is being published: Replace and Remove wait until it finishes. */
  publishing?: boolean;
};

/** Without a country filter, a Country column shows what each file covers. Removing hides the row at once (optimistic). */
export function FileTable({ files, versionId, editable, country, publishing = false }: Props) {
  const t = useTranslations("policy.files");
  const errorMessage = useErrorMessage();
  const grid = cn(GRID, country ? COLUMNS : COLUMNS_WITH_COUNTRY);
  const [shown, hide] = useOptimistic(files, (list, id: string) => list.filter((file) => file.id !== id));
  const [error, setError] = useState<string>();
  const [, startTransition] = useTransition();

  const remove = (id: string) =>
    startTransition(async () => {
      setError(undefined);
      hide(id);
      const result = await removeFile(id);
      if (result.error) setError(errorMessage(result.error));
    });

  const alert = error && (
    <p role="alert" className="text-sm text-removed-foreground">
      {error}
    </p>
  );
  if (shown.length === 0) {
    return (
      <>
        {alert}
        <p className="rounded-xl bg-card p-4 text-sm text-muted-foreground">{t("empty")}</p>
      </>
    );
  }

  return (
    <>
      {alert}
      <div className="overflow-x-auto rounded-xl border bg-card">
        <div role="table" aria-label={t("label")} className="min-w-[560px]">
          <div role="row" className={cn(grid, "py-3 text-[13px] font-semibold text-muted-foreground")}>
            <span />
            <span role="columnheader">{t("name")}</span>
            {!country && <span role="columnheader">{t("country")}</span>}
            <span role="columnheader" className="text-right">
              {t("rules")}
            </span>
            <span role="columnheader">{t("status")}</span>
            <span />
          </div>
          {shown.map((file) => (
            <FileRow
              key={file.id}
              file={file}
              versionId={versionId}
              editable={editable}
              publishing={publishing}
              country={country}
              grid={grid}
              onRemove={() => remove(file.id)}
            />
          ))}
        </div>
      </div>
    </>
  );
}

type RowProps = {
  file: PolicyFile;
  versionId: string;
  editable: boolean;
  publishing: boolean;
  country?: Country;
  grid: string;
  onRemove: () => void;
};

function FileRow({ file, versionId, editable, publishing, country, grid, onRemove }: RowProps) {
  const t = useTranslations("policy.files");
  const tp = useTranslations("policy");
  const locale = useLocale();
  const covered = file.countries ?? [];
  const [expanded, setExpanded] = useState(false);
  const [rules, setRules] = useState<Rule[]>();
  const [pending, startTransition] = useTransition();
  const [notice, setNotice] = useState<string>();
  const replaceInput = useRef<HTMLInputElement>(null);
  const tu = useTranslations("policy.upload");
  const errorMessage = useErrorMessage();
  const issue = useFileIssue();
  const blocked = file.status === "BLOCKED";
  const noRules = hasNoRules(file);

  const toggle = () => {
    setExpanded(!expanded);
    if (!rules && !blocked && !noRules) startTransition(async () => setRules(await listFileRules(versionId, file.id, country, locale)));
  };

  const replace = (list: FileList | null) => {
    const chosen = list?.[0];
    if (!chosen) return;
    const form = new FormData();
    form.append("file", chosen);
    startTransition(async () => {
      setNotice(undefined);
      const result = await replaceFile(file.id, form);
      if (result.rejected) setNotice(tu("notAccepted", { reason: tu(`reasons.${result.rejected}`) }));
      else if (result.error) setNotice(errorMessage(result.error));
    });
  };

  return (
    <div role="rowgroup" className="border-t">
      <div role="row" className={cn(grid, "min-h-[52px] text-sm")}>
        <Button
          variant="ghost"
          size="icon-sm"
          aria-expanded={expanded}
          aria-label={t("showRules", { name: file.name })}
          onClick={toggle}
          className="text-muted-foreground"
        >
          <ChevronRight aria-hidden className={cn("transition-transform", expanded && "rotate-90")} />
        </Button>
        <span role="cell" className="truncate font-medium">
          {file.name}
        </span>
        {!country && (
          <span role="cell" className="truncate">
            {countriesLabel(covered, COUNTRIES, locale, tp("allCountries"))}
          </span>
        )}
        <span role="cell" className={cn("text-right tabular-nums", noRules && "font-bold text-draft-foreground")}>
          {blocked ? "—" : (file.ruleCount ?? "—")}
        </span>
        <span role="cell">
          <FileProgress file={file} />
        </span>
        <span role="cell" className="flex justify-end">
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <Button variant="outline" size="icon" className="rounded-lg" aria-label={t("edit")} title={t("edit")} disabled={pending}>
                <Pencil aria-hidden />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" className="min-w-40">
              <DropdownMenuItem asChild>
                <a href={downloadHref(file.id)}>
                  <Download aria-hidden />
                  {t("download")}
                </a>
              </DropdownMenuItem>
              {editable && (
                // Disabled items ignore the pointer, so the wrapper carries the hint.
                <div title={publishing ? tp("publish.afterPublishing") : undefined}>
                  <DropdownMenuItem disabled={publishing} onSelect={() => replaceInput.current?.click()}>
                    <Upload aria-hidden />
                    {t("replace")}
                  </DropdownMenuItem>
                  <DropdownMenuItem disabled={publishing} className="text-removed-foreground" onSelect={onRemove}>
                    <Trash2 aria-hidden className="text-removed-foreground" />
                    {t("remove")}
                  </DropdownMenuItem>
                </div>
              )}
            </DropdownMenuContent>
          </DropdownMenu>
          {editable && (
            <input
              ref={replaceInput}
              type="file"
              accept={ACCEPTED_FILES}
              className="hidden"
              aria-hidden
              tabIndex={-1}
              onChange={(event) => replace(event.target.files)}
            />
          )}
        </span>
      </div>
      {notice && (
        <p role="alert" className="pb-3 pl-[60px] text-sm font-semibold text-removed-foreground">
          {notice}
        </p>
      )}
      {expanded &&
        (blocked ? (
          <div className="bg-[#FAFBFA] pr-4 pb-3.5 pl-[60px]">
            <p className="flex items-center gap-2 py-3 text-sm leading-5 text-removed-foreground">
              <ShieldAlert className="size-4 shrink-0" aria-hidden />
              {issue(file)}
            </p>
          </div>
        ) : noRules ? (
          <div className="bg-[#FAFBFA] pr-4 pb-3.5 pl-[60px]">
            <p role="status" className="flex items-center gap-2 py-3 text-sm leading-5">
              <Info className="size-4 shrink-0 text-draft" aria-hidden />
              {t("noPolicyRules")}
            </p>
          </div>
        ) : (
          <FileRules rules={rules} hiddenLinks={file.hiddenLinkCount} />
        ))}
    </div>
  );
}

function FileRules({ rules, hiddenLinks }: { rules?: Rule[]; hiddenLinks?: number }) {
  const t = useTranslations("policy");
  const locale = useLocale();
  if (!rules) return <div className="h-10 bg-background/50" aria-busy />;

  return (
    <ul className="flex flex-col bg-[#FAFBFA] pr-4 pb-3.5 pl-[60px]">
      {rules.length === 0 && <li className="py-2.5 text-sm text-muted-foreground">{t("files.noRules")}</li>}
      {rules.map((rule) => (
        <li key={rule.id} className="flex flex-wrap items-baseline gap-x-3.5 gap-y-1 border-b py-2.5 last:border-b-0">
          <span className="w-14 shrink-0 text-xs font-semibold text-primary">{rule.source?.section}</span>
          <span className="flex min-w-0 flex-[1_1_360px] flex-col gap-0.5">
            <span className="text-sm leading-5">{rule.translation?.text ?? rule.text}</span>
            {rule.translation && <TranslationNote from={rule.translation.from} original={rule.text} />}
            <span className="text-xs text-muted-foreground">{t("rules.appliesTo", { scope: ruleScope(rule.appliesTo, locale, t("rules.everyCountry")) })}</span>
          </span>
          <span className="text-xs text-secondary-foreground">{t(`topic.${rule.topic}`)}</span>
        </li>
      ))}
      {!!hiddenLinks && <li className="pt-2.5 text-[13px] text-muted-foreground">{t("files.hiddenLinks", { count: hiddenLinks })}</li>}
    </ul>
  );
}
