import { getTranslations } from "next-intl/server";
import { cache } from "react";
import { AddFilesButton } from "@/components/policy/add-files-drawer";
import { ChangeList } from "@/components/policy/change-list";
import { ChangeSidebar } from "@/components/policy/change-sidebar";
import { CountryTabs } from "@/components/policy/country-tabs";
import { DraftPoller } from "@/components/policy/draft-poller";
import { DraftProgressBar } from "@/components/policy/draft-progress";
import { FileTable } from "@/components/policy/file-table";
import { PublishMenu } from "@/components/policy/publish-menu";
import { RestoreButton } from "@/components/policy/restore-button";
import { RuleList } from "@/components/policy/rule-list";
import { TopicSidebar } from "@/components/policy/topic-sidebar";
import { VersionTimeline } from "@/components/policy/version-timeline";
import { ViewTabs } from "@/components/policy/view-tabs";
import { getPolicy, listChanges, listFiles, listRules, listTopics } from "@/lib/api/policy";
import { canPublish, filesIn, filterChanges, totalChangeCounts } from "@/lib/policy";
import { selectPolicy, type PolicyQuery } from "@/lib/policy-selection";

export type SearchParams = Promise<PolicyQuery>;

/** Shared by both sections of a request (React cache keys on the same searchParams promise). */
const loadSelection = cache(async (searchParams: SearchParams) => {
  const [overview, query] = await Promise.all([getPolicy(), searchParams]);
  return { overview, selection: selectPolicy(overview, query) };
});

/** Timeline, view tabs with counts, actions and country tabs: one parallel fetch after the overview. */
export async function PolicyHeader({ searchParams }: { searchParams: SearchParams }) {
  const { overview, selection } = await loadSelection(searchParams);
  if (!selection) return <EmptyPolicy blocked={overview.rolloutPending} />;

  const { timeline, version, views, view, countries, country, fileCountry, params } = selection;
  const isDraft = version.status === "DRAFT";
  const [draftFiles, files, topics, changes] = await Promise.all([
    timeline.draft ? listFiles(timeline.draft.id) : [],
    listFiles(version.id),
    listTopics(version.id, country),
    views.includes("changes") ? listChanges(version.id, country) : undefined,
  ]);
  const counts = {
    rules: topics.reduce((sum, item) => sum + item.ruleCount, 0),
    files: files.length,
    changes: changes?.items.length ?? 0,
  };
  const fileCounts = Object.fromEntries(countries.map((c) => [c, filesIn(files, c).length]));
  const changeTotals = timeline.draft && totalChangeCounts(timeline.draft);

  return (
    <>
      <DraftPoller files={draftFiles} />
      <VersionTimeline timeline={timeline} selectedId={version.id} draftFiles={draftFiles} />

      <div className="flex flex-wrap items-center justify-between gap-3 border-b">
        <ViewTabs views={views} current={view} counts={counts} params={params} />
        <div className="mb-1.5 flex items-center gap-2.5">
          {isDraft && <PublishMenu countries={countries} canPublish={canPublish(draftFiles)} changes={changeTotals} />}
          {version.status === "PREVIOUS" && (
            <RestoreButton versionId={version.id} countries={countries} rolloutPending={overview.rolloutPending} />
          )}
          {!isDraft && !timeline.draft && <AddFilesButton files={draftFiles} blocked={overview.rolloutPending} />}
        </div>
      </div>

      {isDraft && (
        <div className="flex flex-wrap items-center gap-4">
          <DraftProgressBar files={draftFiles} />
          <AddFilesButton files={draftFiles} blocked={overview.rolloutPending} />
        </div>
      )}

      {view === "files" ? (
        <CountryTabs countries={countries} current={fileCountry} params={params} counts={fileCounts} allCount={files.length} />
      ) : (
        <CountryTabs countries={countries} current={country} params={params} live={timeline.live} />
      )}
    </>
  );
}

/** The selected view's content: one parallel fetch after the overview. */
export async function PolicyBody({ searchParams }: { searchParams: SearchParams }) {
  const { selection } = await loadSelection(searchParams);
  if (!selection) return null;

  const { version, view, country, fileCountry, topic, type, params } = selection;
  if (view === "files") {
    const files = await listFiles(version.id);
    return <FileTable files={filesIn(files, fileCountry)} versionId={version.id} editable={version.status === "DRAFT"} country={fileCountry} />;
  }
  if (view === "changes") {
    const changes = await listChanges(version.id, country);
    return (
      <Section aside={<ChangeSidebar items={changes.items} topic={topic} type={type} params={params} />}>
        <ChangeList items={filterChanges(changes.items, topic, type)} />
      </Section>
    );
  }
  const [topics, rules] = await Promise.all([listTopics(version.id, country), listRules(version.id, country, topic)]);
  return (
    <Section aside={<TopicSidebar topics={topics} current={topic} params={params} />}>
      <RuleList rules={rules} />
    </Section>
  );
}

async function EmptyPolicy({ blocked }: { blocked: boolean }) {
  const t = await getTranslations("policy");
  return (
    <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border bg-card p-4">
      <p className="text-sm text-muted-foreground">{t("empty")}</p>
      <AddFilesButton files={[]} blocked={blocked} />
    </div>
  );
}

function Section({ aside, children }: { aside: React.ReactNode; children: React.ReactNode }) {
  return (
    <div className="flex flex-wrap items-start gap-6">
      {aside}
      <div className="flex min-w-0 flex-[1_1_480px] flex-col gap-3">{children}</div>
    </div>
  );
}
