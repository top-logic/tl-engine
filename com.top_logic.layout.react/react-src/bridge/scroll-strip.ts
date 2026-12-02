import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react';

/** An end of a scroll strip: `start` is the left end, `end` the right one. */
export type StripEdge = 'start' | 'end';

/** The left end of a scroll strip, see {@link StripEdge}. */
export const EDGE_START: StripEdge = 'start';

/** The right end of a scroll strip, see {@link StripEdge}. */
export const EDGE_END: StripEdge = 'end';

/**
 * The share of the visible width one {@link ScrollStrip.scrollPage} moves: about one strip width,
 * keeping a part of the previous view for orientation.
 */
export const PAGE_FRACTION = 0.8;

/**
 * The width (px) of one line a mouse wheel reports its turn in ({@link WheelEvent.DOM_DELTA_LINE},
 * e.g. in Firefox), see {@link wheelScrollDelta}.
 */
export const WHEEL_LINE_WIDTH = 16;

/** Tolerance (px) against sub-pixel rounding when comparing scroll positions and extents. */
const EPSILON = 0.5;

/** The horizontal scroll geometry of a strip, as the element reports it. */
export interface StripGeometry {
  /** The current horizontal scroll offset. */
  scrollLeft: number;

  /** The visible width of the strip. */
  clientWidth: number;

  /** The width of the whole content of the strip. */
  scrollWidth: number;
}

/** The horizontal extent of an element inside the scrolled content of a strip. */
export interface StripExtent {
  /** Left edge, measured from the start of the content (not of the visible part). */
  start: number;

  /** Right edge, measured from the start of the content. */
  end: number;
}

/**
 * The widths (px) at the ends of the visible part of a strip that elements laid over the strip
 * cover, e.g. its scroll buttons; 0 at an end without such an element.
 */
export interface StripInsets {
  /** The covered width at the left end. */
  start: number;

  /** The covered width at the right end. */
  end: number;
}

/** No end of the strip is covered. */
export const NO_INSETS: StripInsets = { start: 0, end: 0 };

/** Whether and in which directions content of a strip is hidden. */
export interface StripOverflow {
  /** The content does not fit the strip; scrolling never changes this. */
  overflows: boolean;

  /** Content is hidden before the visible part. */
  canScrollStart: boolean;

  /** Content is hidden after the visible part. */
  canScrollEnd: boolean;
}

/** The largest scroll offset of the given geometry. */
function maxScroll(g: StripGeometry): number {
  return Math.max(0, g.scrollWidth - g.clientWidth);
}

/** Limits a scroll offset to the range the given geometry allows. */
function clamp(g: StripGeometry, scrollLeft: number): number {
  return Math.min(maxScroll(g), Math.max(0, scrollLeft));
}

/** Whether and in which directions the content of a strip with the given geometry is hidden. */
export function stripOverflow(g: StripGeometry): StripOverflow {
  return {
    overflows: g.scrollWidth > g.clientWidth + EPSILON,
    canScrollStart: g.scrollLeft > EPSILON,
    canScrollEnd: g.scrollLeft < maxScroll(g) - EPSILON,
  };
}

/**
 * The scroll offset showing the element with the given extent completely, moving as little as
 * possible: the current offset for an element already in view, otherwise the offset putting the
 * element at the edge it was hidden behind. An element wider than the strip is shown from its start.
 *
 * <p>The part of the strip the given insets cover does not count as visible: an element under an
 * overlay at an end is moved out from under it. At an end of the scroll range the element goes as
 * far as the range allows; an overlay showing that more content follows is gone there.</p>
 */
export function revealScrollLeft(g: StripGeometry, extent: StripExtent, insets: StripInsets = NO_INSETS): number {
  const visibleStart = g.scrollLeft + insets.start;
  const visibleEnd = g.scrollLeft + g.clientWidth - insets.end;
  if (extent.start < visibleStart - EPSILON || extent.end - extent.start > visibleEnd - visibleStart) {
    return clamp(g, extent.start - insets.start);
  }
  if (extent.end > visibleEnd + EPSILON) {
    return clamp(g, extent.end - g.clientWidth + insets.end);
  }
  return g.scrollLeft;
}

/** The scroll offset one page towards the given edge, see {@link PAGE_FRACTION}. */
export function pageScrollLeft(g: StripGeometry, edge: StripEdge): number {
  const step = g.clientWidth * PAGE_FRACTION;
  return clamp(g, g.scrollLeft + (edge === EDGE_START ? -step : step));
}

/** What {@link wheelScrollDelta} reads from a wheel event. */
export type WheelInput = Pick<WheelEvent, 'deltaX' | 'deltaY' | 'deltaMode' | 'ctrlKey'>;

/**
 * The horizontal scroll distance (px) a wheel event moves a strip with the given geometry, or
 * `null` if the strip leaves the event to the browser.
 *
 * <p>A strip takes every vertically dominated turn of the wheel while its content overflows, even at
 * an end, so that the area around it does not start to scroll instead. It leaves to the browser: a
 * turn with Ctrl held (zoom), a horizontally dominated movement (a swipe on a touchpad, a tilted
 * wheel; the browser scrolls the strip itself), and any turn while the content fits.</p>
 *
 * <p>The distance follows the turn directly: lines count {@link WHEEL_LINE_WIDTH} each, pages the
 * visible width of the strip. The distance is not limited to the scroll range of the strip.</p>
 */
export function wheelScrollDelta(event: WheelInput, g: StripGeometry): number | null {
  if (event.ctrlKey || Math.abs(event.deltaX) >= Math.abs(event.deltaY)) {
    return null;
  }
  if (!stripOverflow(g).overflows) {
    return null;
  }
  switch (event.deltaMode) {
    case WheelEvent.DOM_DELTA_LINE:
      return event.deltaY * WHEEL_LINE_WIDTH;
    case WheelEvent.DOM_DELTA_PAGE:
      return event.deltaY * g.clientWidth;
    default:
      return event.deltaY;
  }
}

/**
 * Lets the mouse wheel scroll the given horizontally scrolling element sideways, see
 * {@link wheelScrollDelta}.
 *
 * <p>The listener is registered non-passive, since it cancels each event it handles: neither the
 * page nor a scrolling ancestor moves with the element. A React `onWheel` handler is passive
 * and cannot do that. The offset is set directly, without an animation of its own.</p>
 *
 * @param element The horizontally scrolling element, `null` while there is none.
 */
export function useWheelScroll(element: HTMLElement | null): void {
  useEffect(() => {
    if (!element) {
      return;
    }
    const onWheel = (event: WheelEvent) => {
      const g = { scrollLeft: element.scrollLeft, clientWidth: element.clientWidth, scrollWidth: element.scrollWidth };
      const delta = wheelScrollDelta(event, g);
      if (delta === null) {
        return;
      }
      event.preventDefault();
      const scrollLeft = clamp(g, g.scrollLeft + delta);
      if (Math.abs(scrollLeft - g.scrollLeft) > EPSILON) {
        element.scrollLeft = scrollLeft;
      }
    };
    element.addEventListener('wheel', onWheel, { passive: false });
    return () => element.removeEventListener('wheel', onWheel);
  }, [element]);
}

/** The geometry of the given strip element. */
function geometryOf(list: HTMLElement): StripGeometry {
  return { scrollLeft: list.scrollLeft, clientWidth: list.clientWidth, scrollWidth: list.scrollWidth };
}

/** The extent of the given element in the scrolled content of the given strip element. */
function extentOf(list: HTMLElement, element: Element): StripExtent {
  const origin = list.getBoundingClientRect().left + list.clientLeft - list.scrollLeft;
  const box = element.getBoundingClientRect();
  return { start: box.left - origin, end: box.right - origin };
}

/** Whether the user asked for reduced motion: then no scroll is animated. */
function prefersReducedMotion(): boolean {
  return typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

/** Scrolls the given strip element to the given offset, animated unless {@link prefersReducedMotion}. */
function scrollStripTo(list: HTMLElement, scrollLeft: number, smooth: boolean): void {
  if (Math.abs(scrollLeft - list.scrollLeft) <= EPSILON) {
    return;
  }
  if (typeof list.scrollTo === 'function') {
    list.scrollTo({ left: scrollLeft, behavior: smooth && !prefersReducedMotion() ? 'smooth' : 'auto' });
  } else {
    list.scrollLeft = scrollLeft;
  }
}

/** What {@link useScrollStrip} needs to know about the strip. */
export interface ScrollStripOptions {
  /**
   * Identifies the element to keep in view, e.g. the ID of the selected tab. Each change reveals
   * the element {@link target} finds.
   */
  revealKey?: unknown;

  /** Finds the element to keep in view inside the strip element, or none. */
  target?: (list: HTMLElement) => Element | null;

  /**
   * The widths the elements laid over the ends of the strip element currently cover (its scroll
   * buttons); a reveal keeps the element clear of them. None by default.
   */
  insets?: (list: HTMLElement) => StripInsets;
}

/** The result of {@link useScrollStrip}. */
export interface ScrollStrip extends StripOverflow {
  /** The ref to put on the horizontally scrolling element. */
  listRef: (element: HTMLElement | null) => void;

  /** Scrolls the strip by one page towards the given edge (animated). */
  scrollPage: (edge: StripEdge) => void;

  /**
   * Scrolls the strip, and only the strip, so that the given element in it is fully visible and not
   * covered by an overlay at an end ({@link ScrollStripOptions.insets}).
   */
  reveal: (element: Element, smooth?: boolean) => void;
}

const NO_OVERFLOW: StripOverflow = { overflows: false, canScrollStart: false, canScrollEnd: false };

/**
 * A horizontally scrolling strip, as the tab strip uses it.
 *
 * <p>Tracks whether and in which directions content is hidden ({@link StripOverflow}), through the
 * scroll events of the scrolling element and a resize observer on it and its children; the tab
 * strip shows a scroll button over each end with hidden content from it, and
 * {@link ScrollStrip.scrollPage} scrolls by one page.</p>
 *
 * <p>Keeps the element given by {@link ScrollStripOptions.target} in view: on mount, whenever
 * {@link ScrollStripOptions.revealKey} changes, and whenever the space or the content of the strip
 * changes - the scrolling element resizes (the container resized, a hidden host shown) or its
 * children do (added, removed, relabelled).</p>
 *
 * <p>Revealing sets the scroll offset of the strip itself, never through
 * {@link Element.scrollIntoView}, which would scroll every scrolling ancestor as well.</p>
 *
 * <p>The mouse wheel scrolls the strip sideways while its content overflows
 * ({@link useWheelScroll}).</p>
 */
export function useScrollStrip({ revealKey, target, insets }: ScrollStripOptions = {}): ScrollStrip {
  const [list, setList] = useState<HTMLElement | null>(null);
  const [overflow, setOverflow] = useState<StripOverflow>(NO_OVERFLOW);
  const targetRef = useRef(target);
  targetRef.current = target;
  const insetsRef = useRef(insets);
  insetsRef.current = insets;
  useWheelScroll(list);

  const update = useCallback((element: HTMLElement) => {
    const next = stripOverflow(geometryOf(element));
    setOverflow(prev =>
      prev.overflows === next.overflows && prev.canScrollStart === next.canScrollStart
        && prev.canScrollEnd === next.canScrollEnd ? prev : next);
  }, []);

  const reveal = useCallback((element: Element, smooth = false) => {
    if (!list || !list.contains(element)) {
      return;
    }
    const covered = insetsRef.current?.(list) ?? NO_INSETS;
    scrollStripTo(list, revealScrollLeft(geometryOf(list), extentOf(list, element), covered), smooth);
    update(list);
  }, [list, update]);

  const revealTarget = useCallback((smooth: boolean) => {
    if (!list) {
      return;
    }
    const element = targetRef.current?.(list);
    if (element) {
      reveal(element, smooth);
    } else {
      update(list);
    }
  }, [list, reveal, update]);

  useEffect(() => {
    if (!list) {
      return;
    }
    const onScroll = () => update(list);
    list.addEventListener('scroll', onScroll, { passive: true });
    if (typeof ResizeObserver === 'undefined') {
      return () => list.removeEventListener('scroll', onScroll);
    }
    // The width of the scrolling element changes only with the space of the strip, never by
    // scrolling: each change is one to reveal the target for.
    const resize = new ResizeObserver(() => revealTarget(false));
    const observeAll = () => {
      resize.disconnect();
      resize.observe(list);
      for (const child of Array.from(list.children)) {
        resize.observe(child);
      }
    };
    observeAll();
    // Children coming and going change the content width without resizing any observed element.
    const children = new MutationObserver(observeAll);
    children.observe(list, { childList: true });
    return () => {
      list.removeEventListener('scroll', onScroll);
      resize.disconnect();
      children.disconnect();
    };
  }, [list, update, revealTarget]);

  // The first reveal of a strip jumps, a later one (a selection made by the user) glides.
  const revealed = useRef(false);
  useLayoutEffect(() => {
    if (!list) {
      revealed.current = false;
      return;
    }
    revealTarget(revealed.current);
    revealed.current = true;
  }, [list, revealKey, revealTarget]);

  const scrollPage = useCallback((edge: StripEdge) => {
    if (list) {
      scrollStripTo(list, pageScrollLeft(geometryOf(list), edge), true);
    }
  }, [list]);

  return { ...overflow, listRef: setList, scrollPage, reveal };
}
