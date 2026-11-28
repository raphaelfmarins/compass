import type { Change, ChangeType, Country, CountryRollout, GapFix, PolicyFile, PolicyVersion, Topic } from "./api/types";
import { COUNTRIES } from "./api/types";

export type Timeline = { previous?: PolicyVersion; live?: PolicyVersion; draft?: PolicyVersion };
export type PolicyView = "rules" | "files" | "changes";
/** Change types the sidebar filters by; KEPT rules show only unfiltered. */
export type FilterType = Exclude<ChangeType, "KEPT">;
export const CHANGE_TYPES: FilterType[] = ["ADDED", "CHANGED", "REMOVED"];
/** File types the API ingests. */
export const ACCEPTED_FILES = ".pdf,.docx,.txt";

/** Versions come newest first: the newest non-draft is live (or rolling out), the next one is previous. */
export function pickTimeline(versions: PolicyVersion[]): Timeline {
  const published = versions.filter((v) => v.status !== "DRAFT");
  return {
    draft: versions.find((v) => v.status === "DRAFT"),
    live: published[0],
    previous: published[1],
  };
}

export function selectVersion(timeline: Timeline, versionId?: string): PolicyVersion | undefined {
  const all = [timeline.draft, timeline.live, timeline.previous].filter((v): v is PolicyVersion => !!v);
  return all.find((v) => v.id === versionId) ?? timeline.draft ?? timeline.live;
}

/** Live has nothing to compare against; draft and previous show their changes vs live. */
export function viewsFor(version: PolicyVersion): PolicyView[] {
  return version.status === "DRAFT" || version.status === "PREVIOUS" ? ["rules", "files", "changes"] : ["rules", "files"];
}

export type ChangeTotals = { added: number; changed: number; removed: number };

export function totalChangeCounts(version: PolicyVersion): ChangeTotals | undefined {
  if (!version.changeCounts?.length) return undefined;
  return version.changeCounts.reduce(
    (sum, c) => ({ added: sum.added + c.added, changed: sum.changed + c.changed, removed: sum.removed + c.removed }),
    { added: 0, changed: 0, removed: 0 },
  );
}

/** Files covering a country; no country means all files. */
export function filesIn(files: PolicyFile[], country?: Country): PolicyFile[] {
  return country ? files.filter((f) => f.countries?.includes(country)) : files;
}

export function versionCountries(version: PolicyVersion): Country[] {
  const listed = version.countries.map((c) => c.country);
  return listed.length > 0 ? listed : COUNTRIES;
}

export type DraftProgress = { ready: number; blocked: number; total: number; percent: number };

export function draftProgress(files: PolicyFile[]): DraftProgress {
  const total = files.length;
  const ready = files.filter((f) => f.status === "PROCESSED").length;
  const blocked = files.filter((f) => f.status === "BLOCKED").length;
  const percent = total === 0 ? 0 : Math.round(files.reduce((sum, f) => sum + f.progress, 0) / total);
  return { ready, blocked, total, percent };
}

/** Nothing is left to process: every file is processed or blocked. */
export function isSettled({ ready, blocked, total }: DraftProgress): boolean {
  return total > 0 && ready + blocked === total;
}

export type StripState = "processing" | "ready" | "blocked";

/** The draft status strip: processing until settled, then ready, or blocked when a file is blocked. */
export function stripState(progress: DraftProgress): StripState {
  if (!isSettled(progress)) return "processing";
  return progress.blocked > 0 ? "blocked" : "ready";
}

/** The API rejects publishing until every file is processed. */
export function canPublish(files: PolicyFile[]): boolean {
  return files.length > 0 && files.every((f) => f.status === "PROCESSED");
}

export type GapChoice = "KEEP_PREVIOUS" | "UPLOAD" | "SET_HERE";

/** The fix to send with Publish; undefined while none is complete (Upload publishes only after the file is processed). */
export function gapFixFor(choice: GapChoice | undefined, contact: string): GapFix | undefined {
  if (choice === "KEEP_PREVIOUS") return { type: "KEEP_PREVIOUS" };
  const trimmed = contact.trim();
  if (choice === "SET_HERE" && trimmed) return { type: "SET_HERE", contact: trimmed };
  return undefined;
}

export type GapNote = "choose" | "addContact" | "upload" | "applies";

export function gapNote(choice: GapChoice | undefined, contact: string): GapNote {
  if (!choice) return "choose";
  if (choice === "UPLOAD") return "upload";
  return gapFixFor(choice, contact) ? "applies" : "addContact";
}

/** Topics of several countries: rule counts summed by topic name, in first-seen order. */
export function mergeTopics(lists: Topic[][]): Topic[] {
  const merged = new Map<string, number>();
  for (const topic of lists.flat()) merged.set(topic.name, (merged.get(topic.name) ?? 0) + topic.ruleCount);
  return [...merged].map(([name, ruleCount]) => ({ name, ruleCount }));
}

export type RolloutStatus = { live: number; total: number; scheduled: CountryRollout[] };

export function rolloutStatus(version: PolicyVersion): RolloutStatus {
  return {
    live: version.countries.filter((c) => c.state === "LIVE").length,
    total: version.countries.length,
    scheduled: version.countries.filter((c) => c.state === "SCHEDULED"),
  };
}

export function scheduledDate(version: PolicyVersion | undefined, country: Country): string | undefined {
  if (version?.status !== "ROLLING_OUT") return undefined;
  const entry = version.countries.find((c) => c.country === country);
  return entry?.state === "SCHEDULED" ? entry.activatesAt : undefined;
}

export function changeTopics(items: Change[]): string[] {
  return [...new Set(items.map((c) => c.topic))];
}

export function filterChanges(items: Change[], topic?: string, type?: ChangeType): Change[] {
  return items.filter((c) => (!topic || c.topic === topic) && (!type || c.type === type));
}

export function countChanges(items: Change[], topic?: string): Record<FilterType, number> & { total: number } {
  const inTopic = filterChanges(items, topic);
  const count = (type: FilterType) => inTopic.filter((c) => c.type === type).length;
  return { ADDED: count("ADDED"), CHANGED: count("CHANGED"), REMOVED: count("REMOVED"), total: inTopic.length };
}
