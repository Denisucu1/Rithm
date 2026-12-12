import { isValidId, loadSettings, saveSettings } from "./shared/settings.js";

const $ = <T extends HTMLElement>(id: string) => document.getElementById(id) as T;

async function init(): Promise<void> {
  const s = await loadSettings();
  $<HTMLInputElement>("apiUrl").value = s.apiUrl;
  $<HTMLInputElement>("apiKey").value = s.apiKey;
  $<HTMLInputElement>("userId").value = s.userId;
  $<HTMLInputElement>("dryRun").checked = s.dryRun;
  $<HTMLInputElement>("paused").checked = s.paused;
  $("deviceId").textContent = s.deviceId;

  $<HTMLFormElement>("form").addEventListener("submit", async (e) => {
    e.preventDefault();
    const status = $("status");
    const userId = $<HTMLInputElement>("userId").value.trim();
    if (!isValidId(userId)) {
      status.textContent = "User id: letters, digits and - _ . : only (max 64).";
      return;
    }
    const apiUrl = $<HTMLInputElement>("apiUrl").value.trim();
    const dryRun = $<HTMLInputElement>("dryRun").checked;
    if (apiUrl && !dryRun) {
      // Uploading needs host access to the backend origin only.
      const origin = new URL(apiUrl).origin + "/*";
      const granted = await chrome.permissions.request({ origins: [origin] });
      if (!granted) {
        status.textContent = "Permission to reach the backend was not granted; staying in dry run.";
        return;
      }
    }
    const current = await loadSettings();
    await saveSettings({
      ...current,
      apiUrl,
      apiKey: $<HTMLInputElement>("apiKey").value.trim(),
      userId,
      dryRun,
      paused: $<HTMLInputElement>("paused").checked,
    });
    status.textContent = "Saved.";
  });

  $("clear").addEventListener("click", async () => {
    await chrome.runtime.sendMessage({ type: "ritm-clear" });
    $("status").textContent = "Stored timings deleted.";
  });
}

init();
