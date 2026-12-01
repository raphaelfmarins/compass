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
import { isLocale } from "@/lib/locale";
import { canPublish, draftProgress, filesIn, filterChanges } from "@/lib/policy";
import { selectPolicy, type PolicyQuery } from "@/lib/policy-selection";

export type SearchParams = Promise<PolicyQuery>;

/** Shared by both sections of a request (React cache keys on the same searchParams promise). */
const loadSelection = cache(async (searchParams: SearchParams) => {
  const [overview, query] = await Promise.all([getPolicy(), searchParams]);
  return { overview, selection: selectPolicy(overview, query) };
});

/** The Admin's UI language, to show rules written in another one translated into it. */
async function adminLanguage() {
  const locale = await getLocale();
  return isLocale(locale) ? locale : undefined;
}

/**
 * Timeline, status strip, view tabs with counts, actions and country tabs: one parallel fetch after the overview.
 * Every view's count uses the same country filter, so a count stays the same whichever view is open.
 */
export async function PolicyHeader({ searchParams }: { searchParams: SearchParams }) {
  const { overview, selection } = await loadSelection(searchParams);
  if (!selection) return <EmptyPolicy blocked={overview.rolloutPending} />;

  const { timeline, version, views, view, countries, countryFilter, params } = selection;
  const isDraft = version.status === "DRAFT";
  const language = await adminLanguage();
  // Publish summarises the draft's changes in every country, each change once: the All tab's list, fetched once.
  const [draftFiles, files, topics, changes, draftChanges] = await Promise.all([
    timeline.draft ? listFiles(timeline.draft.id) : [],
    listFiles(version.id),
    listTopics(version.id, countryFilter),
    views.includes("changes") ? listChanges(version.id, countryFilter, language) : undefined,
    isDraft ? listChanges(version.id, undefined, language) : undefined,
  ]);
  const counts = {
    rules: topics.reduce((sum, item) => sum + item.ruleCount, 0),
    files: files.length,
    changes: changes?.items.length ?? 0,
  };
  const fileCounts = Object.fromEntries(countries.map((c) => [c, filesIn(files, c).length]));
  const blockedFiles = isDraft ? draftProgress(draftFiles).blocked : 0;
  const publishProgress = timeline.draft?.publishProgress;
  const publishing = publishProgress !== undefined;
  const addFiles = (isDraft || !timeline.draft) && (
    <AddFilesButton files={draftFiles} blocked={overview.rolloutPending} publishing={publishing} />
  );

  return (
    <>
      <DraftPoller files={draftFiles} publishing={publishing} />
      <VersionTimeline timeline={timeline} selectedId={version.id} draftFiles={draftFiles} />
      {isDraft && <StatusStrip files={draftFiles} publishProgress={publishProgress} />}

      <div className="flex flex-wrap items-center justify-between gap-3 border-b">
        <ViewTabs views={views} current={view} counts={counts} params={params} blockedFiles={blockedFiles} />
        <div className="mb-1.5 flex items-center gap-2.5">
          {isDraft && (
            <PublishMenu
              countries={countries}
              canPublish={canPublish(draftFiles)}
              blockedFiles={blockedFiles}
              changes={draftChanges?.counts}
              gap={version.coverageGap}
              files={draftFiles}
              publishing={publishing}
            />
          )}
          {version.status === "PREVIOUS" && (
            <RestoreButton versionId={version.id} draftId={timeline.draft?.id} rolloutPending={overview.rolloutPending} publishing={publishing} />
          )}
        </div>
      </div>

      {view === "files" ? (
        <CountryTabs
          countries={countries}
          current={countryFilter}
          params={params}
          all="files"
          counts={fileCounts}
          allCount={files.length}
          action={addFiles}
        />
      ) : (
        <CountryTabs countries={countries} current={countryFilter} params={params} live={timeline.live} all={view} />
      )}
    </>
  );
}

/** The selected view's content: one parallel fetch after the overview. */
export async function PolicyBody({ searchParams }: { searchParams: SearchParams }) {
  const { selection } = await loadSelection(searchParams);
  if (!selection) return null;

  const { version, view, countryFilter, topic, type, params } = selection;
  if (view === "files") {
    const files = await listFiles(version.id);
    return (
      <FileTable
        files={filesIn(files, countryFilter)}
        versionId={version.id}
        editable={version.status === "DRAFT"}
        publishing={version.publishProgress !== undefined}
        country={countryFilter}
      />
    );
  }
  if (view === "changes") {
    const changes = await listChanges(version.id, countryFilter, await adminLanguage());
    return (
      <Section aside={<ChangeSidebar items={changes.items} topic={topic} type={type} params={params} />}>
        <ChangeList items={filterChanges(changes.items, topic, type)} />
      </Section>
    );
  }
  const language = await adminLanguage();
  const [topics, rules] = await Promise.all([
    listTopics(version.id, countryFilter),
    listRules(version.id, countryFilter, topic, undefined, language),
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
