import { useEffect } from 'react';
import { firstFocusable } from './focus-trap';

/**
 * Answer of the bridge to a request of the server to move the keyboard focus into a control (state
 * property {@code focus} of every control, see {@code ReactControl.requestFocus()}).
 *
 * <p>The bridge answers the request for every control alike: it focuses the element the component
 * marks with {@link FOCUS_TARGET_ATTR}, otherwise the first form field of the control, otherwise its
 * first focusable element. A component only marks its target, it does not handle the request
 * itself.</p>
 *
 * <p>A component holding fields of which the first one is not where the user continues - a table
 * editing its rows, where that is the selected row - names its {@link useFocusEntry entry}: when
 * the first form field of the focused control lies in the component, the entry takes the focus
 * instead. Fields in front of the component keep the focus.</p>
 */

/**
 * Marks the element of a component that takes the focus when the server asks to focus the control,
 * e.g. the input field of a chat, where the first form field would be another one.
 */
export const FOCUS_TARGET_ATTR = 'data-tl-focus-target';

/** Props to spread onto the element of a component that takes the focus of a focus request. */
export const focusTargetProps = { [FOCUS_TARGET_ATTR]: '' } as const;

/** State property of every control holding the number of the last focus request (ControlState). */
export const FOCUS_STATE = 'focus';

/**
 * The focus requests already answered, by control and number: a control mounted again (when its
 * tab is shown again, say) does not take the focus a second time for the request it still holds.
 */
const answeredRequests = new Set<string>();

/**
 * The components naming the field a focus entering them goes to, by the element holding their
 * fields, see {@link useFocusEntry}.
 */
const focusEntries = new WeakMap<HTMLElement, () => HTMLElement | null>();

/**
 * Names the field of a component the focus goes to when a focus request reaches the component by
 * its first form field.
 *
 * @param getElement the element holding the fields of the component.
 * @param getEntry the field taking the focus, {@code null} to leave it with the first form field.
 */
export function useFocusEntry(getElement: () => HTMLElement | null, getEntry: () => HTMLElement | null): void {
  // Registered anew with every rendering: the element may be rendered only later, and the entry
  // follows the state the component was rendered with.
  useEffect(() => {
    const element = getElement();
    if (!element) {
      return;
    }
    focusEntries.set(element, getEntry);
    return () => {
      focusEntries.delete(element);
    };
  });
}

/**
 * The field taking the focus in place of the given first form field of the control rendered in the
 * given root: the entry of the innermost component the field lies in that names one.
 */
function entryFor(field: HTMLElement, root: HTMLElement): HTMLElement {
  for (let element: HTMLElement | null = field; element && element !== root; element = element.parentElement) {
    const entry = focusEntries.get(element)?.();
    if (entry && isShown(entry)) {
      return entry;
    }
  }
  return field;
}

function isShown(element: HTMLElement): boolean {
  return element.getClientRects().length > 0;
}

/**
 * The element a focus request for the control rendered in the given element moves the focus to,
 * {@code null} if the control shows nothing that takes the focus.
 */
export function focusRequestTarget(root: HTMLElement): HTMLElement | null {
  for (const marked of root.querySelectorAll<HTMLElement>(`[${FOCUS_TARGET_ATTR}]`)) {
    if (isShown(marked)) {
      return marked;
    }
  }
  const field = firstFocusable(root, true);
  return field ? entryFor(field, root) : firstFocusable(root);
}

/**
 * Moves the focus to the given element; a text field gets its caret behind the text, so that the
 * user continues writing where the text ends.
 */
function focusAtEnd(target: HTMLElement): void {
  target.focus();
  if (target instanceof HTMLTextAreaElement
      || (target instanceof HTMLInputElement && ['text', 'search', 'url', 'tel', 'password', 'email', ''].includes(target.type))) {
    const end = target.value.length;
    try {
      target.setSelectionRange(end, end);
    } catch {
      // An input type without selection: the focus is enough.
    }
  } else if (target.isContentEditable || target.getAttribute('contenteditable') === 'true') {
    const selection = window.getSelection();
    if (selection) {
      selection.selectAllChildren(target);
      selection.collapseToEnd();
    }
  }
}

/**
 * Moves the focus into the control rendered in the given element, as a focus request does: to its
 * {@link focusRequestTarget target}, a text field with the caret behind its text.
 */
export function answerFocusRequest(root: HTMLElement): void {
  const target = focusRequestTarget(root);
  if (target) {
    focusAtEnd(target);
  }
}

/**
 * Answers the focus request the given state of a control carries, once the control is rendered.
 *
 * @param controlId the ID of the control.
 * @param request the value of the {@link FOCUS_STATE} property of the control's state.
 * @param getRoot the element the control is rendered in; by default the element with the ID of the
 *        control.
 */
export function useFocusRequest(controlId: string, request: unknown, getRoot?: () => HTMLElement | null): void {
  useEffect(() => {
    if (typeof request !== 'number') {
      return;
    }
    const key = controlId + ':' + request;
    if (answeredRequests.has(key)) {
      return;
    }
    const root = getRoot ? getRoot() : document.getElementById(controlId);
    if (!root) {
      return;
    }
    answeredRequests.add(key);
    answerFocusRequest(root);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [controlId, request]);
}
