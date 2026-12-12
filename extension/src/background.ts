// Ritm service worker: buffers timing events per local hour, aggregates them into hourly
// keyboard metrics (device_type "desktop") and uploads them to POST /metrics.
// Stored state holds timings only. Metrics are logged in dry-run mode; they contain no key values.

import { aggregate, hourlyMetrics, slotKey } from "./shared/aggregate.js";
import { canRecord, loadSettings } from "./shared/settings.js";
import type { Keystroke, Metric, TimingsMessage } from "./shared/types.js";

type Slots = Record<string, Keystroke[]>;
/** Keystroke count of each slot when it was last uploaded; a slot is re-sent when it grows. */
type Sent = Record<string, number>;

const UPLOAD_ALARM = "ritm-upload";
const UPLOAD_EVERY_MIN = 15;
const KEEP_DAYS = 2;
/** Hours never uploaded (dry run, no backend) are dropped after this, so storage stays bounded. */
const MAX_KEEP_DAYS = 7;
const MAX_BATCH = 1000;

// Serialise read-modify-write access to chrome.storage.
let lock: Promise<unknown> = Promise.resolve();
function withLock<T>(fn: () => Promise<T>): Promise<T> {
  const run = lock.then(fn, fn);
  lock = run.catch(() => undefined);
  return run;
}

async function readState(): Promise<{ slots: Slots; sent: Sent }> {
  const { slots = {}, sent = {} } = await chrome.storage.local.get(["slots", "sent"]);
  return { slots: slots as Slots, sent: sent as Sent };
}

function isKeystroke(x: unknown): x is Keystroke {
  const k = x as Keystroke;
  return typeof k === "object" && k !== null && Object.keys(k).length === 3 &&
    Number.isFinite(k.d) && Number.isFinite(k.u) && typeof k.b === "boolean" && k.u >= k.d;
}

async function addEvents(events: unknown[]): Promise<void> {
  const settings = await loadSettings();
  if (!canRecord(settings)) return;
  // Re-build every event from its three fields so nothing else can be stored.
  const clean = events.filter(isKeystroke).map(({ d, u, b }) => ({ d, u, b }));
  if (clean.length === 0) return;
  await withLock(async () => {
    const { slots } = await readState();
    for (const e of clean) (slots[slotKey(e.d)] ??= []).push(e);
    await chrome.storage.local.set({ slots });
  });
}

function prune(slots: Slots, sent: Sent, nowMs: number): void {
  const oldest = slotKey(nowMs - KEEP_DAYS * 24 * 3600 * 1000);
  const hardLimit = slotKey(nowMs - MAX_KEEP_DAYS * 24 * 3600 * 1000);
  for (const key of Object.keys(slots)) {
    if ((key < oldest && sent[key] === slots[key].length) || key < hardLimit) {
      delete slots[key];
      delete sent[key];
    }
  }
}

export async function uploadNow(): Promise<string> {
  const settings = await loadSettings();
  return withLock(async () => {
    const { slots, sent } = await readState();
    const nowMs = Date.now();
    const changed = Object.keys(slots).filter((k) => sent[k] !== slots[k].length).sort();
    const metrics: Metric[] = changed.flatMap((k) => hourlyMetrics(slots[k], settings, k, nowMs));
    let status: string;
    if (metrics.length === 0) {
      status = "Nothing new to upload";
    } else if (settings.dryRun || !settings.apiUrl || !settings.apiKey) {
      console.info("[ritm] dry run, metrics that would be uploaded:", JSON.stringify(metrics));
      // Not marked as sent: switching dry run off later still uploads these hours.
      status = `Dry run: ${metrics.length} metrics printed to the service worker console`;
    } else {
      status = await post(settings.apiUrl, settings.apiKey, metrics);
      if (status.startsWith("Uploaded")) for (const k of changed) sent[k] = slots[k].length;
    }
    prune(slots, sent, nowMs);
    await chrome.storage.local.set({ slots, sent, lastUpload: { at: nowMs, status } });
    return status;
  });
}

async function post(apiUrl: string, apiKey: string, metrics: Metric[]): Promise<string> {
  const url = apiUrl.replace(/\/+$/, "") + "/metrics";
  let accepted = 0;
  for (let i = 0; i < metrics.length; i += MAX_BATCH) {
    let res: Response;
    try {
      res = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-API-Key": apiKey },
        body: JSON.stringify({ metrics: metrics.slice(i, i + MAX_BATCH) }),
      });
    } catch {
      return "Upload failed: backend unreachable (will retry)";
    }
    if (!res.ok) return `Upload failed: HTTP ${res.status}`;
    accepted += ((await res.json()) as { accepted?: number }).accepted ?? 0;
  }
  return `Uploaded ${accepted} metrics`;
}

/** Today's totals for the popup. */
async function todaySummary() {
  const { slots } = await readState();
  const today = slotKey(Date.now()).slice(0, 10);
  const events = Object.entries(slots).filter(([k]) => k.startsWith(today)).flatMap(([, v]) => v);
  const a = aggregate(events);
  const { lastUpload } = await chrome.storage.local.get("lastUpload");
  return { keystrokes: a?.keystrokes ?? 0, flightMedianMs: a?.flightMedianMs ?? null, lastUpload: lastUpload ?? null };
}

chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (message?.type === "ritm-timings" && Array.isArray((message as TimingsMessage).events)) {
    addEvents((message as TimingsMessage).events).catch(() => undefined);
    return false;
  }
  if (message?.type === "ritm-today") {
    todaySummary().then(sendResponse);
    return true;
  }
  if (message?.type === "ritm-upload-now") {
    uploadNow().then(sendResponse);
    return true;
  }
  if (message?.type === "ritm-clear") {
    withLock(() => chrome.storage.local.remove(["slots", "sent", "lastUpload"])).then(() => sendResponse(true));
    return true;
  }
  return false;
});

chrome.runtime.onInstalled.addListener(() => {
  chrome.alarms.create(UPLOAD_ALARM, { periodInMinutes: UPLOAD_EVERY_MIN });
  if (chrome.runtime.openOptionsPage) chrome.runtime.openOptionsPage();
});

chrome.alarms.onAlarm.addListener((alarm) => {
  if (alarm.name === UPLOAD_ALARM) uploadNow().catch(() => undefined);
});
