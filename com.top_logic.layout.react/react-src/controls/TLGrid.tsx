import { React, useTLState, rootClassName } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { responsiveColumns } from './gridColumns';
import { GAPS, useItems } from './items';

/**
 * The gap of each step, the same as the rules of tl-grid in the design system read (layout.css); the column template
 * computes with it. Kept equal to the stylesheet by a test of the package (engine-classes.test.mjs).
 */
const GAP_TOKEN: Record<string, string> = {
  compact: 'var(--tl-space-sm)',
  default: 'var(--tl-space-md)',
  loose: 'var(--tl-space-lg)',
};

/**
 * A CSS Grid container with responsive column support.
 *
 * State:
 * - columns: number  (fixed column count, default: null)
 * - minColumnWidth: string  (e.g. "16rem", triggers auto-fit)
 * - maxColumns: number  (upper bound for the auto-fit column count, default: null - unbounded)
 * - gap: "compact" | "default" | "loose"  (default: "default")
 * - maxWidth: string  (CSS length the grid is bounded to, centered in its container; default:
 *   null - the width the container offers)
 * - itemClass: string  (CSS class of a wrapper around each child, default: null - no wrapper)
 * - children: ChildDescriptor[]
 * - selectable, itemKeys, selected, multiSelect: the selection among the items (see items.tsx)
 * - hidden: boolean (default: false) - the grid is not displayed and takes no place in its
 *   container, not even a gap
 */
const TLGrid: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();

  const columns = state.columns as number | null;
  const minColumnWidth = state.minColumnWidth as string | null;
  const maxColumns = state.maxColumns as number | null;
  const gap = GAPS.has(state.gap as string) ? (state.gap as string) : 'default';
  const maxWidth = (state.maxWidth as string) ?? null;
  const items = useItems(state);

  const style: React.CSSProperties = {};
  if (minColumnWidth) {
    style.gridTemplateColumns =
      responsiveColumns('auto-fit', minColumnWidth, maxColumns, GAP_TOKEN[gap] ?? GAP_TOKEN.default);
  } else if (columns) {
    style.gridTemplateColumns = `repeat(${columns}, 1fr)`;
  }
  if (maxWidth) {
    // Only the bound itself is a length; that it is centered is the rule the class carries.
    style.maxWidth = maxWidth;
  }
  if (state.hidden === true) {
    style.display = 'none';
  }

  const className = rootClassName(state, 'tl-grid', `tl-grid--gap-${gap}`, maxWidth && 'tl-bounded');

  return (
    <div id={controlId} {...items.containerProps} className={className} style={style}>
      {items.content}
    </div>
  );
};

export default TLGrid;
