import type { AlertItem, DailyTrendPoint, DashboardData, IndexResponse, UserPreset } from './types';

export const USER_PRESETS: UserPreset[] = [
  {
    userId: 'demo-user-001',
    apiKey: 'rk_demo_001',
    label: 'demo-user-001 (Sustained decline)',
    description: '60-day history with 23 consecutive days below usual typing & mobility range',
  },
  {
    userId: 'sim-user-002',
    apiKey: 'rk_sim_002',
    label: 'sim-user-002 (Stable baseline)',
    description: '45-day history staying within personal usual range',
  },
  {
    userId: 'demo-user-baseline',
    apiKey: 'rk_demo_001',
    label: 'demo-user-baseline (Building baseline)',
    description: '9 of 14 baseline days collected — not yet scored',
  },
];

function addDays(isoStart: string, offset: number): string {
  const d = new Date(`${isoStart}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() + offset);
  return d.toISOString().slice(0, 10);
}

/** Deterministic pseudo-noise so fixture charts look realistic and never jump on re-render. */
function wave(day: number, seed: number, amp = 0.22): number {
  return Math.round((Math.sin(day * 0.7 + seed) * amp + Math.cos(day * 1.3 + seed * 2) * (amp * 0.5)) * 100) / 100;
}

function buildDeclineFixture(): DashboardData {
  // 60 days ending on 2026-12-10, anchored to docs/examples/index_sample.json
  const startDate = '2026-10-12';
  const trend: DailyTrendPoint[] = [];

  for (let i = 0; i < 60; i++) {
    const date = addDays(startDate, i);
    const isBaseline = i < 14;

    if (i === 59) {
      // Exact values from docs/examples/index_sample.json
      trend.push({
        date,
        isBaseline: false,
        score: -0.83,
        keyboard: -1.84,
        gps: -1.67,
        gait: -0.42,
        sleep: -0.31,
        activity: -0.88,
        screen: 0.12,
      });
      continue;
    }

    // Days 0-13: baseline around 0; Days 14-35: gradual drift; Days 36-59 (24 days): keyboard & gps <= -1.5
    const progress = i < 14 ? 0 : i < 36 ? (i - 14) / 22 : 1;
    const sustainedProgress = i >= 36 ? (i - 36) / 23 : 0;

    const keyboard = isBaseline
      ? wave(i, 1, 0.28)
      : Math.round((-0.2 - progress * 1.35 - sustainedProgress * 0.35 + wave(i, 1, 0.12)) * 100) / 100;
    const gps = isBaseline
      ? wave(i, 2, 0.25)
      : Math.round((-0.15 - progress * 1.4 - sustainedProgress * 0.15 + wave(i, 2, 0.1)) * 100) / 100;
    const gait = isBaseline
      ? wave(i, 3, 0.22)
      : Math.round((-0.1 - progress * 0.35 + wave(i, 3, 0.18)) * 100) / 100;
    const sleep = isBaseline
      ? wave(i, 4, 0.3)
      : Math.round((-0.15 - progress * 0.2 + wave(i, 4, 0.22)) * 100) / 100;
    const activity = isBaseline
      ? wave(i, 5, 0.26)
      : Math.round((-0.1 - progress * 0.72 + wave(i, 5, 0.18)) * 100) / 100;
    const screen = isBaseline
      ? wave(i, 6, 0.24)
      : Math.round((0.05 + wave(i, 6, 0.2)) * 100) / 100;

    const vals = [keyboard, gps, gait, sleep, activity, screen];
    const score = Math.round((vals.reduce((a, b) => a + b, 0) / vals.length) * 100) / 100;

    trend.push({ date, isBaseline, score, keyboard, gps, gait, sleep, activity, screen });
  }

  const index: IndexResponse = {
    user_id: 'demo-user-001',
    as_of_date: '2026-12-10',
    computed_at: '2026-12-11T03:15:02Z',
    score: -0.83,
    signals: {
      keyboard: -1.84,
      gps: -1.67,
      gait: -0.42,
      sleep: -0.31,
      activity: -0.88,
      screen: 0.12,
    },
    alert: true,
    reason:
      "Typing rhythm and mobility have both stayed well below this person's usual range for 23 consecutive days. We recommend a consultation with a doctor.",
    baseline_ready: true,
  };

  const alerts: AlertItem[] = [
    {
      alert_id: 'alr_01HZX3K9',
      user_id: 'demo-user-001',
      created_at: '2026-12-11T03:15:02Z',
      as_of_date: '2026-12-10',
      score: -0.83,
      signals: { keyboard: -1.84, gps: -1.67 },
      reason:
        "Typing rhythm and mobility have both stayed well below this person's usual range for 23 consecutive days. We recommend a consultation with a doctor.",
    },
  ];

  return {
    index,
    alerts,
    trend,
    baselineStartDate: trend[0].date,
    baselineEndDate: trend[13].date,
    totalDays: trend.length,
    sourceMode: 'demo',
  };
}

function buildStableFixture(): DashboardData {
  const startDate = '2026-10-27';
  const trend: DailyTrendPoint[] = [];

  for (let i = 0; i < 45; i++) {
    const date = addDays(startDate, i);
    const isBaseline = i < 14;
    const keyboard = wave(i, 11, 0.35);
    const gps = wave(i, 12, 0.32);
    const gait = wave(i, 13, 0.28);
    const sleep = wave(i, 14, 0.42);
    const activity = wave(i, 15, 0.36);
    const screen = wave(i, 16, 0.25);
    const vals = [keyboard, gps, gait, sleep, activity, screen];
    const score = Math.round((vals.reduce((a, b) => a + b, 0) / vals.length) * 100) / 100;
    trend.push({ date, isBaseline, score, keyboard, gps, gait, sleep, activity, screen });
  }

  const latest = trend[trend.length - 1];
  return {
    index: {
      user_id: 'sim-user-002',
      as_of_date: latest.date,
      computed_at: '2026-12-11T03:15:02Z',
      score: latest.score ?? 0.0,
      signals: {
        keyboard: latest.keyboard ?? 0,
        gps: latest.gps ?? 0,
        gait: latest.gait ?? 0,
        sleep: latest.sleep ?? 0,
        activity: latest.activity ?? 0,
        screen: latest.screen ?? 0,
      },
      alert: false,
      reason: 'No sustained change across signals.',
      baseline_ready: true,
    },
    alerts: [],
    trend,
    baselineStartDate: trend[0].date,
    baselineEndDate: trend[13].date,
    totalDays: trend.length,
    sourceMode: 'demo',
  };
}

function buildBaselineInProgressFixture(): DashboardData {
  const startDate = '2026-12-02';
  const trend: DailyTrendPoint[] = [];
  for (let i = 0; i < 9; i++) {
    trend.push({
      date: addDays(startDate, i),
      isBaseline: true,
      score: 0.0,
      keyboard: 0.0,
      gps: 0.0,
      sleep: 0.0,
      activity: 0.0,
    });
  }
  return {
    index: {
      user_id: 'demo-user-baseline',
      as_of_date: '2026-12-10',
      computed_at: '2026-12-11T03:15:02Z',
      score: 0.0,
      signals: {},
      alert: false,
      reason: 'Building a personal baseline: 9 of 14 days collected.',
      baseline_ready: false,
    },
    alerts: [],
    trend,
    baselineStartDate: trend[0].date,
    baselineEndDate: trend[trend.length - 1].date,
    totalDays: 9,
    sourceMode: 'demo',
  };
}

export function getFixtureData(userId: string): DashboardData {
  if (userId === 'sim-user-002') return buildStableFixture();
  if (userId === 'demo-user-baseline') return buildBaselineInProgressFixture();
  return buildDeclineFixture();
}
