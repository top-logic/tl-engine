/**
 * The size of an element as state, for a control that chooses its arrangement by the room its own element has rather
 * than by the size of the browser window: in a narrow dialog or a sidebar of a wide window the room is small as well.
 */
import React from 'react';

/**
 * The width of the element in pixels (its border box, `offsetWidth`), measured before the first paint and again
 * whenever the element changes its size.
 *
 * An element that is not laid out (not yet mounted, hidden, in an environment without layout) measures `0`; a caller
 * deciding by the width treats `0` as "not known".
 *
 * @param ref The element to measure.
 */
export function useElementWidth(ref: React.RefObject<HTMLElement | null>): number {
  const [width, setWidth] = React.useState(0);
  React.useLayoutEffect(() => {
    const element = ref.current;
    if (!element) {
      return undefined;
    }
    const measure = () => {
      const next = element.offsetWidth;
      setWidth((previous) => (previous === next ? previous : next));
    };
    measure();
    if (typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, [ref]);
  return width;
}

/**
 * The visible height of the element in pixels (its padding box, `clientHeight`: for a scrolling element the height of
 * the part it shows), measured before the first paint and again whenever the element changes its size, while
 * measuring is active.
 *
 * An element that is not laid out, and an element while measuring is not active, measures `0`.
 *
 * @param ref The element to measure.
 * @param active Whether the height is needed; the hook observes the element only then.
 */
export function useElementHeight(ref: React.RefObject<HTMLElement | null>, active = true): number {
  const [height, setHeight] = React.useState(0);
  React.useLayoutEffect(() => {
    const element = ref.current;
    if (!active || !element) {
      setHeight(0);
      return undefined;
    }
    const measure = () => {
      const next = element.clientHeight;
      setHeight((previous) => (previous === next ? previous : next));
    };
    measure();
    if (typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, [ref, active]);
  return height;
}

/**
 * Whether the element has more content than the height it shows, so that the user scrolls it: measured before the first
 * paint and again whenever the element changes its size. The content is expected to stay the same while the component
 * is mounted.
 *
 * An element that is not laid out does not scroll.
 *
 * @param ref The element to measure, a scroll container.
 */
export function useScrollsVertically(ref: React.RefObject<HTMLElement | null>): boolean {
  const [scrolls, setScrolls] = React.useState(false);
  const height = useElementHeight(ref);
  React.useLayoutEffect(() => {
    const element = ref.current;
    setScrolls(element != null && element.scrollHeight > element.clientHeight);
  }, [ref, height]);
  return scrolls;
}
