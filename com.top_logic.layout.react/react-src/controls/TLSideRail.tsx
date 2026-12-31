import {
  React, useTLState, useTLCommand, TLChild, rootClassName, stateAttr, usePart, useI18N,
  useEntryFocus, sectionFocusTarget,
} from 'tl-react-bridge';
import type { TLCellProps, SideRailStateJson } from 'tl-react-bridge';
import { DrawerFocusTargetContext, DrawerPlacementContext } from './TLDrawer';
import type { DrawerPlacement } from './TLDrawer';

const { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } = React;

/** Command of a click on a strip icon; the server's `ReactSideRailControl.SHOW_SECTION_COMMAND`. */
export const CMD_SHOW_SECTION = 'showSection';

/** Command reporting whether the rail is a drawer; the server's `ReactSideRailControl.SET_DRAWER_COMMAND`. */
export const CMD_SET_DRAWER = 'setDrawer';

/** Command reporting the dragged width; the server's `ReactSideRailControl.SET_WIDTH_COMMAND`. */
export const CMD_SET_WIDTH = 'setWidth';

/** Argument naming a section; the server's `ReactSideRailControl.NAME_ARG`. */
export const ARG_NAME = 'name';

/** Argument of {@link CMD_SET_DRAWER}; the server's `ReactSideRailControl.DRAWER_ARG`. */
export const ARG_DRAWER = 'drawer';

/** Argument of {@link CMD_SET_WIDTH}; the server's `ReactSideRailControl.WIDTH_ARG`. */
export const ARG_WIDTH = 'width';

/** The glyph of a section without an icon of its own. */
export const DEFAULT_SECTION_ICON = 'css:fa-regular fa-window-maximize';

/** How far one press of an arrow key moves the inner edge of the column, in px. */
const KEY_STEP = 16;

/** The narrowest column a drag leaves, in px. */
const MIN_WIDTH = 160;

const I18N_KEYS = {
  'js.sideRail.strip': 'Sections',
  'js.sideRail.resize': 'Width of the side column',
};

/** The root font size in px, which is what the `drawerBelow` rem value is measured in. */
function remInPx(): number {
  return parseFloat(getComputedStyle(document.documentElement).fontSize) || 16;
}

/**
 * The area the rail measures itself against: the element its drawer is anchored in, the nearest
 * positioned ancestor, else its parent.
 */
function anchorOf(element: HTMLElement): HTMLElement | null {
  return (element.offsetParent as HTMLElement | null) ?? element.parentElement;
}

/** What the strip of a rail in drawer mode takes of the area of its anchor, in px; the drawer opens beside it. */
interface StripInset {
  /** How far the strip reaches into the area from the edge the rail stands at. */
  side: number;
  /** How far a strip lying across the area reaches into it from above. */
  top: number;
  /** How far a strip lying across the area reaches into it from below. */
  bottom: number;
}

/** The inset of a rail without a strip: its drawer opens at the edge of the area. */
const NO_INSET: StripInset = { side: 0, top: 0, bottom: 0 };

/**
 * How far the strip of a rail reaches into the area of its anchor.
 *
 * The strip is measured, not the rail: where the panes of a split panel stand below each other (a
 * phone), the strip lies across the area, in a row of its own. The drawer then ends at that row:
 * covering it, the drawer would leave no place to tap for closing it.
 */
function stripInset(rail: HTMLElement, anchor: HTMLElement, end: boolean): StripInset {
  const strip = rail.querySelector<HTMLElement>(':scope > .tl-side-rail__strip');
  if (!strip) return NO_INSET;
  const box = anchor.getBoundingClientRect();
  const stripBox = strip.getBoundingClientRect();
  const left = box.left + anchor.clientLeft;
  const rtl = getComputedStyle(anchor).direction === 'rtl';
  // The edge the rail stands at, in physical terms: the end of a left-to-right page is its right.
  const atRight = end !== rtl;
  const side = Math.round(atRight ? left + anchor.clientWidth - stripBox.left : stripBox.right - left);
  if (side < anchor.clientWidth) return { ...NO_INSET, side: Math.max(0, side) };

  // As wide as the area, the strip lies across it, at the upper or at the lower end.
  const upper = box.top + anchor.clientTop;
  const above = Math.round(stripBox.bottom - upper);
  const below = Math.round(upper + anchor.clientHeight - stripBox.top);
  return above < below ? { ...NO_INSET, top: above } : { ...NO_INSET, bottom: below };
}

/**
 * Whether the drawer of a rail spans the whole area beside its strip, rather than having the width
 * of the column: where that area does not hold the column twice.
 *
 * @param width The width of the column in px; 0 for none.
 * @param room The width of the area beside the strip in px.
 */
function spansArea(width: number, room: number): boolean {
  return width <= 0 || room < 2 * width;
}

/**
 * A collapsible column beside another element, with sections (design system: tl-side-rail), the
 * client of `<side-rail>`. The state is described by SideRailStateJson.
 *
 * The strip shows an icon per section, with the badge of the section; a click opens the rail with the
 * section expanded, a second click on a shown section collapses it (a section without header closes
 * the rail instead). While the rail is open, the column
 * shows the sections (the child `body`, a `TLSideRailSections`). The column stays mounted while the
 * rail is closed, so what the user did in it survives.
 *
 * Where the area of the rail - the element its drawer is anchored in - is narrower than `drawerBelow`
 * rem, the rail keeps only its strip and renders the child `drawer` instead of the column: a modal
 * drawer over the neighbour, beside the strip, which brings its own scrim, focus handling and Escape. The rail reports
 * the change to the server, which then opens and closes the drawer. Measured before paint, so that a
 * narrow area does not first lay out the column it cannot hold.
 *
 * A drawer opened with a strip icon has the focus on the section of the icon. A rail whose sections are all
 * hidden displays nothing, not even an empty strip.
 */
const TLSideRail: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<SideRailStateJson>>();
  const command = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const Button = usePart('Button');

  const sections = (state.sections ?? []).filter((section) => !section.hidden);
  const end = state.side === 'right';
  const strip = state.strip !== false;
  const open = state.open === true;
  const drawerBelow = typeof state.drawerBelow === 'number' ? state.drawerBelow : 0;
  const resizable = state.resizable === true;
  const width = typeof state.width === 'number' ? state.width : 0;
  const sectionWidth = typeof state.sectionWidth === 'number' ? state.sectionWidth : 0;

  const root = useRef<HTMLDivElement | null>(null);
  const [narrow, setNarrow] = useState(false);
  const [inset, setInset] = useState<StripInset>(NO_INSET);
  /** The width of the area beside the strip, in px: the most the drawer may take. */
  const [room, setRoom] = useState(0);
  /** What the server was told last; it starts as a column. */
  const reported = useRef(false);

  // Measured again whenever the rail opens or closes: no observer reports a strip that the elements around
  // it moved without changing its size.
  useLayoutEffect(() => {
    const element = root.current;
    if (drawerBelow <= 0 || !element) {
      setNarrow(false);
      return;
    }
    // The rail itself is watched as well: once the column is gone - in a split panel only after the
    // server shrank the pane to the strip - the strip is what the drawer opens beside; and a rail in a
    // frame that was hidden (a closed dock) gets a size when the frame is shown.
    const observer = new ResizeObserver(() => measure());
    let observed: HTMLElement | null = null;
    const measure = () => {
      // Resolved anew on every measurement: the nearest positioned ancestor of a rail in a hidden
      // frame is none, and the parent it falls back to then is not the area the rail stands in once
      // the frame is shown.
      // A rail without sections has no place in the layout, and with it no area to measure.
      if (element.hidden) return;
      const anchor = anchorOf(element);
      if (anchor !== observed) {
        if (observed) observer.unobserve(observed);
        if (anchor) observer.observe(anchor);
        observed = anchor;
      }
      // An area without width is not laid out (a hidden frame); the rail keeps what it has until it is.
      if (!anchor || anchor.clientWidth === 0) return;
      const isNarrow = anchor.clientWidth < drawerBelow * remInPx();
      setNarrow(isNarrow);
      if (isNarrow) {
        const next = stripInset(element, anchor, end);
        setInset((old) =>
          old.side === next.side && old.top === next.top && old.bottom === next.bottom ? old : next);
        setRoom(Math.max(0, anchor.clientWidth - next.side));
      }
    };
    observer.observe(element);
    measure();
    return () => observer.disconnect();
  }, [drawerBelow, end, open]);

  useLayoutEffect(() => {
    if (reported.current === narrow) return;
    reported.current = narrow;
    void command(CMD_SET_DRAWER, { [ARG_DRAWER]: narrow });
  }, [command, narrow]);

  /** The width of the column the server asks for: that of a shown section, else that of the rail. */
  const shownWidth = sectionWidth > 0 ? sectionWidth : width;

  // The drawer opens beside the strip: moved off the edge of the area by as much as the strip takes.
  // Where the area beside the strip holds the column at least twice, the drawer has the width of the
  // column, and part of the neighbour stays in view. In a smaller area (a phone) the drawer spans the
  // whole area beside the strip: a strip of the neighbour beside it would show nothing usable.
  const placement = useMemo<DrawerPlacement>(
    () => ({
      offset: inset.side,
      width: spansArea(shownWidth, room) ? room : shownWidth,
      top: inset.top,
      bottom: inset.bottom,
    }),
    [inset, room, shownWidth]);

  /** The width a drag in progress gives the column, before the server knows it. */
  const [dragWidth, setDragWidth] = useState<number | null>(null);
  const columnWidth = dragWidth ?? shownWidth;

  const commitWidth = useCallback((next: number) => {
    setDragWidth(null);
    void command(CMD_SET_WIDTH, { [ARG_WIDTH]: Math.round(next) });
  }, [command]);

  const onHandlePointerDown = (event: React.PointerEvent<HTMLDivElement>) => {
    event.preventDefault();
    const startX = event.clientX;
    const startWidth = columnWidth;
    const rtl = root.current ? getComputedStyle(root.current).direction === 'rtl' : false;
    // A column opening towards the end grows with the pointer moving towards the end.
    const sign = (end ? -1 : 1) * (rtl ? -1 : 1);
    let current = startWidth;
    const move = (e: PointerEvent) => {
      current = Math.max(MIN_WIDTH, startWidth + sign * (e.clientX - startX));
      setDragWidth(current);
    };
    const up = () => {
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', up);
      commitWidth(current);
    };
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
  };

  const onHandleKey = (event: React.KeyboardEvent<HTMLDivElement>) => {
    const grow = end ? 'ArrowLeft' : 'ArrowRight';
    const shrink = end ? 'ArrowRight' : 'ArrowLeft';
    if (event.key !== grow && event.key !== shrink) return;
    event.preventDefault();
    commitWidth(Math.max(MIN_WIDTH, columnWidth + (event.key === grow ? KEY_STEP : -KEY_STEP)));
  };

  /** The section whose icon opens the drawer, `null` for a drawer opened in another way. */
  const openedSection = useRef<string | null>(null);
  useEffect(() => {
    if (!open) return;
    return () => {
      openedSection.current = null;
    };
  }, [open]);

  const sectionNames = sections.map((section) => section.name ?? '');
  const drawerFocusTarget = (drawer: HTMLElement): HTMLElement | null => {
    // The drawer lists the sections in the order of the strip.
    const index = openedSection.current === null ? -1 : sectionNames.indexOf(openedSection.current);
    const section = drawer.querySelector('.tl-side-rail__sections')?.children[index];
    if (!(section instanceof HTMLElement)) return null;
    return section.querySelector<HTMLElement>(':scope > .tl-side-rail__header') ?? sectionFocusTarget(section);
  };

  const showSection = (name: string) => {
    if (!open) openedSection.current = name;
    void command(CMD_SHOW_SECTION, { [ARG_NAME]: name });
  };

  // The icon of a section that disappears hands the focus to the one now at its place, else to the last one.
  const stripRef = useRef<HTMLElement | null>(null);
  const entryFocus = useEntryFocus(controlId, stripRef, sectionNames, (index) => {
    const entries = stripRef.current?.querySelectorAll<HTMLElement>('.tl-side-rail__strip-item');
    return entries?.[Math.min(index, entries.length - 1)] ?? null;
  });

  return (
    <div
      id={controlId}
      ref={root}
      hidden={sections.length === 0}
      className={rootClassName(state, 'tl-side-rail', end ? 'tl-side-rail--end' : 'tl-side-rail--start')}
      data-tl-state={stateAttr(open && 'open', narrow && 'drawer', resizable && 'resizable')}
    >
      {strip ? (
        <nav ref={stripRef} {...entryFocus} className="tl-side-rail__strip" aria-label={i18n['js.sideRail.strip']}>
          {sections.map((section) => {
            const shown = open && section.expanded === true;
            return (
              <Button
                key={section.name}
                className="tl-side-rail__strip-item"
                label={section.label}
                image={section.icon || DEFAULT_SECTION_ICON}
                display="icon-only"
                appearance="ghost"
                checked={shown}
                badge={section.badge ?? null}
                onClick={() => showSection(section.name)}
              />
            );
          })}
        </nav>
      ) : null}
      {narrow ? (
        state.drawer ? (
          <DrawerPlacementContext.Provider value={placement}>
            <DrawerFocusTargetContext.Provider value={drawerFocusTarget}>
              <TLChild control={state.drawer} />
            </DrawerFocusTargetContext.Provider>
          </DrawerPlacementContext.Provider>
        ) : null
      ) : (
        <div
          className="tl-side-rail__column"
          hidden={!open}
          style={resizable && columnWidth > 0 ? { width: `${columnWidth}px` } : undefined}
        >
          {state.body ? <TLChild control={state.body} /> : null}
          {resizable ? (
            <div
              className="tl-side-rail__handle"
              role="separator"
              aria-orientation="vertical"
              aria-label={i18n['js.sideRail.resize']}
              aria-valuenow={columnWidth}
              tabIndex={0}
              onPointerDown={onHandlePointerDown}
              onKeyDown={onHandleKey}
            />
          ) : null}
        </div>
      )}
    </div>
  );
};

export default TLSideRail;
