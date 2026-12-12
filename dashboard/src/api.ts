import { getFixtureData } from './fixtures';
import { buildTrendFromMetrics } from './series';
import type { AlertItem, DashboardData, IndexResponse, MetricItem } from './types';

export const DEFAULT_API_URL = import.meta.env.VITE_API_URL || 'http://localhost:8000';

async function fetchJson<T>(url: string, apiKey: string): Promise<T> {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 4000);
  try {
    const res = await fetch(url, {
      headers: {
        'X-API-Key': apiKey,
        Accept: 'application/json',
      },
      signal: controller.signal,
    });
    if (!res.ok) {
      let msg = `HTTP ${res.status}`;
      try {
        const body = await res.json();
        if (body?.error?.message) msg = body.error.message;
      } catch {
        // ignore non-JSON error body
      }
      throw new Error(msg);
    }
    return (await res.json()) as T;
  } finally {
    clearTimeout(timeout);
  }
}

export async function loadDashboardData(options: {
  apiUrl: string;
  userId: string;
  apiKey: string;
  forceDemo: boolean;
}): Promise<DashboardData> {
  const { apiUrl, userId, apiKey, forceDemo } = options;

  if (forceDemo) {
    return getFixtureData(userId);
  }

  const base = apiUrl.replace(/\/+$/, '');
  try {
    const index = await fetchJson<IndexResponse>(
      `${base}/users/${encodeURIComponent(userId)}/index`,
      apiKey,
    );

    const toDate = index.as_of_date ?? new Date().toISOString().slice(0, 10);
    const fromDt = new Date(`${toDate}T00:00:00Z`);
    fromDt.setUTCDate(fromDt.getUTCDate() - 120);
    const fromDate = fromDt.toISOString().slice(0, 10);

    const [metricsPayload, alertsPayload] = await Promise.all([
      fetchJson<{ metrics: MetricItem[] }>(
        `${base}/users/${encodeURIComponent(userId)}/metrics?from=${fromDate}&to=${toDate}`,
        apiKey,
      ),
      fetchJson<{ alerts: AlertItem[] }>(
        `${base}/users/${encodeURIComponent(userId)}/alerts`,
        apiKey,
      ),
    ]);

    const computed = buildTrendFromMetrics(metricsPayload.metrics);

    // If the live DB only has a tiny seed (< 14 days) while stub index is ready,
    // still surface the live index/alerts cleanly and fall back to fixture trend if empty.
    const trend =
      computed.trend.length >= 2
        ? computed.trend
        : index.as_of_date
          ? [
              {
                date: index.as_of_date,
                isBaseline: !index.baseline_ready,
                score: index.score,
                ...index.signals,
              },
            ]
          : [];

    return {
      index,
      alerts: alertsPayload.alerts,
      trend,
      baselineStartDate: computed.baselineStartDate,
      baselineEndDate: computed.baselineEndDate,
      totalDays: computed.totalDays,
      sourceMode: 'live',
    };
  } catch (err) {
    const reason = err instanceof Error ? err.message : 'Backend API unreachable';
    const fixture = getFixtureData(userId);
    return {
      ...fixture,
      sourceMode: 'demo',
      fallbackReason: `API unreachable (${reason}) — showing demo fixtures.`,
    };
  }
}
