// Renders the CI quality summary as Markdown from the fragments each job uploads.
// Usage: NEEDS='<toJSON(needs)>' node quality-summary.mjs <fragments-dir> [run-url]
import { existsSync, readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";

const COVERAGE_MIN = 85;
const [dir, runUrl] = process.argv.slice(2);
const needs = JSON.parse(process.env.NEEDS ?? "{}");

const read = (component, file) => {
  const path = join(dir, `quality-${component}`, file);
  return existsSync(path) ? readFileSync(path, "utf8") : undefined;
};
const readJson = (component, file) => {
  const text = read(component, file);
  return text === undefined ? undefined : JSON.parse(text);
};

const pct = (value) => (value === undefined ? "n/a" : `${Math.round(value * 10) / 10}%`);
const covered = (value) => value !== undefined && value >= COVERAGE_MIN;
const tests = (passed, failed) => (passed === undefined ? "tests n/a" : `${passed} passed, ${failed} failed`);

function icon(result, warn = false) {
  if (result === "failure" || result === "cancelled") return "❌";
  if (result === "skipped") return "⏭️";
  if (result === undefined) return "❔";
  return warn ? "⚠️" : "✅";
}

function attrs(tag) {
  return Object.fromEntries([...tag.matchAll(/(\w+)="([^"]*)"/g)].map(([, key, value]) => [key, value]));
}

function backendRow() {
  const junit = read("backend", "junit.xml") ?? "";
  const suites = [...junit.matchAll(/<testsuite\b[^>]*>/g)].map(([tag]) => attrs(tag));
  const sum = (key) => suites.reduce((total, suite) => total + Number(suite[key] ?? 0), 0);
  const failed = sum("failures") + sum("errors");
  const passed = suites.length ? sum("tests") - failed - sum("skipped") : undefined;

  // Report-level counters are the last ones in the Kover (JaCoCo-format) XML.
  const kover = read("backend", "kover.xml") ?? "";
  const ratio = (type) => {
    const counters = [...kover.matchAll(new RegExp(`<counter type="${type}" missed="(\\d+)" covered="(\\d+)"`, "g"))];
    if (!counters.length) return undefined;
    const [, missed, hit] = counters.at(-1).map(Number);
    return (hit / (hit + missed)) * 100;
  };
  const line = ratio("LINE");
  const branch = ratio("BRANCH");
  const details = `${tests(passed, failed)} · line ${pct(line)} · branch ${pct(branch)} (min ${COVERAGE_MIN}%)`;
  return ["Backend", icon(needs.backend?.result, !covered(line) || !covered(branch)), details];
}

function vitestRow(component, label) {
  const report = readJson(component, "vitest.json");
  const total = readJson(component, "coverage-summary.json")?.total;
  const line = total?.lines.pct;
  const branch = total?.branches.pct;
  return [
    label,
    icon(needs[component]?.result, !covered(line) || !covered(branch)),
    `${tests(report?.numPassedTests, report?.numFailedTests)} · line ${pct(line)} · branch ${pct(branch)} (min ${COVERAGE_MIN}%)`,
  ];
}

function frontendRows() {
  const steps = readJson("frontend", "steps.json") ?? {};
  const apiTypes = { success: "in sync", failure: "out of date" }[steps.apiTypes] ?? "not checked";
  const [label, status, details] = vitestRow("frontend", "Frontend");

  const budgets = [...(read("frontend", "budget.txt") ?? "").matchAll(/^(FAIL|ok)\s+(\S+)\s+([\d.]+) kB gzip \(budget ([\d.]+) kB/gm)];
  const budgetDetails = budgets.length
    ? budgets.map(([, state, route, used, budget]) => `${state === "FAIL" ? "❌ " : ""}\`${route}\` ${used}/${budget} kB`).join(" · ")
    : "n/a";
  const budgetStatus = budgets.length
    ? icon(budgets.some(([, state]) => state === "FAIL") ? "failure" : "success")
    : needs.frontend?.result === "skipped" ? "⏭️" : "❔";

  return [
    [label, status, `${details} · API types ${apiTypes}`],
    ["JS budget (gzip)", budgetStatus, budgetDetails],
  ];
}

function perfRows() {
  // Lines printed by frontend/e2e/perf.spec.ts: "<status>  <name>  p75 <n> ms (target <n>)  p95 <n> ms (fail <n>)".
  const pattern = /^(?:ok|WARN|FAIL)\s+((?:LCP|Navigation) .+?)\s+p75\s+(\d+) ms \(target (\d+)\)\s+p95\s+(\d+) ms \(fail (\d+)\)/gm;
  const scenarios = [...(read("perf", "perf.txt") ?? "").matchAll(pattern)].map(([, name, p75, target, p95, fail]) => ({
    name,
    p75: Number(p75),
    target: Number(target),
    p95: Number(p95),
    fail: Number(fail),
  }));
  if (!scenarios.length) return { row: ["Perf", needs.perf?.result === "success" ? "❔" : icon(needs.perf?.result), "no report"], details: "" };
  const slow = scenarios.filter((row) => row.p75 > row.target);
  const worst = Math.max(...scenarios.map((row) => row.p95));
  const details = `${scenarios.length} LCP/navigation scenarios · ${slow.length} with p75 over target · worst p95 ${worst} ms`;
  const table = [
    "| Scenario | p75 (target) | p95 (fail) |",
    "|---|---|---|",
    ...scenarios.map((row) => {
      const state = row.p95 > row.fail ? "❌" : row.p75 > row.target ? "⚠️" : "✅";
      return `| ${state} ${row.name} | ${row.p75} ms (${row.target}) | ${row.p95} ms (${row.fail}) |`;
    }),
  ].join("\n");
  return {
    row: ["Perf", icon(needs.perf?.result, slow.length > 0), details],
    details: `<details><summary>Perf p75/p95 per scenario</summary>\n\n${table}\n\n</details>`,
  };
}

// Advisory: its result never fails the summary.
function securityRow() {
  const result = needs["security-review"]?.result;
  if (result === undefined || result === "skipped") return ["Security review", "⏭️", "not run"];
  const findings = read("security", "findings-count.txt")?.trim() || undefined;
  const details = findings === undefined ? `${result}, no findings count (no API key or commit already reviewed)` : `findings: ${findings}, see the line comments`;
  return ["Security review (advisory)", icon(result, Number(findings) > 0), details];
}

const perf = perfRows();
const rows = [
  backendRow(),
  ...frontendRows(),
  vitestRow("auth", "Auth"),
  ["Embeddings", icon(needs.embeddings?.result), needs.embeddings?.result ?? "n/a"],
  perf.row,
  securityRow(),
  ["Versions check", icon(needs.versions?.result), needs.versions?.result ?? "n/a"],
  ["Terraform plan", icon(needs["infra-plan"]?.result), needs["infra-plan"]?.result === "success" ? "see the Terraform plan comment" : (needs["infra-plan"]?.result ?? "n/a")],
  ["Stack (compose, images, smoke)", icon([needs.compose?.result, needs.images?.result].find((r) => r !== "success") ?? "success"), `compose ${needs.compose?.result ?? "n/a"} · images ${needs.images?.result ?? "n/a"}`],
];

const failed = Object.entries(needs).filter(([name, job]) => name !== "security-review" && job.result === "failure" || job.result === "cancelled").map(([name]) => name);
const overall = failed.length ? `❌ **Quality checks failed:** ${failed.join(", ")}` : "✅ **All quality checks passed**";

const lines = [
  "## Quality summary",
  "",
  overall + (runUrl ? ` · [run](${runUrl})` : ""),
  "",
  "| Check | | Details |",
  "|---|---|---|",
  ...rows.map((row) => `| ${row.join(" | ")} |`),
  "",
  perf.details,
];
if (!existsSync(dir) || !readdirSync(dir).length) lines.push("", "_No fragments were uploaded._");

console.log(lines.join("\n").trimEnd());
