"use client";

import { useDelayed } from "@/hooks/use-delayed";
import { cn } from "@/lib/utils";

/** Data that arrives sooner than this shows no skeleton at all (no flicker). */
export const SKELETON_DELAY_MS = 120;

/** Suspense fallback: renders the skeleton only when loading takes longer than SKELETON_DELAY_MS. */
export function Skeleton({ children }: { children: React.ReactNode }) {
  const visible = useDelayed(SKELETON_DELAY_MS);
  return (
    <div data-skeleton aria-busy="true" className={cn("flex flex-col gap-5", !visible && "invisible")}>
      {visible && children}
    </div>
  );
}

export function Bone({ className }: { className?: string }) {
  return <div className={cn("animate-pulse rounded-xl bg-muted", className)} />;
}
