import { getLocale, getTranslations } from "next-intl/server";
import type { Rule } from "@/lib/api/types";
import { ruleScope } from "@/lib/format";
import { TranslationNote } from "@/components/translation-note";
import { SourceLink } from "./source-link";

/** Rules written in another language show their translation into the Admin's language, with the original on demand. */
export async function RuleList({ rules }: { rules: Rule[] }) {
  const t = await getTranslations("policy.rules");
  const locale = await getLocale();
  if (rules.length === 0) return <Empty>{t("empty")}</Empty>;

  return (
    <ul className="flex flex-col rounded-xl border bg-card">
      {rules.map((rule) => {
        const replaced = rule.replaces?.translation?.text ?? rule.replaces?.text;
        return (
          <li key={rule.id} className="flex flex-col gap-1.5 border-b px-4 py-3 last:border-b-0">
            <div className="flex flex-wrap items-center gap-x-3.5 gap-y-2">
              <span className="min-w-0 flex-[1_1_300px] text-[15px] leading-[22px]">{rule.translation?.text ?? rule.text}</span>
              <SourceLink source={rule.source} />
            </div>
            {rule.translation && <TranslationNote from={rule.translation.from} original={rule.text} />}
            <span className="text-[13px] text-secondary-foreground">{t("appliesTo", { scope: ruleScope(rule.appliesTo, locale, t("everyCountry")) })}</span>
            {replaced && <span className="text-[13px] text-muted-foreground">{t("replaces", { text: replaced })}</span>}
          </li>
        );
      })}
    </ul>
  );
}

export function Empty({ children }: { children: React.ReactNode }) {
  return <p className="rounded-xl bg-card p-4 text-sm text-muted-foreground">{children}</p>;
}
