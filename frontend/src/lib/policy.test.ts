import { change, file, version } from "@/test/fixtures";
import {
  canPublish,
  changeTopics,
  countChanges,
  draftProgress,
  filesIn,
  filterChanges,
  totalChangeCounts,
  pickTimeline,
  rolloutStatus,
  scheduledDate,
  selectVersion,
  versionCountries,
  viewsFor,
} from "./policy";

const draft = version({ id: "v-draft", status: "DRAFT", countries: [] });
const live = version({ id: "v-live" });
const previous = version({ id: "v-prev", status: "PREVIOUS" });
const older = version({ id: "v-old", status: "PREVIOUS" });

describe("pickTimeline", () => {
  it("maps newest-first versions to previous, live and draft", () => {
    expect(pickTimeline([draft, live, previous, older])).toEqual({ draft, live, previous });
  });

  it("treats a rolling-out version as live", () => {
    const rolling = version({ id: "v-new", status: "ROLLING_OUT" });
    expect(pickTimeline([rolling, live])).toEqual({ draft: undefined, live: rolling, previous: live });
  });
});

describe("selectVersion", () => {
  const timeline = { draft, live, previous };

  it("defaults to the draft, then live", () => {
    expect(selectVersion(timeline)).toBe(draft);
    expect(selectVersion({ live, previous })).toBe(live);
  });

  it("picks the requested version and ignores unknown ids", () => {
    expect(selectVersion(timeline, "v-prev")).toBe(previous);
    expect(selectVersion(timeline, "nope")).toBe(draft);
  });
});

it("offers changes vs live on the draft and previous versions", () => {
  expect(viewsFor(draft)).toEqual(["rules", "files", "changes"]);
  expect(viewsFor(previous)).toEqual(["rules", "files", "changes"]);
  expect(viewsFor(live)).toEqual(["rules", "files"]);
});

it("sums change counts across countries", () => {
  const counted = version({
    changeCounts: [
      { country: "BR", added: 2, changed: 1, removed: 0 },
      { country: "FR", added: 1, changed: 1, removed: 1 },
    ],
  });
  expect(totalChangeCounts(counted)).toEqual({ added: 3, changed: 2, removed: 1 });
  expect(totalChangeCounts(live)).toBeUndefined();
});

it("filters files by covered country", () => {
  const files = [file({ id: "a", countries: ["BR"] }), file({ id: "b", countries: ["BR", "FR", "US"] }), file({ id: "c" })];
  expect(filesIn(files, "FR").map((f) => f.id)).toEqual(["b"]);
  expect(filesIn(files)).toBe(files);
});

it("lists the version countries, or all when none yet", () => {
  expect(versionCountries(draft)).toEqual(["BR", "FR", "US"]);
  expect(versionCountries(version({ countries: [{ country: "FR", state: "LIVE" }] }))).toEqual(["FR"]);
});

describe("draft progress and publishing", () => {
  const files = [file(), file({ id: "f-2", status: "PROCESSING", progress: 40 }), file({ id: "f-3", status: "QUEUED", progress: 0 })];

  it("averages progress and counts ready files", () => {
    expect(draftProgress(files)).toEqual({ ready: 1, total: 3, percent: 47 });
    expect(draftProgress([])).toEqual({ ready: 0, total: 0, percent: 0 });
  });

  it("allows publishing only when every file is processed", () => {
    expect(canPublish(files)).toBe(false);
    expect(canPublish([file(), file({ status: "FAILED", progress: 100 })])).toBe(false);
    expect(canPublish([])).toBe(false);
    expect(canPublish([file()])).toBe(true);
  });
});

describe("rollout", () => {
  const rolling = version({
    status: "ROLLING_OUT",
    countries: [
      { country: "BR", state: "LIVE", activatesAt: "2026-11-27T00:00:00Z" },
      { country: "FR", state: "SCHEDULED", activatesAt: "2026-12-15T00:00:00Z" },
      { country: "US", state: "SCHEDULED", activatesAt: "2027-01-01T00:00:00Z" },
    ],
  });

  it("summarises live and scheduled countries", () => {
    const status = rolloutStatus(rolling);
    expect(status.live).toBe(1);
    expect(status.total).toBe(3);
    expect(status.scheduled.map((c) => c.country)).toEqual(["FR", "US"]);
  });

  it("returns the pending date of a country only while rolling out", () => {
    expect(scheduledDate(rolling, "FR")).toBe("2026-12-15T00:00:00Z");
    expect(scheduledDate(rolling, "BR")).toBeUndefined();
    expect(scheduledDate(live, "FR")).toBeUndefined();
    expect(scheduledDate(undefined, "FR")).toBeUndefined();
  });
});

describe("changes", () => {
  const items = [
    change(),
    change({ type: "CHANGED" }),
    change({ type: "REMOVED", topic: "Conduct" }),
    change({ type: "ADDED", topic: "Conduct" }),
  ];

  it("lists topics in order of appearance", () => {
    expect(changeTopics(items)).toEqual(["Time off", "Conduct"]);
  });

  it("filters by topic and type", () => {
    expect(filterChanges(items, "Conduct")).toHaveLength(2);
    expect(filterChanges(items, undefined, "ADDED")).toHaveLength(2);
    expect(filterChanges(items, "Conduct", "REMOVED")).toEqual([items[2]]);
  });

  it("counts by type", () => {
    expect(countChanges(items)).toEqual({ ADDED: 2, CHANGED: 1, REMOVED: 1, total: 4 });
    expect(countChanges(items, "Time off")).toEqual({ ADDED: 1, CHANGED: 1, REMOVED: 0, total: 2 });
  });
});
