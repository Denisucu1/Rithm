// Runs dist/content.js in a VM with a tiny fake DOM and checks what it sends.
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import vm from "node:vm";

const source = readFileSync(new URL("../dist/content.js", import.meta.url), "utf8");

function setup() {
  class HTMLElement { constructor() { this.isContentEditable = false; this.attrs = {}; } getAttribute(n) { return this.attrs[n] ?? null; } }
  class HTMLInputElement extends HTMLElement { constructor(type) { super(); this.attrs.type = type; } }
  class HTMLTextAreaElement extends HTMLElement {}
  const listeners = {};
  const sent = [];
  let clock = 1000;
  const document = { activeElement: null, hidden: false, addEventListener() {} };
  const window = { addEventListener: (type, fn) => { listeners[type] = fn; } };
  const ctx = {
    HTMLElement, HTMLInputElement, HTMLTextAreaElement, document, window,
    performance: { timeOrigin: 1_700_000_000_000, now: () => clock },
    chrome: { runtime: { sendMessage: (m) => { sent.push(JSON.parse(JSON.stringify(m))); return Promise.resolve(); } } },
    setInterval: () => 0,
  };
  vm.runInNewContext(source, ctx);

  const fire = (type, key, code, target, extra = {}) => {
    document.activeElement = target;
    listeners[type]({ isTrusted: true, repeat: false, ctrlKey: false, metaKey: false, altKey: false,
      key, code, keyCode: 0, composedPath: () => [target], ...extra });
  };
  const press = (key, code, target, hold = 90, gap = 140) => {
    fire("keydown", key, code, target); clock += hold;
    fire("keyup", key, code, target); clock += gap;
  };
  const flush = () => listeners.blur();
  return { HTMLInputElement, HTMLTextAreaElement, press, fire, flush, sent, setClock: (v) => { clock = v; } };
}

test("only timings and the backspace flag are sent", () => {
  const env = setup();
  const field = new env.HTMLInputElement("text");
  for (const ch of "secret") env.press(ch, "Key" + ch.toUpperCase(), field);
  env.press("Backspace", "Backspace", field);
  env.flush();

  assert.equal(env.sent.length, 1);
  const { type, events } = env.sent[0];
  assert.equal(type, "ritm-timings");
  assert.equal(events.length, 7);
  for (const e of events) {
    assert.deepEqual(Object.keys(e).sort(), ["b", "d", "u"]);
    assert.equal(typeof e.d, "number");
    assert.equal(typeof e.u, "number");
    assert.equal(typeof e.b, "boolean");
    assert.equal(e.u - e.d, 90);
  }
  assert.deepEqual(events.map((e) => e.b), [false, false, false, false, false, false, true]);
  const wire = JSON.stringify(env.sent);
  for (const s of ["secret", "KeyS", "\"s\"", "Backspace"]) assert.ok(!wire.includes(s), `found ${s}`);
});

test("password fields are ignored, including a field that switches to password", () => {
  const env = setup();
  const pwd = new env.HTMLInputElement("password");
  env.press("a", "KeyA", pwd);
  env.press("B", "KeyB", new env.HTMLInputElement("PASSWORD"));

  const switching = new env.HTMLInputElement("text");
  env.fire("keydown", "c", "KeyC", switching);
  switching.attrs.type = "password";
  env.fire("keyup", "c", "KeyC", switching);
  env.flush();
  assert.equal(env.sent.length, 0);
});

test("non-editable targets, shortcuts and bare modifiers are ignored", () => {
  const env = setup();
  const field = new env.HTMLTextAreaElement();
  env.press("a", "KeyA", new env.HTMLInputElement("checkbox"));
  env.fire("keydown", "c", "KeyC", field, { ctrlKey: true });
  env.fire("keyup", "c", "KeyC", field);
  env.press("Shift", "ShiftLeft", field);
  env.press("x", "KeyX", field);
  env.flush();
  assert.equal(env.sent.length, 1);
  assert.equal(env.sent[0].events.length, 1);
});
