import { getTranslations } from "next-intl/server";
import { AdminPreferences } from "@/components/admin-preferences";

export default async function AdminPreferencesPage() {
  const t = await getTranslations("session");
  return (
    <>
      <h1 className="sr-only">{t("preferences")}</h1>
      <AdminPreferences />
    </>
  );
}
