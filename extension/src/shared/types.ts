/**
 * One key press as the extension records it: press time, release time (epoch ms) and whether it
 * was a backspace. Nothing else, by design (docs/contract.md section 8, rule 1).
 */
export interface Keystroke {
  d: number;
  u: number;
  b: boolean;
}

/** Message from the content script to the service worker. */
export interface TimingsMessage {
  type: "ritm-timings";
  events: Keystroke[];
}

/** A metric in the wire format of docs/schema/metric.json (keyboard metrics only here). */
export interface Metric {
  user_id: string;
  device_id: string;
  device_type: "desktop";
  source: "keyboard";
  metric: KeyboardMetricName;
  value: number;
  unit: "ms" | "ratio" | "count";
  window: "hour";
  date: string;
  hour: number;
  created_at: string;
}

export type KeyboardMetricName =
  | "hold_time_median_ms"
  | "flight_time_median_ms"
  | "flight_time_iqr_ms"
  | "backspace_rate"
  | "keystrokes_count";

export interface Settings {
  apiUrl: string;
  apiKey: string;
  userId: string;
  deviceId: string;
  /** Print metrics to the service worker console instead of uploading them. */
  dryRun: boolean;
  paused: boolean;
}
