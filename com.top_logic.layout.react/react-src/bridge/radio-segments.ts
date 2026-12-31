import { useCallback, useRef } from 'react';
import type React from 'react';

/**
 * The radio pattern of a bar of segments: the arrows move the selection - right and down to the next
 * segment, left and up to the previous one - and wrap around at the ends.
 *
 * <p>For an arrow key, consumes the event (no outer scope takes it) and returns the index of the segment the
 * selection moves to, counted from {@code selected}; for any other key it leaves the event alone and returns
 * {@code null}. Focusing the segment and choosing it is the caller's.</p>
 *
 * @param selected the index of the selected segment, negative where none is: a step forward then reaches the first
 *                 segment, a step back the last one
 * @param count the number of segments
 */
export function radioArrowTarget(event: React.KeyboardEvent, selected: number, count: number): number | null {
  let step: number;
  if (event.key === 'ArrowRight' || event.key === 'ArrowDown') {
    step = 1;
  } else if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') {
    step = -1;
  } else {
    return null;
  }
  event.preventDefault();
  event.stopPropagation();
  const from = selected < 0 ? (step > 0 ? -1 : 0) : selected;
  return (from + step + count) % count;
}

/** What {@link useRadioSegments} needs to know about the segments. */
export interface RadioSegmentsOptions {
  /** The number of segments, those of all bars of the field together. */
  count: number;

  /** The index of the selected segment, negative while none is. */
  selected: number;

  /** Whether the segments are radios: `false` for a field taking several values, whose segments are toggles. */
  radio: boolean;

  /** Whether the field is disabled: then no key moves the selection. */
  disabled: boolean;

  /** Selects the segment of the given index. */
  onSelect: (index: number) => void;
}

/** The result of {@link useRadioSegments}. */
export interface RadioSegments {
  /** Receives the element of the segment of the given index. */
  setSegment: (index: number, element: HTMLElement | null) => void;

  /** The `tabIndex` of the segment of the given index. */
  tabIndexOf: (index: number) => number;

  /** The key handler of the element around all segments. */
  onKeyDown: (event: React.KeyboardEvent) => void;
}

/**
 * The keyboard operation of a choice field shown as segments, in one bar or in one bar per group of options.
 *
 * <p>The segments of a field taking one value are the radios of one group, across all its bars: exactly one of them
 * is reachable by Tab, the selected one or else the first, and the arrow keys move focus and selection on from there
 * (see {@link radioArrowTarget}). The segments of a field taking several values are toggles, each a tab stop of its
 * own.</p>
 *
 * <p>The focus moves without scrolling: the bar reveals the focused segment by itself (useScrollStrip), a focus
 * scrolling into view would scroll every ancestor as well.</p>
 */
export function useRadioSegments({ count, selected, radio, disabled, onSelect }: RadioSegmentsOptions): RadioSegments {
  const elements = useRef<(HTMLElement | null)[]>([]);

  const setSegment = useCallback((index: number, element: HTMLElement | null) => {
    elements.current[index] = element;
  }, []);

  const onKeyDown = useCallback((event: React.KeyboardEvent) => {
    if (!radio || disabled || count === 0) return;
    const next = radioArrowTarget(event, selected, count);
    if (next === null) return;
    elements.current[next]?.focus({ preventScroll: true });
    onSelect(next);
  }, [radio, disabled, count, selected, onSelect]);

  const tabStop = selected < 0 ? 0 : selected;
  const tabIndexOf = (index: number) => (!radio || index === tabStop ? 0 : -1);

  return { setSegment, tabIndexOf, onKeyDown };
}
