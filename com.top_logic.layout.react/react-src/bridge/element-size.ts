/**
 * The size of an element as state, for a control that chooses its arrangement by the room its own element has rather
 * than by the size of the browser window: in a narrow dialog or a sidebar of a wide window the room is small as well.
 */
import React from 'react';

/** The element a measurement observes, with the observer reporting its size changes. */
interface Observation {
  readonly element: HTMLElement;
  /** `null` in an environment without `ResizeObserver`. */
  readonly observer: ResizeObserver | null;
}

/**
 * A value measured at the element the given ref currently holds: before the paint that follows a render of the
 * component, and whenever the element changes its size. When the component renders another element into the ref, or
 * renders one only later, that element is measured and observed, and the former one is released.
 *
 * The render caused by a measured value is not measured in turn: an arrangement that changes the very size it is
 * chosen by would otherwise render without end. The observer reports such a change.
 *
 * @param ref The element to measure.
 * @param measure Reads the value from the element. May be another function in each render.
 * @param unmeasured The value while there is no element and while measuring is not active.
 * @param active Whether the value is needed; the hook measures and observes the element only then.
 */
export function useElementMeasurement<T extends number | boolean>(ref: React.RefObject<HTMLElement | null>,
  measure: (element: HTMLElement) => T, unmeasured: T, active = true): T {
  const [value, setValue] = React.useState<T>(unmeasured);
  const observation = React.useRef<Observation | null>(null);
  const latestMeasure = React.useRef(measure);
  const latestValue = React.useRef(unmeasured);
  const renderedByMeasurement = React.useRef(false);

  // After every render: a ref does not tell when it holds another element.
  React.useLayoutEffect(() => {
    latestMeasure.current = measure;
    const update = (next: T) => {
      if (next !== latestValue.current) {
        latestValue.current = next;
        renderedByMeasurement.current = true;
        setValue(() => next);
      }
    };

    const ownRender = renderedByMeasurement.current;
    renderedByMeasurement.current = false;

    const element = active ? ref.current : null;
    const elementChanged = element !== (observation.current?.element ?? null);
    if (elementChanged) {
      observation.current?.observer?.disconnect();
      observation.current = null;
      if (element) {
        const observer = typeof ResizeObserver === 'undefined' ? null
          : new ResizeObserver(() => update(latestMeasure.current(element)));
        observer?.observe(element);
        observation.current = { element, observer };
      }
    }
    if (elementChanged || !ownRender) {
      update(element ? measure(element) : unmeasured);
    }
  });

  React.useLayoutEffect(() => () => {
    observation.current?.observer?.disconnect();
    observation.current = null;
  }, []);

  return value;
}

const borderBoxWidth = (element: HTMLElement): number => element.offsetWidth;

const visibleHeight = (element: HTMLElement): number => element.clientHeight;

const hasHiddenHeight = (element: HTMLElement): boolean => element.scrollHeight > element.clientHeight;

/** A track of a laid out grid, as the computed style lists it. */
const PIXEL_TRACK = /^(\d+(?:\.\d+)?)px$/;

/** The width of the widest column of the element, see {@link useColumnWidth}. */
function widestColumn(element: HTMLElement): number {
  const width = element.offsetWidth;
  if (width === 0) {
    return 0;
  }
  const style = getComputedStyle(element);
  if (style.display !== 'grid' && style.display !== 'inline-grid') {
    return width;
  }
  const widest = Math.max(0, ...style.gridTemplateColumns.split(/\s+/)
    .map(track => Number(PIXEL_TRACK.exec(track)?.[1] ?? 0)));
  return widest > 0 ? widest : width;
}

/**
 * The width of the element in pixels (its border box, `offsetWidth`), measured as described at
 * {@link useElementMeasurement}.
 *
 * An element that is not laid out (not yet mounted, hidden, in an environment without layout) measures `0`; a caller
 * deciding by the width treats `0` as "not known".
 *
 * @param ref The element to measure.
 */
export function useElementWidth(ref: React.RefObject<HTMLElement | null>): number {
  return useElementMeasurement(ref, borderBoxWidth, 0);
}

/**
 * The visible height of the element in pixels (its padding box, `clientHeight`: for a scrolling element the height of
 * the part it shows), measured as described at {@link useElementMeasurement}, while measuring is active.
 *
 * An element that is not laid out, and an element while measuring is not active, measures `0`.
 *
 * @param ref The element to measure.
 * @param active Whether the height is needed; the hook observes the element only then.
 */
export function useElementHeight(ref: React.RefObject<HTMLElement | null>, active = true): number {
  return useElementMeasurement(ref, visibleHeight, 0, active);
}

/**
 * The width in pixels of the widest column the grid element lays out, measured as described at
 * {@link useElementMeasurement}. The columns are the ones the browser shows: a track `auto-fit` collapses has no width.
 * An element that is no grid is a single column of its own width.
 *
 * A change of the number of columns that leaves the size of the element as it is, is seen with the next render of the
 * component only.
 *
 * An element that is not laid out, and an element while measuring is not active, measures `0`; a caller deciding by the
 * width treats `0` as "not known".
 *
 * @param ref The element to measure.
 * @param active Whether the width is needed; the hook observes the element only then.
 */
export function useColumnWidth(ref: React.RefObject<HTMLElement | null>, active = true): number {
  return useElementMeasurement(ref, widestColumn, 0, active);
}

/**
 * Whether the element has more content than the height it shows, so that the user scrolls it, measured as described at
 * {@link useElementMeasurement}. A change of the content that neither comes with a render of the component nor changes
 * the size of the element is not noticed.
 *
 * An element that is not laid out does not scroll.
 *
 * @param ref The element to measure, a scroll container.
 */
export function useScrollsVertically(ref: React.RefObject<HTMLElement | null>): boolean {
  return useElementMeasurement(ref, hasHiddenHeight, false);
}
