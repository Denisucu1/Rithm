# Rules for agents working in this repository

Ritm is a passive cognitive-monitoring app built by 4 people (and their agents) in parallel. These
rules apply to every agent and every human. The full contract is in
[`docs/contract.md`](docs/contract.md); read it before writing code.

## 1. Folder ownership

| Person | Branch | Folders you may write in |
|---|---|---|
| Person 1 | `feat/keyboard` | `android/app/`, `android/core/` (except `contract/`), `android/keyboard/`, `extension/`, Android Gradle root files in `android/` |
| Person 2 | `feat/sensors` | `android/sensors/`, `simulator/` |
| Person 3 | `feat/backend` | `backend/`, `dashboard/` |
| Person 4 | `feat/ml` | `ml/` |
| Person 4 | `main` (direct) | `docs/`, `android/core/src/main/kotlin/app/ritm/core/contract/`, `AGENTS.md`, `CLAUDE.md`, root `README.md`, `.gitignore`, `.gitattributes` |

Rules:

- **An agent writes ONLY in its branch's folders.** Do not edit, reformat, move or delete files
  anywhere else, not even to fix a typo or make a build pass.
- **Any contract change requires an edit on `main` by Person 4.** The contract is
  `docs/contract.md`, `docs/schema/`, `docs/examples/` and
  `android/core/src/main/kotlin/app/ritm/core/contract/`. If you need a change, stop and ask your
  human to request it from Person 4; do not work around the contract locally.
- Merge order: `feat/ml` and `feat/backend` around hour 8, then `feat/sensors` and then
  `feat/keyboard` around hour 12, then only `fix/*` branches. Details: `docs/contract.md` section 9.
- Rebase on `main` before merging. Never force-push `main`. Never commit `.env` files or keys.

## 2. Privacy rules (MANDATORY)

1. **The keyboard and extension store or send ONLY timings and an is_backspace flag, never key values or text, not even in debug logs.**
   *Rationale:* Timing alone is enough to measure typing rhythm, so anything that could reveal what a person wrote is pure risk with no benefit.
2. **Password fields (Android password input types; web input[type=password]) are fully ignored.**
   *Rationale:* Password entry is the most sensitive typing a person does, and even its timing can leak information about the secret.
3. **Raw GPS coordinates never leave the device; only aggregated daily metrics are sent. The home location is stored on-device only.**
   *Rationale:* A location trace reveals where someone lives and whom they see, while the model only needs daily mobility summaries.
4. **Only aggregated (hourly or daily) metrics reach the backend.**
   *Rationale:* Aggregation limits what a backend breach or a curious operator could learn and keeps raw behavioural streams on the user's devices.

Implementation notes for these rules are in `docs/contract.md` section 8. Test fixtures and logs
follow the same rules: no real text, no real coordinates, no real personal data.

## 3. Wording

- The product **"flags changes and recommends a consultation"**. Use that framing in code
  comments, identifiers, UI strings, notifications, `reason` texts and docs.
- **Never use "diagnose"** (or "diagnosis", "diagnostic") in code, UI or docs, and never name a
  medical condition as an output of Ritm. Ritm is not a medical device.
- Check before committing: `git grep -niE "diagnos" -- . ':!AGENTS.md' ':!CLAUDE.md'` must print
  nothing.

## 4. Standalone components

- Each component must run standalone with fake or fixture data from `docs/examples/` (and, once
  available, generated fixtures from `simulator/`). Nobody waits for another branch to merge.
  - `android/app` uses `FakeSensorRepository`; `backend` uses a stub `compute_index` until
    `feat/ml` merges; `dashboard` has a fixture mode; `ml` tests on fixtures; `extension` has a
    dry-run mode.
- Every metric a component emits must validate against `docs/schema/metric.json`. Every
  `compute_index` result must validate against `docs/schema/index.json`.

## 5. General

- All repository documentation, code comments and commit messages are in English.
- Keep changes small and focused on your folders; describe how to start your component in its
  `README.md`.
