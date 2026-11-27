import type { components } from "./schema";

type Schemas = components["schemas"];

export type Country = Schemas["Country"];
export type PolicyOverview = Schemas["PolicyOverview"];
export type PolicyVersion = Schemas["PolicyVersion"];
export type CountryRollout = PolicyVersion["countries"][number];
export type Topic = Schemas["Topic"];
export type Rule = Schemas["Rule"];
export type PolicyFile = Schemas["PolicyFile"];
export type ChangeType = Schemas["ChangeType"];
export type ChangeList = Schemas["ChangeList"];
export type Change = ChangeList["items"][number];
export type RolloutRequest = Schemas["RolloutRequest"];
export type ManagerGroup = Schemas["ManagerGroup"];
export type ManagerPage = Schemas["ManagerPage"];
export type Manager = ManagerPage["items"][number];
export type AvailableGroup = { email: string; name: string };
export type Problem = Schemas["Problem"];

export const COUNTRIES: Country[] = ["BR", "FR", "US"];
