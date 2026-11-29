import type { ChangeType, Country, PolicyOverview, PolicyVersion } from "./api/types";
import { CHANGE_TYPES, type FilterType, pickTimeline, selectVersion, versionCountries, viewsFor, type PolicyView, type Timeline } from "./policy";
import { ALL_COUNTRIES, type PolicyParams } from "./policy-url";

export type PolicyQuery = Record<string, string | undefined>;

export type PolicySelection = {
  overview: PolicyOverview;
  timeline: Timeline;
  version: PolicyVersion;
  views: PolicyView[];
  view: PolicyView;
  countries: Country[];
  /** Country of the rules and changes views. */
  country: Country;
  /** Country filter of the files view; undefined means all countries. */
  fileCountry?: Country;
  /** Countries the rules and changes views show: the selected one, or every country on the "All" tab. */
  viewCountries: Country[];
  /** The "All" tab of the rules or changes view is selected. */
  allCountries: boolean;
  topic?: string;
  type?: ChangeType;
  params: PolicyParams;
};

/** What the policy screen shows for the URL query; undefined when there is no version yet. */
export function selectPolicy(overview: PolicyOverview, query: PolicyQuery): PolicySelection | undefined {
  const timeline = pickTimeline(overview.versions);
  const version = selectVersion(timeline, query.v);
  if (!version) return undefined;

  const views = viewsFor(version);
  const view = views.includes(query.view as PolicyView) ? (query.view as PolicyView) : "rules";
  const countries = versionCountries(version);
  const country = countries.includes(query.country as Country) ? (query.country as Country) : countries[0];
  const topic = query.topic || undefined;
  const type = CHANGE_TYPES.includes(query.type as FilterType) ? (query.type as FilterType) : undefined;
  const fileCountry = query.country === country ? country : undefined;
  // Rules and changes show every country unless the URL picks one.
  const allCountries = view !== "files" && !countries.includes(query.country as Country);
  const viewCountries = allCountries ? countries : [country];
  const paramCountry = view === "files" ? fileCountry : allCountries ? ALL_COUNTRIES : country;
  const params: PolicyParams = { v: query.v, view, country: paramCountry, topic, type };

  return { overview, timeline, version, views, view, countries, country, fileCountry, viewCountries, allCountries, topic, type, params };
}
