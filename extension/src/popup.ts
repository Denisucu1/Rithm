import { canRecord, loadSettings } from "./shared/settings.js";

const $ = (id: string) => document.getElementById(id) as HTMLElement;

interface Today {
  keystrokes: number;
  flightMedianMs: number | null;
  lastUpload: { at: number; status: string } | null;
}

async function refresh(): Promise<void> {
  const [today, settings] = await Promise.all([
    chrome.runtime.sendMessage({ type: "ritm-today" }) as Promise<Today>,
    loadSettings(),
  ]);
  $("keystrokes").textContent = String(today.keystrokes);
  $("flight").textContent = today.flightMedianMs === null ? "–" : String(Math.round(today.flightMedianMs));
  $("state").textContent = canRecord(settings)
    ? settings.dryRun ? "Recording timings (dry run)" : "Recording timings"
    : settings.paused ? "Paused" : "Set a user id in Settings to start";
  $("last").textContent = today.lastUpload
    ? `Last upload ${new Date(today.lastUpload.at).toLocaleTimeString()}: ${today.lastUpload.status}`
    : "No upload yet";
}

$("upload").addEventListener("click", async () => {
  $("last").textContent = (await chrome.runtime.sendMessage({ type: "ritm-upload-now" })) as string;
  setTimeout(refresh, 500);
});
$("options").addEventListener("click", () => chrome.runtime.openOptionsPage());

refresh();
