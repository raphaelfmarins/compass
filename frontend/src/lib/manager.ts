import type {
  AssistantMessage,
  Message,
  PreviewTurn,
  Route,
  SituationContext,
  SituationDetail,
  SmallTalk,
} from "./api/types";
import type { SseEvent } from "./sse";

export const SITUATIONS_PATH = "/situations";
export const situationPath = (id: string) => `${SITUATIONS_PATH}/${id}`;
export const PREFERENCES_PATH = "/preferences";
export const WELCOME_PATH = "/welcome";
export const sourcePath = (fileId: string, section?: string) =>
  `/sources/${fileId}${section ? `?${new URLSearchParams({ section })}` : ""}`;

/** A source page's URL (`path` without `translate`) that toggles the cited section's translation. */
export function translateToggle(path: string, translate: boolean): string {
  return translate ? path : `${path}${path.includes("?") ? "&" : "?"}translate=true`;
}

export function situationsHref(route?: Route): string {
  return route ? `${SITUATIONS_PATH}?${new URLSearchParams({ route })}` : SITUATIONS_PATH;
}

/** A situation's people and place: "Marcos P. · Brazil · CLT · Comerciários SP". */
export function contextLine(context: SituationContext | undefined, countryName: (code: string) => string): string {
  if (!context) return "";
  const country = context.country ?? context.location?.split("-")[0];
  return [context.person, country && countryName(country), context.contractType, context.agreement].filter(Boolean).join(" · ");
}

export function firstName(name: string): string {
  return name.trim().split(/\s+/)[0] ?? "";
}

export type DayPeriod = "morning" | "afternoon" | "evening";

export function dayPeriod(hour: number): DayPeriod {
  if (hour >= 5 && hour < 12) return "morning";
  if (hour >= 12 && hour < 18) return "afternoon";
  return "evening";
}

/** `smallTalk`: the line the web shows for a small-talk code. */
export type AnswerLabels = { why: string; nextSteps: string; smallTalk: (code: SmallTalk) => string };

/** Plain text of an assistant reply for Copy: what the manager sees, without the trace. */
export function messageText(message: AssistantMessage, labels: AnswerLabels): string {
  if (message.kind === "SMALL_TALK") return message.smallTalk ? labels.smallTalk(message.smallTalk) : "";
  if (message.kind === "CLARIFY") return message.clarify?.question ?? "";
  const hr = message.hrContact;
  const contact = hr && [hr.text, ...(hr.emails ?? []), ...(hr.links ?? []), ...(hr.channels ?? [])].join(" ");
  const steps = [...(contact ? [contact] : []), ...(message.nextSteps ?? [])];
  return [
    message.verdict,
    message.why && `${labels.why} ${message.why}`,
    message.sources?.length && message.sources.map((s) => s.label).join(", "),
    steps.length && [labels.nextSteps, ...steps.map((step) => `- ${step}`)].join("\n"),
    message.wellbeing,
    message.hrMessage,
  ]
    .filter(Boolean)
    .join("\n\n");
}

export type ProgressStep = "CONTEXT" | "RETRIEVAL" | "ROUTE" | "COMPOSE";

export type ReplyState = { situationId?: string; step?: ProgressStep; message?: AssistantMessage; error?: boolean };

/** Folds one server-sent event of a reply stream (ReplyEvents in the contract) into the reply state. */
export function applyReplyEvent(state: ReplyState, { event, data }: SseEvent): ReplyState {
  try {
    const payload = JSON.parse(data);
    if (event === "situation") return { ...state, situationId: payload.id };
    if (event === "progress") return { ...state, step: payload.step };
    if (event === "message") return { ...state, message: payload };
    if (event === "error") return { ...state, error: true };
    return state;
  } catch {
    return { ...state, error: true };
  }
}

/** The reply when the API answered JSON instead of a stream: a created SituationDetail or an AssistantMessage. */
export function replyFromJson(json: SituationDetail | AssistantMessage): ReplyState {
  if (!("messages" in json)) return { message: json };
  const message = json.messages.findLast((m): m is AssistantMessage => m.role === "ASSISTANT");
  return { situationId: json.id, ...(message ? { message } : { error: true }) };
}

/** Earlier preview turns as the stateless preview endpoint takes them (assistant replies as their plain text). */
export function previewHistory(messages: Message[], labels: AnswerLabels): PreviewTurn[] {
  return messages.map((m) => ({ role: m.role, text: m.role === "MANAGER" ? m.text : messageText(m, labels) }));
}

/** Route colours, always shown with the route's label. */
export const ROUTE_DOT: Record<Route, string> = {
  SELF_SERVICE: "bg-added",
  HR_ALIGNMENT: "bg-draft",
  HR_ESCALATION: "bg-removed",
};
