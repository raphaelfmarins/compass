import { mkdirSync, writeFileSync } from "node:fs";
import { expect, test, type Browser, type Page } from "@playwright/test";
import { percentile } from "./stats";

/** Budgets in ms: warn when p75 > target, fail when p95 > fail (docs/architecture-decisions.md, "Frontend performance"). */
const BUDGET = {
  lcp: { target: 500, fail: 800 },
  navigation: { target: 500, fail: 800 },
  ttfb: { target: 200, fail: 400 },
  inp: { target: 100, fail: 200 },
};
const RUNS = Number(process.env.PERF_RUNS ?? 20);

/** Mid-range phone: 4x CPU slowdown; Chrome DevTools "Fast 4G" network preset. */
const CPU_SLOWDOWN = 4;
const NETWORK_4G = { offline: false, latency: 165, downloadThroughput: (9_000_000 / 8) * 0.9, uploadThroughput: (1_500_000 / 8) * 0.9 };

/** Unsigned token in the shape the auth service sets; the mock only checks the bearer is present. */
const TOKEN = ["{}", JSON.stringify({ "custom:company_id": "perf" }), "sig"]
  .map((part) => Buffer.from(part).toString("base64url"))
  .join(".");

type Screen = "rules" | "files" | "changes" | "settings" | "insights" | "insightsBrazil" | "ask" | "situations" | "situation";

/** Content ready = the screen's data is rendered and no skeleton is left. */
const READY: Record<Screen, string> = {
  rules: 'main ul > li a[href$="/download"]',
  files: 'main [role="table"] [role="rowgroup"]',
  changes: 'main section a[href$="/download"]',
  settings: 'main [role="table"] [role="row"]:nth-of-type(2)',
  insights: 'main [data-insights="all"] li',
  insightsBrazil: 'main [data-insights="BR"] li',
  ask: "main h1",
  situations: "main section li",
  situation: 'main [role="group"][aria-label="Message actions"]',
};

/** Situation with a clarifying question and an answer in the API mock (e2e/mock-manager.mjs). */
const SITUATION = "/situations/30000000-0000-4000-8000-000000000001";

const results: Record<string, number[]> = {};
const record = (name: string, value: number) => (results[name] ??= []).push(value);

async function openPage(browser: Browser): Promise<Page> {
  const context = await browser.newContext();
  await context.addCookies([{ name: "compass_access_token", value: TOKEN, url: test.info().project.use.baseURL! }]);
  const page = await context.newPage();
  const cdp = await context.newCDPSession(page);
  await cdp.send("Network.enable");
  await cdp.send("Network.emulateNetworkConditions", NETWORK_4G);
  await cdp.send("Emulation.setCPUThrottlingRate", { rate: CPU_SLOWDOWN });
  await page.addInitScript(() => {
    const w = window as unknown as { __inp: number };
    w.__inp = 0;
    new PerformanceObserver((list) => {
      for (const entry of list.getEntries() as (PerformanceEventTiming & { interactionId?: number })[]) {
        if (entry.interactionId) w.__inp = Math.max(w.__inp, entry.duration);
      }
    }).observe({ type: "event", durationThreshold: 16, buffered: true } as PerformanceObserverInit);
  });
  return page;
}

async function waitReady(page: Page, screen: Screen) {
  await page.waitForFunction(
    (selector) => {
      if (!document.querySelector(selector) || document.querySelector("[data-skeleton]")) return false;
      (window as unknown as { __ready: number }).__ready = performance.now();
      return true;
    },
    READY[screen],
    { polling: "raf", timeout: 30_000 },
  );
}

/** Cold load: LCP from PerformanceObserver and TTFB from Navigation Timing. */
async function load(page: Page, path: string, screen: Screen) {
  await page.goto(path);
  await waitReady(page, screen);
  const { lcp, ttfb } = await page.evaluate(
    () =>
      new Promise<{ lcp: number; ttfb: number }>((resolve) => {
        const nav = performance.getEntriesByType("navigation")[0] as PerformanceNavigationTiming;
        new PerformanceObserver((list) => {
          const entries = list.getEntries();
          resolve({ lcp: entries[entries.length - 1].startTime, ttfb: nav.responseStart - nav.requestStart });
        }).observe({ type: "largest-contentful-paint", buffered: true });
      }),
  );
  record(`LCP ${path}`, lcp);
  record(`TTFB ${path}`, ttfb);
  await page.waitForLoadState("networkidle");
}

/** In-app navigation: from the tap (pointerdown) to the destination content being ready. */
async function navigate(page: Page, name: string, link: string, screen: Screen) {
  await page.evaluate(() => {
    addEventListener("pointerdown", (event) => ((window as unknown as { __start: number }).__start = event.timeStamp), {
      capture: true,
      once: true,
    });
  });
  await page.locator(link).first().click();
  await waitReady(page, screen);
  record(`Navigation ${name}`, await page.evaluate(() => {
    const w = window as unknown as { __start: number; __ready: number };
    return w.__ready - w.__start;
  }));
  await page.waitForLoadState("networkidle");
}

test("admin and manager screens meet the performance budgets", async ({ browser }) => {
  for (let run = 0; run < RUNS; run++) {
    const policy = await openPage(browser);
    await load(policy, "/admin/policy", "rules");
    await navigate(policy, "policy rules → files", 'a[href*="view=files"]', "files");
    await navigate(policy, "policy files → changes", 'a[href*="view=changes"]', "changes");
    await navigate(policy, "policy changes → rules", 'a[href*="view=rules"]', "rules");
    await navigate(policy, "policy → settings", 'nav a[href="/admin/settings"]', "settings");
    await navigate(policy, "settings → policy", 'nav a[href="/admin/policy"]', "rules");
    await navigate(policy, "policy → insights", 'nav a[href="/admin/insights"]', "insights");
    await navigate(policy, "insights → Brazil", 'main a[href="/admin/insights?country=BR"]', "insightsBrazil");
    record("INP (max interaction)", await policy.evaluate(() => (window as unknown as { __inp: number }).__inp));
    await policy.context().close();

    const settings = await openPage(browser);
    await load(settings, "/admin/settings", "settings");
    await settings.context().close();

    const insights = await openPage(browser);
    await load(insights, "/admin/insights", "insights");
    await insights.context().close();

    const ask = await openPage(browser);
    await load(ask, "/", "ask");
    await ask.context().close();

    const situations = await openPage(browser);
    await load(situations, "/situations", "situations");
    await navigate(situations, "situations → situation", `main a[href="${SITUATION}"]`, "situation");
    record("INP (max interaction, manager)", await situations.evaluate(() => (window as unknown as { __inp: number }).__inp));
    await situations.context().close();

    const situation = await openPage(browser);
    await load(situation, SITUATION, "situation");
    await situation.context().close();
  }

  const summary = Object.entries(results).map(([name, values]) => {
    const budget = name.startsWith("LCP") ? BUDGET.lcp : name.startsWith("TTFB") ? BUDGET.ttfb : name.startsWith("INP") ? BUDGET.inp : BUDGET.navigation;
    return { name, p75: Math.round(percentile(values, 75)), p95: Math.round(percentile(values, 95)), runs: values.map(Math.round), ...budget };
  });
  report(summary);

  const failures = summary.filter((row) => row.p95 > row.fail);
  expect(failures, failures.map((row) => `${row.name}: p95 ${row.p95} ms > ${row.fail} ms`).join("\n")).toEqual([]);
});

type Row = { name: string; p75: number; p95: number; runs: number[]; target: number; fail: number };

function report(summary: Row[]) {
  const lines = summary.map((row) => {
    const status = row.p95 > row.fail ? "FAIL" : row.p75 > row.target ? "WARN" : "ok";
    const p75 = String(row.p75).padStart(4);
    const p95 = String(row.p95).padStart(4);
    return `${status.padEnd(4)}  ${row.name.padEnd(34)} p75 ${p75} ms (target ${row.target})  p95 ${p95} ms (fail ${row.fail})`;
  });
  for (const row of summary.filter((r) => r.p75 > r.target)) {
    console.warn(`::warning::${row.name} p75 ${row.p75} ms is above the ${row.target} ms target`);
  }
  console.log(`\nPerformance (${RUNS} runs, ${CPU_SLOWDOWN}x CPU, Fast 4G)\n${lines.join("\n")}\n`);
  mkdirSync("playwright-report", { recursive: true });
  writeFileSync("playwright-report/perf.json", JSON.stringify(summary, null, 2));
  test.info().attachments.push({ name: "perf.txt", contentType: "text/plain", body: Buffer.from(lines.join("\n")) });
}
