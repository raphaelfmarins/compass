// Fails when a route's initial JavaScript (gzipped) exceeds its budget in bundle-budget.json. Run after `next build`.
// Initial JS = the root main files plus the route's entry chunks; lazily loaded chunks (next/dynamic) are excluded.
import { readFileSync } from "node:fs";
import { createRequire } from "node:module";
import { join } from "node:path";
import { gzipSync } from "node:zlib";

const NEXT = ".next";
const budgets = JSON.parse(readFileSync("bundle-budget.json", "utf8"));
const { rootMainFiles } = JSON.parse(readFileSync(join(NEXT, "build-manifest.json"), "utf8"));
const require = createRequire(import.meta.url);

// Every page sits under the hidden [locale] segment the proxy rewrites to; budgets name the page's folder below it.
function entryFiles(page) {
  const route = `/[locale]${page}`;
  globalThis.__RSC_MANIFEST = {};
  require(join(process.cwd(), NEXT, "server/app", route, "page_client-reference-manifest.js"));
  const manifest = globalThis.__RSC_MANIFEST[`${route}/page`];
  const files = manifest?.entryJSFiles[`[project]/src/app${route}/page`];
  if (!files) throw new Error(`No client manifest entry for ${route}`);
  return files;
}

const kb = (bytes) => Math.round((bytes / 1024) * 10) / 10;
let failed = false;

for (const [route, budgetKb] of Object.entries(budgets)) {
  const files = new Set([...rootMainFiles, ...entryFiles(route)]);
  const bytes = [...files].reduce((sum, file) => sum + gzipSync(readFileSync(join(NEXT, file))).length, 0);
  const over = kb(bytes) > budgetKb;
  failed ||= over;
  console.log(`${over ? "FAIL" : "ok  "}  ${route.padEnd(18)} ${kb(bytes)} kB gzip (budget ${budgetKb} kB, ${files.size} files)`);
}

if (failed) {
  console.error("JS budget exceeded: trim the route or lazy-load secondary UI, then adjust bundle-budget.json deliberately.");
  process.exit(1);
}
