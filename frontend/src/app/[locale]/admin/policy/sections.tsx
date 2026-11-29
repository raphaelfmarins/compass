import { getLocale, getTranslations } from "next-intl/server";
import { cache } from "react";
import { Check } from "lucide-react";
import { AddFilesButton } from "@/components/policy/add-files-drawer";
import { FirstAccess } from "@/components/policy/first-access";
import { Button } from "@/components/ui/button";
import { ChangeList } from "@/components/policy/change-list";
import { ChangeSidebar } from "@/components/policy/change-sidebar";
import { CountryTabs } from "@/components/policy/country-tabs";
import { DraftPoller } from "@/components/policy/draft-poller";
import { FileTable } from "@/components/policy/file-table";
import { PublishMenu } from "@/components/policy/publish-menu";
import { RestoreButton } from "@/components/policy/restore-button";
import { RuleList } from "@/components/policy/rule-list";
import { StatusStrip } from "@/components/policy/status-strip";
import { TopicSidebar } from "@/components/policy/topic-sidebar";
import { VersionTimeline } from "@/components/policy/version-timeline";
import { ViewTabs } from "@/components/policy/view-tabs";
import { getPolicy, listChanges, listFiles, listRules, listTopics } from "@/lib/api/policy";
import type { Country } from "@/lib/api/types";
import { isLocale } from "@/lib/locale";
import { canPublish, draftProgress, filesIn, filterChanges, mergeChanges, mergeTopics, totalChangeCounts } from "@/lib/policy";
import { selectPolicy, type PolicyQuery } from "@/lib/policy-selection";

export type SearchParams = Promise<PolicyQuery>;

/** Shared by both sections of a request (React cache keys on the same searchParams promise). */
const loadSelection = cache(async (searchParams: SearchParams) => {
  const [overview, query] = await Promise.all([getPolicy(), searchParams]);
  return { overview, selection: selectPolicy(overview, query) };
});

/** Topics of the rules view; the "All" tab sums them across countries. */
async function topicsIn(versionId: string, countries: Country[]) {
  return mergeTopics(await Promise.all(countries.map((country) => listTopics(versionId, country))));
}

/** Changes vs live; the "All" tab merges every country's (one call per country, deduplicated per request). */
async function changesIn(versionId: string, countries: Country[]) {
  return mergeChanges(await Promise.all(countries.map((country) => listChanges(versionId, country))));
}

/** Timeline, status strip, view tabs with counts, actions and country tabs: one parallel fetch after the overview. */
export async function PolicyHeader({ searchParams }: { searchParams: SearchParams }) {
  const { overview, selection } = await loadSelection(searchParams);
  if (!selection) return <EmptyPolicy blocked={overview.rolloutPending} />;

  const { timeline, version, views, view, countries, country, fileCountry, viewCountries, allCountries, params } = selection;
  const isDraft = version.status === "DRAFT";
  const [draftFiles, files, topics, changes] = await Promise.all([
    timeline.draft ? listFiles(timeline.draft.id) : [],
    listFiles(version.id),
    topicsIn(version.id, viewCountries),
    views.includes("changes") ? changesIn(version.id, viewCountries) : undefined,
  ]);
  const counts = {
    rules: topics.reduce((sum, item) => sum + item.ruleCount, 0),
    files: files.length,
    changes: changes?.items.length ?? 0,
  };
  const fileCounts = Object.fromEntries(countries.map((c) => [c, filesIn(files, c).length]));
  const changeTotals = timeline.draft && totalChangeCounts(timeline.draft);
  const blockedFiles = isDraft ? draftProgress(draftFiles).blocked : 0;
  const addFiles = (isDraft || !timeline.draft) && <AddFilesButton files={draftFiles} blocked={overview.rolloutPending} />;

  return (
    <>
      <DraftPoller files={draftFiles} />
      <VersionTimeline timeline={timeline} selectedId={version.id} draftFiles={draftFiles} />
      {isDraft && <StatusStrip files={draftFiles} />}

      <div className="flex flex-wrap items-center justify-between gap-3 border-b">
        <ViewTabs views={views} current={view} counts={counts} params={params} blockedFiles={blockedFiles} />
        <div className="mb-1.5 flex items-center gap-2.5">
          {isDraft && (
            <PublishMenu
              countries={countries}
              canPublish={canPublish(draftFiles)}
              blockedFiles={blockedFiles}
              changes={changeTotals}
              gap={version.coverageGap}
              files={draftFiles}
            />
          )}
          {version.status === "PREVIOUS" && (
            <RestoreButton versionId={version.id} countries={countries} rolloutPending={overview.rolloutPending} />
          )}
        </div>
      </div>

      {view === "files" ? (
        <CountryTabs
          countries={countries}
          current={fileCountry}
          params={params}
          all="files"
          counts={fileCounts}
          allCount={files.length}
          action={addFiles}
        />
      ) : (
        <CountryTabs countries={countries} current={allCountries ? undefined : country} params={params} live={timeline.live} all={view} />
      )}
    </>
  );
}

/** The selected view's content: one parallel fetch after the overview. */
export async function PolicyBody({ searchParams }: { searchParams: SearchParams }) {
  const { selection } = await loadSelection(searchParams);
  if (!selection) return null;

  const { version, view, fileCountry, viewCountries, topic, type, params } = selection;
  if (view === "files") {
    const files = await listFiles(version.id);
    return <FileTable files={filesIn(files, fileCountry)} versionId={version.id} editable={version.status === "DRAFT"} country={fileCountry} />;
  }
  if (view === "changes") {
    const changes = await changesIn(version.id, viewCountries);
    return (
      <Section aside={<ChangeSidebar items={changes.items} topic={topic} type={type} params={params} />}>
        <ChangeList items={filterChanges(changes.items, topic, type)} />
      </Section>
    );
  }
  const locale = await getLocale();
  const language = isLocale(locale) ? locale : undefined;
  const [topics, rules] = await Promise.all([
    topicsIn(version.id, viewCountries),
    Promise.all(viewCountries.map((c) => listRules(version.id, c, topic, undefined, language))).then((lists) => lists.flat()),
  ]);
  return (
    <Section aside={<TopicSidebar topics={topics} current={topic} params={params} />}>
      <RuleList rules={rules} />
    </Section>
  );
}

/** First access: the Files tab of an empty draft; Rules and Publish wait for files. */
async function EmptyPolicy({ blocked }: { blocked: boolean }) {
  const t = await getTranslations("policy");
  return (
    <>
      <div className="flex flex-wrap items-center justify-between gap-3 border-b">
        <nav aria-label={t("views.label")} className="flex gap-1">
          <span aria-disabled="true" className="-mb-px flex min-h-11 items-center border-b-2 border-transparent px-4 text-[15px] font-medium text-muted-foreground">
            {t("firstAccess.rules")}
          </span>
          <span aria-current="page" className="-mb-px flex min-h-11 items-center border-b-2 border-primary px-4 text-[15px] font-semibold text-accent-foreground">
            {t("firstAccess.files")}
          </span>
        </nav>
        <Button disabled title={t("publish.notReady")} className="mb-1.5 h-10 rounded-[10px]">
          <Check aria-hidden />
          {t("publish.action")}
        </Button>
      </div>
      <FirstAccess blocked={blocked} />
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
