#!/usr/bin/env node
/**
 * Blocking Lighthouse CI quality gate for martinrevert.com.ar.
 * Runs Desktop + Mobile audits against a target URL, writes a GitHub Actions
 * Job Summary table, and exits with code 1 if any threshold regresses.
 */

import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const targetUrl = process.argv[2] || "http://127.0.0.1:8080/";
const outDir = process.argv[3] || "lighthouse-reports";

fs.mkdirSync(outDir, { recursive: true });

// Ideal blocking thresholds calibrated for GitHub Actions ubuntu-latest runner
const PROFILES = [
  {
    name: "Desktop",
    slug: "desktop",
    extraArgs: ["--preset=desktop"],
    thresholds: {
      performance: 88,
      accessibility: 100,
      "best-practices": 100,
      seo: 100,
      "agentic-browsing": 100,
    },
    maxCls: 0.05,
  },
  {
    name: "Mobile",
    slug: "mobile",
    extraArgs: [],
    thresholds: {
      performance: 55,
      accessibility: 100,
      "best-practices": 100,
      seo: 100,
      "agentic-browsing": 100,
    },
    maxCls: 0.05,
  },
];

const chromeFlags = "--headless=new --no-sandbox --disable-gpu --disable-dev-shm-usage";
const lhBin = process.platform === "win32" ? "lighthouse.cmd" : "lighthouse";

const failures = [];
const summaryRows = [];

for (const profile of PROFILES) {
  const basePath = path.join(outDir, `lighthouse-${profile.slug}`);
  const jsonPath = `${basePath}.report.json`;

  console.log(`\n=== Running Lighthouse (${profile.name}) against ${targetUrl} ===`);
  execFileSync(
    lhBin,
    [
      targetUrl,
      ...profile.extraArgs,
      `--chrome-flags=${chromeFlags}`,
      "--output=json",
      "--output=html",
      `--output-path=${basePath}`,
      "--quiet",
    ],
    { stdio: "inherit" }
  );

  const report = JSON.parse(fs.readFileSync(jsonPath, "utf8"));
  const scores = {};

  for (const [catId, minScore] of Object.entries(profile.thresholds)) {
    const cat = report.categories?.[catId];
    if (!cat || cat.score === null || cat.score === undefined) {
      // Agentic browsing may not exist in older Lighthouse builds; warn if missing
      if (catId === "agentic-browsing") {
        scores[catId] = "N/A";
        continue;
      }
      failures.push(`${profile.name} ${catId}: missing from Lighthouse report`);
      scores[catId] = "ERR";
      continue;
    }

    const actual = Math.round(cat.score * 100);
    scores[catId] = actual;
    if (actual < minScore) {
      failures.push(`${profile.name} ${catId}: ${actual} < required ${minScore}`);
    }
  }

  const clsAudit = report.audits?.["cumulative-layout-shift"];
  const clsVal = typeof clsAudit?.numericValue === "number" ? clsAudit.numericValue : null;
  if (clsVal !== null && clsVal > profile.maxCls) {
    failures.push(`${profile.name} CLS: ${clsVal.toFixed(3)} > max ${profile.maxCls}`);
  }

  const fcp = report.audits?.["first-contentful-paint"]?.displayValue || "-";
  const lcp = report.audits?.["largest-contentful-paint"]?.displayValue || "-";
  const tbt = report.audits?.["total-blocking-time"]?.displayValue || "-";
  const clsStr = clsVal !== null ? clsVal.toFixed(3) : "-";

  summaryRows.push(
    `| **${profile.name}** | ${scores.performance} (min ${profile.thresholds.performance}) | ${scores.accessibility} (min ${profile.thresholds.accessibility}) | ${scores["best-practices"]} (min ${profile.thresholds["best-practices"]}) | ${scores.seo} (min ${profile.thresholds.seo}) | ${scores["agentic-browsing"]} (min ${profile.thresholds["agentic-browsing"]}) | ${fcp} / ${lcp} / ${tbt} / CLS ${clsStr} |`
  );

  console.log(
    `[${profile.name}] Perf=${scores.performance} Acc=${scores.accessibility} BP=${scores["best-practices"]} SEO=${scores.seo} Agentic=${scores["agentic-browsing"]} | FCP=${fcp} LCP=${lcp} TBT=${tbt} CLS=${clsStr}`
  );

  // Log any failing audits to aid debugging in CI
  const failingAudits = Object.values(report.audits || {}).filter(
    (a) =>
      a.score !== null &&
      a.score < 0.9 &&
      a.scoreDisplayMode !== "informative" &&
      a.scoreDisplayMode !== "notApplicable"
  );
  if (failingAudits.length > 0) {
    console.log(`  Diagnostics (${profile.name}):`);
    for (const a of failingAudits) {
      console.log(`   - ${a.id} (score=${a.score}): ${a.title} ${a.displayValue || ""}`);
    }
  }
}

const statusEmoji = failures.length === 0 ? "✅ PASSED" : "❌ FAILED (Deploy Blocked)";
const summaryMd = [
  `## Lighthouse Quality Gate — ${statusEmoji}`,
  "",
  "| Profile | Performance | Accessibility | Best Practices | SEO | Agentic | FCP / LCP / TBT / CLS |",
  "| :--- | :---: | :---: | :---: | :---: | :---: | :--- |",
  ...summaryRows,
  "",
  ...(failures.length > 0
    ? ["### ❌ Regressions blocking deploy", ...failures.map((f) => `- ${f}`), ""]
    : ["All Lighthouse quality gates passed."]),
].join("\n");

console.log("\n" + summaryMd);

if (process.env.GITHUB_STEP_SUMMARY) {
  fs.appendFileSync(process.env.GITHUB_STEP_SUMMARY, summaryMd + "\n");
}

if (failures.length > 0) {
  console.error("\nLighthouse gate failed! Blocking deployment.");
  process.exit(1);
}
