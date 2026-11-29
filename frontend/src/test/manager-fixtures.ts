import type { AssistantMessage, CountryLocations, SituationSummary } from "@/lib/api/types";

export const summary = (id: string, patch: Partial<SituationSummary> = {}): SituationSummary => ({
  id,
  title: `Situation ${id}`,
  route: "SELF_SERVICE",
  status: "OPEN",
  pinned: false,
  group: "OPEN",
  context: { person: "Marcos P.", country: "BR", contractType: "CLT" },
  createdAt: "2026-11-01T10:00:00Z",
  lastActivityAt: "2026-11-20T10:00:00Z",
  ...patch,
});

export const answer: AssistantMessage = {
  id: "a1",
  role: "ASSISTANT",
  kind: "ANSWER",
  createdAt: "2026-11-26T10:00:00Z",
  route: "HR_ESCALATION",
  verdict: "Keep Carla's current schedule and bring in HR.",
  why: "it involves health information, so HR decides.",
  sources: [{ label: "Temporary Staff, Brazil · §4", fileId: "f1", section: "4" }, { label: "Set by an admin" }],
  nextSteps: ["Ask what she needs at work now."],
  hrContact: { text: "Send the message below to the People team Brazil:", emails: ["people.br@varanda.example"], links: ["https://chat.example/people-br"], channels: ["#people-br"] },
  wellbeing: "The Wellbeing Pass offers confidential therapy.",
  hrMessage: "Hi team, Carla returns on Monday.",
  trace: {
    appliesTo: { person: "Carla Mendes", country: "BR", contractType: "Temporary" },
    policiesChecked: [
      { label: "Temporary Staff, Brazil · §4", status: "APPLIED", source: { label: "Temporary Staff, Brazil · §4", fileId: "f1", section: "4" } },
      { label: "Global Leave Policy · §4", status: "OVERRIDDEN", note: "union agreement" },
    ],
    ruleApplied: { quote: "Regra original.", source: { label: "Temporary Staff, Brazil · §4", fileId: "f1", section: "4" }, versionNumber: 3, effectiveAt: "2026-01-01T00:00:00Z", language: "pt" },
    assumptions: ["Can't see payroll."],
  },
  feedback: { rating: "NONE", reported: false },
};

export const clarify: AssistantMessage = {
  id: "c1",
  role: "ASSISTANT",
  kind: "CLARIFY",
  createdAt: "2026-11-26T10:00:00Z",
  clarify: {
    field: "CONTRACT",
    question: "Is Marcos on CLT, apprentice or temporary?",
    options: [
      { label: "CLT", value: "CLT" },
      { label: "Apprentice", value: "APPRENTICE" },
    ],
  },
};

export const locations: CountryLocations[] = [
  { country: "BR", subdivisions: [{ code: "BR-SP", name: "São Paulo" }, { code: "BR-RJ", name: "Rio de Janeiro" }] },
  { country: "FR", subdivisions: [{ code: "FR-ARA", name: "Auvergne-Rhône-Alpes" }] },
  { country: "US", subdivisions: [{ code: "US-TX", name: "Texas" }] },
];
