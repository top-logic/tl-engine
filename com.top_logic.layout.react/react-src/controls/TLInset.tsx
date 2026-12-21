import { React, useTLState, TLChild, useFillHost, FillProvider, rootClassName, useSurface, insetClass } from 'tl-react-bridge';
import type { InsetSize, TLCellProps } from 'tl-react-bridge';

/**
 * Insets a single content control from the surrounding container border.
 *
 * State:
 * - child: ChildDescriptor
 * - size: "default" | "compact" (default: the distance of the surface the inset stands on; compact: less space above
 *     and below the content)
 *
 * Takes part in the fill contract as a container: an inset around a filling content fills its own
 * container, so the inset content spans the available height minus the padding.
 */
const TLInset: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const surface = useSurface();
  const [fillClass, fillHost] = useFillHost();

  return (
    <FillProvider host={fillHost}>
      <div id={controlId} className={rootClassName(state, 'tl-inset', insetClass(surface.inset, state.size as InsetSize | undefined), fillClass)}>
        {!!state.child && <TLChild control={state.child} />}
      </div>
    </FillProvider>
  );
};

export default TLInset;
