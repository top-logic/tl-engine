import { React, useTLState, useFillHost, FillProvider, HeadOffer, rootClassName, useChildStates, useFieldLabelProps, useOfferedHead } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { GAPS, useItems } from './items';

/** The distributions of the free space that leave the first child at the start. */
const STARTS_AT_EDGE = new Set(['start', 'space-between']);

/** No children, see {@link useChildStates}. */
const NO_CHILDREN: readonly unknown[] = [];

/**
 * The ID of the first child that is displayed, empty for none.
 */
function firstDisplayed(children: readonly unknown[], states: readonly Record<string, unknown>[]): string {
  const ids = children.map(child => (child as { controlId?: string } | null)?.controlId).filter(id => id !== undefined);
  return ids.find((_id, i) => states[i]?.hidden !== true) ?? '';
}

/**
 * A flexbox container that arranges children with consistent spacing.
 *
 * State:
 * - direction: "column" | "row"  (default: "column")
 * - gap: "compact" | "default" | "loose"  (default: "default")
 * - align: "start" | "center" | "end" | "stretch" | "baseline"  (default: "stretch")
 * - justify: "start" | "center" | "end" | "space-between" | "space-around" | "space-evenly"
 *   (default: "start") - how the free space along the direction is distributed
 * - wrap: boolean  (default: false)
 * - growFirst: boolean  (default: false) — first child fills the main axis
 * - fill: boolean  (default: false) - the stack takes the height its container offers, whatever
 *   its children need; with justify, its children stand in the middle or at the end of that space
 * - maxWidth: string - CSS length the stack is bounded to, centered in its container
 *   (default: null - the width the container offers)
 * - itemClass: string - CSS class of a wrapper around each child (default: null - no wrapper)
 * - children: ChildDescriptor[]
 * - selectable, itemKeys, selected, multiSelect: the selection among the items (see items.tsx); a
 *   selectable stack is a list box
 * - hidden: boolean (default: false) - the stack is not displayed and takes no place in its
 *   container, not even a gap
 * - fullLine: boolean (default: false) - the stack spans all columns of the surrounding form grid
 *
 * Takes part in the fill contract as a container: a stack hosting a filling child fills its own
 * container, so that the child's height resolves against a definite one; a stack with fill does so
 * regardless of its children.
 *
 * A column whose first child stands at its top edge passes a head offered to it (see useHeadBar) on to that child - the
 * first one displayed. A row, a column of repeated items and one whose children stand elsewhere in its height do not.
 *
 * A stack in a form field's input slot - an input together with an adornment button, say - is
 * the field's input as a whole: a group named by the field's label (see FieldLabelContext), whose
 * label click focuses the first control inside taking a value.
 */
const TLStack: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const labelProps = useFieldLabelProps(controlId, controlId);
  const role = labelProps['aria-labelledby'] === undefined ? undefined : 'group';

  const direction = (state.direction as string) ?? 'column';
  const gap = GAPS.has(state.gap as string) ? (state.gap as string) : 'default';
  const align = (state.align as string) ?? 'stretch';
  const justify = (state.justify as string) ?? 'start';
  const wrap = state.wrap === true;
  const maxWidth = (state.maxWidth as string) ?? null;
  const growFirst = state.growFirst === true;
  const fill = state.fill === true;
  const fullLine = state.fullLine === true;
  const stateWords = (state.stateWords as string | undefined) || undefined;
  const items = useItems(state);

  const [fillClass, fillHost] = useFillHost(fill);

  const offered = useOfferedHead(controlId);
  const passesHead = offered !== null && direction === 'column' && !state.itemClass && state.selectable !== true
    && !state.itemActions && (!fill || STARTS_AT_EDGE.has(justify));
  const children = passesHead ? ((state.children as unknown[]) ?? NO_CHILDREN) : NO_CHILDREN;
  const firstChild = firstDisplayed(children, useChildStates(children));

  const className = rootClassName(
    state,
    'tl-stack',
    `tl-stack--${direction}`,
    `tl-stack--gap-${gap}`,
    `tl-stack--align-${align}`,
    `tl-stack--justify-${justify}`,
    wrap && 'tl-stack--wrap',
    growFirst && 'tl-stack--grow-first',
    fullLine && 'tl-stack--full-line',
    maxWidth && 'tl-bounded',
    fillClass,
  );

  // Only the bound itself is a length; that it is centered is the rule the class carries.
  const style: React.CSSProperties | undefined = state.hidden === true
    ? { display: 'none' }
    : maxWidth ? { maxWidth } : undefined;

  return (
    <FillProvider host={fillHost}>
      <div id={controlId} role={role} data-tl-state={stateWords} {...labelProps} {...items.containerProps} className={className} style={style}>
        <HeadOffer head={passesHead ? offered : null} to={firstChild}>{items.content}</HeadOffer>
      </div>
    </FillProvider>
  );
};

export default TLStack;
