import { React, useTLState, TLChild, rootClassName, ButtonDefaults, stateAttr } from 'tl-react-bridge';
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
 * minimum and cuts it, the bar hides it visually and gives its room away ({@link titleHidden}); it shows it
 * again as soon as the room beside the other areas suffices. The decision for showing it again is made from
 * the minimum the other areas take, not from the widths they grew to in the freed room, so it does not
 * flip back and forth.
 */
const TLAppBar: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<AppBarStateJson>>();
  const childrenRef = React.useRef<HTMLDivElement>(null);
  const [clipped, setClipped] = React.useState(false);
  const barRef = React.useRef<HTMLElement>(null);
  const titleRef = React.useRef<HTMLHeadingElement>(null);
  const [hideTitle, setHideTitle] = React.useState(false);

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

  React.useLayoutEffect(() => {
    const bar = barRef.current;
    const heading = titleRef.current;
    if (!bar || !heading || typeof ResizeObserver === 'undefined') {
      return undefined;
    }
    const measure = () => setHideTitle(hidden => titleHidden(bar, heading, hidden));
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(bar);
    Array.from(bar.children).forEach(child => observer.observe(child));
    return () => observer.disconnect();
  }, [title, hasChildren, children, leading, trailing, actions]);

  return (
    <header ref={barRef} id={controlId} className={rootClassName(state, className)}>
      {!!leading && (
        <div className="tl-app-bar__leading">
          <TLChild control={leading} />
        </div>
      )}
      <h1 ref={titleRef} className="tl-app-bar__title tl-type-heading-sm" data-tl-state={stateAttr(hideTitle && 'hidden')}>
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

/** The custom property of the design system naming the least width a cut title is shown in. */
const TITLE_READABLE = '--tl-size-app-bar-title-readable';

/** A length of the design system in px: a value in px or rem. */
function lengthPx(value: string): number {
  const number = parseFloat(value);
  if (Number.isNaN(number)) {
    return 0;
  }
  return value.trim().endsWith('rem')
    ? number * (parseFloat(getComputedStyle(document.documentElement).fontSize) || 16)
    : number;
}

/**
 * The width an area of the bar holds on to when the title asks for room: the children their flex basis (beyond it
 * they only grow into free room, which the title gets first), an area that grows into free room its minimum, any
 * other area its width.
 */
function heldWidth(area: HTMLElement): number {
  const style = getComputedStyle(area);
  const width = area.getBoundingClientRect().width;
  if (area.classList.contains('tl-app-bar__children')) {
    const basis = lengthPx(style.flexBasis);
    return basis > 0 ? Math.min(width, basis) : width;
  }
  if (parseFloat(style.flexGrow) > 0) {
    return lengthPx(style.minWidth);
  }
  return width;
}

/**
 * Whether the title of the bar is to be hidden: shown, when the bar cuts it below its readable minimum (a title
 * shorter than that minimum counts with its own width); hidden, as long as the room the other areas leave is less
 * than that.
 *
 * @param bar The root of the bar.
 * @param heading The title.
 * @param hidden Whether the title is hidden now.
 */
export function titleHidden(bar: HTMLElement, heading: HTMLElement, hidden: boolean): boolean {
  const barStyle = getComputedStyle(bar);
  const natural = heading.scrollWidth;
  const need = Math.min(lengthPx(barStyle.getPropertyValue(TITLE_READABLE)), natural);
  if (!hidden) {
    const width = heading.clientWidth;
    return natural > width + 0.5 && width < need - 0.5;
  }
  const others = Array.from(bar.children).filter((child): child is HTMLElement =>
    child !== heading && child instanceof HTMLElement && getComputedStyle(child).display !== 'none'
      && getComputedStyle(child).position !== 'absolute');
  const gap = parseFloat(barStyle.columnGap) || 0;
  const room = bar.clientWidth - (parseFloat(barStyle.paddingLeft) || 0) - (parseFloat(barStyle.paddingRight) || 0)
    - others.reduce((sum, area) => sum + heldWidth(area), 0) - gap * others.length;
  return room < need;
}

export default TLAppBar;
