import { getTranslations } from "next-intl/server";
import type { Change, ChangeType, RuleTopic } from "@/lib/api/types";
import { CHANGE_TYPES, changeTopics, countChanges, type FilterType } from "@/lib/policy";
import { policyHref, type PolicyParams } from "@/lib/policy-url";
import { cn } from "@/lib/utils";
import { Sidebar, SidebarLink } from "./sidebar-link";

export const CHANGE_DOT: Record<FilterType, string> = { ADDED: "bg-added", CHANGED: "bg-draft", REMOVED: "bg-removed" };

type Props = { items: Change[]; topic?: RuleTopic; type?: ChangeType; params: PolicyParams };

/** Topics with change counts; the selected topic expands into change-type filters. */
export async function ChangeSidebar({ items, topic, type, params }: Props) {
  const t = await getTranslations("policy");
  const entries = [{ key: undefined, label: t("allTopics") }, ...changeTopics(items).map((code) => ({ key: code, label: t(`topic.${code}`) }))];

  return (
    <Sidebar label={t("topics")}>
      {entries.map(({ key, label }) => {
        const counts = countChanges(items, key);
        const active = key === topic;
        return (
          <div key={label} className="flex flex-col gap-0.5">
            <SidebarLink href={policyHref(params, { topic: key, type: undefined })} active={active} count={counts.total}>
              {label}
            </SidebarLink>
            {active && (
              <div role="group" aria-label={t("changeFilter")} className="flex flex-col gap-0.5 py-1 pl-3">
                {CHANGE_TYPES.map((changeType) => {
                  const pressed = changeType === type;
                  return (
                    <SidebarLink
                      key={changeType}
                      href={policyHref(params, { topic: key, type: pressed ? undefined : changeType })}
                      active={pressed}
                      count={counts[changeType]}
                      className={cn("min-h-8.5 text-[13px]", pressed && "bg-card shadow-[inset_0_0_0_1px_var(--input)]")}
                    >
                      <span className="flex items-center gap-2">
                        <span aria-hidden className={cn("size-2 rounded-full", CHANGE_DOT[changeType])} />
                        {t(`changeType.${changeType}`)}
                      </span>
                    </SidebarLink>
                  );
                })}
              </div>
            )}
          </div>
        );
      })}
    </Sidebar>
  );
}
