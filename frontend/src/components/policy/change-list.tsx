import { getLocale, getTranslations } from "next-intl/server";
import type { Change, ChangeType, Rule } from "@/lib/api/types";
import { ruleScope } from "@/lib/format";
import { cn } from "@/lib/utils";
import { TranslationNote } from "@/components/translation-note";
import { Empty } from "./rule-list";
import { SourceLink } from "./source-link";

const BADGE: Record<ChangeType, string> = {
  ADDED: "bg-accent text-primary",
  CHANGED: "bg-draft-soft text-draft-foreground",
  REMOVED: "bg-removed-soft text-removed-foreground",
  KEPT: "bg-muted text-secondary-foreground",
};
const EDGE: Record<ChangeType, string> = {
  ADDED: "border-l-added",
  CHANGED: "border-l-draft",
  REMOVED: "border-l-removed",
  KEPT: "border-l-pending",
};

/** Rules written in another language show their translation into the Admin's language, with the original on demand. */
export async function ChangeList({ items }: { items: Change[] }) {
  const t = await getTranslations("policy");
  const locale = await getLocale();
  if (items.length === 0) return <Empty>{t("changes.empty")}</Empty>;

  return (
    <>
      {items.map((change, index) => {
        const rule = change.after ?? change.before;
        return (
          <section key={rule?.id ?? index} className={cn("flex flex-col gap-3 rounded-xl border border-l-4 bg-card p-4", EDGE[change.type])}>
            <div className="flex flex-wrap items-center gap-2.5">
              <span className={cn("rounded-full px-2.5 py-0.5 text-xs font-bold", BADGE[change.type])}>
                {t(`changeType.${change.type}`)}
              </span>
              <span className="text-sm font-semibold">{t(`topic.${change.topic}`)}</span>
            </div>
            <div className="grid gap-3 md:grid-cols-2">
              {change.before && <Side head={t("changes.live")} rule={change.before} muted={change.type === "REMOVED"} />}
              {change.after && <Side head={change.type === "KEPT" ? t("changes.kept") : t("changes.draft")} rule={change.after} />}
            </div>
            {rule && (
              <span className="text-[13px] text-secondary-foreground">
                {t("rules.appliesTo", { scope: ruleScope(rule.appliesTo, locale, t("rules.everyCountry")) })}
              </span>
            )}
          </section>
        );
      })}
    </>
  );
}

function Side({ head, rule, muted }: { head: string; rule: Rule; muted?: boolean }) {
  return (
    <div className="flex flex-col items-start gap-1.5 rounded-lg bg-background p-3">
      <span className="text-xs font-semibold tracking-wider text-muted-foreground uppercase">{head}</span>
      <p className={cn("text-sm leading-5", muted && "text-muted-foreground line-through")}>{rule.translation?.text ?? rule.text}</p>
      {rule.translation && <TranslationNote from={rule.translation.from} original={rule.text} />}
      <SourceLink source={rule.source} />
    </div>
  );
}
