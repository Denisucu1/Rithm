# extension/

**Owner:** Person 1 · **Branch:** `feat/keyboard`

## Purpose
Chrome extension (Manifest V3) that measures desktop typing rhythm only. It produces hourly
`keyboard` metrics with `device_type = desktop` and sends them to `POST /metrics`.

## Deliverables
- Content script recording key-down / key-up timestamps and an `is_backspace` flag.
- Background service worker aggregating hourly into `hold_time_median_ms`,
  `flight_time_median_ms`, `flight_time_iqr_ms`, `backspace_rate`, `keystrokes_count`, and
  uploading with the user's API key.
- Options page: backend URL, user id, API key, pause switch.
- Runs standalone against a local backend or in a dry-run mode that prints schema-valid metrics.

## Privacy (mandatory, see `docs/contract.md` section 8)
- Store or send ONLY timings and the `is_backspace` flag. Never key values or text, not even in
  debug logs or `console.log`.
- Fully ignore `input[type=password]` fields (including ones inside shadow roots or that change
  type while focused).
- Request the minimum permissions needed.

## Start
TBD by Person 1 (`chrome://extensions` -> Developer mode -> Load unpacked -> this folder).
