import { React, useTLState, TLChild, useFillHost, FillProvider, rootClassName } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';

/**
 * Wraps a single child control in a scroll anchor.
 *
 * The wrapper carries the model object's anchor id as a `data-tl-anchor` attribute; a
 * `TLScrollLink` pointing at the same object scrolls the browser to this element.
 *
 * The wrapper has a box of its own, the place to scroll to. It is a column of the design system (tl-stack) around the
 * child: as high as the child, and it hands on a height given to it. Takes part in the fill contract as a container: it
 * fills while the child fills, so that a table or a filling panel in it is as high as without the anchor.
 *
 * State:
 * - child: the wrapped child control descriptor
 * - anchor: string | null (the `data-tl-anchor` value)
 */
const TLAnchor: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const anchor = (state.anchor as string | null) ?? undefined;
  const [fillClass, fillHost] = useFillHost();
  return (
    <FillProvider host={fillHost}>
      <div id={controlId} className={rootClassName(state, 'tl-anchor tl-stack tl-stack--column', fillClass)}
        data-tl-anchor={anchor}>
        {!!state.child && <TLChild control={state.child} />}
      </div>
    </FillProvider>
  );
};

export default TLAnchor;
