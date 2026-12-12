# docs/

**Owner:** Person 4 · **Branch:** `main` only

## Purpose
The contract every component builds against, plus schemas and fixtures.

| File | Content |
|---|---|
| `contract.md` | Single source of truth: architecture, metric format and catalogue, API, ML contract, Android interface, source priority, privacy rules, branch strategy. |
| `schema/metric.json` | JSON Schema (draft 2020-12) for one metric. |
| `schema/index.json` | JSON Schema for the `compute_index` result. |
| `examples/metrics_sample.json` | Valid metrics across every source and device type. |
| `examples/index_sample.json` | Example `compute_index` result. |

## Deliverables
- Keep the contract, schemas and examples consistent (examples must validate).
- Review contract-change requests from Persons 1-3 and apply them on `main`, bumping the version.
- Demo script and pitch material (may live here as extra files).

## Rule
Everything here changes only on `main`, by Person 4.
