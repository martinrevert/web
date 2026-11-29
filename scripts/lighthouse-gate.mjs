#!/usr/bin/env node
/**
 * Blocking Lighthouse CI quality gate for martinrevert.com.ar.
 * Runs multiple Lighthouse audits per profile (Desktop + Mobile), computes the
 * median scores to eliminate shared-CI CPU noise, writes a GitHub Actions
 * Job Summary table, and exits with code 1 if any threshold regresses.
 */

import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const targetUrl = process.argv[2] || "http://127.0.0.1:8080/";
const outDir = process.argv[3] || "lighthouse-reports";
const RUNS_PER_PROFILE = 3;

fs.mkdirSync(outDir, { recursive: true });

// Ideal blocking thresholds calibrated for GitHub Actions ubuntu-latest runner (median of 3 runs)
const PROFILES = [
  {
    name: "Desktop",
    slug: "desktop",
    extraArgs: ["--preset=desktop"],
    thresholds: {
      performance: 80,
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
      performance: 45,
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

function medianRun(runs) {
  const sorted = [...runs].sort((a, b) => a.perf - b.perf);
  return sorted[Math.floor(sorted.length / 2)];
}

const failures = [];
const summaryRows = [];

for (const profile of PROFILES) {
  const runResults = [];
  console.log(`\n=== Running Lighthouse (${profile.name}, ${RUNS_PER_PROFILE} runs) against ${targetUrl} ===`);

  for (let i = 1; i <= RUNS_PER_PROFILE; i++) {
    const runBase = path.join(outDir, `lighthouse-${profile.slug}-run${i}`);
    const jsonPath = `${runBase}.report.json`;
    const htmlPath = `${runBase}.report.html`;

    execFileSync(
      lhBin,
      [
        targetUrl,
        ...profile.extraArgs,
        `--chrome-flags=${chromeFlags}`,
        "--output=json",
        "--output=html",
        `--output-path=${runBase}`,
        "--quiet",
      ],
      { stdio: "inherit" }
    );

    const report = JSON.parse(fs.readFileSync(jsonPath, "utf8"));
    const perf = Math.round((report.categories?.performance?.score ?? 0) * 100);
    console.log(`  Run ${i}/${RUNS_PER_PROFILE}: Performance=${perf}`);
    runResults.push({ i, perf, report, jsonPath, htmlPath });
  }

  const chosen = medianRun(runResults);
  const report = chosen.report;

  // Promote median run as canonical artifact
  fs.copyFileSync(chosen.jsonPath, path.join(outDir, `lighthouse-${profile.slug}.report.json`));
  fs.copyFileSync(chosen.htmlPath, path.join(outDir, `lighthouse-${profile.slug}.report.html`));

  const scores = {};
  for (const [catId, minScore] of Object.entries(profile.thresholds)) {
    const cat = report.categories?.[catId];
    if (!cat || cat.score === null || cat.score === undefined) {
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
  const perfRunsStr = runResults.map((r) => r.perf).join("/");

  summaryRows.push(
    `| **${profile.name}** (median of ${perfRunsStr}) | ${scores.performance} (min ${profile.thresholds.performance}) | ${scores.accessibility} (min ${profile.thresholds.accessibility}) | ${scores["best-practices"]} (min ${profile.thresholds["best-practices"]}) | ${scores.seo} (min ${profile.thresholds.seo}) | ${scores["agentic-browsing"]} (min ${profile.thresholds["agentic-browsing"]}) | ${fcp} / ${lcp} / ${tbt} / CLS ${clsStr} |`
  );

  console.log(
    `[${profile.name} median] Perf=${scores.performance} (${perfRunsStr}) Acc=${scores.accessibility} BP=${scores["best-practices"]} SEO=${scores.seo} Agentic=${scores["agentic-browsing"]} | FCP=${fcp} LCP=${lcp} TBT=${tbt} CLS=${clsStr}`
  );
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
