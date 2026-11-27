"use client";

import { useEffect, useState } from "react";

/** False until delayMs have passed since mount; avoids flashing UI for work that finishes quickly. */
export function useDelayed(delayMs: number): boolean {
  const [elapsed, setElapsed] = useState(false);
  useEffect(() => {
    const id = setTimeout(() => setElapsed(true), delayMs);
    return () => clearTimeout(id);
  }, [delayMs]);
  return elapsed;
}
