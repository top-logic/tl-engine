/**
 * Focus trap for modal surfaces (dialogs/windows, popup menus).
 *
 * <p>While a trap is active and topmost, keyboard focus is confined to its container: a focus
 * landing outside is pulled back in. The hook {@code useFocusTrap} additionally moves focus into
 * the container when it opens and restores it to the previously focused element when it closes.
 * Combined with the keyboard dispatcher, this ensures gestures reach the intended surface (the
 * default focus is inside the dialog, not somewhere in the background) and that focus returns to
 * its origin (e.g. a table) after the surface closes.</p>
 */

interface FocusTrap {
  readonly id: number;
  getElement(): HTMLElement | null;
  /** Where to send focus when it escapes the trap; falls back to the first focusable / container. */
  getFocusTarget?(): HTMLElement | null;
}

const _traps: FocusTrap[] = [];

/** Told whenever a trap is released, see {@link onTrapReleased}. */
const _releaseListeners = new Set<() => void>();
let _nextId = 1;
let _installed = false;

/**
 * Marks the root of a portaled overlay (e.g. a dropdown popup) that is anchored to a control
 * inside a modal surface. Such an overlay renders at {@code document.body} (a portal escapes
 * the surface's overflow clipping) but logically belongs to the surface: focus moving into it
 * is not an escape from the surface's trap and must not be pulled back.
 *
 * <p>The value is the ID of the control the overlay belongs to (see {@link anchoredOverlayOf}), or
 * empty where the overlay names none. Whatever looks up the control of an element - the tooltip of
 * a {@code key:} declaration, answered by that control - continues at the named control when it
 * reaches the overlay root, since the overlay is not inside the control's element.</p>
 */
export const ANCHORED_OVERLAY_ATTR = 'data-tl-anchored-overlay';

/** Props to spread onto the root element of a portaled, anchored overlay. */
export const anchoredOverlayProps = { [ANCHORED_OVERLAY_ATTR]: '' } as const;

/**
 * Props to spread onto the root element of a portaled, anchored overlay that belongs to the
 * control of the given ID, see {@link ANCHORED_OVERLAY_ATTR}.
 */
export function anchoredOverlayOf(controlId: string): Record<string, string> {
  return { [ANCHORED_OVERLAY_ATTR]: controlId };
}

const FOCUSABLE = [
  'a[href]',
  'button:not([disabled])',
  'input:not([disabled]):not([type=hidden])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(',');

/**
 * Form fields: the native ones, and the widgets drawn as an element with a field role that takes
 * the focus itself (a dropdown select is a focusable `role="combobox"` element, not an input).
 */
const FIELD = [
  'input:not([disabled]):not([type=hidden])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  ...['combobox', 'textbox', 'searchbox', 'spinbutton', 'slider', 'switch', 'checkbox', 'listbox']
    .map(role => `[role=${role}][tabindex]:not([tabindex="-1"])`),
].join(',');

/** Returns the first visible focusable (or, when {@code fieldsOnly}, the first form field) in the container. */
export function firstFocusable(container: HTMLElement, fieldsOnly = false): HTMLElement | null {
  const candidates = container.querySelectorAll<HTMLElement>(fieldsOnly ? FIELD : FOCUSABLE);
  for (const el of candidates) {
    // getClientRects() is empty for display:none / detached elements but non-empty for
    // position:fixed ones (unlike offsetParent, which is null for fixed elements).
    if (el.getClientRects().length > 0 || el === document.activeElement) {
      return el;
    }
  }
  return null;
}

/**
 * Returns the visible element the Tab key leads to from behind the given container: the first one
 * after the container in document order that is in the tab order.
 */
export function nextFocusable(container: HTMLElement): HTMLElement | null {
  for (const el of document.querySelectorAll<HTMLElement>(FOCUSABLE)) {
    const follows = (container.compareDocumentPosition(el) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;
    if (follows && !container.contains(el) && el.tabIndex >= 0 && el.getClientRects().length > 0) {
      return el;
    }
  }
  return null;
}

function topmostTrap(): FocusTrap | null {
  let top: FocusTrap | null = null;
  for (const trap of _traps) {
    if (trap.getElement() && (!top || trap.id > top.id)) {
      top = trap;
    }
  }
  return top;
}

function onFocusIn(e: FocusEvent): void {
  const top = topmostTrap();
  if (!top) {
    return;
  }
  const el = top.getElement();
  if (!el) {
    return;
  }
  const target = e.target as Node | null;
  if (target && el.contains(target)) {
    return;
  }
  if (target && target.contains(el)) {
    // Focus was dropped, not stolen: a click on a spot inside the surface that cannot take focus
    // (a label, the space beside a field) sends it to the nearest focusable ancestor - the
    // backdrop wrapping the dialog - or to the document body. Nothing has left the surface, and
    // pulling focus back would put the caret into the surface's first field and scroll there,
    // throwing away where the user was reading. That is what the main window does, too: the click
    // simply leaves the field.
    return;
  }
  if (target instanceof Element && target.closest(`[${ANCHORED_OVERLAY_ATTR}]`)) {
    return;
  }
  // Focus escaped the topmost trap (e.g. Tab past the edge, or another control stealing focus);
  // pull it back to the trap's preferred target (its field/container), not an incidental button.
  const back = (top.getFocusTarget && top.getFocusTarget()) ?? firstFocusable(el) ?? el;
  if (back && back !== document.activeElement) {
    back.focus();
  }
}

/** Registers a focus trap; returns an unregister function. Higher id == more recently opened == topmost. */
export function pushTrap(
  getElement: () => HTMLElement | null,
  getFocusTarget?: () => HTMLElement | null
): () => void {
  const trap: FocusTrap = { id: _nextId++, getElement, getFocusTarget };
  _traps.push(trap);
  return () => {
    const i = _traps.indexOf(trap);
    if (i >= 0) {
      _traps.splice(i, 1);
      for (const listener of Array.from(_releaseListeners)) {
        listener();
      }
    }
  };
}

/**
 * Whether the given element lies behind the topmost trap: a focus moved there would be pulled back
 * into the modal surface.
 */
export function isBehindTrap(element: HTMLElement): boolean {
  const el = topmostTrap()?.getElement();
  if (!el) {
    return false;
  }
  return !el.contains(element) && !element.closest(`[${ANCHORED_OVERLAY_ATTR}]`);
}

/**
 * Registers a listener told whenever a trap is released - e.g. a dialog closes. It is told before
 * the surface gives the focus back to where it was before it opened.
 *
 * @returns a function removing the listener.
 */
export function onTrapReleased(listener: () => void): () => void {
  _releaseListeners.add(listener);
  return () => {
    _releaseListeners.delete(listener);
  };
}

/** Installs the single document-level focusin listener (idempotent). */
export function initFocusTrap(): void {
  if (_installed) {
    return;
  }
  _installed = true;
  document.addEventListener('focusin', onFocusIn, true);
}
