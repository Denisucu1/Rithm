import type { UserPreset } from './types';

export const USER_PRESETS: UserPreset[] = [
  {
    userId: 'demo-user-001',
    apiKey: 'rk_demo_001',
    label: 'demo-user-001 (Sustained decline)',
    description: '90-day decline fixture from ml/fixtures/sim_decline_90d.json',
  },
];
