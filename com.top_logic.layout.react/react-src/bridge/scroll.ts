// Client-side scroll primitives: the scroll-to-anchor jump, shared by TLScrollLink (a click) and the
// server-driven <scroll-to-anchor> action (a FunctionCall to window.TLReact.scrollToAnchor), the
// lookup of the box that scrolls an element, and showing an element in such a box.

import { addStateWord, removeStateWord } from './css';
import { revealScrollStart } from './scroll-strip';

/**
 * The `data-tl-state` word of a jump target while it flashes: the design system package draws
 * `[data-tl-anchor][data-tl-state~="flash"]` as a halo fading out (base.css).
 */
const FLASH = 'flash';

/** The keyframes of the flash in the design system package (base.css). */
const FLASH_ANIMATION = 'tl-anchor-flash';

/**
 * Ends the flash of the jump target this listener is registered on, once its own animation is over.
 *
 * Only the end counts, not a cancellation: restarting the flash on a repeated jump cancels the
 * running animation, and its cancellation arrives after the new one has started. A flash that never
 * ends (the target hidden meanwhile) keeps its word until the next jump to it restarts it.
 */
function endFlash(this: Element, event: Event): void {
  if (event.target !== this || (event as AnimationEvent).animationName !== FLASH_ANIMATION) {
    // Something inside the target animating, or another animation of the target itself.
    return;
  }
  this.removeEventListener('animationend', endFlash);
  removeStateWord(this, FLASH);
}

/**
 * Scrolls the element carrying the given `data-tl-anchor` value into view and briefly highlights it.
 *
 * Deferred to the next frame so it runs after any layout change that arrives in the same update
 * (e.g. a command that both mutates state and requests the scroll on the same response).
 */
export function scrollToAnchor(key: string): void {
  if (!key) {
    return;
  }
  requestAnimationFrame(() => {
    const node = document.querySelector('[data-tl-anchor="' + CSS.escape(key) + '"]');
    if (!node) {
      return;
    }
    node.scrollIntoView({ behavior: 'smooth', block: 'center' });
    // Restart the highlight even on repeat calls / when the target is already in view, so the
    // navigation is perceptible. The state goes when the animation ends; a listener of a jump that
    // is still flashing is the same function and is not added twice.
    removeStateWord(node, FLASH);
    void (node as HTMLElement).offsetWidth;
    addStateWord(node, FLASH);
    node.addEventListener('animationend', endFlash);
  });
}

/** An axis content is scrolled along: `y` vertically, `x` sideways. */
export type ScrollAxis = 'x' | 'y';

/** The nearest ancestor of the given element for which the condition on its vertical overflow holds. */
function verticalScroller(element: HTMLElement, accepts: (parent: HTMLElement) => boolean): HTMLElement | null {
  for (let parent = element.parentElement; parent; parent = parent.parentElement) {
    const overflow = getComputedStyle(parent).overflowY;
    if ((overflow === 'auto' || overflow === 'scroll') && accepts(parent)) {
      return parent;
    }
  }
  return null;
}

/**
 * The nearest ancestor of the given element that scrolls its content vertically, null if none does.
 *
 * An ancestor counts while it is a scroll container (overflow `auto` or `scroll`) whose content is
 * taller than its box; a box that could scroll but currently has nothing to scroll is passed over.
 */
export function scrollingAncestor(element: HTMLElement): HTMLElement | null {
  return verticalScroller(element, parent => parent.scrollHeight > parent.clientHeight);
}

/**
 * The nearest ancestor of the given element that scrolls its content vertically when it does not fit, whether or not it
 * fits at the moment; null if there is none.
 */
export function scrollBox(element: HTMLElement): HTMLElement | null {
  return verticalScroller(element, () => true);
}

/** Whether the element cuts off what does not fit along the axis, without letting the user scroll there. */
export function isOverflowHidden(element: Element, axis: ScrollAxis): boolean {
  const style = getComputedStyle(element);
  const overflow = axis === 'y' ? style.overflowY : style.overflowX;
  return overflow === 'hidden' || overflow === 'clip';
}

/**
 * Scrolls the given box so that the element inside is visible, by as little as needed, keeping the scroll padding of
 * the box.
 *
 * Only the box itself is scrolled, where `Element.scrollIntoView` would scroll every box around it as well.
 */
export function revealInBox(box: HTMLElement, element: Element, axis: ScrollAxis = 'y'): void {
  const place = element.getBoundingClientRect();
  const boxPlace = box.getBoundingClientRect();
  const style = getComputedStyle(box);
  const [start, end, origin, scrollStart, clientWidth, scrollWidth, before, after] = axis === 'y'
    ? [place.top, place.bottom, boxPlace.top + box.clientTop, box.scrollTop, box.clientHeight, box.scrollHeight,
      style.scrollPaddingTop, style.scrollPaddingBottom]
    : [place.left, place.right, boxPlace.left + box.clientLeft, box.scrollLeft, box.clientWidth, box.scrollWidth,
      style.scrollPaddingLeft, style.scrollPaddingRight];
  const offset = revealScrollStart(
    { scrollStart, clientWidth, scrollWidth },
    { start: start - origin + scrollStart, end: end - origin + scrollStart },
    { start: parseFloat(before) || 0, end: parseFloat(after) || 0 });
  if (offset === scrollStart) {
    return;
  }
  if (axis === 'y') {
    box.scrollTop = offset;
  } else {
    box.scrollLeft = offset;
  }
}
