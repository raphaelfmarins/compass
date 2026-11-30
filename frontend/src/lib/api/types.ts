import type { components, operations } from "./schema";

type Schemas = components["schemas"];

export type Country = Schemas["Country"];
export type PolicyOverview = Schemas["PolicyOverview"];
export type PolicyVersion = Schemas["PolicyVersion"];
export type CountryRollout = PolicyVersion["countries"][number];
export type Topic = Schemas["Topic"];
export type RuleTopic = Schemas["RuleTopic"];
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

export type Language = Schemas["Language"];
export type Location = Schemas["Location"];
export type Me = Schemas["Me"];
export type Preferences = Schemas["Preferences"];
export type Route = Schemas["Route"];
export type Outcome = Schemas["SituationOutcome"];
export type SituationContext = Schemas["SituationContext"];
export type SituationSummary = Schemas["SituationSummary"];
export type SituationPage = Schemas["SituationPage"];
export type RouteCounts = SituationPage["counts"];
export type SituationDetail = Schemas["SituationDetail"];
export type ManagerMessage = Schemas["ManagerMessage"];
export type AssistantMessage = Schemas["AssistantMessage"];
export type SmallTalk = NonNullable<AssistantMessage["smallTalk"]>;
export type Message = ManagerMessage | AssistantMessage;
export type Source = Schemas["Source"];
export type HrContact = Schemas["HrContact"];
export type Trace = Schemas["Trace"];
export type PolicyCheck = Trace["policiesChecked"][number];
export type Rating = Schemas["Rating"];
export type PreviewRequest = Schemas["PreviewRequest"];
export type PreviewTurn = NonNullable<PreviewRequest["history"]>[number];
export type SourceDocument = Schemas["SourceDocument"];
export type TextLanguage = Schemas["TextLanguage"];
export type CountryLocations = Schemas["CountryLocations"];
export type PreviewLocation = Schemas["PreviewLocation"];
export type ContextUpdate = operations["updateSituationContext"]["requestBody"]["content"]["application/json"];

export const LANGUAGES: Language[] = ["en-US", "pt-BR", "fr-FR"];
export const ROUTES: Route[] = ["SELF_SERVICE", "HR_ALIGNMENT", "HR_ESCALATION"];
export const OUTCOMES: Outcome[] = ["HANDLED_MYSELF", "ALIGNED_WITH_HR", "HR_TOOK_OVER", "NO_OUTCOME"];
