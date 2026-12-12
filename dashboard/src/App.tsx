import { useCallback, useEffect, useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  Calendar,
  CheckCircle2,
  Database,
  Footprints,
  Keyboard,
  MapPin,
  Moon,
  RefreshCw,
  ShieldCheck,
  Smartphone,
  Wifi,
  WifiOff,
} from 'lucide-react';
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ReferenceArea,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';

import { DEFAULT_API_URL, loadDashboardData } from './api';
import { USER_PRESETS } from './fixtures';
import type { DashboardData, SignalSource } from './types';

interface SignalMeta {
  key: SignalSource;
  label: string;
  color: string;
  defaultVisible: boolean;
}

const SIGNAL_META: SignalMeta[] = [
  { key: 'keyboard', label: 'Keyboard', color: '#0f766e', defaultVisible: true },
  { key: 'gait', label: 'Gait', color: '#2563eb', defaultVisible: true },
  { key: 'gps', label: 'GPS Mobility', color: '#d97706', defaultVisible: true },
  { key: 'sleep', label: 'Sleep', color: '#7c3aed', defaultVisible: true },
  { key: 'activity', label: 'Activity', color: '#059669', defaultVisible: true },
  { key: 'screen', label: 'Screen', color: '#64748b', defaultVisible: false },
];

function SignalIcon({ source }: { source: SignalSource }) {
  const props = { size: 16 };
  switch (source) {
    case 'keyboard':
      return <Keyboard {...props} />;
    case 'gait':
      return <Footprints {...props} />;
    case 'gps':
      return <MapPin {...props} />;
    case 'sleep':
      return <Moon {...props} />;
    case 'activity':
      return <Activity {...props} />;
    case 'screen':
      return <Smartphone {...props} />;
  }
}

function describeZ(z: number | undefined): { label: string; tone: 'good' | 'warn' | 'alert' | 'muted' } {
  if (z === undefined || Number.isNaN(z)) return { label: 'No baseline yet', tone: 'muted' };
  if (z <= -1.5) return { label: 'Well below usual range', tone: 'alert' };
  if (z <= -0.75) return { label: 'Slightly below usual', tone: 'warn' };
  return { label: 'Within usual range', tone: 'good' };
}

function formatDateShort(iso: string): string {
  if (!iso || iso.length < 10) return iso;
  return iso.slice(5);
}

export function App() {
  const [selectedUserId, setSelectedUserId] = useState<string>(USER_PRESETS[0].userId);
  const [forceDemo, setForceDemo] = useState<boolean>(false);
  const [apiUrl, setApiUrl] = useState<string>(DEFAULT_API_URL);
  const [data, setData] = useState<DashboardData | null>(null);
  const [loading, setLoading] = useState<boolean>(true);
  const [visibleSignals, setVisibleSignals] = useState<Record<SignalSource, boolean>>({
    keyboard: true,
    gait: true,
    gps: true,
    sleep: true,
    activity: true,
    screen: false,
  });

  const activePreset = useMemo(
    () => USER_PRESETS.find((p) => p.userId === selectedUserId) ?? USER_PRESETS[0],
    [selectedUserId],
  );

  const refresh = useCallback(async () => {
    setLoading(true);
    const result = await loadDashboardData({
      apiUrl,
      userId: activePreset.userId,
      apiKey: activePreset.apiKey,
      forceDemo,
    });
    setData(result);
    setLoading(false);
  }, [apiUrl, activePreset, forceDemo]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const toggleSignal = (key: SignalSource) => {
    setVisibleSignals((prev) => ({ ...prev, [key]: !prev[key] }));
  };

  const index = data?.index;
  const alerts = data?.alerts ?? [];
  const trend = data?.trend ?? [];

  return (
    <div className="page">
      <header className="topbar">
        <div className="brand">
          <div className="brand-badge">R</div>
          <div>
            <h1>Ritm</h1>
            <p className="subtitle">Family cognitive rhythm overview</p>
          </div>
        </div>

        <div className="controls">
          <label className="control-group">
            <span>Monitored person</span>
            <select
              aria-label="Select monitored user"
              value={selectedUserId}
              onChange={(e) => setSelectedUserId(e.target.value)}
            >
              {USER_PRESETS.map((preset) => (
                <option key={preset.userId} value={preset.userId}>
                  {preset.label}
                </option>
              ))}
            </select>
          </label>

          <label className="control-group url-group">
            <span>Backend URL</span>
            <input
              type="text"
              value={apiUrl}
              onChange={(e) => setApiUrl(e.target.value)}
              placeholder="http://localhost:8000"
            />
          </label>

          <button
            type="button"
            className={`mode-btn ${forceDemo || data?.sourceMode === 'demo' ? 'is-demo' : 'is-live'}`}
            onClick={() => setForceDemo((prev) => !prev)}
            title="Toggle between live backend API and standalone fixture demo mode"
          >
            {forceDemo || data?.sourceMode === 'demo' ? (
              <>
                <WifiOff size={15} />
                Demo mode
              </>
            ) : (
              <>
                <Wifi size={15} />
                Live API
              </>
            )}
          </button>

          <button type="button" className="icon-btn" onClick={() => void refresh()} disabled={loading}>
            <RefreshCw size={15} className={loading ? 'spin' : ''} />
            Refresh
          </button>
        </div>
      </header>

      {data?.fallbackReason && (
        <div className="info-strip" role="status">
          <Database size={16} />
          <span>{data.fallbackReason}</span>
        </div>
      )}

      {index?.alert && (
        <section className="alert-banner" role="alert">
          <AlertTriangle size={22} className="alert-icon" />
          <div>
            <h2>Sustained change detected — we recommend a consultation</h2>
            <p>{index.reason}</p>
          </div>
        </section>
      )}

      {index && !index.alert && (
        <section className={`status-banner ${index.baseline_ready ? 'is-calm' : 'is-building'}`}>
          <CheckCircle2 size={20} />
          <div>
            <strong>{index.baseline_ready ? 'No sustained decline flagged' : 'Personal baseline in progress'}</strong>
            <span> — {index.reason}</span>
          </div>
        </section>
      )}

      <section className="kpi-grid">
        <article className="card kpi-card">
          <span className="kpi-label">Change Index</span>
          <strong className={`kpi-value ${(index?.score ?? 0) <= -1.0 ? 'tone-alert' : 'tone-primary'}`}>
            {index ? index.score.toFixed(2) : '--'}
          </strong>
          <span className="kpi-hint">Negative values are below personal usual range</span>
        </article>

        <article className="card kpi-card">
          <span className="kpi-label">Baseline Status</span>
          <strong className="kpi-value kpi-sm">
            {index?.baseline_ready ? 'Personal baseline ready' : 'Building baseline'}
          </strong>
          <span className="kpi-hint">
            {index?.baseline_ready
              ? 'First 14 days with data establish personal normal'
              : index?.reason ?? 'Collecting initial 14 days'}
          </span>
        </article>

        <article className="card kpi-card">
          <span className="kpi-label">Active Signals</span>
          <strong className="kpi-value">{index ? Object.keys(index.signals).length : 0} / 6</strong>
          <span className="kpi-hint">Aggregated sources with a personal baseline</span>
        </article>

        <article className="card kpi-card">
          <span className="kpi-label">Latest Observation</span>
          <strong className="kpi-value kpi-sm">
            <Calendar size={16} className="inline-icon" />
            {index?.as_of_date ?? 'No data yet'}
          </strong>
          <span className="kpi-hint">{data?.totalDays ?? 0} days in current view</span>
        </article>
      </section>

      <section className="charts-grid">
        <article className="card chart-card">
          <div className="card-header">
            <div>
              <h3>Change Index Over Time</h3>
              <p className="card-subtitle">
                Shaded band marks the 14-day personal baseline. Dashed line marks the -1.5 sustained alert threshold.
              </p>
            </div>
          </div>

          {trend.length > 0 ? (
            <div className="chart-wrap">
              <ResponsiveContainer width="100%" height={290}>
                <LineChart data={trend} margin={{ top: 12, right: 20, left: 0, bottom: 4 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="date" tickFormatter={formatDateShort} tick={{ fontSize: 12, fill: '#475569' }} />
                  <YAxis domain={[-2.8, 1.5]} tick={{ fontSize: 12, fill: '#475569' }} />
                  <Tooltip
                    formatter={(val: number) => [val.toFixed(2), 'Change index']}
                    labelFormatter={(label) => `Date: ${label}`}
                  />
                  {data?.baselineStartDate && data?.baselineEndDate && (
                    <ReferenceArea
                      x1={data.baselineStartDate}
                      x2={data.baselineEndDate}
                      fill="#ccfbf1"
                      fillOpacity={0.55}
                      label={{ value: '14-day baseline', position: 'insideTop', fill: '#0f766e', fontSize: 11 }}
                    />
                  )}
                  <ReferenceLine y={0} stroke="#64748b" strokeDasharray="4 4" />
                  <ReferenceLine
                    y={-1.5}
                    stroke="#d97706"
                    strokeDasharray="5 5"
                    label={{ value: 'Alert threshold (-1.5)', position: 'insideBottomRight', fill: '#b45309', fontSize: 11 }}
                  />
                  <Line
                    type="monotone"
                    dataKey="score"
                    name="Change Index"
                    stroke="#0f766e"
                    strokeWidth={2.75}
                    dot={false}
                    connectNulls
                  />
                </LineChart>
              </ResponsiveContainer>
            </div>
          ) : (
            <p className="empty-state">No multi-day metrics available yet for this user.</p>
          )}
        </article>

        <article className="card chart-card">
          <div className="card-header">
            <div>
              <h3>Per-Signal Z-Scores</h3>
              <p className="card-subtitle">
                Each signal is compared only against this person&apos;s own baseline (negative = concerning change).
              </p>
            </div>
          </div>

          <div className="signal-toggles">
            {SIGNAL_META.map((sig) => (
              <button
                key={sig.key}
                type="button"
                className={`pill ${visibleSignals[sig.key] ? 'is-active' : ''}`}
                style={{
                  borderColor: visibleSignals[sig.key] ? sig.color : '#cbd5e1',
                  color: visibleSignals[sig.key] ? sig.color : '#64748b',
                }}
                onClick={() => toggleSignal(sig.key)}
              >
                <span className="pill-dot" style={{ backgroundColor: sig.color }} />
                {sig.label}
              </button>
            ))}
          </div>

          {trend.length > 0 ? (
            <div className="chart-wrap">
              <ResponsiveContainer width="100%" height={290}>
                <LineChart data={trend} margin={{ top: 12, right: 20, left: 0, bottom: 4 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
                  <XAxis dataKey="date" tickFormatter={formatDateShort} tick={{ fontSize: 12, fill: '#475569' }} />
                  <YAxis domain={[-2.8, 1.5]} tick={{ fontSize: 12, fill: '#475569' }} />
                  <Tooltip
                    formatter={(val: number, name: string) => [val.toFixed(2), name]}
                    labelFormatter={(label) => `Date: ${label}`}
                  />
                  <Legend />
                  {data?.baselineStartDate && data?.baselineEndDate && (
                    <ReferenceArea x1={data.baselineStartDate} x2={data.baselineEndDate} fill="#f1f5f9" fillOpacity={0.7} />
                  )}
                  <ReferenceLine y={0} stroke="#94a3b8" strokeDasharray="4 4" />
                  <ReferenceLine y={-1.5} stroke="#d97706" strokeDasharray="5 5" />
                  {SIGNAL_META.filter((sig) => visibleSignals[sig.key]).map((sig) => (
                    <Line
                      key={sig.key}
                      type="monotone"
                      dataKey={sig.key}
                      name={sig.label}
                      stroke={sig.color}
                      strokeWidth={2}
                      dot={false}
                      connectNulls
                    />
                  ))}
                </LineChart>
              </ResponsiveContainer>
            </div>
          ) : (
            <p className="empty-state">No per-signal series available yet for this user.</p>
          )}
        </article>
      </section>

      <section className="bottom-grid">
        <article className="card">
          <h3>Latest Signal Snapshot</h3>
          <div className="signals-list">
            {SIGNAL_META.map((sig) => {
              const val = index?.signals[sig.key];
              const status = describeZ(val);
              return (
                <div key={sig.key} className="signal-row">
                  <div className="signal-name">
                    <span className="signal-icon" style={{ color: sig.color }}>
                      <SignalIcon source={sig.key} />
                    </span>
                    <span>{sig.label}</span>
                  </div>
                  <div className="signal-metrics">
                    <span className={`badge badge-${status.tone}`}>{status.label}</span>
                    <strong className="signal-z">{val !== undefined ? val.toFixed(2) : '—'}</strong>
                  </div>
                </div>
              );
            })}
          </div>
        </article>

        <article className="card">
          <h3>Alert History</h3>
          {alerts.length === 0 ? (
            <p className="empty-state">No sustained change alerts recorded for this person.</p>
          ) : (
            <div className="alerts-list">
              {alerts.map((alr) => (
                <div key={alr.alert_id} className="alert-item">
                  <div className="alert-item-top">
                    <span className="alert-date">As of {alr.as_of_date}</span>
                    <span className="alert-score">Score {alr.score.toFixed(2)}</span>
                  </div>
                  <p className="alert-reason">{alr.reason}</p>
                  <div className="alert-signals">
                    {Object.entries(alr.signals).map(([src, z]) => (
                      <span key={src} className="chip">
                        {src}: {typeof z === 'number' ? z.toFixed(2) : z}
                      </span>
                    ))}
                  </div>
                </div>
              ))}
            </div>
          )}
        </article>
      </section>

      <footer className="footer">
        <ShieldCheck size={16} />
        <p>
          Ritm flags sustained changes and recommends a consultation with a doctor. It is not a medical device and does
          not replace a medical assessment. Raw text, key values and GPS traces never leave the monitored person&apos;s
          devices.
        </p>
      </footer>
    </div>
  );
}
