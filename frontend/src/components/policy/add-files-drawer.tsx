"use client";

import { Plus } from "lucide-react";
import dynamic from "next/dynamic";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useTranslations } from "next-intl";
import { useEffect, useState } from "react";
import { Button } from "@/components/ui/button";
import { Sheet } from "@/components/ui/sheet";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { PolicyFile } from "@/lib/api/types";

const UPLOAD_PARAM = "upload";
const VERSION_PARAM = "v";

/** The drawer chunk loads on hover/focus of the button, so it is ready when clicked. */
const loadDrawer = () => import("./add-files-sheet");
const AddFilesSheet = dynamic(() => loadDrawer().then((m) => m.AddFilesSheet));

type Props = {
  files: PolicyFile[];
  blocked: boolean;
  /** The draft is being published: files can change only after it finishes. */
  publishing?: boolean;
  /** Files dropped outside the drawer: it opens and uploads them. */
  dropped?: File[];
};

/** The drawer state lives in the URL so it stays open when the first upload creates the draft and the page re-renders. */
export function AddFilesButton({ files, blocked, publishing = false, dropped }: Props) {
  const t = useTranslations("policy.upload");
  const tp = useTranslations("policy.publish");
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const open = searchParams.has(UPLOAD_PARAM);
  const [loaded, setLoaded] = useState(open);
  if (open && !loaded) setLoaded(true);

  const setOpen = (next: boolean) => {
    const query = new URLSearchParams(searchParams);
    if (next) {
      // Without a selected version the page shows the draft, so it lands there once the first upload creates it.
      query.delete(VERSION_PARAM);
      query.set(UPLOAD_PARAM, "1");
    } else query.delete(UPLOAD_PARAM);
    const qs = query.toString();
    router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false });
  };

  useEffect(() => {
    if (dropped && !searchParams.has(UPLOAD_PARAM)) setOpen(true);
    // Opens once per drop; later URL changes (closing the drawer) must not reopen it.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [dropped]);

  if (blocked || publishing) {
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
        <TooltipContent>{publishing ? tp("afterPublishing") : t("blocked")}</TooltipContent>
      </Tooltip>
    );
  }

  return (
    <>
      <Button size="lg" className="h-11 shrink-0 rounded-xl" onPointerEnter={loadDrawer} onFocus={loadDrawer} onClick={() => setOpen(true)}>
        <Plus aria-hidden />
        {t("add")}
      </Button>
      <Sheet open={open} onOpenChange={setOpen}>
        {(loaded || dropped) && <AddFilesSheet files={files} dropped={dropped} onDone={() => setOpen(false)} />}
      </Sheet>
    </>
  );
}
