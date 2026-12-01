"use client";

import { Loader2 } from "lucide-react";
import { useLinkStatus } from "next/link";
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";

type Pending = { pending: boolean; report: (delta: number) => void };

const PendingContext = createContext<Pending>({ pending: false, report: () => {} });

/**
 * Tracks the policy links still navigating. Search-param navigations keep the old screen until the new one is ready,
 * so without this a click shows nothing for as long as the next version or tab loads.
 */
export function NavigationPendingProvider({ children }: { children: React.ReactNode }) {
  const [count, setCount] = useState(0);
  const report = useCallback((delta: number) => setCount((current) => current + delta), []);
  const value = useMemo(() => ({ pending: count > 0, report }), [count, report]);
  return <PendingContext value={value}>{children}</PendingContext>;
}

/** Placed inside a Link: reports its navigation while it is pending and, with `spinner`, shows one at once. */
export function LinkPending({ spinner = false }: { spinner?: boolean }) {
  const { pending } = useLinkStatus();
  const { report } = useContext(PendingContext);
  useEffect(() => {
    if (!pending) return;
    report(1);
    return () => report(-1);
  }, [pending, report]);
  return spinner && pending ? <Loader2 data-pending aria-hidden className="size-3.5 motion-safe:animate-spin" /> : null;
}

/**
 * Shows `fallback` (the content's skeleton) while a policy link navigates. The content stays mounted, only hidden, so
 * a link inside it keeps reporting and its state survives.
 */
export function PendingContent({ fallback, children }: { fallback: React.ReactNode; children: React.ReactNode }) {
  const { pending } = useContext(PendingContext);
  return (
    <>
      {pending && fallback}
      <div hidden={pending} className={pending ? undefined : "contents"}>
        {children}
      </div>
    </>
  );
}
