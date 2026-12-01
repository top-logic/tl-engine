import { React, useTLState, useTLCommand, useI18N, TLChild, rootClassName, useFill, FillBarrier, stateAttr } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { Breadcrumb } from './TLBreadcrumb';

const I18N_KEYS = {
  'js.breadcrumb.label': 'Breadcrumb',
};

interface Crumb {
  depth: number;
  label: string;
}

/** The region displaying the given child, identified by the child's control, hidden while the child is parked. */
function region(control: unknown, isParked: boolean): React.ReactElement {
  return (
    <div
      key={(control as { controlId?: string }).controlId ?? ''}
      className="tl-adaptive-detail__pane tl-region"
      data-tl-state={stateAttr(isParked && 'covered')}
    >
      <FillBarrier><TLChild control={control} /></FillBarrier>
    </div>
  );
}

/**
 * Renders the current presentation of a responsive master-detail (`<adaptive-detail>`).
 *
 * The server decides which presentation to build (a split or a full-width selector with a drawer for
 * wide viewports, or the selector/detail toggle for narrow ones) and pushes it as the `content`
 * child. A presentation that overlays the content rather than dividing it pushes the overlaying part
 * as the `overlay` child, positioned inside this element's own area. In compact mode the outermost
 * (coordinator) control also pushes a `breadcrumb` spanning all nested levels, drawn as the
 * breadcrumb of the design system; choosing a crumb sends a `navigate` command that clears the
 * selections from that level down.
 *
 * Always fills its container. The content area holds a bounded region (tl-region) per child that ends the fill chain,
 * exactly as a pane of a split panel: it holds its child to the height left below the breadcrumb, so a panel taller
 * than that scrolls its own body. Each child has a region of its own, so the selector and the detail that replaces it
 * never share a scroll position.
 *
 * While the compact presentation displays the detail, the server keeps the selector as the `parked` child. Its region
 * stays mounted in the same place, before the one of the detail, and is only hidden (`data-tl-state~="covered"`,
 * `visibility: hidden`, which keeps its layout and with it every scroll position inside). When the selection is
 * dropped, the same selector becomes the `content` again and shows as the user left it.
 *
 * State:
 * - content:    ChildDescriptor        - the active presentation control (split, selector, or detail)
 * - parked:     ChildDescriptor | null - the selector kept hidden while the compact presentation shows the detail
 * - overlay:    ChildDescriptor | null - the part overlaying the content (the detail drawer)
 * - breadcrumb: Crumb[] | null         - the unified breadcrumb (compact, coordinator only)
 */
const TLAdaptiveDetail: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const fillClass = useFill(true);

  const content = state.content as unknown;
  const parked = state.parked as unknown;
  const overlay = state.overlay as unknown;
  const crumbs = ((state.breadcrumb as Crumb[] | null) ?? []).map((crumb) => ({ id: String(crumb.depth), label: crumb.label }));

  return (
    <div id={controlId} className={rootClassName(state, 'tl-adaptive-detail', fillClass)}>
      {crumbs.length > 0 && (
        <div className="tl-adaptive-detail__bar">
          <Breadcrumb
            className="tl-breadcrumb"
            label={i18n['js.breadcrumb.label']}
            items={crumbs}
            onNavigate={(id) => sendCommand('navigate', { depth: Number(id) })}
          />
        </div>
      )}
      <div className="tl-adaptive-detail__content">
        {/* The parked selector first: it keeps its place when it is parked and when it is shown again, since moving its
            element in the document would lose its scroll positions. */}
        {!!parked && region(parked, true)}
        {!!content && region(content, false)}
      </div>
      {overlay ? <TLChild control={overlay} /> : null}
    </div>
  );
};

export default TLAdaptiveDetail;
