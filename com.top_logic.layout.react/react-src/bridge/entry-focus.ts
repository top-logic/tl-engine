/**
 * Where the focus goes when what has it disappears from a container that stays: from the commands of a
 * bar, or with an entry of a navigation element.
 */
import type React from 'react';
import { useCallback, useEffect, useRef } from 'react';
import { focusIfLost } from './focus-after-remove';
import { isBehindTrap } from './focus-trap';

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
 * @returns The note, `null` for none, and the handlers for the container.
 */
export function useNotedFocus(controlId: string, containerRef: React.RefObject<HTMLElement | null>) {
  const notedRef = useRef<NotedFocus | null>(null);

  // The focus has gone elsewhere: what becomes of the element does not matter any more. A modal surface
  // gives the focus back.
  useEffect(() => {
    const onFocusIn = (e: FocusEvent) => {
      const container = containerRef.current;
      if (notedRef.current && container && !container.contains(e.target as Node) && !isBehindTrap(container)) {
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
    if (container?.contains(element)) {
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
 * Hands a lost focus on like {@link focusIfLost}, once the updates arriving together have rendered:
 * whoever else moves the focus meanwhile wins.
 *
 * @returns A function giving the hand-over up.
 */
export function focusIfLostAfterUpdate(target: () => HTMLElement | null, isLost?: (active: Element) => boolean): () => void {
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
 * Makes a region that is no tab stop able to take the focus from a script, until the focus leaves it:
 * a press on its background is not to focus it.
 */
export function asFocusTarget(region: HTMLElement | null): HTMLElement | null {
  if (region && !region.hasAttribute('tabindex')) {
    region.setAttribute('tabindex', '-1');
    const onFocusOut = (e: FocusEvent) => {
      if (e.target === region) {
        region.removeAttribute('tabindex');
        region.removeEventListener('focusout', onFocusOut);
      }
    };
    region.addEventListener('focusout', onFocusOut);
  }
  return region;
}

/**
 * Keeps the keyboard user in a navigation element - a tab bar, a sidebar, an accordion - when one of
 * its entries disappears together with what has the focus: the entry itself, or an element of its
 * content. Without a hand-over the focus falls to the document body.
 *
 * <p>A focus lost while all entries stay is the business of the content that removed it.</p>
 *
 * @param controlId The control showing the entries.
 * @param containerRef The element in which the focus is watched.
 * @param ids The IDs of the entries the user sees, in display order.
 * @param target The element taking the focus, `null` for none; asked with the position the entry had.
 * @returns The handlers for the container.
 */
export function useEntryFocus(
  controlId: string, containerRef: React.RefObject<HTMLElement | null>, ids: string[],
  target: (index: number) => HTMLElement | null) {
  const { notedRef, onFocus, onBlur } = useNotedFocus(controlId, containerRef);
  const formerRef = useRef({ controlId, ids });
  const targetRef = useRef(target);
  targetRef.current = target;

  const key = JSON.stringify(ids);
  useEffect(() => {
    const former = formerRef.current;
    formerRef.current = { controlId, ids };
    if (former.controlId !== controlId) return;
    const index = former.ids.findIndex(id => !ids.includes(id));
    const noted = notedRef.current;
    if (index < 0 || noted?.controlId !== controlId || noted.element.isConnected) return;
    return focusIfLostAfterUpdate(() => targetRef.current(index));
    // The key stands for the IDs, whose list is another one in each rendering.
  }, [controlId, key, notedRef]);

  return { onFocus, onBlur };
}
