import { getTranslations } from "next-intl/server";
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
import { listChanges, listFiles, listRules, listTopics, getPolicy } from "@/lib/api/policy";
import type { ChangeType, Country } from "@/lib/api/types";
import {
  CHANGE_TYPES,
  canPublish,
  filesIn,
  filterChanges,
  pickTimeline,
  selectVersion,
  totalChangeCounts,
  versionCountries,
  viewsFor,
  type PolicyView,
} from "@/lib/policy";
import type { PolicyParams } from "@/lib/policy-url";

type SearchParams = Promise<Record<string, string | undefined>>;

export default async function PolicyPage({ searchParams }: { searchParams: SearchParams }) {
  const t = await getTranslations("policy");
  const query = await searchParams;
  const overview = await getPolicy();
  const timeline = pickTimeline(overview.versions);
  const version = selectVersion(timeline, query.v);
  const draftFiles = timeline.draft ? await listFiles(timeline.draft.id) : [];

  if (!version) {
    return (
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border bg-card p-4">
        <p className="text-sm text-muted-foreground">{t("empty")}</p>
        <AddFilesButton files={draftFiles} blocked={overview.rolloutPending} />
      </div>
    );
  }

  const isDraft = version.status === "DRAFT";
  const views = viewsFor(version);
  const view = views.includes(query.view as PolicyView) ? (query.view as PolicyView) : "rules";
  const countries = versionCountries(version);
  const country = countries.includes(query.country as Country) ? (query.country as Country) : countries[0];
  const topic = query.topic || undefined;
  const type = CHANGE_TYPES.includes(query.type as ChangeType) ? (query.type as ChangeType) : undefined;
  const fileCountry = query.country === country ? country : undefined;
  const params: PolicyParams = { v: query.v, view, country: view === "files" ? fileCountry : country, topic, type };

  const [files, topics, changes, rules] = await Promise.all([
    isDraft ? draftFiles : listFiles(version.id),
    listTopics(version.id, country),
    views.includes("changes") ? listChanges(version.id, country) : undefined,
    view === "rules" ? listRules(version.id, country, { topic }) : undefined,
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

      {view === "rules" && rules && (
        <Section aside={<TopicSidebar topics={topics} current={topic} params={params} />}>
          <RuleList rules={rules} />
        </Section>
      )}
      {view === "changes" && changes && (
        <Section aside={<ChangeSidebar items={changes.items} topic={topic} type={type} params={params} />}>
          <ChangeList items={filterChanges(changes.items, topic, type)} />
        </Section>
      )}
      {view === "files" && (
        <FileTable files={filesIn(files, fileCountry)} versionId={version.id} editable={isDraft} country={fileCountry} />
      )}
    </>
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
