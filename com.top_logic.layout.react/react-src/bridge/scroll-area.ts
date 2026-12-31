/**
 * A vertically scrolling area that shows where its content goes on: the class `tl-scroll-area` of the
 * design system draws it, {@link useScrollArea} says when.
 */

import { useCallback, useRef } from 'react';
import { addStateWord, removeStateWord } from './css';
import { stripOverflow } from './scroll-strip';

/** State word of a scroll area with content above its visible part. */
export const MORE_ABOVE = 'more-above';

/** State word of a scroll area with content below its visible part. */
export const MORE_BELOW = 'more-below';

/** The values of `overflow-y` with which the user can scroll an element. */
const SCROLLING = new Set(['auto', 'scroll', 'overlay']);

/**
 * Whether content is hidden above and below the visible part of the given element. Nothing is hidden
 * where the element does not scroll: content beyond its edge is drawn there.
 *
 * <p>The heights the browser reports are rounded, the scroll offset is not: at a zoomed display an
 * element scrolled to its end seems to have a remainder of up to one pixel. That is no content.</p>
 */
export function hiddenContent(element: HTMLElement): { above: boolean; below: boolean } {
  if (!SCROLLING.has(getComputedStyle(element).overflowY)) {
    return { above: false, below: false };
  }
  const { canScrollStart, canScrollEnd } = stripOverflow({
    scrollStart: Math.ceil(element.scrollTop),
    clientWidth: element.clientHeight,
    scrollWidth: element.scrollHeight - 1,
  });
  return { above: canScrollStart, below: canScrollEnd };
}

/**
 * Keeps the state words of the given element current until the function returned is called.
 *
 * <p>The height of the content has no event of its own. It changes with the size of the element and of
 * its children, with any change of the document below it (a detail opened, text arriving), with a
 * picture that is loaded and in the course of a transition, whose end counts.</p>
 */
function watchScrollArea(element: HTMLElement): () => void {
  const update = () => {
    const { above, below } = hiddenContent(element);
    (above ? addStateWord : removeStateWord)(element, MORE_ABOVE);
    (below ? addStateWord : removeStateWord)(element, MORE_BELOW);
  };

  // Many changes of one moment are measured once, before the next paint.
  let frame = 0;
  const updateSoon = () => {
    if (frame === 0) {
      frame = requestAnimationFrame(() => {
        frame = 0;
        update();
      });
    }
  };

  const resize = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(updateSoon);
  const observeSizes = () => {
    resize?.disconnect();
    resize?.observe(element);
    for (const child of Array.from(element.children)) {
      resize?.observe(child);
    }
  };
  const changes = new MutationObserver(records => {
    // The state words written here are a change of the element as well, but none of its content.
    const content = records.filter(record => record.type !== 'attributes' || record.target !== element);
    if (content.length === 0) return;
    if (content.some(record => record.type === 'childList' && record.target === element)) observeSizes();
    updateSoon();
  });

  update();
  observeSizes();
  changes.observe(element, { subtree: true, childList: true, characterData: true, attributes: true });
  element.addEventListener('scroll', update, { passive: true });
  // The load event of a picture does not bubble.
  element.addEventListener('load', updateSoon, true);
  element.addEventListener('transitionend', updateSoon);
  return () => {
    cancelAnimationFrame(frame);
    resize?.disconnect();
    changes.disconnect();
    element.removeEventListener('scroll', update);
    element.removeEventListener('load', updateSoon, true);
    element.removeEventListener('transitionend', updateSoon);
  };
}

/**
 * The ref for a vertically scrolling element with the class `tl-scroll-area`, which then shows that its
 * content goes on above or below the visible part, also where the browser hides its scroll bar.
 *
 * <p>For an area the user reads before deciding on something. The state is written to the element
 * itself without rendering the component again, so the component must not set a `data-tl-state` of its
 * own on it. What floats above the area (a menu, a popover) belongs to the body of the document: the
 * area fades everything in it.</p>
 */
export function useScrollArea(): (element: HTMLElement | null) => void {
  const stop = useRef<(() => void) | null>(null);
  return useCallback((element: HTMLElement | null) => {
    stop.current?.();
    stop.current = element === null ? null : watchScrollArea(element);
  }, []);
}
