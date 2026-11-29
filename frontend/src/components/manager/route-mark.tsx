"use client";

import { useTranslations } from "next-intl";
import { Tooltip, TooltipContent, TooltipTrigger } from "@/components/ui/tooltip";
import type { Route } from "@/lib/api/types";
import { ROUTE_DOT } from "@/lib/manager";
import { cn } from "@/lib/utils";

/** The situation's route colour, always labelled (tooltip and accessible name). Nothing until the route is known. */
export function RouteMark({ route, className }: { route?: Route; className?: string }) {
  const t = useTranslations("manager.routes");
  if (!route) return null;
  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <span role="img" aria-label={t(route)} className={cn("size-2 shrink-0 rounded-full", ROUTE_DOT[route], className)} />
      </TooltipTrigger>
      <TooltipContent>{t(route)}</TooltipContent>
    </Tooltip>
  );
}
