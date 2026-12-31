import {
  React, useTLState, TLChild, rootClassName, useFillHost, FillProvider, FormLayoutContext, useChildContexts,
  useColumnWidth, useFlowRegion,
} from 'tl-react-bridge';
import type { TLCellProps, FormLayout } from 'tl-react-bridge';
import { responsiveColumns } from './gridColumns';

const { useContext, useMemo, useRef } = React;

/**
 * The width in pixels a column needs to hold a label beside its input. In a form with the label position "auto" whose
 * columns, as the browser laid them out, are narrower, the labels stand above the inputs.
 */
const LABEL_SIDE_MIN_WIDTH = 400;

/** The greatest number of columns up to which a form keeps its columns wide enough for labels beside the inputs. */
const MAX_WIDE_COLUMNS = 3;

/**
 * The width a column has at least, as a CSS length: the more columns the form may have, the narrower they may get.
 *
 * Up to {@link MAX_WIDE_COLUMNS}, a column is only added where every column stays at least
 * {@link LABEL_SIDE_MIN_WIDTH} wide. A form growing wider therefore does not move its labels above the inputs just
 * because it places another column. A form asking for more columns is meant to be dense and gets narrow ones.
 */
function minColumnWidth(maxColumns: number): string {
  const share = `${Math.max(16, Math.floor(64 / maxColumns))}rem`;
  return maxColumns <= MAX_WIDE_COLUMNS ? `max(${LABEL_SIDE_MIN_WIDTH}px, ${share})` : share;
}

/**
 * The gap between the columns, the same as the rule of tl-form-layout in the design system reads (form.css); the column
 * template computes with it. Kept equal to the stylesheet by a test of the package (engine-classes.test.mjs).
 */
const FORM_GAP = 'var(--tl-space-md)';

/**
 * Top-level responsive form grid.
 *
 * A plain layout: the grid reaches up to the border of its container. A form that needs distance
 * from that border is wrapped in a TLInset.
 *
 * State:
 * - maxColumns: number  (the greatest number of columns, default: 3; a narrow form shows fewer)
 * - labelPosition: "side" | "top" | "auto"; "auto" (the default) follows the width of the columns the form shows
 *   ({@link LABEL_SIDE_MIN_WIDTH}), and is "side" while the form is not laid out
 * - readOnly: boolean
 * - inline: boolean
 * - children: ChildDescriptor[]
 * - noModelMessage: string, shown instead of the children while the form has no model; the children
 *   are held meanwhile and keep following their patches (useChildContexts)
 *
 * Takes part in the fill contract as a container: a form hosting a filling child - a split panel, a
 * panel that fills - fills its own container in turn, so that the child's height resolves against
 * the height the form is offered instead of against its content. A form around content of its own
 * size stays as high as that content. A form showing its {@code noModelMessage} fills as well, except in
 * the scrolling column of stacked panes, where it is as high as the message.
 *
 * A form inside another form - the body of a group, an entry of an edited list - is a section of the
 * outer one and takes its whole row. In a single column of the outer grid it would lay out its own
 * columns in that column alone, and leave the rest of the row empty for everything nested in it.
 * Like any form, it lays out as many columns as fit into the width it gets, up to its maxColumns - it
 * is indented by the frames around it, so it may get fewer columns than the outer one. Unlike the outermost form, it
 * keeps the columns it has no field for: a single field is not stretched over the whole row.
 *
 * An inline form inside another form has no grid of its own: its children are items of the outer
 * form's grid, among the outer form's fields, and take the outer form's label position. It is
 * read-only if it says so itself or if the outer form is.
 */
const TLFormLayout: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const noModelMessage = state.noModelMessage as string | null;

  // Without a model, the form shows only its message, in the middle of the space it is given: it
  // fills, so that the message can stand there. In a scrolling column (see FlowRegion), no height is
  // given: the message is as high as its text.
  const flowing = useFlowRegion();
  const [fillClass, fillHost] = useFillHost(!!noModelMessage && !flowing);
  const outerLayout = useContext(FormLayoutContext);
  const insideForm = outerLayout.insideForm;

  const maxColumns = (state.maxColumns as number) ?? 3;
  const labelPosition = (state.labelPosition as string) ?? 'auto';
  const readOnly = state.readOnly === true;
  const inline = insideForm && state.inline === true;
  const hidden = state.hidden === true;
  const children = (state.children as unknown[]) ?? [];

  // The children stay held while the form shows its message instead of them: they keep following
  // the server's patches, so that the fields shown again for the next model show their live state,
  // not the one their descriptors carried when the form was last serialized - a field of an object
  // deleted meanwhile would otherwise briefly reappear, an image field fetching images that no
  // longer exist.
  useChildContexts(children);

  const containerRef = useRef<HTMLDivElement>(null);
  const autoPosition = labelPosition === 'auto';
  // An inline form has no columns of its own.
  const columnWidth = useColumnWidth(containerRef, autoPosition && !inline);
  // A width of 0 is no measurement (not laid out, hidden).
  const narrow = columnWidth > 0 && columnWidth < LABEL_SIDE_MIN_WIDTH;
  const resolvedPosition = autoPosition ? (narrow ? 'top' : 'side') : (labelPosition as 'side' | 'top');

  const ctxValue = useMemo<FormLayout>(() => (inline
    ? {
      readOnly: readOnly || outerLayout.readOnly,
      resolvedLabelPosition: outerLayout.resolvedLabelPosition,
      insideForm: true,
    }
    : {
      readOnly,
      resolvedLabelPosition: resolvedPosition,
      insideForm: true,
    }), [inline, readOnly, resolvedPosition, outerLayout.readOnly, outerLayout.resolvedLabelPosition]);

  const minColWidth = minColumnWidth(maxColumns);

  const style: React.CSSProperties = insideForm
    ? { gridTemplateColumns: responsiveColumns('auto-fill', minColWidth, maxColumns, FORM_GAP), gridColumn: '1 / -1' }
    : { gridTemplateColumns: responsiveColumns('auto-fit', minColWidth, maxColumns, FORM_GAP) };

  const className = [
    'tl-form-layout',
    fillClass ? 'tl-form-layout--fill' : '',
    fillClass,
  ].filter(Boolean).join(' ');

  if (inline) {
    // Without a box of its own, the children are laid out by the grid of the outer form.
    return (
      <FormLayoutContext.Provider value={ctxValue}>
        <div id={controlId} className={rootClassName(state, 'tl-form-layout--inline')}
          style={{ display: hidden ? 'none' : 'contents' }}>
          {children.map((child, i) => (
            <TLChild key={i} control={child} />
          ))}
        </div>
      </FormLayoutContext.Provider>
    );
  }

  if (noModelMessage) {
    return (
      <div id={controlId} className={rootClassName(state, className)} ref={containerRef}>
        <div className="tl-form-layout__empty tl-type-body">{noModelMessage}</div>
      </div>
    );
  }

  return (
    <FormLayoutContext.Provider value={ctxValue}>
      <FillProvider host={fillHost}>
        <div id={controlId} className={rootClassName(state, className)} style={style} ref={containerRef}>
          {children.map((child, i) => (
            <TLChild key={i} control={child} />
          ))}
        </div>
      </FillProvider>
    </FormLayoutContext.Provider>
  );
};

export default TLFormLayout;
