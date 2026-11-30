// Tiny Compass API mock for performance tests: fixed data, every response delayed by MOCK_API_DELAY_MS.
import { createServer } from "node:http";
import { managerRoute } from "./mock-manager.mjs";

const PORT = Number(process.env.MOCK_API_PORT ?? 4010);
const DELAY_MS = Number(process.env.MOCK_API_DELAY_MS ?? 80);
const COUNTRIES = ["BR", "FR", "US"];
const TOPICS = ["TIME_OFF", "SICK_LEAVE", "SCHEDULING", "CONDUCT", "SEPARATION", "WELLBEING_PASS", "OTHER"];
const ids = { draft: "00000000-0000-4000-8000-000000000003", live: "00000000-0000-4000-8000-000000000002", previous: "00000000-0000-4000-8000-000000000001" };

const countries = (state) => COUNTRIES.map((country) => ({ country, state }));
const overview = {
  rolloutPending: false,
  versions: [
    { id: ids.draft, number: 3, status: "DRAFT", createdAt: "2026-11-20T10:00:00Z", progress: 100, countries: countries("NOT_PUBLISHED"),
      changeCounts: COUNTRIES.map((country) => ({ country, added: 3, changed: 2, removed: 1 })) },
    { id: ids.live, number: 2, status: "LIVE", createdAt: "2026-10-01T10:00:00Z", publishedAt: "2026-10-02T10:00:00Z", publishedBy: "Ana", countries: countries("LIVE") },
    { id: ids.previous, number: 1, status: "PREVIOUS", createdAt: "2026-06-01T10:00:00Z", publishedAt: "2026-06-02T10:00:00Z", countries: countries("SUPERSEDED") },
  ],
};

const files = Array.from({ length: 12 }, (_, i) => ({
  id: `10000000-0000-4000-8000-${String(i).padStart(12, "0")}`,
  name: `${String(i + 1).padStart(2, "0")}-${COUNTRIES[i % 3].toLowerCase()}-policy-section.docx`,
  status: "PROCESSED",
  progress: 100,
  uploadedAt: "2026-11-20T10:00:00Z",
  sizeBytes: 120_000 + i * 1000,
  ruleCount: 10,
  countries: [COUNTRIES[i % 3]],
}));

const rule = (country, i) => ({
  id: `20000000-0000-4000-8000-${country === "BR" ? 1 : country === "FR" ? 2 : 3}${String(i).padStart(11, "0")}`,
  topic: TOPICS[i % TOPICS.length],
  text: `Employees in ${country} are entitled to the benefit described in section ${i + 1}, subject to the conditions of their contract and local law.`,
  appliesTo: { countries: [country] },
  origin: "FILE",
  source: { fileId: files[i % files.length].id, fileName: files[i % files.length].name, section: `§${i + 1}` },
});
const rules = (country) => Array.from({ length: 40 }, (_, i) => rule(country, i));
const topics = (country) => TOPICS.map((code) => ({ code, ruleCount: rules(country).filter((r) => r.topic === code).length }));
const changes = (country) => {
  const all = rules(country);
  const items = [
    ...all.slice(0, 3).map((after) => ({ type: "ADDED", topic: after.topic, after })),
    ...all.slice(3, 5).map((after) => ({ type: "CHANGED", topic: after.topic, before: all[10], after })),
    { type: "REMOVED", topic: all[6].topic, before: all[6] },
  ];
  return { counts: { added: 3, changed: 2, removed: 1 }, items };
};

const groups = ["br", "fr", "us", "sp", "rj", "lyon", "paris"].map((s, i) => ({ email: `managers-${s}@example.com`, name: `managers-${s}@example.com`, memberCount: 10 + i }));
const managers = (page, size) => ({
  page, size, total: 64,
  items: Array.from({ length: size }, (_, i) => ({
    name: `Manager ${page * size + i + 1}`,
    email: `manager${page * size + i + 1}@example.com`,
    location: i % 4 === 0 ? undefined : "BR-SP",
    status: i % 4 === 0 ? "INVITED" : "ACTIVE",
  })),
});

const CATEGORIES = ["TIME_OFF", "SCHEDULING", "SICK_LEAVE_AND_RETURN", "PERFORMANCE", "CONDUCT_AND_HARASSMENT", "PAY", "OTHER"];
const WEEKS = { P4W: 8, P12W: 12, P6M: 26, P12M: 52 };
const insights = (country, period) => ({
  period,
  ...(country && { country }),
  total: 412,
  trendPercent: 26,
  outcomes: { solvedByManagers: 264, broughtToHr: 115, notKnown: 33 },
  weeks: Array.from({ length: WEEKS[period] ?? 8 }, (_, i) => ({
    week: `2026-W${String(i + 1).padStart(2, "0")}`,
    total: 60 + i * 5,
    outcomes: { solvedByManagers: 40 + i * 3, broughtToHr: 15 + i, notKnown: i < 2 ? undefined : 5 + i },
  })),
  categories: CATEGORIES.map((category, i) => ({ category, ...(i === 6 ? {} : { count: 128 - i * 15 }) })),
  gaps: [],
});

function route(method, url) {
  const p = url.pathname;
  const country = url.searchParams.get("country") ?? "BR";
  const manager = managerRoute(method, url);
  if (manager) return manager;
  if (method !== "GET") return [204];
  if (p === "/admin/policy") return [200, overview];
  if (/\/versions\/[^/]+\/files$/.test(p)) return [200, files];
  if (/\/versions\/[^/]+\/topics$/.test(p)) return [200, topics(country)];
  if (/\/versions\/[^/]+\/rules$/.test(p)) {
    const topic = url.searchParams.get("topic");
    return [200, rules(country).filter((r) => !topic || r.topic === topic)];
  }
  if (/\/versions\/[^/]+\/changes$/.test(p)) return [200, changes(country)];
  if (p === "/admin/insights") return [200, insights(url.searchParams.get("country"), url.searchParams.get("period") ?? "P4W")];
  if (p === "/admin/settings/manager-groups") return [200, groups];
  if (p === "/admin/settings/available-groups") return [200, groups];
  if (p === "/admin/settings/managers") return [200, managers(Number(url.searchParams.get("page") ?? 0), Number(url.searchParams.get("size") ?? 20))];
  return [404, { title: "Not found", status: 404 }];
}

/** Writes server-sent events one by one, DELAY_MS apart. */
function sendEvents(res, events) {
  res.writeHead(200, { "Content-Type": "text/event-stream" });
  events.forEach(([event, data], i) =>
    setTimeout(() => {
      res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
      if (i === events.length - 1) res.end();
    }, i * DELAY_MS),
  );
}

createServer((req, res) => {
  const url = new URL(req.url, `http://localhost:${PORT}`);
  const auth = req.headers.authorization;
  const [status, body, kind] = auth?.startsWith("Bearer ") && auth !== "Bearer expired" ? route(req.method, url) : [401];
  req.resume();
  setTimeout(() => {
    if (kind === "sse") return sendEvents(res, body);
    res.writeHead(status, body ? { "Content-Type": "application/json" } : {});
    res.end(body ? JSON.stringify(body) : undefined);
  }, DELAY_MS);
}).listen(PORT, () => console.log(`mock api on :${PORT} (delay ${DELAY_MS} ms)`));
