import { getLocale, getTranslations } from "next-intl/server";
import type { Rule } from "@/lib/api/types";
import { ruleScope } from "@/lib/format";
import { SourceLink } from "./source-link";

export async function RuleList({ rules }: { rules: Rule[] }) {
  const t = await getTranslations("policy.rules");
  const locale = await getLocale();
  if (rules.length === 0) return <Empty>{t("empty")}</Empty>;

  return (
    <ul className="flex flex-col rounded-xl border bg-card">
      {rules.map((rule) => (
        <li key={rule.id} className="flex flex-col gap-1.5 border-b px-4 py-3 last:border-b-0">
          <div className="flex flex-wrap items-center gap-x-3.5 gap-y-2">
            <span className="min-w-0 flex-[1_1_300px] text-[15px] leading-[22px]">{rule.text}</span>
            <SourceLink source={rule.source} />
          </div>
          <span className="text-[13px] text-secondary-foreground">{t("appliesTo", { scope: ruleScope(rule.appliesTo, locale) })}</span>
          {rule.replaces?.text && (
            <span className="text-[13px] text-muted-foreground">{t("replaces", { text: rule.replaces.text })}</span>
          )}
        </li>
      ))}
    </ul>
  );
}

export function Empty({ children }: { children: React.ReactNode }) {
  return <p className="rounded-xl bg-card p-4 text-sm text-muted-foreground">{children}</p>;
}
