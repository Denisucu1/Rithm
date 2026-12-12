# simulator/

**Owner:** Person 2 · **Branch:** `feat/sensors`

## Purpose
The **Ritm virtual watch**: a small standalone Android app that writes simulated sleep and steps
into Health Connect, so Ritm can be built and demoed without a real watch or weeks of waiting.
`android/sensors` reads its records as `device_type = "watch_virtual"` (matched on the package
name `app.ritm.simulator`).

## Summary

### What works
- Writes `SleepSessionRecord` (with sleeping and awake stages) and `StepsRecord` (5-minute
  records, never overlapping) into Health Connect for the **90 days ending yesterday**.
- Scenarios selectable in the UI, each deterministic (fixed seed):
  | Scenario | What happens |
  |---|---|
  | Healthy 90 days | Stable sleep (about 23:00 to 07:00, later at weekends) and about 7,000 steps a day with daily walks at about 108 steps/min. |
  | Slow decline from day 45 | From day 45, steps, walks and walking cadence fall slowly; sleep becomes longer, later, more broken and less regular. |
  | One bad week (cold) then recovery | Days 50-56: about 80% fewer steps and longer, broken sleep; back to normal by day 60. |
- A preview of daily steps and sleep hours for the chosen scenario.
- **Write** replaces any earlier simulated data; **Clear all simulated data** deletes every
  record this app wrote. Health Connect only lets an app delete its own records, so real watch
  data is never touched.

### How to run
```bash
cd simulator
./gradlew :app:testDebugUnitTest     # scenario tests
./gradlew :app:installDebug          # install on a phone or emulator with Health Connect
```
Requirements: JDK 17+ and the Android SDK (platform 37.2) with `sdk.dir` in
`simulator/local.properties` (not committed). On the phone: open **Ritm virtual watch**, allow
writing sleep and steps, pick a scenario, press **Write 90 days to Health Connect**. Ritm (with
Health Connect read access) then reports these days as `watch_virtual` sleep and activity.

### What is faked
Everything: sleep sessions and step records are generated, labelled as an auto-recorded watch
(`Ritm Virtual watch`). No real person's data is used.

### Known limitations
- Not yet run on a device; the generator is unit tested and the app compiles.
- Phone-only signals (gait, GPS, screen, keyboard) are not simulated; this app only covers what a
  watch writes to Health Connect (sleep and steps).
- The Python CLI that this README originally planned (JSON fixtures for every metric under
  `simulator/fixtures/`, POSTing to the backend) is not built: the `feat/sensors` task asked for
  the Health Connect app instead. `ml` and `backend` keep using `docs/examples/` for now.
