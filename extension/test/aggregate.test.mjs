import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import Ajv2020 from "ajv/dist/2020.js";
import addFormats from "ajv-formats";
import { aggregate, hourlyMetrics, iqr, median, slotKey, localTimestamp } from "../dist/shared/aggregate.js";

const schemaPath = fileURLToPath(new URL("../../docs/schema/metric.json", import.meta.url));
const ajv = new Ajv2020({ allErrors: true, strict: false });
addFormats(ajv);
const validate = ajv.compile(JSON.parse(readFileSync(schemaPath, "utf8")));

/** Synthetic stream: presses held `holds[i]` ms, separated by `flights[i]` ms. */
function stream(start, holds, flights, backspaceAt = new Set()) {
  let t = start;
  return holds.map((hold, i) => {
    const e = { d: t, u: t + hold, b: backspaceAt.has(i) };
    if (i < flights.length) t = e.u + flights[i];
    return e;
  });
}

test("median and IQR interpolate like numpy", () => {
  assert.equal(median([4, 1, 3, 2]), 2.5);
  assert.equal(median([5, 1, 3]), 3);
  assert.equal(iqr([1, 2, 3, 4, 5, 6, 7, 8]), 3.5);
  assert.equal(iqr([7]), 0);
});

test("same numbers as the Android aggregator for a known stream", () => {
  const a = aggregate(stream(1000, [80, 100, 120, 90, 110], [150, 200, 250, 300], new Set([3])));
  assert.deepEqual(a, { keystrokes: 5, holdMedianMs: 100, flightMedianMs: 225, flightIqrMs: 75, backspaceRate: 0.2 });
});

test("pauses are skipped, overlaps are zero, single key has no flight", () => {
  assert.equal(aggregate(stream(0, [100, 100, 100], [200, 60000])).flightMedianMs, 200);
  assert.equal(aggregate([{ d: 0, u: 150, b: false }, { d: 100, u: 200, b: false }]).flightMedianMs, 0);
  const single = aggregate([{ d: 0, u: 90, b: true }]);
  assert.equal(single.flightMedianMs, null);
  assert.equal(single.backspaceRate, 1);
  assert.equal(aggregate([]), null);
});

test("hourly metrics are schema-valid desktop keyboard metrics", () => {
  const events = stream(Date.UTC(2026, 11, 10, 9, 0), [90, 95, 100, 105], [150, 160, 170]);
  const metrics = hourlyMetrics(events, { userId: "test-user-1", deviceId: "chrome-test" }, "2026-12-10T09", Date.now());
  assert.equal(metrics.length, 5);
  for (const m of metrics) {
    assert.ok(validate(m), JSON.stringify(validate.errors));
    assert.equal(m.device_type, "desktop");
    assert.equal(m.window, "hour");
    assert.equal(m.hour, 9);
  }
  assert.equal(metrics.find((m) => m.metric === "keystrokes_count").value, 4);
});

test("slot keys and timestamps use local time", () => {
  const t = new Date(2026, 11, 10, 9, 59, 30).getTime();
  assert.equal(slotKey(t), "2026-12-10T09");
  assert.match(localTimestamp(t), /^2026-12-10T09:59:30[+-]\d{2}:\d{2}$/);
});
