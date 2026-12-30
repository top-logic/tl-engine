/**
 * Where the focus goes when an item vanishes together with the button that removed it (WCAG 2.4.3):
 * a select chip, a named filter of the table. Without a hand-over the focus falls to the document
 * body, and the keyboard user starts over at the top of the page.
 */
import { useCallback, useEffect, useRef } from 'react';
import { isBehindTrap, onTrapReleased } from './focus-trap';

/** Whether the element became inert. */
export function isInert(element: Element): boolean {
  return element.closest('[inert]') !== null;
}

/**
 * Hands the focus to the given element if what had it has left the page or became inert,
 * without scrolling there. A focus that is still on another element stays.
 *
 * <p>While a modal surface covers the element - the question a command asked before it removed what
 * had the focus - the hand-over waits until the surface is closed and has given its focus back.</p>
 *
 * @param target The element taking the focus, asked when it is handed over; `null` for none.
 * @param isLost Whether the given element, which has the focus, no longer is where the user continues; by default,
 *        whether it became inert. Without a focused element the focus is lost anyway.
 * @returns A function giving the hand-over up, for a target that is gone before the surface closes.
 */
export function focusIfLost(
  target: () => HTMLElement | null, isLost: (active: Element) => boolean = isInert): () => void {
  let stop = () => {};
  /** Whether nothing is left to do. */
  const attempt = (): boolean => {
    const element = target();
    if (!element) {
      return true;
    }
    if (isBehindTrap(element)) {
      return false;
    }
    const active = document.activeElement;
    if (!active || active === document.body || isLost(active)) {
      element.focus({ preventScroll: true });
    }
    return true;
  };
  if (!attempt()) {
    let done = false;
    const release = onTrapReleased(() => {
      // The closing surface gives the focus back right after releasing its trap.
      setTimeout(() => {
        if (!done && attempt()) {
          stop();
        }
      }, 0);
    });
    stop = () => {
      done = true;
      release();
    };
  }
  return () => stop();
}

/**
 * Hands a lost focus on like {@link focusIfLost}, once the updates arriving together have rendered: whoever else moves
 * the focus meanwhile wins.
 *
 * @returns A function giving the hand-over up.
 */
export function focusIfLostAfterUpdate(
  target: () => HTMLElement | null, isLost?: (active: Element) => boolean): () => void {
  let stop = () => {};
  const timer = setTimeout(() => {
    stop = focusIfLost(target, isLost);
  }, 0);
  return () => {
    clearTimeout(timer);
    stop();
  };
}

/**
 * Notes a removal: the position of the removed item among the remaining targets' list as it stood,
 * and the element that triggered it (its remove button), which vanishes with the item.
 */
export type FocusAfterRemove = (index: number, removed: Element | null) => void;

/**
 * Hands the focus on once a removed item has left the page.
 *
 * <p>The removal is decided on the server, so the item vanishes with a later state, not with the
 * press. After each change of `trigger` the hook checks whether the noted element has left the
 * document; until then it keeps waiting (an unrelated state change may come first). Once it has,
 * the focus goes to the neighbour - the target now at the same position, else the one before -
 * and, without any target left, to the fallback. A focus the user has meanwhile moved to another
 * element stays where it is.</p>
 *
 * @param trigger The state the removal arrives with; the check runs whenever it changes.
 * @param targets The elements that can take the focus after a removal, in their order (the remove
 *        buttons of the remaining items), read after the removal has rendered.
 * @param fallback The element taking the focus when no target is left.
 * @returns The function noting a removal; call it in the remove button's handler.
 */
export function useFocusAfterRemove(
  trigger: unknown,
  targets: () => ArrayLike<HTMLElement> | null | undefined,
  fallback: () => HTMLElement | null | undefined,
): FocusAfterRemove {
  const pending = useRef<{ index: number; removed: Element | null } | null>(null);
  const targetsRef = useRef(targets);
  targetsRef.current = targets;
  const fallbackRef = useRef(fallback);
  fallbackRef.current = fallback;

  useEffect(() => {
    const removal = pending.current;
    if (!removal || removal.removed?.isConnected) {
      return;
    }
    pending.current = null;
    const active = document.activeElement;
    if (active && active !== document.body && active.isConnected) {
      return;
    }
    const remaining = targetsRef.current();
    if (remaining && remaining.length > 0) {
      remaining[Math.min(removal.index, remaining.length - 1)].focus();
    } else {
      fallbackRef.current()?.focus();
    }
  }, [trigger]);

  return useCallback<FocusAfterRemove>((index, removed) => {
    pending.current = { index, removed };
  }, []);
}
