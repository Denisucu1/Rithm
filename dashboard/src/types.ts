export type SignalSource = 'keyboard' | 'gait' | 'gps' | 'sleep' | 'activity' | 'screen';

export interface MetricItem {
  user_id: string;
  device_id: string;
  device_type: 'phone' | 'desktop' | 'watch' | 'watch_virtual';
  source: SignalSource;
  metric: string;
  value: number;
  unit: string;
  window: 'hour' | 'day';
  date: string;
  hour?: number;
  created_at: string;
}

export interface IndexResponse {
  user_id: string;
  as_of_date: string | null;
  computed_at: string;
  score: number;
  signals: Partial<Record<SignalSource, number>>;
  alert: boolean;
  reason: string;
  baseline_ready: boolean;
}

export interface AlertItem {
  alert_id: string;
  user_id: string;
  created_at: string;
  as_of_date: string;
  score: number;
  signals: Partial<Record<SignalSource, number>>;
  reason: string;
}

export interface DailyTrendPoint {
  date: string;
  isBaseline: boolean;
  score: number | null;
  keyboard?: number | null;
  gait?: number | null;
  gps?: number | null;
  sleep?: number | null;
  activity?: number | null;
  screen?: number | null;
}

export interface UserPreset {
  userId: string;
  apiKey: string;
  label: string;
  description: string;
}

export interface DashboardData {
  index: IndexResponse;
  alerts: AlertItem[];
  trend: DailyTrendPoint[];
  baselineEndDate: string | null;
  baselineStartDate: string | null;
  totalDays: number;
  sourceMode: 'live' | 'demo';
  fallbackReason?: string;
}
