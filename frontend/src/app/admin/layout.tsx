import { AdminNav } from "@/components/admin-nav";

export default function AdminLayout({ children }: { children: React.ReactNode }) {
  return (
    <div className="flex min-h-dvh">
      <AdminNav />
      <main className="flex min-w-0 max-w-[1200px] flex-1 flex-col gap-7 px-4 pt-5 pb-12 md:px-10">{children}</main>
    </div>
  );
}
