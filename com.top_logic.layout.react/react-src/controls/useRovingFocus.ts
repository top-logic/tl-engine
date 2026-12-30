import { React } from 'tl-react-bridge';

/**
 * Keyboard navigation among the items of a container by a roving tab stop.
 *
 * Exactly one item is in the tab order ({@link RovingFocus.tabIndexOf} gives it `0`, every other
 * item `-1`): the item focused last while it is displayed, otherwise the preferred one (e.g. the
 * selected item), otherwise the first. The item holding the focus stays the tab stop when it moves to
 * another position. Within the container the arrow keys move the focus:
 *
 * - ArrowLeft / ArrowRight: the previous / next item in document order.
 * - ArrowUp / ArrowDown: the item in the row above / below, nearest by its horizontal center,
 *   determined from the rendered positions of the items - so the keys follow a wrapping row or a
 *   grid as it is laid out at the moment. In a container whose items all stand in one row, they
 *   move to the previous / next item like ArrowLeft / ArrowRight. In a {@link RovingFocusOptions.linear
 *   linear} container they always do, whatever the layout.
 * - Home / End: the first / last item.
 *
 * Only a key pressed on an item itself moves the focus; a key pressed in an element inside an item
 * (a text input, a button) is that element's.
 */
export interface RovingFocus {
  /** The `tabIndex` of the item at the given position. */
  tabIndexOf(index: number): number;

  /** Keyboard handler of the container. */
  onKeyDown(event: React.KeyboardEvent): void;

  /** Focus handler of the container, tracking the item that has the focus. */
  onFocus(event: React.FocusEvent): void;
}

/** Options of {@link useRovingFocus}. */
export interface RovingFocusOptions {
  /**
   * Whether the items form one sequence, whatever their layout - e.g. the events of a day, placed by
   * their time: ArrowUp / ArrowDown move to the previous / next item like ArrowLeft / ArrowRight.
   */
  linear?: boolean;
}

/** Distance in pixels below which two item edges count as one row. */
const ROW_TOLERANCE_PX = 1;

/**
 * Manages a roving tab stop among the items of a container.
 *
 * @param containerRef
 *        The container element.
 * @param itemSelector
 *        Selects the items within the container, evaluated on the container (`:scope > …` for its
 *        direct children); in document order, the positions of the items.
 * @param count
 *        The number of items.
 * @param preferred
 *        The position of the item in the tab order while none was focused, e.g. the selected one;
 *        `-1` for the first. A change of it moves the tab stop to it. When there is none any more, the
 *        tab stop keeps its position: after the selected item is deleted, it is the one that moved up.
 * @param options
 *        See {@link RovingFocusOptions}.
 */
export function useRovingFocus(
  containerRef: React.RefObject<HTMLElement | null>,
  itemSelector: string,
  count: number,
  preferred: number,
  options: RovingFocusOptions = {},
): RovingFocus {
  const linear = options.linear === true;
  const [focused, setFocused] = React.useState<number>(-1);

  React.useEffect(() => {
    // The preferred item (a new selection) becomes the tab stop.
    if (preferred >= 0) {
      setFocused(-1);
    }
  }, [preferred]);

  // Where the preferred item was last.
  const lastPreferredRef = React.useRef(0);
  React.useEffect(() => {
    if (preferred >= 0) {
      lastPreferredRef.current = preferred;
    }
  }, [preferred]);

  const position = focused >= 0 ? focused : preferred >= 0 ? preferred : lastPreferredRef.current;
  const tabStop = Math.max(0, Math.min(position, count - 1));

  const items = React.useCallback((): HTMLElement[] => {
    const container = containerRef.current;
    return container ? Array.from(container.querySelectorAll<HTMLElement>(itemSelector)) : [];
  }, [containerRef, itemSelector]);

  const onFocus = React.useCallback((event: React.FocusEvent) => {
    const all = items();
    const index = all.findIndex(item => item.contains(event.target as Node));
    if (index >= 0) {
      setFocused(index);
    }
  }, [items]);

  // A keyed item that React moves to another position keeps the focus without a focus event: React
  // gives the focus back to a node it moves while committing, with its own events switched off. After
  // every commit the tab stop therefore follows the item holding the focus to its position (an
  // unchanged position updates nothing).
  React.useLayoutEffect(() => {
    const active = document.activeElement;
    if (active === null) {
      return;
    }
    const index = items().findIndex(item => item.contains(active));
    if (index >= 0) {
      setFocused(index);
    }
  });

  const onKeyDown = React.useCallback((event: React.KeyboardEvent) => {
    const all = items();
    const current = all.indexOf(event.target as HTMLElement);
    if (current < 0) {
      return;
    }
    let next: number;
    switch (event.key) {
      case 'ArrowLeft':
        next = current - 1;
        break;
      case 'ArrowRight':
        next = current + 1;
        break;
      case 'ArrowUp':
        next = linear ? current - 1 : verticalNeighbor(all, current, -1);
        break;
      case 'ArrowDown':
        next = linear ? current + 1 : verticalNeighbor(all, current, 1);
        break;
      case 'Home':
        next = 0;
        break;
      case 'End':
        next = all.length - 1;
        break;
      default:
        return;
    }
    event.preventDefault();
    if (next >= 0 && next < all.length && next !== current) {
      all[next].focus();
      setFocused(next);
    }
  }, [items, linear]);

  const tabIndexOf = React.useCallback((index: number) => (index === tabStop ? 0 : -1), [tabStop]);

  return { tabIndexOf, onKeyDown, onFocus };
}

/**
 * The position of the item in the row above (`direction` -1) or below (1) the given one that is
 * nearest to it by horizontal center; the previous or next item where all items stand in one row,
 * `-1` where there is no row in that direction.
 */
function verticalNeighbor(items: HTMLElement[], current: number, direction: -1 | 1): number {
  const rects = items.map(item => item.getBoundingClientRect());
  const origin = rects[current];

  const oneRow = rects.every(rect => Math.abs(rect.top - origin.top) <= ROW_TOLERANCE_PX);
  if (oneRow) {
    return current + direction;
  }

  // The row next to the current one in the given direction: the nearest top beyond the current one.
  let rowTop: number | null = null;
  for (const rect of rects) {
    const beyond = direction > 0
      ? rect.top > origin.top + ROW_TOLERANCE_PX
      : rect.top < origin.top - ROW_TOLERANCE_PX;
    if (beyond && (rowTop === null || (direction > 0 ? rect.top < rowTop : rect.top > rowTop))) {
      rowTop = rect.top;
    }
  }
  if (rowTop === null) {
    return -1;
  }

  const center = origin.left + origin.width / 2;
  let best = -1;
  let bestDistance = Infinity;
  rects.forEach((rect, index) => {
    if (Math.abs(rect.top - rowTop!) <= ROW_TOLERANCE_PX) {
      const distance = Math.abs(rect.left + rect.width / 2 - center);
      if (distance < bestDistance) {
        best = index;
        bestDistance = distance;
      }
    }
  });
  return best;
}
