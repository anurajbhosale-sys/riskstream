// Captures README screenshots from a running stack. Run through scripts/screenshots.sh (uses the
// official Playwright image, nothing installed on the host).
import { chromium } from "playwright";

const base = process.env.BASE_URL ?? "http://dashboard";
const out = process.env.OUT_DIR ?? "/out";
const user = process.env.DASH_USER ?? "analyst";
const password = process.env.DASH_PASSWORD ?? "analyst-demo";

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1440, height: 900 }, deviceScaleFactor: 1 });

await page.goto(`${base}/#/feed`);
await page.screenshot({ path: `${out}/login.png` });
await page.fill('input[autocomplete="current-password"]', password);
await page.fill('input[autocomplete="username"]', user);
await page.click("button.primary");
await page.waitForSelector("table tbody tr td code");
await page.waitForTimeout(1500);
await page.screenshot({ path: `${out}/live-feed.png` });

await page.goto(`${base}/#/cases`);
await page.waitForSelector("tr.clickable");
await page.waitForTimeout(800);
await page.screenshot({ path: `${out}/case-queue.png` });

// Prefer a case whose memo carried a prompt-injection attempt, to show the guardrail UI.
const rows = page.locator("tr.clickable");
const flagged = page.locator("tr.clickable", { has: page.locator(".tag-danger") });
await ((await flagged.count()) > 0 ? flagged.first() : rows.first()).click();
await page.waitForSelector(".ai-panel .summary");
await page.waitForTimeout(800);
await page.screenshot({ path: `${out}/case-detail.png`, fullPage: true });

await page.goto(`${base}/#/shadow`);
await page.waitForSelector("table.matrix");
await page.waitForTimeout(800);
await page.screenshot({ path: `${out}/shadow-mode.png`, fullPage: true });

await browser.close();
console.log("screenshots written to", out);
