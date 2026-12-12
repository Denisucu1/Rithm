import type { Keystroke, Metric } from "./types.js";

/** Gaps longer than this are pauses between typing bursts, not flights. Same as the phone. */
export const MAX_FLIGHT_MS = 3000;
/** Upper bound of hold_time_median_ms in docs/schema/metric.json. */
export const MAX_HOLD_MS = 5000;

export interface TypingAggregate {
  keystrokes: number;
  holdMedianMs: number;
  flightMedianMs: number | null;
  flightIqrMs: number | null;
  backspaceRate: number;
}

/** Quantile with linear interpolation (R type 7, NumPy default). `sorted` must be ascending. */
export function quantile(sorted: number[], q: number): number {
  if (sorted.length === 0) throw new Error("no values");
  const pos = (sorted.length - 1) * q;
  const lo = Math.floor(pos);
  const hi = Math.ceil(pos);
  return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo);
}

export function median(values: number[]): number {
  return quantile([...values].sort((a, b) => a - b), 0.5);
}

export function iqr(values: number[]): number {
  const sorted = [...values].sort((a, b) => a - b);
  return quantile(sorted, 0.75) - quantile(sorted, 0.25);
}

/** Same definitions as android/keyboard KeystrokeAggregator. */
export function aggregate(events: Keystroke[]): TypingAggregate | null {
  if (events.length === 0) return null;
  const ordered = [...events].sort((a, b) => a.d - b.d);
  const holds = ordered.map((e) => Math.min(Math.max(e.u - e.d, 0), MAX_HOLD_MS));
  const flights: number[] = [];
  for (let i = 1; i < ordered.length; i++) {
    const gap = ordered[i].d - ordered[i - 1].u;
    if (gap <= MAX_FLIGHT_MS) flights.push(Math.max(gap, 0));
  }
  return {
    keystrokes: ordered.length,
    holdMedianMs: round1(median(holds)),
    flightMedianMs: flights.length ? round1(median(flights)) : null,
    flightIqrMs: flights.length ? round1(iqr(flights)) : null,
    backspaceRate: round4(ordered.filter((e) => e.b).length / ordered.length),
  };
}

function round1(v: number): number {
  return Math.round(v * 10) / 10;
}

function round4(v: number): number {
  return Math.round(v * 10000) / 10000;
}

/** Device-local hour slot key, e.g. "2026-12-10T09". */
export function slotKey(epochMs: number): string {
  const t = new Date(epochMs);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${t.getFullYear()}-${pad(t.getMonth() + 1)}-${pad(t.getDate())}T${pad(t.getHours())}`;
}

export function parseSlotKey(key: string): { date: string; hour: number } {
  const [date, hour] = key.split("T");
  return { date, hour: Number(hour) };
}

/** RFC 3339 timestamp with the local offset, e.g. 2026-12-10T10:00:04+02:00. */
export function localTimestamp(epochMs: number): string {
  const t = new Date(epochMs);
  const pad = (n: number) => String(Math.floor(Math.abs(n))).padStart(2, "0");
  const offsetMin = -t.getTimezoneOffset();
  const sign = offsetMin >= 0 ? "+" : "-";
  return (
    `${t.getFullYear()}-${pad(t.getMonth() + 1)}-${pad(t.getDate())}` +
    `T${pad(t.getHours())}:${pad(t.getMinutes())}:${pad(t.getSeconds())}` +
    `${sign}${pad(offsetMin / 60)}:${pad(offsetMin % 60)}`
  );
}

/** Hourly keyboard metrics for one slot, with device_type "desktop". */
export function hourlyMetrics(
  events: Keystroke[],
  identity: { userId: string; deviceId: string },
  slot: string,
  createdAtMs: number,
): Metric[] {
  const a = aggregate(events);
  if (!a) return [];
  const { date, hour } = parseSlotKey(slot);
  const base = {
    user_id: identity.userId,
    device_id: identity.deviceId,
    device_type: "desktop" as const,
    source: "keyboard" as const,
    window: "hour" as const,
    date,
    hour,
    created_at: localTimestamp(createdAtMs),
  };
  const out: Metric[] = [{ ...base, metric: "hold_time_median_ms", value: a.holdMedianMs, unit: "ms" }];
  if (a.flightMedianMs !== null) out.push({ ...base, metric: "flight_time_median_ms", value: a.flightMedianMs, unit: "ms" });
  if (a.flightIqrMs !== null) out.push({ ...base, metric: "flight_time_iqr_ms", value: a.flightIqrMs, unit: "ms" });
  out.push({ ...base, metric: "backspace_rate", value: a.backspaceRate, unit: "ratio" });
  out.push({ ...base, metric: "keystrokes_count", value: a.keystrokes, unit: "count" });
  return out;
}
