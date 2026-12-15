import { React, useTLState, TLChild, rootClassName, stateAttr } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';

/**
 * The area a maximized panel covers: the content area of the app shell, the content of a sidebar item.
 *
 * A bounded region (tl-region) in the region around it, which holds its content in a region of its own that scrolls
 * what does not fit. A descendant TLPanel with expansionState === 'MAXIMIZED' covers the root, above the normal
 * content, without leaving its place in the page: the design system (panel.css) positions it against the root, past
 * every container between the two. The content therefore keeps its state - a selection, a scroll position, a loaded
 * document - and the arrangement around the panel is the same after restoring it.
 *
 * State:
 * - child: ChildDescriptor (the normal content tree)
 * - maximized: boolean (whether a descendant panel is maximized, data-tl-state~="maximized")
 */
const TLMaximizeRoot: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();

  return (
    <div
      id={controlId}
      className={rootClassName(state, 'tl-maximize-root tl-region')}
      data-tl-state={stateAttr(state.maximized === true && 'maximized')}
    >
      <div className="tl-maximize-root__content tl-region">
        <TLChild control={state.child} />
      </div>
    </div>
  );
};

export default TLMaximizeRoot;
