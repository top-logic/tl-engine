/**
 * Which of the fixed columns of a table stay fixed in the width the table has.
 *
 * A table fixes columns at both edges: the frozen columns the user chose stick to the start, the
 * pinned columns (the commands of a row) stick to the end, and the selection column sticks to the
 * start with the frozen ones. In a narrow table - a phone, a narrow pane, a narrow window - these
 * can cover the whole width, and the columns scrolling between them are never seen. So the fixed
 * columns together take at most {@link MAX_FIXED_SHARE} of the width the table shows; beyond that,
 * columns are released from fixing and scroll with the others:
 *
 * 1. the frozen columns, the last one first - they are data the user can scroll back to;
 * 2. then the pinned columns, the first one first, except the last one, whose heading carries the
 *    column button and which ends the row.
 *
 * The selection column stays fixed: it is narrow and selects the row whose cells scrolled away.
 * Nothing is remembered: the frozen columns the user chose stay the ones the server keeps, and a
 * wider table fixes them again.
 */

/** The greatest share of the visible width of a table its fixed columns take together. */
export const MAX_FIXED_SHARE = 0.5;

/** What the decision needs to know of a column. */
export interface FixedColumn {
  /** The width of the column in pixels. */
  width: number;

  /** Whether the column is pinned to the end of the table. */
  pinnedEnd?: boolean;
}

/** The fixed columns a table shows in its current width. */
export interface FixedLayout {
  /** How many of the leading columns stay frozen. */
  frozenCount: number;

  /** How many of the pinned columns, counted from the first one, scroll with the others. */
  releasedPins: number;
}

/**
 * The fixed columns of a table that are shown fixed.
 *
 * @param columns The displayed columns in display order, the pinned ones at the end.
 * @param frozenCount The number of leading columns the user froze.
 * @param selectionWidth The width of the selection column fixed at the start, 0 when there is none or it
 *        is not fixed.
 * @param viewWidth The width the table shows; 0 while it is not known, which releases nothing.
 */
export function fixedLayout(columns: FixedColumn[], frozenCount: number, selectionWidth: number,
    viewWidth: number): FixedLayout {
  const pinned = columns.filter((column) => column.pinnedEnd).map((column) => column.width);
  let frozen = Math.max(0, Math.min(frozenCount, columns.length - pinned.length));
  let releasedPins = 0;
  if (viewWidth <= 0) {
    return { frozenCount: frozen, releasedPins };
  }
  const limit = viewWidth * MAX_FIXED_SHARE;
  let fixedWidth = selectionWidth
    + columns.slice(0, frozen).reduce((sum, column) => sum + column.width, 0)
    + pinned.reduce((sum, width) => sum + width, 0);
  while (fixedWidth > limit && frozen > 0) {
    frozen--;
    fixedWidth -= columns[frozen].width;
  }
  while (fixedWidth > limit && releasedPins < pinned.length - 1) {
    fixedWidth -= pinned[releasedPins];
    releasedPins++;
  }
  return { frozenCount: frozen, releasedPins };
}
