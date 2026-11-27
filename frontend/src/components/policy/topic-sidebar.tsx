import { getTranslations } from "next-intl/server";
import type { Topic } from "@/lib/api/types";
import { policyHref, type PolicyParams } from "@/lib/policy-url";
import { Sidebar, SidebarLink } from "./sidebar-link";

type Props = { topics: Topic[]; current?: string; params: PolicyParams };

export async function TopicSidebar({ topics, current, params }: Props) {
  const t = await getTranslations("policy");
  const total = topics.reduce((sum, topic) => sum + topic.ruleCount, 0);
  return (
    <Sidebar label={t("topics")}>
      <SidebarLink href={policyHref(params, { topic: undefined })} active={!current} count={total}>
        {t("allTopics")}
      </SidebarLink>
      {topics.map((topic) => (
        <SidebarLink
          key={topic.name}
          href={policyHref(params, { topic: topic.name })}
          active={topic.name === current}
          count={topic.ruleCount}
        >
          {topic.name}
        </SidebarLink>
      ))}
    </Sidebar>
  );
}
