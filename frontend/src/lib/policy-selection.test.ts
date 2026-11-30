import { version } from "@/test/fixtures";
import type { PolicyOverview } from "./api/types";
import { selectPolicy } from "./policy-selection";

const live = version();
const draft = version({ id: "v-draft", number: 3, status: "DRAFT" });
const previous = version({ id: "v-prev", number: 1, status: "PREVIOUS" });
const overview = (...versions: PolicyOverview["versions"]): PolicyOverview => ({ versions, rolloutPending: false });

describe("selectPolicy", () => {
  it("is undefined without any version", () => {
    expect(selectPolicy(overview(), {})).toBeUndefined();
  });

  it("defaults to the draft, the rules view and all countries", () => {
    const selection = selectPolicy(overview(draft, live, previous), {})!;
    expect(selection.version.id).toBe("v-draft");
    expect(selection.view).toBe("rules");
    expect(selection.views).toEqual(["rules", "files", "changes"]);
    expect(selection.countryFilter).toBeUndefined();
    expect(selection.params).toEqual({ v: undefined, view: "rules", country: "all", topic: undefined, type: undefined });
  });

  it("defaults the changes view to all countries", () => {
    expect(selectPolicy(overview(draft, live), { view: "changes" })!.countryFilter).toBeUndefined();
  });

  it("selects the requested version, view, country, topic and change type", () => {
    const selection = selectPolicy(overview(draft, live, previous), { v: "v-prev", view: "changes", country: "FR", topic: "SICK_LEAVE", type: "ADDED" })!;
    expect(selection.version.id).toBe("v-prev");
    expect(selection).toMatchObject({ view: "changes", countryFilter: "FR", topic: "SICK_LEAVE", type: "ADDED" });
  });

  it("ignores views the version lacks and unknown values", () => {
    const selection = selectPolicy(overview(live), { view: "changes", country: "XX", type: "MOVED", topic: "vacation" })!;
    expect(selection).toMatchObject({ view: "rules", countryFilter: undefined, topic: undefined, type: undefined });
  });

  it("filters files by country only when one is in the URL", () => {
    const all = selectPolicy(overview(live), { view: "files" })!;
    expect(all.countryFilter).toBeUndefined();
    expect(all.params.country).toBeUndefined();
    const filtered = selectPolicy(overview(live), { view: "files", country: "US" })!;
    expect(filtered.countryFilter).toBe("US");
    expect(filtered.params.country).toBe("US");
  });

  it("filters rules and changes by the country in the URL, else shows all on the All tab", () => {
    const all = selectPolicy(overview(draft, live), { country: "all" })!;
    expect(all.countryFilter).toBeUndefined();
    expect(all.params.country).toBe("all");
    expect(selectPolicy(overview(draft, live), { country: "FR" })!.countryFilter).toBe("FR");
    const changes = selectPolicy(overview(draft, live), { view: "changes", country: "all", type: "ADDED" })!;
    expect(changes.countryFilter).toBeUndefined();
    expect(changes.params).toMatchObject({ view: "changes", country: "all", type: "ADDED" });
  });

  it("uses the same country filter on every view, so counts match across tabs", () => {
    for (const view of ["rules", "files", "changes"]) {
      expect(selectPolicy(overview(draft, live), { view })!.countryFilter).toBeUndefined();
      expect(selectPolicy(overview(draft, live), { view, country: "US" })!.countryFilter).toBe("US");
    }
  });

  it("has no All tab value in the files view, where no country means all", () => {
    const files = selectPolicy(overview(draft, live), { view: "files", country: "all" })!;
    expect(files.countryFilter).toBeUndefined();
    expect(files.params.country).toBeUndefined();
  });
});
