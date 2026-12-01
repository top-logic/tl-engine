import { React, useTLState, useTLCommand, useI18N, TLChild, rootClassName, ThemeIcon, ICON_PREVIOUS } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { buttonClassName } from './button/buttonClassName';

const I18N_KEYS = {
  'js.adaptiveDetail.back': 'Back to {0}',
};

interface Crumb {
  depth: number;
  label: string;
}

/**
 * Renders the current presentation of a responsive master-detail (`<adaptive-detail>`).
 *
 * The server decides which presentation to build (a split or a full-width selector with a drawer for
 * wide viewports, or the selector/detail toggle for narrow ones) and pushes it as the `content`
 * child. A presentation that overlays the content rather than dividing it pushes the overlaying part
 * as the `overlay` child, positioned inside this element's own area. In compact mode the outermost
 * (coordinator) control also pushes the `breadcrumb` of all nested levels. The bar above the detail
 * shows only a link back to the previous level: on a phone the full path wraps over several lines,
 * and the shown level names itself. The link sends a `navigate` command that clears the selections
 * from that level down.
 *
 * State:
 * - content:    ChildDescriptor        - the active presentation control (split, selector, or detail)
 * - overlay:    ChildDescriptor | null - the part overlaying the content (the detail drawer)
 * - breadcrumb: Crumb[] | null         - the levels from the first one to the shown one (compact, coordinator only)
 */
const TLAdaptiveDetail: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);

  const content = state.content as unknown;
  const overlay = state.overlay as unknown;
  const crumbs = (state.breadcrumb as Crumb[] | null) ?? [];
  // The last crumb is the shown level itself.
  const previous = crumbs.length > 1 ? crumbs[crumbs.length - 2] : null;

  return (
    <div id={controlId} className={rootClassName(state, 'tl-adaptive-detail')}>
      {previous && (
        <div className="tl-adaptive-detail__bar">
          <button
            type="button"
            className={buttonClassName({ appearance: 'link', extra: 'tl-adaptive-detail__back' })}
            aria-label={i18n['js.adaptiveDetail.back'].replace('{0}', () => previous.label)}
            onClick={() => sendCommand('navigate', { depth: previous.depth })}
          >
            <ThemeIcon encoded={ICON_PREVIOUS} className="tl-button__icon tl-icon-sm" />
            <span className="tl-button__label">{previous.label}</span>
          </button>
        </div>
      )}
      <div className="tl-adaptive-detail__content tl-region">{!!content && <TLChild control={content} />}</div>
      {overlay ? <TLChild control={overlay} /> : null}
    </div>
  );
};

export default TLAdaptiveDetail;
