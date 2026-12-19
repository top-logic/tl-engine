/**
 * The cursor of a list driven by the keyboard and the pointer alike: where the keys of a list box
 * take it, and when the pointer takes it over.
 *
 * A control keeps the position of its cursor itself; the functions here hold only the rules, so that
 * every list moves alike.
 */
import { useCallback, useRef } from 'react';

/** The keys moving the cursor of a list. */
export type ListCursorKey = 'ArrowUp' | 'ArrowDown' | 'PageUp' | 'PageDown' | 'Home' | 'End';

const CURSOR_KEYS: ReadonlySet<string> = new Set(['ArrowUp', 'ArrowDown', 'PageUp', 'PageDown', 'Home', 'End']);

/** Whether the given key moves the cursor of a list. */
export function isListCursorKey(key: string): key is ListCursorKey {
  return CURSOR_KEYS.has(key);
}

/**
 * The position the given key takes the cursor of a list to.
 *
 * The cursor stops at the first and at the last row instead of wrapping around, so that the user
 * sees where the list ends. Without a cursor (`-1`), a key going down starts at the first row and
 * ArrowUp at the last one.
 *
 * @param key The key pressed.
 * @param current The row of the cursor, `-1` for none.
 * @param rowCount The number of rows of the list.
 * @param pageSize The number of rows PageUp and PageDown move by.
 * @returns The row of the cursor after the key, `-1` in an empty list.
 */
export function moveListCursor(key: ListCursorKey, current: number, rowCount: number, pageSize: number): number {
  if (rowCount <= 0) return -1;
  const last = rowCount - 1;
  const page = Math.max(1, pageSize);
  switch (key) {
    case 'Home':
      return 0;
    case 'End':
      return last;
    case 'ArrowDown':
      return Math.min(current + 1, last);
    case 'ArrowUp':
      return current < 0 ? last : Math.max(current - 1, 0);
    case 'PageDown':
      return Math.min(current + page, last);
    case 'PageUp':
      return Math.max(Math.max(current, 0) - page, 0);
  }
}

/**
 * The number of rows PageUp and PageDown move the cursor of the given scrolling list by: the rows
 * fully visible, less one, so that the row the cursor left stays in view.
 *
 * @param list The scrolling element, `null` if the list is not rendered.
 * @param row One row of the list, `null` if it has none.
 */
export function listPageSize(list: HTMLElement | null, row: HTMLElement | null): number {
  const rowHeight = row?.offsetHeight ?? 0;
  const listHeight = list?.clientHeight ?? 0;
  if (rowHeight <= 0 || listHeight <= 0) return DEFAULT_PAGE_SIZE;
  return Math.max(1, Math.floor(listHeight / rowHeight) - 1);
}

/** The page of a list whose rows cannot be measured. */
const DEFAULT_PAGE_SIZE = 10;

/**
 * Tells a pointer that was moved from one the list was moved under.
 *
 * A list scrolling under a resting pointer - as it does when the keyboard moves the cursor out of
 * view - makes the browser report the pointer over the row that arrived below it. A list following
 * such a report would throw the cursor back to the pointer in the middle of a keyboard navigation.
 * The returned function answers for a pointer event over a row whether the pointer itself has moved
 * since the event before; only then the pointer takes the cursor.
 */
export function usePointerMoved(): (event: { clientX: number; clientY: number }) => boolean {
  const lastRef = useRef<{ x: number; y: number } | null>(null);
  return useCallback((event) => {
    const last = lastRef.current;
    lastRef.current = { x: event.clientX, y: event.clientY };
    // The first event tells only where the pointer rests.
    return last !== null && (last.x !== event.clientX || last.y !== event.clientY);
  }, []);
}
