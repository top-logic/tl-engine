/**
 * Where the focus goes when a command leaves the page together with the bar it stands in.
 *
 * A toolbar takes the focus of a command that vanishes, so that Tab continues there. With its last command the toolbar
 * itself is gone; then the bar around it takes the focus: the app bar, the title bar or the button bar of a panel or a
 * window, the header of a section. Never another command, which the next Enter would run.
 */
import { useCallback, useEffect, useRef } from 'react';
import { focusIfLost } from './focus-after-remove';

/** A bar that can take the focus. */
interface Bar {
  /** The control currently showing the bar: a component is reused for the control of another page. */
  controlId: () => string;

  /** The element taking the focus, `null` for none. */
  target: () => HTMLElement | null;
}

/**
 * Marks an element that takes the focus of a vanished command. The style sheets draw its focus ring inside, since a bar
 * reaches the edge of the page or of its panel, where a ring around it is cut off.
 */
const TAKES_FOCUS_ATTR = 'data-tl-takes-focus';

const _bars = new WeakMap<Element, Bar>();

/** Whether the element is displayed. An environment without the check (a test DOM without layout) displays everything. */
export function isDisplayed(element: Element): boolean {
  return element.isConnected
    && (typeof element.checkVisibility !== 'function' || element.checkVisibility({ visibilityProperty: true }));
}

/**
 * Makes an element that is no tab stop able to take the focus from a script. It stays so while the focus is
 * elsewhere, so that a dialog can give the focus back to it, until the user presses on it without it having the focus:
 * a press beside its commands is not to focus it.
 */
function asFocusTarget(element: HTMLElement): HTMLElement {
  if (!element.hasAttribute('tabindex')) {
    element.setAttribute('tabindex', '-1');
    element.setAttribute(TAKES_FOCUS_ATTR, '');
    const onMouseDown = () => {
      if (document.activeElement !== element) {
        element.removeAttribute('tabindex');
        element.removeAttribute(TAKES_FOCUS_ATTR);
        element.removeEventListener('mousedown', onMouseDown);
      }
    };
    element.addEventListener('mousedown', onMouseDown);
  }
  return element;
}

/**
 * Declares an element as a bar that takes the focus when a command leaves the page together with the toolbar in the
 * bar.
 *
 * @param controlId The control showing the bar.
 * @param target The element taking the focus, `null` for none. By default the bar, or the root element of the control
 *        where the bar has disappeared with its content.
 * @returns The `ref` of the element, usable for several bars of the control.
 */
export function useBarFocus(controlId: string, target?: () => HTMLElement | null): (element: HTMLElement | null) => void {
  const currentRef = useRef({ controlId, target });
  currentRef.current = { controlId, target };
  return useCallback((element: HTMLElement | null) => {
    if (!element) return;
    _bars.set(element, {
      controlId: () => currentRef.current.controlId,
      target: () => {
        const { controlId: id, target: own } = currentRef.current;
        if (own) return own();
        const taking = isDisplayed(element) ? element : document.getElementById(id);
        return taking && asFocusTarget(taking);
      },
    });
  }, []);
}

/**
 * The element taking the focus when the given one has left the page: that of the innermost bar around it that is still
 * there and shows the same control. The bars are looked up now, while the element is on the page.
 */
export function barFocusAround(element: Element): () => HTMLElement | null {
  const around: { bar: Bar; id: string }[] = [];
  for (let current: Element | null = element.parentElement; current; current = current.parentElement) {
    const bar = _bars.get(current);
    if (bar) around.push({ bar, id: bar.controlId() });
  }
  return () => {
    for (const { bar, id } of around) {
      const target = bar.controlId() === id ? bar.target() : null;
      if (target) return target;
    }
    return null;
  };
}

/** Hands a lost focus to the given element, once the updates arriving together have rendered. */
export function focusBarIfLost(target: () => HTMLElement | null): void {
  setTimeout(() => {
    focusIfLost(target);
  }, 0);
}

/**
 * Hands the focus of a closing menu to the bar around its trigger when the trigger has left the page: the menu closes
 * because its last command is gone, and its trigger goes with it. A focus the menu could give back stays where it is.
 *
 * @param open Whether the menu is open.
 * @param trigger The trigger of the open menu, `null` for a menu without one.
 */
export function useBarFocusOfTrigger(open: boolean, trigger: () => Element | null): void {
  const triggerRef = useRef(trigger);
  triggerRef.current = trigger;
  useEffect(() => {
    const element = open ? triggerRef.current() : null;
    if (!element) return undefined;
    const target = barFocusAround(element);
    return () => focusBarIfLost(() => element.isConnected ? null : target());
  }, [open]);
}
