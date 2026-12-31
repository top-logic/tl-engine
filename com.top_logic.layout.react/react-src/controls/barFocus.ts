import { React, focusIfLost, focusIfLostAfterUpdate, headBarOf, isBehindTrap } from 'tl-react-bridge';

const { useCallback, useEffect, useRef } = React;

/**
 * Handler for a press on the commands in a bar that has other elements as well - the link back, the
 * close button. When one of them has the focus, which the bar gave it when it was shown, the pressed
 * button takes it, so that the focus returns there after a question of the command.
 *
 * <p>The trigger of a menu leaves the focus where it is on a press, since that is usually the content
 * its commands act on. Outside the bar the focus therefore stays.</p>
 */
export function focusPressedInBar(event: React.MouseEvent<HTMLElement>): void {
  const commands = event.currentTarget;
  const pressed = (event.target as Element).closest('button');
  // The entries of a menu are children in React, but not in the document.
  const bar = headBarOf(commands) ?? commands.parentElement;
  if (pressed && commands.contains(pressed) && bar?.contains(document.activeElement)) {
    pressed.focus({ preventScroll: true });
  }
}

/** The element inside a container that has the focus, or had it before a modal surface took it. */
interface NotedFocus {
  /** The control showing the element: a component is reused for the control of another page. */
  controlId: string;

  element: HTMLElement;
}

/** Whether the element is on the page and not disabled. */
export function isOperable(element: HTMLElement): boolean {
  return element.isConnected && !element.matches(':disabled');
}

/**
 * Notes which element inside a container has the focus. The note stays when the element is disabled
 * or removed and while a modal surface covers the container, and goes when the focus goes elsewhere.
 *
 * @param controlId The control the container belongs to.
 * @param containerRef The container, whose own focus is not noted.
 * @param containsMore Whether an element belongs to the container although it stands elsewhere on the page, e.g. in a
 *        head around it. Need not be stable. Absent: only what is inside the container.
 * @returns The note, `null` for none, and the handlers for the container.
 */
export function useNotedFocus(controlId: string, containerRef: React.RefObject<HTMLElement | null>,
  containsMore?: (element: Node | null) => boolean) {
  const notedRef = useRef<NotedFocus | null>(null);
  const containsMoreRef = useRef(containsMore);
  containsMoreRef.current = containsMore;

  // The focus has gone elsewhere: what becomes of the element does not matter any more. A modal surface
  // gives the focus back.
  useEffect(() => {
    const onFocusIn = (e: FocusEvent) => {
      const container = containerRef.current;
      if (notedRef.current && container && !container.contains(e.target as Node)
        && !containsMoreRef.current?.(e.target as Node) && !isBehindTrap(container)) {
        notedRef.current = null;
      }
    };
    document.addEventListener('focusin', onFocusIn);
    return () => document.removeEventListener('focusin', onFocusIn);
  }, [containerRef]);

  const onFocus = useCallback((e: React.FocusEvent) => {
    const element = e.target as HTMLElement;
    const container = containerRef.current;
    // The entries of a menu are children in React, but not in the document.
    if (container?.contains(element) || containsMoreRef.current?.(element)) {
      notedRef.current = element === container ? null : { controlId, element };
    }
  }, [controlId, containerRef]);

  const onBlur = useCallback((e: React.FocusEvent) => {
    const container = containerRef.current;
    if (!container || document.activeElement === e.target) return;
    if (e.target === notedRef.current?.element && isOperable(notedRef.current.element) && !isBehindTrap(container)) {
      notedRef.current = null;
    }
  }, [containerRef]);

  return { notedRef, onFocus, onBlur };
}

/**
 * Keeps the focus at a container when the element inside having it is disabled or disappears - the
 * command that disables itself, the row a command has deleted -, so that the keyboard continues there.
 *
 * <p>Whoever else moves the focus wins: the hand-over runs after the updates arriving together have
 * rendered, and only takes a focus that has no other place. While a modal surface is open it waits (see
 * {@link focusIfLost}). A container that is gone itself takes nothing; `around` then names who does.</p>
 *
 * @param controlId The control the container belongs to.
 * @param containerRef The container, whose own focus is not kept.
 * @param target The element taking the focus, `null` for none.
 * @param around Finds the element taking the focus when the container is gone as well. Asked with the element that gets
 *        the focus, while it is on the page.
 * @returns The handlers for the container.
 */
export function useKeepFocus(
  controlId: string, containerRef: React.RefObject<HTMLElement | null>, target: () => HTMLElement | null,
  around?: (focused: HTMLElement) => () => HTMLElement | null) {
  const { notedRef, onFocus: noteFocus, onBlur } = useNotedFocus(controlId, containerRef);
  const targetRef = useRef(target);
  targetRef.current = target;

  const aroundRef = useRef<(() => HTMLElement | null) | null>(null);
  const onFocus = useCallback((e: React.FocusEvent) => {
    noteFocus(e);
    const focused = notedRef.current?.element;
    if (focused === e.target) {
      aroundRef.current = around?.(focused) ?? null;
    }
  }, [noteFocus, notedRef, around]);

  /** Hands the focus on when the container is gone. */
  const leave = useCallback(() => {
    const isNoted = notedRef.current !== null;
    notedRef.current = null;
    if (isNoted && aroundRef.current) focusIfLostAfterUpdate(aroundRef.current);
  }, [notedRef]);

  // After each render, since a command changes with the state of its own, which the container follows.
  useEffect(() => {
    const focused = notedRef.current;
    if (!focused) return;
    if (!containerRef.current || focused.controlId !== controlId) {
      leave();
      return;
    }
    if (isOperable(focused.element)) return;

    return focusIfLostAfterUpdate(() => targetRef.current(), active => active === focused.element);
  });

  // The control leaves the page while what is around it stays.
  useEffect(() => leave, [leave]);

  return { onFocus, onBlur };
}

/**
 * Takes the focus off the commands of a bar when they begin to work on another object, so that the
 * next Enter does not run the command there. The same holds when all of them disappear.
 *
 * <p>A focus that has gone elsewhere stays there. While a modal surface is open - the question of the
 * command - the hand-over waits until it is closed (see {@link focusIfLost}).</p>
 *
 * @param controlId The control showing the bar.
 * @param subject Changes whenever the commands begin to work on another object.
 * @param isShown Whether there are commands.
 * @param target The element of the bar taking the focus, `null` for none.
 * @returns The properties of the element around the commands.
 */
export function useCommandFocus(
  controlId: string, subject: unknown, isShown: boolean, target: () => HTMLElement | null) {
  const ref = useRef<HTMLDivElement>(null);
  const { notedRef, onFocus, onBlur } = useNotedFocus(controlId, ref);
  const formerRef = useRef({ controlId, subject });

  useEffect(() => {
    const former = formerRef.current;
    formerRef.current = { controlId, subject };
    if (former.controlId !== controlId) return;
    if (notedRef.current?.controlId !== controlId || (former.subject === subject && isShown)) return;
    return focusIfLost(target, active => !!ref.current?.contains(active));
  }, [controlId, subject, isShown, target, notedRef]);

  return { ref, onFocus, onBlur, onMouseDown: focusPressedInBar };
}
