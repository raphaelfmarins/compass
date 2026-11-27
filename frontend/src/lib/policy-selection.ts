import type { ChangeType, Country, PolicyOverview, PolicyVersion } from "./api/types";
import { CHANGE_TYPES, pickTimeline, selectVersion, versionCountries, viewsFor, type PolicyView, type Timeline } from "./policy";
import type { PolicyParams } from "./policy-url";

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
  const type = CHANGE_TYPES.includes(query.type as ChangeType) ? (query.type as ChangeType) : undefined;
  const fileCountry = query.country === country ? country : undefined;
  const params: PolicyParams = { v: query.v, view, country: view === "files" ? fileCountry : country, topic, type };

  return { overview, timeline, version, views, view, countries, country, fileCountry, topic, type, params };
}
