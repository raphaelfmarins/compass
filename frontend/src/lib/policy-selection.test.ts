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
    expect(selection.allCountries).toBe(true);
    expect(selection.params).toEqual({ v: undefined, view: "rules", country: "all", topic: undefined, type: undefined });
  });

  it("defaults the changes view to all countries", () => {
    expect(selectPolicy(overview(draft, live), { view: "changes" })!.allCountries).toBe(true);
  });

  it("selects the requested version, view, country, topic and change type", () => {
    const selection = selectPolicy(overview(draft, live, previous), { v: "v-prev", view: "changes", country: "FR", topic: "Leave", type: "ADDED" })!;
    expect(selection.version.id).toBe("v-prev");
    expect(selection).toMatchObject({ view: "changes", country: "FR", topic: "Leave", type: "ADDED" });
  });

  it("ignores views the version lacks and unknown values", () => {
    const selection = selectPolicy(overview(live), { view: "changes", country: "XX", type: "MOVED", topic: "" })!;
    expect(selection).toMatchObject({ view: "rules", allCountries: true, topic: undefined, type: undefined });
  });

  it("filters files by country only when one is in the URL", () => {
    expect(selectPolicy(overview(live), { view: "files" })!.params.country).toBeUndefined();
    const filtered = selectPolicy(overview(live), { view: "files", country: "US" })!;
    expect(filtered.fileCountry).toBe("US");
    expect(filtered.params.country).toBe("US");
  });

  it("shows the rules of every country on the All tab", () => {
    const all = selectPolicy(overview(draft, live), { country: "all" })!;
    expect(all.viewCountries).toEqual(["BR", "FR", "US"]);
    expect(all.allCountries).toBe(true);
    expect(all.params.country).toBe("all");
    const one = selectPolicy(overview(draft, live), { country: "FR" })!;
    expect(one.viewCountries).toEqual(["FR"]);
    expect(one.allCountries).toBe(false);
  });

  it("shows the changes of every country on the All tab", () => {
    const all = selectPolicy(overview(draft, live), { view: "changes", country: "all", type: "ADDED" })!;
    expect(all.viewCountries).toEqual(["BR", "FR", "US"]);
    expect(all.allCountries).toBe(true);
    expect(all.params).toMatchObject({ view: "changes", country: "all", type: "ADDED" });
  });

  it("has no All tab selection in the files view, where no country means all", () => {
    const files = selectPolicy(overview(draft, live), { view: "files", country: "all" })!;
    expect(files.allCountries).toBe(false);
    expect(files.params.country).toBeUndefined();
  });
});
