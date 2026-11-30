import { getTranslations } from "next-intl/server";
import type { RuleTopic, Topic } from "@/lib/api/types";
import { sidebarTopics } from "@/lib/policy";
import { policyHref, type PolicyParams } from "@/lib/policy-url";
import { Sidebar, SidebarLink } from "./sidebar-link";

type Props = { topics: Topic[]; current?: RuleTopic; params: PolicyParams };

export async function TopicSidebar({ topics, current, params }: Props) {
  const t = await getTranslations("policy");
  const total = topics.reduce((sum, topic) => sum + topic.ruleCount, 0);
  return (
    <Sidebar label={t("topics")}>
      <SidebarLink href={policyHref(params, { topic: undefined })} active={!current} count={total}>
        {t("allTopics")}
      </SidebarLink>
      {sidebarTopics(topics, current).map((topic) => (
        <SidebarLink key={topic.code} href={policyHref(params, { topic: topic.code })} active={topic.code === current} count={topic.ruleCount}>
          {t(`topic.${topic.code}`)}
        </SidebarLink>
      ))}
    </Sidebar>
  );
}
