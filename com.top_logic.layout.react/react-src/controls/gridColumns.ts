/** How a grid treats the columns it has no item for: `auto-fit` collapses them, `auto-fill` keeps them empty. */
export type ColumnRepeat = 'auto-fit' | 'auto-fill';

/**
 * The column template (`grid-template-columns`) of a grid placing as many equally wide columns as fit into its width.
 *
 * @param repeat What happens to columns without item.
 * @param minWidth The CSS length a column has at least. In a grid narrower than that, the columns take the width of
 *   the grid instead of overflowing it.
 * @param maxColumns The greatest number of columns, `null` for no upper bound.
 * @param gap The distance between two columns as the stylesheet of the grid sets it, a CSS length.
 */
export function responsiveColumns(repeat: ColumnRepeat, minWidth: string, maxColumns: number | null,
  gap: string): string {
  const cappedMin = `min(${minWidth}, 100%)`;
  if (!maxColumns) {
    return `repeat(${repeat}, minmax(${cappedMin}, 1fr))`;
  }
  // Raise the column minimum to the width a row of maxColumns columns leaves for one of them (the gaps between them
  // taken off the width of the grid), so that the grid never places more than maxColumns columns while it still drops
  // columns as it narrows.
  const maxColumnsMin = `calc((100% - ${maxColumns - 1} * ${gap}) / ${maxColumns})`;
  return `repeat(${repeat}, minmax(max(${cappedMin}, ${maxColumnsMin}), 1fr))`;
}
