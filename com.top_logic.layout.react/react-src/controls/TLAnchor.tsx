import { React, useTLState, TLChild, rootClassName } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';

/**
 * Wraps a single child control in a scroll anchor.
 *
 * The wrapper carries the model object's anchor id as a `data-tl-anchor` attribute; a
 * `TLScrollLink` pointing at the same object scrolls the browser to this element. Around a minimized panel, the wrapper
 * passes the height of the strip on to it (split.css).
 *
 * State:
 * - child: the wrapped child control descriptor
 * - anchor: string | null (the `data-tl-anchor` value)
 */
const TLAnchor: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const anchor = (state.anchor as string | null) ?? undefined;
  return (
    <div id={controlId} className={rootClassName(state, 'tl-anchor')} data-tl-anchor={anchor}>
      {!!state.child && <TLChild control={state.child} />}
    </div>
  );
};

export default TLAnchor;
