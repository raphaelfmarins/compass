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

  it("defaults to the draft, the rules view and the first country", () => {
    const selection = selectPolicy(overview(draft, live, previous), {})!;
    expect(selection.version.id).toBe("v-draft");
    expect(selection.view).toBe("rules");
    expect(selection.views).toEqual(["rules", "files", "changes"]);
    expect(selection.country).toBe("BR");
    expect(selection.params).toEqual({ v: undefined, view: "rules", country: "BR", topic: undefined, type: undefined });
  });

  it("selects the requested version, view, country, topic and change type", () => {
    const selection = selectPolicy(overview(draft, live, previous), { v: "v-prev", view: "changes", country: "FR", topic: "Leave", type: "ADDED" })!;
    expect(selection.version.id).toBe("v-prev");
    expect(selection).toMatchObject({ view: "changes", country: "FR", topic: "Leave", type: "ADDED" });
  });

  it("ignores views the version lacks and unknown values", () => {
    const selection = selectPolicy(overview(live), { view: "changes", country: "XX", type: "MOVED", topic: "" })!;
    expect(selection).toMatchObject({ view: "rules", country: "BR", topic: undefined, type: undefined });
  });

  it("filters files by country only when one is in the URL", () => {
    expect(selectPolicy(overview(live), { view: "files" })!.params.country).toBeUndefined();
    const filtered = selectPolicy(overview(live), { view: "files", country: "US" })!;
    expect(filtered.fileCountry).toBe("US");
    expect(filtered.params.country).toBe("US");
  });

  it("shows the rules of every country on the All tab", () => {
    const all = selectPolicy(overview(draft, live), { country: "all" })!;
    expect(all.ruleCountries).toEqual(["BR", "FR", "US"]);
    expect(all.params.country).toBe("all");
    expect(selectPolicy(overview(draft, live), { country: "FR" })!.ruleCountries).toEqual(["FR"]);
    expect(selectPolicy(overview(draft, live), { view: "changes", country: "all" })!.params.country).toBe("BR");
  });
});
