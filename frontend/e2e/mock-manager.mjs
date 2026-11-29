// Manager journey data for the API mock: the prototype's situations (Ana Costa, São Paulo).
const DAY = 24 * 3600 * 1000;
const ago = (ms) => new Date(Date.now() - ms).toISOString();
const id = (n) => `30000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
const FILE = "10000000-0000-4000-8000-000000000000";

export const me = { name: "Ana Costa", email: "ana.costa@varanda.example", status: "ACTIVE", onboarded: true, language: "en-US", location: "BR-SP", companyName: "Varanda Retail Group" };

const summary = (n, title, route, context, patch = {}) => ({
  id: id(n), title, route, status: "OPEN", pinned: false, group: "OPEN", context,
  createdAt: ago(30 * DAY), lastActivityAt: ago(n * 7 * 3600 * 1000), ...patch,
});

const named = [
  summary(1, "Vacation in December", "SELF_SERVICE", { person: "Marcos P.", country: "BR", contractType: "CLT", agreement: "Comerciários SP" }),
  summary(2, "Return after sick leave", "HR_ESCALATION", { person: "Carla M.", country: "BR", contractType: "Temporary, via agency" }, { pinned: true, group: "PINNED" }),
  summary(3, "Holiday shift swap", "HR_ALIGNMENT", { person: "Paula", country: "BR", contractType: "CLT part-time" }),
  summary(4, "Selling vacation days", "SELF_SERVICE", { country: "BR" }),
  summary(5, "Overtime on inventory day", "SELF_SERVICE", { person: "Diego", country: "BR", contractType: "CLT" }),
];
const filler = Array.from({ length: 59 }, (_, i) =>
  summary(10 + i, `Situation ${i + 1}`, ["SELF_SERVICE", "HR_ALIGNMENT", "HR_ESCALATION"][i % 3], { person: `Person ${i + 1}`, country: "BR" },
    i % 4 === 0 ? { status: "DONE", group: "DONE", outcome: "HANDLED_MYSELF" } : {}),
);
const all = [...named, ...filler];
const order = { PINNED: 0, OPEN: 1, DONE: 2 };
const sorted = (items) => [...items].sort((a, b) => order[a.group] - order[b.group] || b.lastActivityAt.localeCompare(a.lastActivityAt));

const source = (label, section) => ({ label, fileId: FILE, fileName: "03-brasil-ferias.pdf", section });

const answer = {
  id: id(901), role: "ASSISTANT", kind: "ANSWER", route: "SELF_SERVICE", createdAt: ago(3600 * 1000),
  verdict: "You can approve it if the leave starts on or after December 26.",
  why: "leave from December 1 to 24 needs regional sign-off, and one block must be at least 14 days.",
  sources: [source("Férias, Brasil · §3.2", "3.2"), source("Peak Season Scheduling · §2", "2")],
  nextSteps: ["Agree the dates with Marcos.", "Register them by December 4."],
  trace: {
    appliesTo: { person: "Marcos Pereira", country: "BR", contractType: "CLT", agreement: "Retail union SP" },
    policiesChecked: [
      { label: "Férias, Brasil · §3.2", status: "APPLIED", source: source("Férias, Brasil · §3.2", "3.2") },
      { label: "Peak Season Scheduling · §2", status: "APPLIED", source: source("Peak Season Scheduling · §2", "2") },
      { label: "Global Leave Policy · §4", status: "OVERRIDDEN", note: "union agreement" },
      { label: "Paid Leave, France", status: "NOT_APPLICABLE" },
    ],
    ruleApplied: {
      quote: "As férias poderão ser usufruídas em até três períodos, sendo que um deles não poderá ser inferior a 14 (quatorze) dias corridos.",
      source: source("Férias, Brasil · §3.2", "3.2"), versionNumber: 3, effectiveAt: "2026-01-01T00:00:00Z", language: "pt",
    },
    assumptions: ["Can't see payroll. Assumed a full 30-day balance."],
  },
  feedback: { rating: "NONE", reported: false },
};

const sensitive = {
  id: id(902), role: "ASSISTANT", kind: "ANSWER", route: "HR_ESCALATION", createdAt: ago(DAY),
  verdict: "Keep Carla's current schedule and bring in HR. I won't decide this.",
  why: "it involves health information and an agency contract, so HR decides.",
  sources: [source("Temporary Staff, Brazil · §4", "4"), source("Medical Information Privacy · §2", "2")],
  nextSteps: ["Ask what she needs at work now (hours, workload). Leave medical details to HR."],
  hrContact: { text: "Send the message below to the People team Brazil:", emails: ["people.br@varanda.example"], links: ["https://chat.varanda.example/people-br"], channels: ["#people-br"] },
  wellbeing: "The Wellbeing Pass offers confidential therapy she can book herself.",
  hrMessage: "Hi team, Carla Mendes (temporary, via agency, São Paulo) returns from three weeks of sick leave on Monday and says she is still not fully well. Could you advise on next steps?\nThanks, Ana",
  trace: { policiesChecked: [{ label: "Temporary Staff, Brazil · §4", status: "APPLIED" }], assumptions: [] },
  feedback: { rating: "NONE", reported: false },
};

const clarify = {
  id: id(900), role: "ASSISTANT", kind: "CLARIFY", createdAt: ago(2 * 3600 * 1000),
  clarify: { field: "CONTRACT", question: "Is Marcos on CLT, apprentice or temporary?", options: ["CLT", "Apprentice", "Temporary"].map((label) => ({ label, value: label.toUpperCase() })) },
};

const manager = (n, text) => ({ id: id(800 + n), role: "MANAGER", text, createdAt: ago(3 * 3600 * 1000) });

function detail(situationId) {
  const found = all.find((s) => s.id === situationId);
  if (!found) return undefined;
  const messages = situationId === id(2)
    ? [manager(2, "Carla is coming back after three weeks of sick leave and says she's still struggling. Should I change her schedule?"), sensitive]
    : [manager(1, "Marcos asked for 3 weeks off in December. Can I approve it?"), clarify, manager(3, "CLT"), answer];
  return { ...found, messages };
}

const sourceDocument = (translate) => ({
  fileId: FILE, fileName: "03-brasil-ferias.pdf", title: "Férias, Brasil", language: "pt", versionNumber: 3, effectiveAt: "2026-01-01T00:00:00Z",
  sections: [
    { title: "3. Concessão e fracionamento", text: "3.1 As férias serão concedidas nos 12 meses seguintes à data em que o empregado adquiriu o direito.", cited: false },
    { text: "3.2 As férias poderão ser usufruídas em até três períodos, sendo que um deles não poderá ser inferior a 14 (quatorze) dias corridos.", cited: true },
    { title: "4. Pagamento", text: "4.1 O pagamento das férias, acrescido de um terço, será efetuado até dois dias antes do início do período.", cited: false },
  ],
  ...(translate && { translation: { language: "en-US", text: "Vacation may be taken in up to three periods; one cannot be shorter than 14 calendar days." } }),
});

const locations = [
  { country: "BR", subdivisions: [["SP", "São Paulo"], ["RJ", "Rio de Janeiro"], ["MG", "Minas Gerais"]] },
  { country: "FR", subdivisions: [["ARA", "Auvergne-Rhône-Alpes"], ["IDF", "Île-de-France"], ["OCC", "Occitanie"]] },
  { country: "US", subdivisions: [["TX", "Texas"], ["CA", "California"], ["NY", "New York"]] },
].map(({ country, subdivisions }) => ({ country, subdivisions: subdivisions.map(([code, name]) => ({ code: `${country}-${code}`, name })) }));

const previewLocations = [
  { location: "BR-SP", label: "Brazil · São Paulo" },
  { location: "FR-ARA", label: "France · Auvergne-Rhône-Alpes" },
  { location: "US-TX", label: "United States · Texas" },
];

/** Reply stream (ReplyEvents): optional `situation`, `progress` steps, then the message. */
const stream = (message, situationId) => [
  ...(situationId ? [["situation", { id: situationId }]] : []),
  ...["CONTEXT", "RETRIEVAL", "ROUTE", "COMPOSE"].map((step) => ["progress", { step }]),
  ["message", { ...message, id: crypto.randomUUID(), createdAt: new Date().toISOString() }],
];

/** [status, body] or [status, events, "sse"] for a manager path; undefined when the path is not one. */
export function managerRoute(method, url) {
  const p = url.pathname;
  const situation = p.match(/^\/situations\/([^/]+)/)?.[1];
  if (p === "/me" && method === "GET") return [200, me];
  if (p === "/me/preferences") return [200, me];
  if (p === "/locations") return [200, locations];
  if (/\/admin\/policy\/versions\/[^/]+\/preview-locations$/.test(p)) return [200, previewLocations];
  if (/\/admin\/policy\/files\/[^/]+\/source$/.test(p)) return [200, sourceDocument(url.searchParams.get("translate") === "true")];
  if (p === "/situations" && method === "GET") {
    const routeFilter = url.searchParams.get("route");
    const items = sorted(all.filter((s) => !routeFilter || s.route === routeFilter));
    const start = Number(url.searchParams.get("cursor") ?? 0);
    const count = (r) => all.filter((s) => s.route === r).length;
    return [200, {
      items: items.slice(start, start + 20), total: items.length,
      ...(start + 20 < items.length && { nextCursor: String(start + 20) }),
      counts: { all: all.length, selfService: count("SELF_SERVICE"), hrAlignment: count("HR_ALIGNMENT"), hrEscalation: count("HR_ESCALATION") },
    }];
  }
  if (p === "/situations" && method === "POST") return [200, stream(answer, id(1)), "sse"];
  if (p === "/situations/search") {
    const q = (url.searchParams.get("q") ?? "").toLowerCase();
    return [200, sorted(all).filter((s) => s.title.toLowerCase().includes(q) || (s.context.person ?? "").toLowerCase().includes(q)).slice(0, 20)];
  }
  if (situation && p.endsWith("/messages") && method === "POST") return [200, stream(answer), "sse"];
  if (situation && p.endsWith("/context") && method === "PUT") return [200, stream(answer), "sse"];
  if (situation && /\/(feedback|report)$/.test(p)) return [204];
  if (situation && /\/(done|reopen)$/.test(p)) return [200, all.find((s) => s.id === situation)];
  if (situation && method === "PATCH") return [200, all.find((s) => s.id === situation)];
  if (situation && method === "DELETE") return [204];
  if (situation && method === "GET") {
    const found = detail(situation);
    return found ? [200, found] : [404, { title: "Not found", status: 404 }];
  }
  if (p.startsWith("/sources/")) return [200, sourceDocument(url.searchParams.get("translate") === "true")];
  if (/\/admin\/policy\/versions\/[^/]+\/preview$/.test(p)) return [200, stream(answer), "sse"];
  return undefined;
}

export const SITUATION_IDS = { answer: id(1), sensitive: id(2) };
