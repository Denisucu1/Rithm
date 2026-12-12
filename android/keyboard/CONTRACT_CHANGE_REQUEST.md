# Contract change request: typing rhythm with the phone's own keyboard

**From:** Person 1 (`feat/keyboard`) · **To:** Person 4 (contract owner) · **Against:** contract 1.0.0
**Status:** proposed. A prototype is on `feat/keyboard`; it measures on the phone and uploads nothing
until this request is decided.

## Problem

Many older users will not switch to a new keyboard: they are used to Gboard (or Samsung, Xiaomi
keyboards), with its suggestions, emoji and voice input. Today Ritm measures typing on the phone only
through the Ritm keyboard, so for those users the keyboard signal is missing entirely.

Android gives no app access to another keyboard's key presses. The only system-supported way to observe
typing in other apps is an accessibility service, which receives a "text changed" event whenever the
content of a text field changes.

## What the prototype does

`android/keyboard/src/main/kotlin/app/ritm/keyboard/system/` (opt-in, off by default):

- An accessibility service subscribed only to `typeViewTextChanged`, `typeViewFocused` and
  `typeWindowStateChanged`, with `canRetrieveWindowContent="false"` (it cannot read the screen).
- From each text-change event it uses only: the event time, `addedCount - removedCount`, and the
  `isPassword` flag. It never calls `getText()`, `getBeforeText()`, `getContentDescription()` or
  `getSource()`. `PrivacySelfCheckTest` fails if that code ever mentions them.
- Net +1 character = one key typed; net -1 = one deletion; anything else (suggestion, swipe word,
  paste, autocorrect of several characters) is skipped and starts a new burst. Password fields are
  ignored.
- When the Ritm keyboard is the current keyboard, the service ignores everything (no double count).
- Results are shown live in the app ("Typing rhythm" screen) and are **not uploaded**.

Tested on the emulator with the stock Android keyboard (which composes words like Gboard): 11 key
presses with one deletion were counted exactly (11 keystrokes, deletion rate 0.09).

## What it can and cannot measure

| Catalogue metric | Ritm keyboard | Usual keyboard (this proposal) |
|---|---|---|
| `hold_time_median_ms` | yes | **no** (no key-down/key-up times) |
| `flight_time_median_ms` (release to next press) | yes | **no**; only press-to-press interval |
| `flight_time_iqr_ms` | yes | **no**; only press-to-press IQR |
| `backspace_rate` | yes | yes (deletions / changes) |
| `keystrokes_count` | yes | yes (one-character changes only) |

The interval is a different quantity from flight time, so it must not be filed under
`flight_time_*`.

## Requested changes

1. **Two new catalogue metrics** (source `keyboard`, windows `hour` or `day`, device `phone` only):

   | Metric | Unit | Direction | Definition |
   |---|---|---|---|
   | `inter_key_interval_median_ms` | `ms` | `higher_worse` | Median time between two consecutive one-character changes in a typing burst (gaps over 3 s are pauses). |
   | `inter_key_interval_iqr_ms` | `ms` | `higher_worse` | Interquartile range of those intervals. |

   Schema range for both: 0-10000. `backspace_rate` and `keystrokes_count` are reused with the
   definitions above.

2. **A distinct device id** for this source: `<phone_device_id>-usual` (for example
   `phone-91fa56f3-usual`). Baselines are per device (section 7), so rhythm measured through Gboard
   never mixes with the Ritm keyboard's baseline, even for the shared `backspace_rate` and
   `keystrokes_count`. No new `device_type` value is needed.

3. **Privacy rule 1, extended** (section 8 and AGENTS.md), proposed wording:

   > The keyboard, the extension and the usual-keyboard accessibility service store or send ONLY
   > timings and an is_backspace flag, never key values or text, not even in debug logs. The
   > accessibility service may use only the event time, the net change in character count and the
   > password flag of a text-change event; it must not read the event's text, description or source
   > node, and must declare `canRetrieveWindowContent="false"`.

   Implementation note: the text is present inside the system's event object in memory (Android puts
   it there); Ritm code never reads it. This is the same kind of clarification as the one for key
   identity during a key press.

4. **ML (section 5.1):** no change. `compute_index` averages the metrics a device has; a device with
   four of the keyboard metrics is handled like any other. Person 4 may decide whether the two new
   metrics need a weight.

## Risks to weigh

- **Consent:** Android shows a strong warning when an accessibility service is turned on ("can see
  everything on your screen"). That is scary for an older user even though this service cannot read
  the screen. Onboarding must explain it plainly; the Ritm keyboard stays the recommended option.
- **Install friction:** apps installed outside Google Play need "Allow restricted settings" (Android
  13+, also Xiaomi HyperOS) before the service can be turned on.
- **Google Play policy:** accessibility services used for something other than assisting users with
  disabilities are restricted on Google Play. Fine for the hackathon, a real issue for distribution.
- **Noise:** swipe typing, suggestions and autocorrect reduce the share of measurable key presses;
  `keystrokes_count` is therefore lower than with the Ritm keyboard, which the separate device id
  keeps out of the Ritm keyboard's baseline.

## If accepted, the follow-up on `feat/keyboard`

- Hourly aggregation and upload for the usual-keyboard source (reusing `TypingRecorder`'s hour
  bucketing), with `device_id = <phone>-usual`.
- An onboarding step explaining the accessibility warning.
- Tests: schema validation of the new metrics once `docs/schema/metric.json` includes them.
