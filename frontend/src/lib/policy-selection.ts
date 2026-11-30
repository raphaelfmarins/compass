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
  /** The selected country tab, the same on every view; undefined means all countries. */
  countryFilter?: Country;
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
  const countryFilter = countries.includes(query.country as Country) ? (query.country as Country) : undefined;
  const topic = query.topic || undefined;
  const type = CHANGE_TYPES.includes(query.type as FilterType) ? (query.type as FilterType) : undefined;
  // Rules and changes name their All tab in the URL; files have no country in it for all.
  const paramCountry = countryFilter ?? (view === "files" ? undefined : ALL_COUNTRIES);
  const params: PolicyParams = { v: query.v, view, country: paramCountry, topic, type };

  return { overview, timeline, version, views, view, countries, countryFilter, topic, type, params };
}
