# android/keyboard

**Owner:** Person 1 · **Branch:** `feat/keyboard`

## Purpose
A minimal Android input method (IME) that measures typing rhythm. It records key-down / key-up
timestamps and an `is_backspace` flag, and aggregates them on-device into hourly keyboard metrics:
`hold_time_median_ms`, `flight_time_median_ms`, `flight_time_iqr_ms`, `backspace_rate`,
`keystrokes_count`.

## Deliverables
- A usable QWERTY IME (the user really types with it).
- In-memory event buffer `(down_ts, up_ts, is_backspace)` and hourly aggregation into `Metric`s.
- Hand-off of hourly metrics to `android/app` for upload.
- Unit tests for the aggregation using synthetic timings.

## Privacy (mandatory, see `docs/contract.md` section 8)
- Store or send ONLY timings and the `is_backspace` flag. Never key values or text, not even in
  debug logs.
- Fully ignore password fields: `TYPE_TEXT_VARIATION_PASSWORD`, `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`,
  `TYPE_TEXT_VARIATION_WEB_PASSWORD`, `TYPE_NUMBER_VARIATION_PASSWORD`.
