"use client";

import { ChevronLeft } from "lucide-react";
import { useRouter } from "next/navigation";

/** Back to where the source was opened from (the conversation); home when opened directly. */
export function BackLink({ label }: { label: string }) {
  const router = useRouter();
  return (
    <button
      type="button"
      onClick={() => (history.length > 1 ? router.back() : router.push("/"))}
      className="flex min-h-11 items-center gap-1 px-1.5 text-[15px] font-semibold text-primary"
    >
      <ChevronLeft className="size-5" aria-hidden />
      {label}
    </button>
  );
}
