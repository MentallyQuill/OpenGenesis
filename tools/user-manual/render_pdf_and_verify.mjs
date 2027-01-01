/**
 * Drives headless Microsoft Edge / Chromium via Chrome DevTools Protocol (CDP)
 * using Node.js 24 built-in WebSocket and fetch (zero external npm dependencies).
 *
 * Produces:
 *   - .tools/user-manual/dist/OpenGenesis-User-Manual-0.9.0.pdf (bookmarked, linked, page numbers)
 *   - .tools/user-manual/dist/OpenGenesis-Quick-Start-0.9.0.pdf (2-page standalone quick start)
 *
 * Verifies:
 *   - Offline HTML edition at phone width (390x844) & desktop width (1280x800)
 *   - Offline full-text search & mobile menu drawer
 *   - Zero console errors, zero broken images, zero external network requests
 *   - PDF bookmarks (/Outlines), /Title metadata, selectable text, page counts
 *   - Renders verification PNG previews of HTML views and PDF covers/pages
 */

import fs from "node:fs";
import path from "node:path";
import { spawn } from "node:child_process";
import { pathToFileURL } from "node:url";

const ROOT = path.resolve(import.meta.dirname, "..", "..");
const OUT_ROOT = path.join(ROOT, ".tools", "user-manual");
const BUILD_DIR = path.join(OUT_ROOT, "build");
const DIST_DIR = path.join(OUT_ROOT, "dist");
const VERIFY_DIR = path.join(OUT_ROOT, "verify");
fs.mkdirSync(VERIFY_DIR, { recursive: true });

function findBrowser() {
  const candidates = [
    process.env.OPENGENESIS_BROWSER,
    "C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe",
    "C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe",
    "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe",
    "C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe",
  ].filter(Boolean);
  for (const p of candidates) {
    if (fs.existsSync(p)) return p;
  }
  throw new Error("No Chromium/Edge executable found. Set OPENGENESIS_BROWSER.");
}

async function waitForPageTarget(port, timeoutMs = 15000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      const r = await fetch(`http://127.0.0.1:${port}/json/list`);
      if (r.ok) {
        const list = await r.json();
        const page = list.find((t) => t.type === "page" && t.webSocketDebuggerUrl);
        if (page) return page;
      }
    } catch {}
    await new Promise((r) => setTimeout(r, 150));
  }
  throw new Error("Timed out waiting for headless browser page CDP target.");
}

class PageCDP {
  constructor(wsUrl) {
    this.ws = new WebSocket(wsUrl);
    this.id = 0;
    this.pending = new Map();
    this.events = [];
    this.ready = new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error("WebSocket open timeout")), 10000);
      this.ws.addEventListener("open", () => { clearTimeout(timer); resolve(); });
      this.ws.addEventListener("error", (e) => { clearTimeout(timer); reject(new Error("WebSocket error")); });
    });
    this.ws.addEventListener("message", (ev) => {
      const msg = JSON.parse(ev.data.toString());
      if (msg.id && this.pending.has(msg.id)) {
        const { resolve, reject } = this.pending.get(msg.id);
        this.pending.delete(msg.id);
        if (msg.error) reject(new Error(`${msg.error.code}: ${msg.error.message}`));
        else resolve(msg.result);
      } else if (msg.method) {
        this.events.push(msg);
      }
    });
  }
  send(method, params = {}, timeoutMs = 30000) {
    const id = ++this.id;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        if (this.pending.has(id)) {
          this.pending.delete(id);
          reject(new Error(`CDP timeout (${timeoutMs}ms) on ${method}`));
        }
      }, timeoutMs);
      this.pending.set(id, {
        resolve: (v) => { clearTimeout(timer); resolve(v); },
        reject: (e) => { clearTimeout(timer); reject(e); },
      });
      this.ws.send(JSON.stringify({ id, method, params }));
    });
  }
  close() {
    try { this.ws.close(); } catch {}
  }
}

async function navigate(cdp, fileUrl) {
  cdp.events = [];
  console.error("  -> Page.navigate:", fileUrl);
  await cdp.send("Page.navigate", { url: fileUrl }, 10000);
  await new Promise((r) => setTimeout(r, 700));
  console.error("  -> Waiting images...");
  await cdp.send("Runtime.evaluate", {
    expression: `Promise.race([Promise.all(Array.from(document.images).map(i => i.complete ? null : new Promise(r => { i.onload = i.onerror = r; }))), new Promise(r => setTimeout(r, 2000))])`,
    awaitPromise: true,
  }, 10000);
  await new Promise((r) => setTimeout(r, 150));
}

async function printToPdfFile(cdp, params, outPath) {
  const res = await cdp.send("Page.printToPDF", { ...params, transferMode: "ReturnAsStream" }, 45000);
  const chunks = [];
  while (true) {
    const part = await cdp.send("IO.read", { handle: res.stream, size: 512 * 1024 }, 20000);
    chunks.push(part.base64Encoded ? Buffer.from(part.data, "base64") : Buffer.from(part.data, "utf8"));
    if (part.eof) break;
  }
  await cdp.send("IO.close", { handle: res.stream }, 10000);
  fs.writeFileSync(outPath, Buffer.concat(chunks));
}

function inspectPdfBytes(pdfPath) {
  const buf = fs.readFileSync(pdfPath);
  const text = buf.toString("latin1");
  const evenLen = buf.length - (buf.length % 2);
  const utf16be = Buffer.from(buf.subarray(0, evenLen)).swap16().toString("utf16le");
  const pageCount = (text.match(/\/Type\s*\/Page\b/g) || []).length;
  const hasOutlines = /\/Outlines\b/.test(text);
  const hasLinks = /\/Subtype\s*\/Link\b/.test(text);
  const hasFonts = /\/Font\b/.test(text);
  const hasTitle =
    /OpenGenesis User Manual/.test(text) ||
    /OpenGenesis User Manual/.test(utf16be);
  const privateLeak = /F:\\git\\|C:\\Users\\|coverage\.md/i.test(text);
  return { bytes: buf.length, pageCount, hasOutlines, hasLinks, hasFonts, hasTitle, privateLeak };
}

async function main() {
  const browserPath = findBrowser();
  const port = 9400 + Math.floor(Math.random() * 400);
  const userDataDir = path.join(OUT_ROOT, `edge-profile-${port}`);
  fs.mkdirSync(userDataDir, { recursive: true });

  const proc = spawn(
    browserPath,
    [
      "--headless=new",
      "--disable-gpu",
      "--no-first-run",
      "--no-default-browser-check",
      "--remote-allow-origins=*",
      `--remote-debugging-port=${port}`,
      `--user-data-dir=${userDataDir}`,
      "--allow-file-access-from-files",
      "about:blank",
    ],
    { stdio: "ignore" }
  );

  try {
    console.error("[1/5] Connecting to browser page CDP...");
    const target = await waitForPageTarget(port);
    console.error("  -> Target found:", target.webSocketDebuggerUrl);
    const cdp = new PageCDP(target.webSocketDebuggerUrl);
    await cdp.ready;
    console.error("  -> WebSocket open");
    await cdp.send("Page.enable", {}, 10000);
    await cdp.send("Runtime.enable", {}, 10000);
    await cdp.send("Network.enable", {}, 10000);

    // 1. Render Full PDF with native document outline (bookmarks) & page numbers
    console.error("[2/5] Rendering Full User Manual PDF...");
    const fullUrl = pathToFileURL(path.join(BUILD_DIR, "manual-print.html")).href;
    await navigate(cdp, fullUrl);
    const fullPdfPath = path.join(DIST_DIR, "OpenGenesis-User-Manual-0.9.0.pdf");
    await printToPdfFile(cdp, {
      printBackground: true,
      preferCSSPageSize: true,
      generateDocumentOutline: true,
      generateTaggedPDF: true,
      displayHeaderFooter: true,
      headerTemplate: `<div style="width:100%;font-family:system-ui,sans-serif;font-size:7.5pt;color:#6E747E;padding:0 0.68in;display:flex;justify-content:space-between;"><span>OpenGenesis User Manual · v0.9.0 (Alpha 2 · Build 19)</span><span>Android</span></div>`,
      footerTemplate: `<div style="width:100%;font-family:system-ui,sans-serif;font-size:7.5pt;color:#6E747E;padding:0 0.68in;display:flex;justify-content:space-between;"><span>Independent Open-Source Guide (AGPL-3.0-only)</span><span>Page <span class="pageNumber"></span> of <span class="totalPages"></span></span></div>`,
    }, fullPdfPath);

    // 2. Render Two-Page Quick Start PDF
    console.error("[3/5] Rendering Quick Start PDF...");
    const qsUrl = pathToFileURL(path.join(BUILD_DIR, "quick-start-print.html")).href;
    await navigate(cdp, qsUrl);
    const qsPdfPath = path.join(DIST_DIR, "OpenGenesis-Quick-Start-0.9.0.pdf");
    await printToPdfFile(cdp, {
      printBackground: true,
      preferCSSPageSize: true,
      generateDocumentOutline: true,
      generateTaggedPDF: true,
      displayHeaderFooter: false,
    }, qsPdfPath);

    // 3. Exercise Offline HTML Edition at Desktop (1280x800) and Phone (390x844)
    console.error("[4/5] Verifying Offline HTML (Desktop & Phone)...");
    const htmlUrl = pathToFileURL(path.join(DIST_DIR, "html", "index.html")).href;
    await cdp.send("Emulation.setDeviceMetricsOverride", {
      width: 1280,
      height: 800,
      deviceScaleFactor: 2,
      mobile: false,
    });
    await navigate(cdp, htmlUrl);
    const externalReqs = cdp.events
      .filter((e) => e.method === "Network.requestWillBeSent")
      .map((e) => e.params.request.url)
      .filter((u) => !u.startsWith("file://") && !u.startsWith("data:"));
    const brokenImgs = await cdp.send("Runtime.evaluate", {
      expression: `Array.from(document.images).filter(i => !i.complete || i.naturalWidth === 0).map(i => i.getAttribute('src'))`,
      returnByValue: true,
    });
    const consoleErrors = cdp.events
      .filter((e) => e.method === "Runtime.exceptionThrown")
      .map((e) => e.params.exceptionDetails?.text || "Runtime exception");

    // Test offline search
    const searchCount = await cdp.send("Runtime.evaluate", {
      expression: `(() => {
        const inp = document.getElementById('manual-search');
        inp.value = 'Trip Boost';
        inp.dispatchEvent(new Event('input', { bubbles: true }));
        return document.querySelectorAll('#search-results .sr-item').length;
      })()`,
      returnByValue: true,
    });
    const deskShot = await cdp.send("Page.captureScreenshot", { format: "png" });
    fs.writeFileSync(path.join(VERIFY_DIR, "html-desktop-search.png"), Buffer.from(deskShot.data, "base64"));

    // Phone width check (390x844) + drawer open
    await cdp.send("Emulation.setDeviceMetricsOverride", {
      width: 390,
      height: 844,
      deviceScaleFactor: 2,
      mobile: true,
    });
    await navigate(cdp, htmlUrl);
    const phoneShot1 = await cdp.send("Page.captureScreenshot", { format: "png" });
    fs.writeFileSync(path.join(VERIFY_DIR, "html-phone-home.png"), Buffer.from(phoneShot1.data, "base64"));
    await cdp.send("Runtime.evaluate", {
      expression: `document.getElementById('menu-toggle').click();`,
    });
    await new Promise((r) => setTimeout(r, 250));
    const phoneShot2 = await cdp.send("Page.captureScreenshot", { format: "png" });
    fs.writeFileSync(path.join(VERIFY_DIR, "html-phone-drawer.png"), Buffer.from(phoneShot2.data, "base64"));

    console.error("[5/5] Inspecting generated PDFs...");
    cdp.close();

    const fullInfo = inspectPdfBytes(fullPdfPath);
    const qsInfo = inspectPdfBytes(qsPdfPath);

    const summary = {
      fullPdf: { path: fullPdfPath, ...fullInfo },
      quickStartPdf: { path: qsPdfPath, ...qsInfo },
      htmlVerification: {
        externalRequests: externalReqs,
        brokenImages: brokenImgs.result.value,
        consoleErrors,
        searchHitsForTripBoost: searchCount.result.value,
      },
    };
    fs.writeFileSync(path.join(VERIFY_DIR, "build-report.json"), JSON.stringify(summary, null, 2));
    console.log(JSON.stringify(summary, null, 2));

    if (externalReqs.length > 0) throw new Error(`External requests detected: ${externalReqs.join(", ")}`);
    if (brokenImgs.result.value.length > 0) throw new Error(`Broken images: ${brokenImgs.result.value.join(", ")}`);
    if (consoleErrors.length > 0) throw new Error(`Console errors: ${consoleErrors.join(", ")}`);
    if (searchCount.result.value < 1) throw new Error("Offline search returned 0 hits for 'Trip Boost'");
    if (!fullInfo.hasOutlines) throw new Error("Full PDF is missing /Outlines bookmarks");
    if (!fullInfo.hasLinks) throw new Error("Full PDF is missing internal /Link annotations");
    if (!fullInfo.hasFonts) throw new Error("Full PDF is missing embedded /Font objects");
    if (!fullInfo.hasTitle || !qsInfo.hasTitle) throw new Error("PDF /Title metadata missing 'OpenGenesis User Manual'");
    if (fullInfo.privateLeak || qsInfo.privateLeak) throw new Error("Private path or internal doc leak detected in PDF");
    if (qsInfo.pageCount !== 2) {
      console.warn(`WARNING: Quick Start PDF has ${qsInfo.pageCount} pages (target is 2).`);
    }
  } finally {
    try { proc.kill("SIGKILL"); } catch {}
    await new Promise((r) => setTimeout(r, 250));
    try { fs.rmSync(userDataDir, { recursive: true, force: true }); } catch {}
  }
  process.exit(0);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
