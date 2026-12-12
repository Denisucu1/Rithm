// Privacy self-check (M4): fails if extension code that handles typing reads anything that
// identifies a key or text outside the three allowed in-memory helpers, logs from the content
// script, or stores/sends anything but {d, u, b}.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";

const read = (p) => readFileSync(new URL(p, import.meta.url), "utf8");

/** Removes the body of the named helper functions (brace-matched). */
function withoutFunctions(src, names) {
  let out = src;
  for (const name of names) {
    const start = out.indexOf(`function ${name}(`);
    assert.ok(start >= 0, `helper ${name} not found`);
    let i = out.indexOf("{", start);
    let depth = 0;
    for (; i < out.length; i++) {
      if (out[i] === "{") depth++;
      else if (out[i] === "}" && --depth === 0) break;
    }
    out = out.slice(0, start) + out.slice(i + 1);
  }
  return out;
}

const KEY_READS = /\.(key|code|keyCode|which|charCode|data|value|textContent|innerText|innerHTML)\b/;
const TEXT_APIS = /getSelection|clipboard|selectionStart|inputType|InputEvent|beforeinput|"input"|'input'|compositionupdate/;
const LOGGING = /console\.|alert\(|debugger/;

test("content script reads key identity only inside the allowed helpers", () => {
  const src = read("../src/content.ts");
  const rest = withoutFunctions(src, ["pressToken", "isBackspaceEvent", "isModifierEvent"])
    .split("\n").filter((l) => !l.trim().startsWith("//")).join("\n");
  const bad = rest.split("\n").filter((l) => KEY_READS.test(l) || TEXT_APIS.test(l) || LOGGING.test(l));
  assert.deepEqual(bad, []);
});

test("the only thing pushed or sent by the content script is {d, u, b}", () => {
  const src = read("../src/content.ts");
  const pushes = src.match(/batch\.push\(.*\);/g) ?? [];
  assert.deepEqual(pushes, ["batch.push({ d: press.down, u: now(), b: press.backspace });"]);
  const sends = src.match(/sendMessage\(([^)]*)\)/g) ?? [];
  assert.deepEqual(sends, ['sendMessage({ type: "ritm-timings", events })']);
});

test("the service worker re-builds events from d, u, b and never reads key fields", () => {
  const src = read("../src/background.ts");
  assert.match(src, /map\(\(\{ d, u, b \}\) => \(\{ d, u, b \}\)\)/);
  assert.ok(!/\.(key|code|keyCode|which|charCode|textContent|innerText)\b/.test(src));
  // The only console output is the dry-run dump of aggregated metrics.
  const logs = src.split("\n").filter((l) => /console\./.test(l));
  assert.equal(logs.length, 1);
  assert.match(logs[0], /dry run, metrics/);
});

test("shared types define a keystroke with exactly d, u and b", () => {
  const src = read("../src/shared/types.ts");
  const body = src.match(/export interface Keystroke \{([^}]*)\}/)[1];
  const fields = [...body.matchAll(/^\s*(\w+):/gm)].map((m) => m[1]);
  assert.deepEqual(fields, ["d", "u", "b"]);
});
