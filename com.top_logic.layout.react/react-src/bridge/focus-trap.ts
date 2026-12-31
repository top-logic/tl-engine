/**
 * Focus trap for modal surfaces (dialogs/windows, popup menus).
 *
 * <p>While a trap is active and topmost, keyboard focus is confined to its container: Tab on its last
 * tab stop leads to the first one and Shift+Tab on the first one to the last, without the focus ever
 * reaching the page behind (which would scroll there and select what it finds). A focus landing
 * outside by any other way is pulled back in. The hook {@code useFocusTrap} additionally moves focus into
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

/** An element whose content the user edits; it takes the focus without stating a `tabindex`. */
const EDITING_HOST = '[contenteditable]:not([contenteditable="false"])';

/** The elements that can be a stop of the Tab key, see {@link tabStops}. */
const TAB_STOP_CANDIDATE = [
  FOCUSABLE,
  EDITING_HOST,
  'summary',
  'iframe',
  'audio[controls]',
  'video[controls]',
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

/**
 * Returns the first visible focusable (or, when {@code fieldsOnly}, the first form field) in the container.
 *
 * @param except A part of the container that is left out; absent: none.
 */
export function firstFocusable(container: HTMLElement, fieldsOnly = false, except?: HTMLElement | null): HTMLElement | null {
  const candidates = container.querySelectorAll<HTMLElement>(fieldsOnly ? FIELD : FOCUSABLE);
  for (const el of candidates) {
    if (except?.contains(el)) {
      continue;
    }
    // getClientRects() is empty for display:none / detached elements but non-empty for
    // position:fixed ones (unlike offsetParent, which is null for fixed elements).
    if (el.getClientRects().length > 0 || el === document.activeElement) {
      return el;
    }
  }
  return null;
}

function isRadio(element: Element | null): element is HTMLInputElement {
  return element instanceof HTMLInputElement && element.type === 'radio' && element.name !== '';
}

/** Whether both are radio buttons of one group, which is a single stop of the Tab key. */
function sameRadioGroup(a: Element | null, b: Element): boolean {
  return isRadio(a) && isRadio(b) && a.name === b.name && a.form === b.form;
}

/**
 * The stops of the Tab key within the given root, in document order: the visible elements in the tab
 * order. Of the items sharing a roving tab stop only the one holding it is a stop, and so is the
 * checked button of a radio group.
 */
export function tabStops(root: ParentNode): HTMLElement[] {
  const stops = Array.from(root.querySelectorAll<HTMLElement>(TAB_STOP_CANDIDATE)).filter(el =>
    (el.tabIndex >= 0 || (!el.hasAttribute('tabindex') && el.matches(EDITING_HOST)))
    && el.getClientRects().length > 0
    && getComputedStyle(el).visibility !== 'hidden'
    && !el.matches(':disabled')
    && el.closest('[inert]') === null);
  return stops.filter(el =>
    !isRadio(el) || el.checked || !stops.some(other => sameRadioGroup(el, other) && (other as HTMLInputElement).checked));
}

/**
 * Returns the visible element the Tab key leads to out of the given container: the first one after the
 * container in document order that is in the tab order, or backward, as Shift+Tab, the last one before it.
 * In the topmost trap it wraps at the ends as the Tab key does.
 */
export function nextFocusable(container: HTMLElement, forward = true): HTMLElement | null {
  const trap = topmostTrap()?.getElement();
  const surface = trap?.contains(container) ? trap : null;
  const stops = tabStops(surface ?? document).filter(el => !container.contains(el));
  const ordered = forward ? stops : stops.reverse();
  return ordered.find(el => forward ? follows(container, el) : follows(el, container))
    ?? (surface ? ordered[0] : undefined) ?? null;
}

/** Whether the element stands behind the given one in document order. */
function follows(element: Node, other: Node): boolean {
  return (element.compareDocumentPosition(other) & Node.DOCUMENT_POSITION_FOLLOWING) !== 0;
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

/**
 * Wraps the Tab key at the ends of the topmost trap: where the surface has no further tab stop in the
 * direction of the key, the stop at its other end takes the focus. Between the stops of the surface the
 * browser moves the focus.
 *
 * <p>A key consumed by what has the focus (an editor indenting with Tab) is left alone, and so is one
 * pressed outside the surface, in an overlay anchored to one of its controls.</p>
 */
function onTabKey(e: KeyboardEvent): void {
  if (e.key !== 'Tab' || e.defaultPrevented || e.ctrlKey || e.altKey || e.metaKey) {
    return;
  }
  const el = topmostTrap()?.getElement();
  const focused = document.activeElement;
  if (!el || !focused || !el.contains(focused)) {
    return;
  }
  const stops = tabStops(el);
  const further = stops.some(stop => stop !== focused && !sameRadioGroup(focused, stop)
    && (e.shiftKey ? follows(stop, focused) : follows(focused, stop)));
  if (further) {
    return;
  }
  e.preventDefault();
  (e.shiftKey ? stops[stops.length - 1] : stops[0])?.focus();
}

/**
 * Registers a focus trap; returns an unregister function. The trap with the highest ID is the topmost one: the one
 * registered last, unless it is registered `beneath` those already there.
 */
export function pushTrap(
  getElement: () => HTMLElement | null,
  getFocusTarget?: () => HTMLElement | null,
  beneath = false
): () => void {
  const id = beneath && _traps.length > 0 ? Math.min(..._traps.map(trap => trap.id)) - 1 : _nextId++;
  const trap: FocusTrap = { id, getElement, getFocusTarget };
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

/** Installs the document-level listeners, one each (idempotent). */
export function initFocusTrap(): void {
  if (_installed) {
    return;
  }
  _installed = true;
  document.addEventListener('focusin', onFocusIn, true);
  // Bubbling: what has the focus decides first whether Tab is its own key.
  document.addEventListener('keydown', onTabKey);
}
