# extension/

**Owner:** Person 1 · **Branch:** `feat/keyboard`

Chrome extension (Manifest V3) that measures desktop typing rhythm and produces hourly `keyboard`
metrics with `device_type = "desktop"` for `POST /metrics` (docs/contract.md sections 2-4).

## Privacy (mandatory, docs/contract.md section 8)

- The content script sends only `{d, u, b}` per key press: press time, release time (epoch ms)
  and an is-backspace flag. The key is looked at only in memory, inside three small helpers
  (`pressToken`, `isBackspaceEvent`, `isModifierEvent`), for the duration of one press.
- `input[type=password]` is ignored completely: on the target, anywhere on the composed path
  (shadow roots), as the focused element, and when a field switches to password mid-press.
- Only typing in editable fields is timed; shortcuts (Ctrl/Alt/Meta) and bare modifiers are not.
- Nothing is logged except, in dry-run mode, the aggregated metrics (numbers only).
- `test/privacy.test.mjs` fails if any of this regresses.

## Build and load

```bash
cd extension
npm install
npm run build        # TypeScript -> dist/
npm test             # builds, then runs the unit, content-script and privacy tests
```

1. Open `chrome://extensions`, switch on **Developer mode**.
2. **Load unpacked** -> select this `extension/` folder (the one with `manifest.json`).
3. The settings page opens. Enter a user id (e.g. `demo-user-001`), and either keep **Dry run**
   on, or enter the backend URL (`http://localhost:8000`) and API key, switch dry run off and
   Save (Chrome asks for access to that backend origin only).
4. Type in any text field. The toolbar popup shows today's keystroke count and median flight
   time, and has an **Upload now** button.

After changing the TypeScript, run `npm run build` and press the reload icon on the extension card.

## How it works

| File | Role |
|---|---|
| `src/content.ts` | Captures key-down/key-up timings in editable fields, batches `{d,u,b}` every 5 s or 50 presses. |
| `src/background.ts` | Service worker: stores timings per local hour in `chrome.storage.local`, every 15 min builds hourly metrics for hours that changed and uploads them (or prints them in dry-run). |
| `src/shared/aggregate.ts` | Same definitions as `android/keyboard`: hold median, flight median and IQR (gaps over 3 s are pauses), backspace rate, keystroke count. |
| `options.html` / `src/options.ts` | Backend URL, API key, user id, dry run, pause, delete stored timings. |
| `popup.html` / `src/popup.ts` | Today's keystrokes and median flight time, last upload status. |

Uploads are upsert-safe: an hour is re-sent whenever it gained keystrokes, and the backend keeps
the latest value per `(user, device, metric, window, date, hour)`. Timings older than two days are
deleted once uploaded; hours never uploaded (dry run, no backend) are deleted after seven days.
Dry run does not mark hours as uploaded, so turning it off later still sends them.
