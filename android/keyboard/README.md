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

## Status (feat/keyboard)

What works:
- `RitmInputMethodService`: a QWERTY IME written from scratch (FlorisBoard was only a design
  reference) with a Romanian diacritics row (ă â î ș ț), shift and caps lock, auto-capitalisation,
  a digits/symbols layer, backspace with key repeat, and the editor's Enter action.
- `KeyboardView` reports each press on two separate channels: the key action edits the field;
  the timing channel gets only `(downTs, upTs, isBackspace)` from `SystemClock.uptimeMillis()`.
  Shift and layer-switch keys are not timed.
- `PasswordFields`: no timing at all in the four password variations, nor in incognito fields
  (`IME_FLAG_NO_PERSONALIZED_LEARNING`).
- `timing/`: `KeystrokeAggregator` (hold median; flight median and IQR with gaps over 3 s treated
  as pauses and overlaps as 0; backspace rate; count), `TypingRecorder` (per local hour buffer and
  60 s live window), `KeyboardMetrics` (hourly `Metric`s, `device_type = phone`).
- `RitmKeyboard`: hand-off to android/app through `KeyboardHost`. Nothing is recorded while the host
  returns no identity (no consent, paused or no user id).
- Tests: `./gradlew :keyboard:testDebugUnitTest`. These cover aggregation with synthetic streams,
  hour bucketing, the password rules, and `PrivacySelfCheckTest`. The self-check fails if a
  recording class can hold text, if the timing channel receives anything but timings, if the
  module logs, or if the extension reads the key outside its helpers.

Known limitations:
- The current hour is kept in memory and sent as a snapshot (on hide and before each upload). If
  the process is killed mid-hour, the earlier part of that hour is lost, and a later snapshot of the
  same hour replaces the earlier upload with fewer keystrokes.
- No suggestions, long-press alternates or emoji; the layout is fixed QWERTY.
- Not yet exercised on a physical device in this branch's automated checks (unit tests only).

## Prototype: usual keyboard (Gboard) via accessibility

`system/` holds an opt-in accessibility service (`SystemTypingService`) that measures typing rhythm
while the user keeps their own keyboard. It uses only the event time, the net character-count change
and the password flag of text-change events, cannot read the screen (`canRetrieveWindowContent=false`)
and is off while the Ritm keyboard is the current keyboard. It measures keystrokes, deletion rate and
the press-to-press interval (no hold time), shows them live in the app and **uploads nothing**: this
source is not in the contract yet. Proposal for Person 4: [`CONTRACT_CHANGE_REQUEST.md`](CONTRACT_CHANGE_REQUEST.md).

To try it: Settings in the app -> "Open Accessibility settings" -> "Ritm typing rhythm (usual keyboard)".
On Android 13+ with a sideloaded APK, first allow restricted settings in Ritm's app info.
