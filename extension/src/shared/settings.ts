import type { Settings } from "./types.js";

const ID_PATTERN = /^[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}$/;

export function isValidId(id: string): boolean {
  return ID_PATTERN.test(id);
}

export const DEFAULT_SETTINGS: Settings = {
  apiUrl: "http://localhost:8000",
  apiKey: "",
  userId: "",
  deviceId: "",
  dryRun: true,
  paused: false,
};

export async function loadSettings(): Promise<Settings> {
  const stored = (await chrome.storage.local.get("settings")).settings as Partial<Settings> | undefined;
  const settings = { ...DEFAULT_SETTINGS, ...stored };
  if (!settings.deviceId) {
    settings.deviceId = "chrome-" + crypto.randomUUID().replace(/-/g, "").slice(0, 8);
    await chrome.storage.local.set({ settings });
  }
  return settings;
}

export async function saveSettings(settings: Settings): Promise<void> {
  await chrome.storage.local.set({ settings });
}

/** Recording needs a valid pseudonymous identity and no pause. */
export function canRecord(s: Settings): boolean {
  return !s.paused && isValidId(s.userId) && isValidId(s.deviceId);
}
