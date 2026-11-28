import type { components, operations } from "./schema";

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
export type PublishRequest = Schemas["PublishRequest"];
export type GapFix = Schemas["GapFix"];
export type CoverageGap = Schemas["CoverageGap"];
export type RejectionReason = Schemas["RejectionReason"];
export type RejectionProblem = Schemas["RejectionProblem"];
export type UploadResult = Schemas["UploadResult"];
export type RejectedFile = UploadResult["rejected"][number];
export type ManagerGroup = Schemas["ManagerGroup"];
export type ManagerPage = Schemas["ManagerPage"];
export type Manager = ManagerPage["items"][number];
export type ChangeCounts = NonNullable<PolicyVersion["changeCounts"]>[number];
export type AvailableGroup =
  operations["searchAvailableGroups"]["responses"][200]["content"]["application/json"][number];
export type Problem = Schemas["Problem"];
export type Insights = Schemas["Insights"];
export type InsightsPeriod = Schemas["InsightsPeriod"];
export type Category = Schemas["Category"];
export type Gap = Schemas["Gap"];

export const COUNTRIES: Country[] = ["BR", "FR", "US"];
