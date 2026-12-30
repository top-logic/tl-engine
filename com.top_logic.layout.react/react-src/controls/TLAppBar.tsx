import { React, useTLState, TLChild, rootClassName, ButtonDefaults, stateAttr, useBarTitleHidden, useBarFocus } from 'tl-react-bridge';
import type { TLCellProps, AppBarStateJson, ChildControlJson } from 'tl-react-bridge';

/**
 * A top-level application bar with leading slot, title, inline children, and trailing actions.
 *
 * The state is described by AppBarStateJson. The bar renders the buttons of its actions ghost; the
 * toolbar collapses them to their icons when short of room.
 *
 * When the bar is short of room, a collapsing toolbar gives way first, down to its overflow button;
 * then the children, down to their minimum, then the title, down to its minimum (design system,
 * app-bar.css). Children that
 * no longer fit their minimum are not shown at all: the bar measures whether the content of the
 * children overflows their box ({@link childrenClipped}) and then hides them as a whole and makes
 * them inert, instead of leaving a clipped fragment of a control under its neighbours. They come back
 * as soon as the bar is wide enough again.
 *
 * The title is readable or not shown: when the bar leaves it less room than the design system's readable
 * minimum and cuts it, the bar hides it visually and gives its room away ({@link useBarTitleHidden}); it shows it
 * again as soon as the room beside the other areas suffices.
 *
 * When a toolbar leaves with its last command, the bar takes the focus of the command ({@link useBarFocus}), so that Tab
 * continues in the bar.
 */
const TLAppBar: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<AppBarStateJson>>();
  const childrenRef = React.useRef<HTMLDivElement>(null);
  const [clipped, setClipped] = React.useState(false);

  const title = state.title ?? '';
  const leading = state.leading;
  const trailing = state.trailing;
  const children: ChildControlJson[] = state.children ?? [];
  const actions = state.actions;
  const variant = state.variant ?? 'flat';

  const className = ['tl-app-bar', variant === 'elevated' ? 'tl-app-bar--elevated' : ''].filter(Boolean).join(' ');

  // The box of the children shrinks with the bar, their content changes with what they show: both are
  // observed. The hidden box keeps its place in the bar, so the measurement goes on while it is hidden.
  const hasChildren = children.length > 0;
  React.useLayoutEffect(() => {
    const box = childrenRef.current;
    if (!box || typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const measure = () => setClipped(childrenClipped(box));
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(box);
    Array.from(box.children).forEach(child => observer.observe(child));
    return () => observer.disconnect();
  }, [hasChildren, children]);

  const { barRef, titleRef, titleHidden } = useBarTitleHidden<HTMLElement>(
    [title, hasChildren, children, leading, trailing, actions]);

  const setBar = useBarFocus(controlId);
  const setRoot = React.useCallback((element: HTMLElement | null) => {
    barRef.current = element;
    setBar(element);
  }, [barRef, setBar]);

  return (
    <header ref={setRoot} id={controlId} className={rootClassName(state, className)}>
      {!!leading && (
        <div className="tl-app-bar__leading">
          <TLChild control={leading} />
        </div>
      )}
      <h1 ref={titleRef} className="tl-app-bar__title tl-type-heading-sm" data-tl-state={stateAttr(titleHidden && 'hidden')}>
        {title}
      </h1>
      {children.length > 0 && (
        <div ref={childrenRef} className="tl-app-bar__children" data-tl-state={stateAttr(clipped && 'clipped')}
          inert={clipped || undefined}>
          {children.map((child, i) => (
            <TLChild key={i} control={child} />
          ))}
        </div>
      )}
      {actions != null && (
        <ButtonDefaults appearance="ghost">
          <div className="tl-app-bar__actions">
            <TLChild control={actions} />
          </div>
        </ButtonDefaults>
      )}
      {!!trailing && (
        <div className="tl-app-bar__trailing">
          <TLChild control={trailing} />
        </div>
      )}
    </header>
  );
};

/**
 * Whether the content of the children of the bar is wider than their box, so that the box clips it: the
 * box has given way below the minimum of its content.
 */
export function childrenClipped(box: HTMLElement): boolean {
  return box.scrollWidth > box.clientWidth + 0.5;
}

export default TLAppBar;
