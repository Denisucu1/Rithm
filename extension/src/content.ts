// Ritm content script: desktop typing rhythm, timings only.
//
// Privacy (docs/contract.md section 8):
// - Only press time, release time and an is-backspace flag leave this script.
// - The key itself is looked at in exactly three helpers below (pressToken, isBackspaceEvent,
//   isModifierEvent), only in memory, and only for the duration of one press.
// - Password fields (input[type=password], also inside shadow roots or after a type switch) are
//   ignored completely.
// - Nothing is logged.
// This file is a classic script (no imports): Chrome injects content scripts as plain scripts.

(() => {
  type Press = { down: number; backspace: boolean };
  type Event3 = { d: number; u: number; b: boolean };

  const FLUSH_EVERY_MS = 5000;
  const MAX_BATCH = 50;
  const TEXT_INPUT_TYPES = new Set(["text", "search", "email", "url", "tel", "number", ""]);

  const pending = new Map<string, Press>();
  let batch: Event3[] = [];

  const now = (): number => performance.timeOrigin + performance.now();

  /** Pairs a key-down with its key-up. Used as a Map key in memory only, deleted on key-up. */
  function pressToken(e: KeyboardEvent): string {
    return e.code || "k" + e.keyCode;
  }

  function isBackspaceEvent(e: KeyboardEvent): boolean {
    return e.key === "Backspace" || e.code === "Backspace";
  }

  /** Modifier keys alone are not typing (Shift is held across letters). */
  function isModifierEvent(e: KeyboardEvent): boolean {
    return e.key === "Shift" || e.key === "Control" || e.key === "Alt" || e.key === "Meta" ||
      e.key === "CapsLock" || e.key === "AltGraph";
  }

  function isPasswordInput(node: EventTarget | null | undefined): boolean {
    return node instanceof HTMLInputElement && (node.getAttribute("type") || "").toLowerCase() === "password";
  }

  function deepActiveElement(): Element | null {
    let el: Element | null = document.activeElement;
    while (el && el.shadowRoot && el.shadowRoot.activeElement) el = el.shadowRoot.activeElement;
    return el;
  }

  /** True if the event target, anything on its composed path, or the focused element is a password field. */
  function touchesPassword(e: KeyboardEvent): boolean {
    if (e.composedPath().some(isPasswordInput)) return true;
    return isPasswordInput(deepActiveElement());
  }

  function isEditable(e: KeyboardEvent): boolean {
    const target = e.composedPath()[0];
    if (target instanceof HTMLTextAreaElement) return true;
    if (target instanceof HTMLInputElement) {
      return TEXT_INPUT_TYPES.has((target.getAttribute("type") || "").toLowerCase());
    }
    return target instanceof HTMLElement && target.isContentEditable;
  }

  function flush(): void {
    if (batch.length === 0) return;
    const events = batch;
    batch = [];
    try {
      chrome.runtime.sendMessage({ type: "ritm-timings", events }).catch(() => undefined);
    } catch {
      // Extension reloaded or unavailable: the batch is dropped, never kept elsewhere.
    }
  }

  function onKeyDown(e: KeyboardEvent): void {
    if (!e.isTrusted || e.repeat) return;
    if (e.ctrlKey || e.metaKey || e.altKey || isModifierEvent(e)) return;
    if (!isEditable(e) || touchesPassword(e)) return;
    pending.set(pressToken(e), { down: now(), backspace: isBackspaceEvent(e) });
  }

  function onKeyUp(e: KeyboardEvent): void {
    if (!e.isTrusted) return;
    const token = pressToken(e);
    const press = pending.get(token);
    pending.delete(token);
    if (!press) return;
    // A field that turned into a password field while the key was down is ignored too.
    if (touchesPassword(e)) return;
    batch.push({ d: press.down, u: now(), b: press.backspace });
    if (batch.length >= MAX_BATCH) flush();
  }

  window.addEventListener("keydown", onKeyDown, true);
  window.addEventListener("keyup", onKeyUp, true);
  window.addEventListener("blur", () => { pending.clear(); flush(); }, true);
  document.addEventListener("visibilitychange", () => { if (document.hidden) flush(); });
  window.addEventListener("pagehide", flush);
  setInterval(flush, FLUSH_EVERY_MS);
})();
