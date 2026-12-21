/**
 * Marking several items of a list before acting on them together.
 *
 * The gesture is the one of a file manager or a list box allowing several selections: Ctrl or Cmd
 * with a click (or Ctrl + Space on the item under the keyboard cursor) toggles the mark of one item,
 * Shift with a click or an arrow key marks the range from an anchor to the item reached. A control
 * decides what marking means - in a select, the marked options are taken together, the field's
 * value stays untouched until then -; {@link useListMarking} holds only the marks and the rules of
 * the gesture, so that every control offering it marks alike.
 *
 * The hook addresses items by a key of their own, not by their position: a list narrowed by a
 * search keeps the marks of the items it no longer shows, and an item keeps its mark when it shows
 * up again. A range runs over the items listed at the time, in their listed order: the caller passes
 * their keys at every render.
 *
 * A range is extended step by step: each step marks the items between the origin of the range and
 * the item reached, on top of the marks that existed when the range started. Going back towards the
 * origin therefore unmarks what the range itself had marked, as a range of a text or a table does. A
 * range ends when an item is toggled, when the caller ends it ({@link ListMarking.endRange}, e.g. on
 * a cursor move without Shift), and when the listed items change; the next step then starts a new
 * range on top of all current marks.
 *
 * The anchor ({@link ListMarking.anchor}) is the item a range started from, or the item toggled
 * last; a caller starting a range with the pointer starts it there, a caller starting it with the
 * keyboard starts it at the cursor.
 */

import { useCallback, useMemo, useRef, useState } from 'react';
import { isCommandKeyHeld } from './platform';

/** What a click with a modifier key does to the marks: Ctrl (⌘ on an Apple platform) toggles, Shift marks a range. */
export type MarkGesture = 'toggle' | 'range';

/**
 * The marking gesture of a click with the given modifier keys, `null` for a click without one, which
 * the caller handles as its plain click.
 */
export function markGestureOf(event: { ctrlKey: boolean; metaKey: boolean; shiftKey: boolean }): MarkGesture | null {
  if (isCommandKeyHeld(event)) return 'toggle';
  if (event.shiftKey) return 'range';
  return null;
}

/** The marks of a list and the gesture marking them, as {@link useListMarking} keeps them. */
export interface ListMarking {

  /** The keys of the marked items, also those not listed at the moment. */
  readonly marked: ReadonlySet<string>;

  /** The number of marked items, also of those not listed at the moment. */
  readonly count: number;

  /**
   * The key of the item a range starts from by default: the origin of the last range or the item
   * toggled last; `null` before either.
   */
  readonly anchor: string | null;

  /** Whether the item with the given key is marked. */
  isMarked(key: string): boolean;

  /**
   * Toggles the mark of the item with the given key, which becomes the anchor. Ends the current
   * range.
   */
  toggle(key: string): void;

  /**
   * Marks the range of listed items from the origin of the current range to the item with the given
   * key, on top of the marks that existed when the range started.
   *
   * @param to
   *        The key of the item the range reaches. An item not listed marks nothing.
   * @param origin
   *        The key of the item a new range starts from, if there is no current range: the first step
   *        after {@link toggle}, {@link endRange} or {@link clear}, and after the listed items have
   *        changed. An origin that is not listed starts the range at `to`.
   */
  extend(to: string, origin: string): void;

  /** Ends the current range; its marks stay. The next {@link extend} starts a new one. */
  endRange(): void;

  /**
   * A click with a modifier on the item with the given key (see {@link markGestureOf}): toggles its
   * mark, or marks the range to it, a new range starting at the {@link anchor}, else at the cursor,
   * else at the item itself.
   *
   * @param cursor The key of the item under the keyboard cursor, `null` for none.
   */
  click(key: string, gesture: MarkGesture, cursor: string | null): void;

  /**
   * The keyboard cursor moved from one item to another: with Shift, the range from the item the
   * cursor stood on when Shift was first pressed reaches the new item ({@link extend}); without, the
   * range ends and the marks stay.
   *
   * @param from The key of the item the cursor left, `null` for none or one that cannot be marked.
   * @param to The key of the item the cursor reached, `null` for none or one that cannot be marked,
   *        which leaves the marks as they are.
   * @param range Whether Shift is pressed.
   */
  move(from: string | null, to: string | null, range: boolean): void;

  /** Keeps the marks of the items the given predicate accepts and drops the others. Ends the current range. */
  retain(keep: (key: string) => boolean): void;

  /** Drops all marks and the anchor. */
  clear(): void;

  /**
   * The marked keys among the given ones, in their order: e.g. the keys of all items of the list,
   * so that the marked items are taken in the order of the list rather than in the order of marking.
   * A marked key not among them is left out.
   */
  markedIn(order: readonly string[]): string[];
}

/** The range being extended. */
interface Range {

  /** The key of the item the range starts from. */
  origin: string;

  /** The marks when the range started. */
  base: ReadonlySet<string>;

  /** The keys of the items listed when the range started; a change of them ends the range. */
  keys: readonly string[];
}

/** Everything the hook keeps. */
interface Marks {
  marked: ReadonlySet<string>;
  anchor: string | null;
  range: Range | null;
}

const NO_MARKS: Marks = { marked: new Set(), anchor: null, range: null };

/** Whether both lists hold the same keys in the same order. */
function sameKeys(a: readonly string[], b: readonly string[]): boolean {
  return a === b || (a.length === b.length && a.every((key, index) => key === b[index]));
}

/**
 * Keeps the marks of the items of a list, see the module documentation.
 *
 * @param keys The keys of the items listed at the moment, in their listed order.
 */
export function useListMarking(keys: readonly string[]): ListMarking {
  const [marks, setMarks] = useState<Marks>(NO_MARKS);

  // The operations read and write the marks at once, so that several of them in one event handler see
  // each other's effect; the state only renders them.
  const marksRef = useRef(marks);
  const keysRef = useRef(keys);
  keysRef.current = keys;

  const update = useCallback((change: (before: Marks) => Marks) => {
    const after = change(marksRef.current);
    if (after !== marksRef.current) {
      marksRef.current = after;
      setMarks(after);
    }
  }, []);

  const isMarked = useCallback((key: string) => marksRef.current.marked.has(key), []);

  const toggle = useCallback((key: string) => {
    update((before) => {
      const marked = new Set(before.marked);
      if (!marked.delete(key)) {
        marked.add(key);
      }
      return { marked, anchor: key, range: null };
    });
  }, [update]);

  const extend = useCallback((to: string, origin: string) => {
    const listed = keysRef.current;
    const end = listed.indexOf(to);
    if (end < 0) return;
    update((before) => {
      let range = before.range;
      if (range === null || !sameKeys(range.keys, listed) || listed.indexOf(range.origin) < 0) {
        range = { origin: listed.indexOf(origin) < 0 ? to : origin, base: before.marked, keys: listed };
      }
      const start = listed.indexOf(range.origin);
      const marked = new Set(range.base);
      for (let index = Math.min(start, end); index <= Math.max(start, end); index++) {
        marked.add(listed[index]);
      }
      return { marked, anchor: range.origin, range };
    });
  }, [update]);

  const endRange = useCallback(() => {
    update((before) => (before.range === null ? before : { ...before, range: null }));
  }, [update]);

  const click = useCallback((key: string, gesture: MarkGesture, cursor: string | null) => {
    if (gesture === 'toggle') {
      toggle(key);
    } else {
      extend(key, marksRef.current.anchor ?? cursor ?? key);
    }
  }, [toggle, extend]);

  const move = useCallback((from: string | null, to: string | null, range: boolean) => {
    if (!range) {
      endRange();
    } else if (to !== null) {
      extend(to, from ?? to);
    }
  }, [extend, endRange]);

  const retain = useCallback((keep: (key: string) => boolean) => {
    update((before) => {
      const marked = new Set([...before.marked].filter(keep));
      if (marked.size === before.marked.size && before.range === null) return before;
      return { marked, anchor: before.anchor, range: null };
    });
  }, [update]);

  const clear = useCallback(() => {
    update((before) => (before === NO_MARKS ? before : NO_MARKS));
  }, [update]);

  const markedIn = useCallback(
    (order: readonly string[]) => order.filter((key) => marksRef.current.marked.has(key)),
    []
  );

  return useMemo(() => ({
    marked: marks.marked,
    count: marks.marked.size,
    anchor: marks.anchor,
    isMarked,
    toggle,
    extend,
    endRange,
    click,
    move,
    retain,
    clear,
    markedIn,
  }), [marks, isMarked, toggle, extend, endRange, click, move, retain, clear, markedIn]);
}
