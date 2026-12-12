import type { DailyTrendPoint, MetricItem, SignalSource } from './types';

type Direction = 'higher_better' | 'higher_worse' | 'deviation';

const METRIC_DIRECTION: Record<string, Direction> = {
  hold_time_median_ms: 'higher_worse',
  flight_time_median_ms: 'higher_worse',
  flight_time_iqr_ms: 'higher_worse',
  backspace_rate: 'higher_worse',
  keystrokes_count: 'higher_better',
  cadence_spm: 'higher_better',
  step_interval_cv: 'higher_worse',
  walking_minutes: 'higher_better',
  max_distance_home_km: 'higher_better',
  unique_places: 'higher_better',
  time_at_home_ratio: 'higher_worse',
  radius_of_gyration_km: 'higher_better',
  sleep_duration_min: 'deviation',
  sleep_onset_minutes_from_midnight: 'deviation',
  wake_minutes_from_midnight: 'deviation',
  sleep_regularity: 'higher_better',
  steps: 'higher_better',
  active_minutes: 'higher_better',
  m10_activity: 'higher_better',
  relative_amplitude: 'higher_better',
  night_screen_minutes: 'higher_worse',
  daily_sessions: 'higher_better',
};

const BASELINE_DAYS = 14;
const MIN_STD_FRACTION = 0.05;

function round2(n: number): number {
  return Math.round(n * 100) / 100;
}

/**
 * Compute daily per-source z-scores and overall change index from raw metrics
 * following docs/contract.md section 5.2 so live backend histories plot cleanly.
 */
export function buildTrendFromMetrics(metrics: MetricItem[]): {
  trend: DailyTrendPoint[];
  baselineStartDate: string | null;
  baselineEndDate: string | null;
  totalDays: number;
} {
  if (metrics.length === 0) {
    return { trend: [], baselineStartDate: null, baselineEndDate: null, totalDays: 0 };
  }

  // Group daily values by (device_id, source, metric, date) -> mean of values on that date
  const grouped = new Map<string, { source: SignalSource; metric: string; byDate: Map<string, number[]> }>();
  const allDatesSet = new Set<string>();

  for (const m of metrics) {
    allDatesSet.add(m.date);
    const key = `${m.device_id}|${m.source}|${m.metric}`;
    let entry = grouped.get(key);
    if (!entry) {
      entry = { source: m.source, metric: m.metric, byDate: new Map() };
      grouped.set(key, entry);
    }
    const arr = entry.byDate.get(m.date) ?? [];
    arr.push(m.value);
    entry.byDate.set(m.date, arr);
  }

  const allDates = Array.from(allDatesSet).sort();
  const baselineStartDate = allDates[0] ?? null;
  const baselineEndDate = allDates[Math.min(BASELINE_DAYS - 1, allDates.length - 1)] ?? null;

  // For each date & source, accumulate sign-adjusted z-scores
  const dailySourceZ = new Map<string, Map<SignalSource, number[]>>();
  for (const d of allDates) {
    dailySourceZ.set(d, new Map());
  }

  for (const entry of grouped.values()) {
    const dates = Array.from(entry.byDate.keys()).sort();
    const dailyMeans = dates.map((d) => {
      const vals = entry.byDate.get(d)!;
      return { date: d, value: vals.reduce((a, b) => a + b, 0) / vals.length };
    });

    if (dailyMeans.length < BASELINE_DAYS) {
      continue;
    }

    const baselineSlice = dailyMeans.slice(0, BASELINE_DAYS).map((x) => x.value);
    const mu = baselineSlice.reduce((a, b) => a + b, 0) / baselineSlice.length;
    const variance =
      baselineSlice.reduce((acc, v) => acc + (v - mu) ** 2, 0) / Math.max(1, baselineSlice.length - 1);
    const sigma = Math.max(Math.sqrt(variance), MIN_STD_FRACTION * Math.abs(mu), 1e-6);
    const dir = METRIC_DIRECTION[entry.metric] ?? 'higher_better';

    for (let i = 0; i < dailyMeans.length; i++) {
      const { date, value } = dailyMeans[i];
      const rawZ = (value - mu) / sigma;
      let zAdj = rawZ;
      if (dir === 'higher_worse') zAdj = -rawZ;
      else if (dir === 'deviation') zAdj = -Math.abs(rawZ);

      const clamped = Math.max(-4, Math.min(4, zAdj));
      const sourceMap = dailySourceZ.get(date)!;
      const list = sourceMap.get(entry.source) ?? [];
      list.push(clamped);
      sourceMap.set(entry.source, list);
    }
  }

  const trend: DailyTrendPoint[] = allDates.map((d, idx) => {
    const sourceMap = dailySourceZ.get(d)!;
    const point: DailyTrendPoint = {
      date: d,
      isBaseline: idx < BASELINE_DAYS,
      score: null,
    };
    const activeVals: number[] = [];
    const sources: SignalSource[] = ['keyboard', 'gait', 'gps', 'sleep', 'activity', 'screen'];
    for (const s of sources) {
      const arr = sourceMap.get(s);
      if (arr && arr.length > 0) {
        const avg = round2(arr.reduce((a, b) => a + b, 0) / arr.length);
        point[s] = avg;
        activeVals.push(avg);
      }
    }
    if (activeVals.length > 0) {
      point.score = round2(activeVals.reduce((a, b) => a + b, 0) / activeVals.length);
    }
    return point;
  });

  return {
    trend,
    baselineStartDate,
    baselineEndDate,
    totalDays: allDates.length,
  };
}
