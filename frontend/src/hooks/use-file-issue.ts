import { useTranslations } from "next-intl";
import type { PolicyFile } from "@/lib/api/types";

/** Why a failed or blocked file can't be used, in the viewer's language; undefined for any other file. */
export function useFileIssue() {
  const t = useTranslations("policy.files");
  return (file: PolicyFile): string | undefined => {
    if (file.status === "BLOCKED") {
      if (file.blockReason === "HIDDEN_INSTRUCTIONS" && file.blockPage) {
        return t("blockReasons.HIDDEN_INSTRUCTIONS_ON_PAGE", { page: file.blockPage });
      }
      return file.blockReason ? t(`blockReasons.${file.blockReason}`) : t("blocked");
    }
    if (file.status === "FAILED") return file.failureReason ? t(`failureReasons.${file.failureReason}`) : t("failed");
    return undefined;
  };
}
