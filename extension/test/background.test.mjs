// Runs dist/background.js against a fake chrome API and a fake fetch.
import { test } from "node:test";
import assert from "node:assert/strict";

let n = 0;

async function loadWorker({ settings, fetchImpl }) {
  const store = { settings: { apiUrl: "", apiKey: "", userId: "test-user-1", deviceId: "chrome-test", dryRun: true, paused: false, ...settings } };
  const listeners = {};
  const requests = [];
  const logs = [];
  globalThis.chrome = {
    storage: { local: {
      get: async (keys) => {
        const list = typeof keys === "string" ? [keys] : keys;
        return Object.fromEntries(list.filter((k) => k in store).map((k) => [k, structuredClone(store[k])]));
      },
      set: async (obj) => { Object.assign(store, structuredClone(obj)); },
      remove: async (keys) => { for (const k of [].concat(keys)) delete store[k]; },
    } },
    runtime: {
      onMessage: { addListener: (fn) => { listeners.message = fn; } },
      onInstalled: { addListener: () => {} },
    },
    alarms: { create: () => {}, onAlarm: { addListener: () => {} } },
  };
  globalThis.fetch = async (url, init) => {
    requests.push({ url, init, body: JSON.parse(init.body) });
    return fetchImpl ? fetchImpl(url, init) : new Response(JSON.stringify({ accepted: JSON.parse(init.body).metrics.length }), { status: 200 });
  };
  const origInfo = console.info;
  console.info = (...a) => logs.push(a.join(" "));
  const mod = await import(`../dist/background.js?i=${n++}`);
  console.info = origInfo;

  const send = (message) => new Promise((resolve) => {
    const async = listeners.message(message, {}, resolve);
    if (!async) setTimeout(resolve, 20);
  });
  return { mod, store, send, requests, logs };
}

// A moment 5 minutes into the previous local hour, so "+1 minute" stays in the same hour.
const hourAgo = (() => { const t = new Date(Date.now() - 3600_000); t.setMinutes(5, 0, 0); return t.getTime(); })();
const typing = (start, n, backspaceEvery = 0) =>
  Array.from({ length: n }, (_, i) => ({ d: start + i * 250, u: start + i * 250 + 100, b: backspaceEvery > 0 && i % backspaceEvery === 0 }));

test("dry run prints metrics and does not mark hours as sent", async () => {
  const w = await loadWorker({ settings: { dryRun: true } });
  await w.send({ type: "ritm-timings", events: typing(hourAgo, 10) });
  const status = await w.mod.uploadNow();
  assert.match(status, /Dry run: 5 metrics/);
  assert.equal(w.requests.length, 0);
  // Switching dry run off later must still upload what was typed before.
  w.store.settings = { ...w.store.settings, dryRun: false, apiUrl: "http://backend.test", apiKey: "rk_test" };
  assert.match(await w.mod.uploadNow(), /Uploaded 5 metrics/);
  assert.equal(w.requests.length, 1);
});

test("uploads send the API key, only changed hours, and validate the body shape", async () => {
  const w = await loadWorker({ settings: { dryRun: false, apiUrl: "http://backend.test/", apiKey: "rk_test" } });
  await w.send({ type: "ritm-timings", events: typing(hourAgo, 20, 5) });
  assert.match(await w.mod.uploadNow(), /Uploaded 5 metrics/);
  const r = w.requests[0];
  assert.equal(r.url, "http://backend.test/metrics");
  assert.equal(r.init.headers["X-API-Key"], "rk_test");
  assert.ok(r.body.metrics.every((m) => m.device_type === "desktop" && m.user_id === "test-user-1"));

  assert.match(await w.mod.uploadNow(), /Nothing new/);
  assert.equal(w.requests.length, 1);
  await w.send({ type: "ritm-timings", events: typing(hourAgo + 60_000, 3) });
  await w.mod.uploadNow();
  assert.equal(w.requests.length, 2);
  assert.equal(w.requests[1].body.metrics.find((m) => m.metric === "keystrokes_count").value, 23);
});

test("failed uploads are retried later", async () => {
  let fail = true;
  const w = await loadWorker({
    settings: { dryRun: false, apiUrl: "http://backend.test", apiKey: "rk_test" },
    fetchImpl: () => fail ? new Response("{}", { status: 500 }) : new Response('{"accepted":5}', { status: 200 }),
  });
  await w.send({ type: "ritm-timings", events: typing(hourAgo, 10) });
  assert.match(await w.mod.uploadNow(), /HTTP 500/);
  fail = false;
  assert.match(await w.mod.uploadNow(), /Uploaded 5/);
});

test("malformed or extra-field events are dropped, nothing is stored when paused or without a user id", async () => {
  const w = await loadWorker({ settings: {} });
  await w.send({ type: "ritm-timings", events: [
    { d: 1, u: 2, b: false, key: "a" }, { d: 5, u: 1, b: false }, { d: "x", u: 2, b: true }, "abc", null,
  ] });
  assert.deepEqual(w.store.slots ?? {}, {});

  const paused = await loadWorker({ settings: { paused: true } });
  await paused.send({ type: "ritm-timings", events: typing(hourAgo, 5) });
  assert.equal(paused.store.slots, undefined);

  const noUser = await loadWorker({ settings: { userId: "" } });
  await noUser.send({ type: "ritm-timings", events: typing(hourAgo, 5) });
  assert.equal(noUser.store.slots, undefined);
});

test("today's summary counts today's keystrokes", async () => {
  const w = await loadWorker({ settings: {} });
  await w.send({ type: "ritm-timings", events: typing(Date.now() - 5_000, 4) });
  const today = await w.send({ type: "ritm-today" });
  assert.equal(today.keystrokes, 4);
  assert.equal(today.flightMedianMs, 150);
});

test("old hours are pruned: uploaded ones after 2 days, never-uploaded ones after 7", async () => {
  const day = 24 * 3600_000;
  const w = await loadWorker({ settings: { dryRun: false, apiUrl: "http://backend.test", apiKey: "rk_test" } });
  await w.send({ type: "ritm-timings", events: typing(Date.now() - 3 * day, 3) });
  await w.mod.uploadNow();
  assert.equal(Object.keys(w.store.slots).length, 0);

  const dry = await loadWorker({ settings: { dryRun: true } });
  await dry.send({ type: "ritm-timings", events: [...typing(Date.now() - 3 * day, 3), ...typing(Date.now() - 8 * day, 3)] });
  await dry.mod.uploadNow();
  assert.equal(Object.keys(dry.store.slots).length, 1);
});
