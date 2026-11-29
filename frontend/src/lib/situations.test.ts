import type { SituationSummary } from "./api/types";
import { applySituationAction, groupSituations, recentSituations } from "./situations";

const situation = (id: string, patch: Partial<SituationSummary> = {}): SituationSummary => ({
  id,
  title: `Situation ${id}`,
  route: "SELF_SERVICE",
  pinned: false,
  status: "OPEN",
  group: "OPEN",
  context: {},
  createdAt: "2026-11-01T10:00:00Z",
  lastActivityAt: "2026-11-20T10:00:00Z",
  ...patch,
});

const ids = (items: SituationSummary[]) => items.map((s) => s.id);

describe("groupSituations", () => {
  it("splits pinned, open and done, each by last activity", () => {
    const groups = groupSituations([
      situation("old-open", { lastActivityAt: "2026-11-01T10:00:00Z" }),
      situation("new-open", { lastActivityAt: "2026-11-25T10:00:00Z" }),
      situation("pinned", { pinned: true }),
      situation("done", { status: "DONE" }),
      situation("pinned-done", { status: "DONE", pinned: true, lastActivityAt: "2026-11-26T10:00:00Z" }),
    ]);
    expect(ids(groups.pinned)).toEqual(["pinned"]);
    expect(ids(groups.open)).toEqual(["new-open", "old-open"]);
    expect(ids(groups.done)).toEqual(["pinned-done", "done"]);
  });
});

describe("recentSituations", () => {
  it("lists open situations, pinned first, up to the limit", () => {
    const items = [
      situation("a", { lastActivityAt: "2026-11-25T10:00:00Z" }),
      situation("b", { lastActivityAt: "2026-11-24T10:00:00Z" }),
      situation("c", { lastActivityAt: "2026-11-23T10:00:00Z" }),
      situation("d", { lastActivityAt: "2026-11-22T10:00:00Z" }),
      situation("pinned", { pinned: true, lastActivityAt: "2026-11-01T10:00:00Z" }),
      situation("done", { status: "DONE", lastActivityAt: "2026-11-26T10:00:00Z" }),
    ];
    expect(ids(recentSituations(items))).toEqual(["pinned", "a", "b", "c"]);
    expect(ids(recentSituations(items, 2))).toEqual(["pinned", "a"]);
  });
});

describe("applySituationAction", () => {
  const items = [situation("a"), situation("b", { status: "DONE", outcome: "HANDLED_MYSELF" })];

  it("pins and unpins", () => {
    expect(applySituationAction(items, { type: "pin", id: "a", pinned: true })[0].pinned).toBe(true);
    expect(applySituationAction(items, { type: "pin", id: "a", pinned: false })[0].pinned).toBe(false);
  });

  it("renames", () => {
    expect(applySituationAction(items, { type: "rename", id: "a", title: "New" })[0].title).toBe("New");
  });

  it("marks as done with an optional outcome and reopens", () => {
    expect(applySituationAction(items, { type: "done", id: "a", outcome: "ALIGNED_WITH_HR" })[0]).toMatchObject({
      status: "DONE",
      outcome: "ALIGNED_WITH_HR",
    });
    expect(applySituationAction(items, { type: "reopen", id: "b" })[1]).toMatchObject({ status: "OPEN", outcome: undefined });
  });

  it("deletes one situation and leaves the others untouched", () => {
    const after = applySituationAction(items, { type: "delete", id: "a" });
    expect(ids(after)).toEqual(["b"]);
    expect(after[0]).toBe(items[1]);
  });
});
