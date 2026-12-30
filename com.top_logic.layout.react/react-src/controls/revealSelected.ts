/**
 * Showing the selected entry of a display of objects - a tree, a list, a board, a table - that is displayed, without a
 * gesture of the user on it.
 */
import { React, isOverflowHidden, revealInBox, scrollBox } from 'tl-react-bridge';

/** What the user does to scroll or to work with the page. */
const USER_INPUT = ['wheel', 'touchstart', 'pointerdown', 'keydown'] as const;

/**
 * Keeps showing the selected entry of a display from its first display on, until the user does anything on the page.
 *
 * What the display needs for it may arrive later: its container bounds it only after it has been rendered (see
 * {@link useFill}), and the server may select the entry in a later update than the one bringing the entries. The entry
 * is therefore shown on each change of the entries and of the size of the display. From the first input of the user on,
 * the display stays where the user has it. Input before the display has a size (in a hidden place of the page) does not
 * count.
 *
 * @param rootRef The element of the display.
 * @param entries The displayed entries, another object whenever they change.
 * @param reveal Scrolls the display to its selected entry, by as little as needed and nothing around the display.
 *        Called only while the display has a size.
 * @param isFiltered Whether the display is narrowed to the hits of a search: the entry is shown again when the search
 *        is cleared.
 * @returns Shows the entry where it still is to be shown, for a display that has to do something else first.
 */
export function useRevealOnDisplay(rootRef: React.RefObject<HTMLElement | null>, entries: unknown,
    reveal: () => void, isFiltered = false): () => void {
  // Whether the selected entry is kept in view.
  const isShowingRef = React.useRef(true);
  const wasFilteredRef = React.useRef(isFiltered);
  const revealRef = React.useRef(reveal);
  revealRef.current = reveal;

  const show = React.useCallback(() => {
    if (isShowingRef.current && (rootRef.current?.clientHeight ?? 0) > 0) {
      revealRef.current();
    }
  }, [rootRef]);

  React.useEffect(() => {
    if (wasFilteredRef.current && !isFiltered) {
      isShowingRef.current = true;
    }
    wasFilteredRef.current = isFiltered;
    show();
  }, [entries, isFiltered, show]);

  React.useEffect(() => {
    const root = rootRef.current;
    if (!root) {
      return undefined;
    }
    const onInput = () => {
      if (root.clientHeight > 0) {
        isShowingRef.current = false;
      }
    };
    const observer = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(show);
    observer?.observe(root);
    // A display scrolled by a box around it is bounded by that box.
    const box = scrollBox(root);
    if (box) observer?.observe(box);
    USER_INPUT.forEach(type => document.addEventListener(type, onInput, { capture: true, passive: true }));
    return () => {
      observer?.disconnect();
      USER_INPUT.forEach(type => document.removeEventListener(type, onInput, { capture: true }));
    };
  }, [rootRef, show]);

  return show;
}

/** What {@link useRevealSelected} needs to know of a display. */
export interface RevealOptions {
  /** Selects the selected entries within the display; the first one is shown. */
  selected: string;

  /**
   * The outermost element that is scrolled, by default the element of the display; `null` for none. What is around it
   * stays where it is.
   */
  outermost?: (root: HTMLElement) => HTMLElement | null;

  /** Whether the display is scrolled sideways as well. */
  sideways?: boolean;

  /** See {@link useRevealOnDisplay}. */
  isFiltered?: boolean;
}

/**
 * Scrolls a display to its first selected entry when it is displayed for the first time, and when its search is
 * cleared, see {@link useRevealOnDisplay}.
 *
 * Only the display itself is scrolled, by as little as needed, and the focus stays where it is. In a flow region, where
 * the display is as high as its entries, the column around it is not moved.
 *
 * @param rootRef The element of the display.
 * @param entries The displayed entries, another object whenever they or their selection change.
 * @returns See {@link useRevealOnDisplay}.
 */
export function useRevealSelected(rootRef: React.RefObject<HTMLElement | null>, entries: unknown,
    { selected, outermost, sideways = false, isFiltered = false }: RevealOptions): () => void {
  return useRevealOnDisplay(rootRef, entries, () => {
    const root = rootRef.current;
    const entry = root?.querySelector(selected);
    const last = root && entry && (outermost ? outermost(root) : root);
    if (!last) {
      return;
    }
    for (let box = entry.parentElement; box; box = box.parentElement) {
      // An element that hides what does not fit would be scrolled by a script all the same.
      if (!isOverflowHidden(box, 'y')) revealInBox(box, entry);
      if (sideways && !isOverflowHidden(box, 'x')) revealInBox(box, entry, 'x');
      if (box === last) {
        return;
      }
    }
  }, isFiltered);
}

/**
 * The box that scrolls the given element and shows nothing else: a list filling the body of a panel. `null` where the
 * element is embedded in a page with other content, or not scrolled at all.
 */
export function ownScrollBox(element: HTMLElement): HTMLElement | null {
  const box = scrollBox(element);
  for (let child = element; box && child !== box; child = child.parentElement!) {
    if (Array.from(child.parentElement!.children).some(other => other !== child && takesPlace(other))) {
      return null;
    }
  }
  return box;
}

/** Whether the element takes a place beside its siblings: it is displayed, not empty, and not laid over them. */
function takesPlace(element: Element): boolean {
  const { height, width } = element.getBoundingClientRect();
  return height > 0 && width > 0 && !['absolute', 'fixed'].includes(getComputedStyle(element).position);
}
