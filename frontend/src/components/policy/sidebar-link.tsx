import Link from "next/link";
import { cn } from "@/lib/utils";
import { LinkPending } from "./navigation-pending";

type Props = { href: string; active: boolean; count: number; children: React.ReactNode; className?: string };

export function SidebarLink({ href, active, count, children, className }: Props) {
  return (
    <Link
      href={href}
      aria-current={active ? "true" : undefined}
      className={cn(
        "flex min-h-10 items-center justify-between gap-2 rounded-lg px-3 text-sm",
        active ? "bg-accent font-semibold text-accent-foreground" : "hover:bg-muted",
        className,
      )}
    >
      <span className="min-w-0 truncate">{children}</span>
      <span className="text-muted-foreground tabular-nums">{count}</span>
      {!active && <LinkPending />}
    </Link>
  );
}

export function Sidebar({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <aside aria-label={label} className="flex min-w-[200px] flex-[0_1_230px] flex-col gap-0.5">
      {children}
    </aside>
  );
}
