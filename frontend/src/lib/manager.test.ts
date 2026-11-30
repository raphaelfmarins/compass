import type { AssistantMessage } from "./api/types";
import {
  applyReplyEvent,
  contextLine,
  dayPeriod,
  firstName,
  messageText,
  previewHistory,
  replyFromJson,
  situationsHref,
  sourcePath,
  translateToggle,
} from "./manager";
import { parseSituationsQuery } from "./situations-query";

const names: Record<string, string> = { BR: "Brazil", FR: "France" };
const countryName = (code: string) => names[code] ?? code;

const answer = (patch: Partial<AssistantMessage> = {}): AssistantMessage => ({
  id: "m1",
  role: "ASSISTANT",
  kind: "ANSWER",
  createdAt: "2026-11-26T10:00:00Z",
  ...patch,
});

describe("parseSituationsQuery", () => {
  it("keeps a known route and a cursor", () => {
    expect(parseSituationsQuery({ route: "HR_ESCALATION", cursor: "abc" })).toEqual({ route: "HR_ESCALATION", cursor: "abc" });
  });

  it("drops unknown or repeated values", () => {
    expect(parseSituationsQuery({ route: "nope", cursor: ["a", "b"] })).toEqual({});
    expect(parseSituationsQuery({})).toEqual({});
  });
});

describe("hrefs", () => {
  it("builds the route filter and source URLs", () => {
    expect(situationsHref()).toBe("/situations");
    expect(situationsHref("SELF_SERVICE")).toBe("/situations?route=SELF_SERVICE");
    expect(sourcePath("f1")).toBe("/sources/f1");
    expect(sourcePath("f1", "§3.2")).toBe("/sources/f1?section=%C2%A73.2");
    expect(translateToggle("/sources/f1", false)).toBe("/sources/f1?translate=true");
    expect(translateToggle("/sources/f1?section=3", false)).toBe("/sources/f1?section=3&translate=true");
    expect(translateToggle("/sources/f1?section=3", true)).toBe("/sources/f1?section=3");
  });
});

describe("contextLine", () => {
  it("joins the known parts", () => {
    expect(contextLine({ person: "Marcos P.", country: "BR", contractType: "CLT", agreement: "Comerciários SP" }, countryName)).toBe(
      "Marcos P. · Brazil · CLT · Comerciários SP",
    );
  });

  it("takes the country from the location and skips what is unknown", () => {
    expect(contextLine({ location: "FR-ARA" }, countryName)).toBe("France");
    expect(contextLine({}, countryName)).toBe("");
    expect(contextLine(undefined, countryName)).toBe("");
  });
});

describe("firstName and dayPeriod", () => {
  it("reads the first name", () => {
    expect(firstName(" Ana  Costa ")).toBe("Ana");
  });

  it("maps the hour to a greeting", () => {
    expect(dayPeriod(9)).toBe("morning");
    expect(dayPeriod(14)).toBe("afternoon");
    expect(dayPeriod(20)).toBe("evening");
    expect(dayPeriod(3)).toBe("evening");
  });
});

describe("messageText", () => {
  const labels = { why: "Why:", nextSteps: "Next steps", smallTalk: (code: string) => `small talk ${code}` };

  it("copies a full answer in reading order", () => {
    const text = messageText(
      answer({
        verdict: "Keep the schedule.",
        why: "HR decides.",
        sources: [{ label: "Temporary Staff · §4" }, { label: "Privacy · §2" }],
        nextSteps: ["Ask what she needs."],
        hrContact: { text: "People team Brazil", emails: ["people.br@x.example"], links: ["https://chat.example/people-br"], channels: ["#people-br"] },
        wellbeing: "The Wellbeing Pass helps.",
        hrMessage: "Hi team",
      }),
      labels,
    );
    expect(text).toBe(
      [
        "Keep the schedule.",
        "Why: HR decides.",
        "Temporary Staff · §4, Privacy · §2",
        "Next steps\n- People team Brazil people.br@x.example https://chat.example/people-br #people-br\n- Ask what she needs.",
        "The Wellbeing Pass helps.",
        "Hi team",
      ].join("\n\n"),
    );
  });

  it("copies only the verdict when that is all there is, the question of a clarification, and the line of small talk", () => {
    expect(messageText(answer({ verdict: "Yes." }), labels)).toBe("Yes.");
    expect(messageText(answer({ kind: "CLARIFY", clarify: { field: "CONTRACT", question: "CLT?", options: [] } }), labels)).toBe("CLT?");
    expect(messageText(answer({ kind: "CLARIFY" }), labels)).toBe("");
    expect(messageText(answer({ kind: "SMALL_TALK", smallTalk: "ACKNOWLEDGEMENT" }), labels)).toBe("small talk ACKNOWLEDGEMENT");
  });
});

describe("previewHistory", () => {
  it("sends earlier turns as text", () => {
    const turns = previewHistory(
      [
        { id: "u1", role: "MANAGER", text: "Can I?", createdAt: "" },
        answer({ verdict: "Yes." }),
        answer({ kind: "SMALL_TALK", smallTalk: "ACKNOWLEDGEMENT" }),
      ],
      { why: "Why:", nextSteps: "Next steps", smallTalk: () => "You're welcome!" },
    );
    expect(turns).toEqual([
      { role: "MANAGER", text: "Can I?" },
      { role: "ASSISTANT", text: "Yes." },
      { role: "ASSISTANT", text: "You're welcome!" },
    ]);
  });
});

describe("replyFromJson", () => {
  const summary = {
    id: "s1",
    title: "t",
    status: "OPEN" as const,
    pinned: false,
    group: "OPEN" as const,
    context: {},
    createdAt: "2026-11-26T10:00:00Z",
    lastActivityAt: "2026-11-26T10:00:00Z",
  };
  const managerMessage = { id: "u1", role: "MANAGER" as const, text: "Hi", createdAt: "2026-11-26T10:00:00Z" };

  it("takes the reply of a created situation", () => {
    expect(replyFromJson({ ...summary, messages: [managerMessage, answer()] })).toEqual({ situationId: "s1", message: answer() });
  });

  it("flags a created situation without a reply, and passes a bare message through", () => {
    expect(replyFromJson({ ...summary, messages: [managerMessage] })).toEqual({ situationId: "s1", error: true });
    expect(replyFromJson(answer())).toEqual({ message: answer() });
  });
});

describe("applyReplyEvent", () => {
  it("folds the stream events", () => {
    let state = applyReplyEvent({}, { event: "situation", data: '{"id":"s1"}' });
    state = applyReplyEvent(state, { event: "progress", data: '{"step":"RETRIEVAL"}' });
    expect(state).toEqual({ situationId: "s1", step: "RETRIEVAL" });
    state = applyReplyEvent(state, { event: "message", data: JSON.stringify(answer()) });
    expect(state.message?.id).toBe("m1");
  });

  it("flags errors and bad payloads, ignores unknown events", () => {
    expect(applyReplyEvent({}, { event: "error", data: '{"title":"x"}' })).toEqual({ error: true });
    expect(applyReplyEvent({}, { event: "message", data: "{" })).toEqual({ error: true });
    expect(applyReplyEvent({ step: "ROUTE" }, { event: "ping", data: "{}" })).toEqual({ step: "ROUTE" });
  });
});
