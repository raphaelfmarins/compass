"use client";

import { useEffect, useRef } from "react";

/** Calls onTick every intervalMs while active; stops as soon as active turns false. */
export function usePolling(active: boolean, intervalMs: number, onTick: () => void) {
  const tick = useRef(onTick);
  useEffect(() => {
    tick.current = onTick;
  });

  useEffect(() => {
    if (!active) return;
    const id = setInterval(() => tick.current(), intervalMs);
    return () => clearInterval(id);
  }, [active, intervalMs]);
}
