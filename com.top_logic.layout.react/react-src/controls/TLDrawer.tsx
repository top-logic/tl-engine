import {
  React, useTLState, useTLCommand, TLChild, useI18N, useStandaloneKeyboardScope, FillBarrier,
  rootClassName, useFocusTrap, usePart, ICON_CLOSE, SurfaceProvider, firstFocusable,
  useBarFocus,
} from 'tl-react-bridge';
import type { TLCellProps, Surface } from 'tl-react-bridge';

import { useCommandFocus } from './barFocus';

const { createContext, useCallback, useContext, useRef } = React;

/** What a drawer is for the components inside: a surface floating above the page, with the insets of a page. */
const OVERLAY_SURFACE: Surface = { level: 'overlay', inset: 'page' };

const I18N_KEYS = {
  'js.drawer.close': 'Close',
};

/**
 * Where a side drawer stands in its container, given by a control that measured the container and
 * renders the drawer inside (TLSideRail): how far the drawer is moved off the edge it slides in from,
 * and its width, both in px. The width takes precedence over the one of the drawer's state. A drawer
 * that leaves room above or below itself has `top` or `bottom`, its distance in px from that edge.
 */
export interface DrawerPlacement {
  offset: number;
  width: number;
  top?: number;
  bottom?: number;
}

/** The placement of the drawer rendered inside; {@code null} for none. */
export const DrawerPlacementContext = createContext<DrawerPlacement | null>(null);

/**
 * The element that gets the focus when the drawer rendered inside closes and what had the focus
 * before it opened is gone, or did not open it: the page was shown with the drawer open. Given by a
 * control that knows what the drawer lies over; {@code null} for none.
 */
export const DrawerFocusFallbackContext = createContext<(() => HTMLElement | null) | null>(null);

/**
 * Whether the container of the drawer rendered inside takes care of the focus while the drawer comes and
 * goes with another presentation of the container: the drawer then neither takes the focus nor gives it back.
 */
export const DrawerFocusByContainerContext = createContext<() => boolean>(() => false);

/**
 * A value that changes whenever the commands in the head of the drawer rendered inside begin to work on
 * another object. The focus then leaves them for the close button.
 */
export const DrawerSubjectContext = createContext<unknown>(undefined);

/**
 * Picks the element that gets the focus when the drawer rendered inside opens, given the drawer. Given by a
 * control that opens the drawer for a part of its content; without one, or where it answers {@code null}, the
 * drawer picks the first element itself.
 */
export const DrawerFocusTargetContext = createContext<((drawer: HTMLElement) => HTMLElement | null) | null>(null);

/** The class of the part of the header holding the commands. */
const ACTIONS_CLASS = 'tl-titlebar__actions';

/** The element of an open drawer that takes the focus, none of the commands in its header: the close button. */
export function drawerFocus(drawer: HTMLElement): HTMLElement | null {
  return firstFocusable(drawer, false, drawer.querySelector<HTMLElement>(`:scope > .tl-titlebar > .${ACTIONS_CLASS}`));
}

/**
 * A slide-in panel from the edge of the viewport or of the container it is rendered in.
 *
 * Without `modal`, the content the drawer overlays stays scrollable and clickable, so focus is moved
 * into the drawer when it opens and returned to its origin when it closes, but never confined to it.
 * A modal drawer puts a scrim before itself, which covers the area the drawer is anchored in and
 * closes the drawer on a click, is a dialog for assistive technology, and confines the focus while
 * it is open.
 *
 * State:
 * - open: boolean
 * - position: "left" | "right" | "bottom"  (default: "right")
 * - size: "narrow" | "medium" | "wide"  (default: "medium")
 * - anchor: "viewport" | "container"  (default: "viewport")
 * - width: number | null  - explicit extent in pixels, overriding the named size
 * - title: string | null  (null, and no toolbar = no header)
 * - toolbar: ChildDescriptor | null  - the commands between the title and the close button, shown
 *   only while the drawer is open
 * - modal: boolean  (default: false)
 * - label: string | null  - the accessible name of a drawer without title
 * - child: ChildDescriptor
 */
const TLDrawer: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);
  const rootRef = useRef<HTMLElement | null>(null);
  const placement = useContext(DrawerPlacementContext);
  const focusFallback = useContext(DrawerFocusFallbackContext);
  const isFocusByContainer = useContext(DrawerFocusByContainerContext);
  const focusTarget = useContext(DrawerFocusTargetContext);
  const subject = useContext(DrawerSubjectContext);

  const open = state.open === true;
  const position = (state.position as string) ?? 'right';
  const size = (state.size as string) ?? 'medium';
  const anchor = (state.anchor as string) ?? 'viewport';
  const width = typeof state.width === 'number' ? state.width : null;
  const title = (state.title as string) ?? null;
  const child = state.child;
  const toolbar = open ? state.toolbar : null;
  const modal = state.modal === true;
  const label = typeof state.label === 'string' && state.label ? state.label : undefined;

  const closeButton = useCallback(() => open && rootRef.current ? drawerFocus(rootRef.current) : null, [open]);
  const commandFocus = useCommandFocus(controlId, subject, !!toolbar, closeButton);
  const barFocus = useBarFocus(controlId, closeButton);

  const handleClose = useCallback(() => {
    sendCommand('close');
  }, [sendCommand]);

  const Button = usePart('Button');

  // Escape closes the drawer (via the shared keyboard dispatcher) - unless it is clearing a search
  // field that has text in it, which is what Escape does there first.
  useStandaloneKeyboardScope(open, {
    ESCAPE: () => {
      const active = document.activeElement as HTMLInputElement | null;
      if (active?.type === 'search' && active.value) return false;
      handleClose();
      return true;
    },
  });

  // A page shown with the drawer open: what had the focus then - the entry of the navigation leading to
  // the page - is not where the drawer came from.
  const isShownOpenRef = useRef(open);

  // Opening hands the keyboard to the drawer, closing gives it back to wherever it came from (typically
  // the list the drawer details). Without a trap unless modal: what lies underneath stays reachable.
  // Without scrolling: the drawer is still parked outside the clipped box of its area while it slides in.
  // Not on a command of the header: the Enter that opened the drawer must not be one key away from
  // deleting the shown object.
  useFocusTrap(open, rootRef, drawer => isFocusByContainer()
    ? document.activeElement as HTMLElement : focusTarget?.(drawer) ?? drawerFocus(drawer), {
    trap: modal,
    preventScroll: true,
    restoreTo: () => {
      if (isFocusByContainer()) return document.activeElement as HTMLElement;
      const isShownOpen = isShownOpenRef.current;
      isShownOpenRef.current = false;
      return isShownOpen ? focusFallback?.() ?? null : null;
    },
    fallback: () => isFocusByContainer() ? null : focusFallback?.() ?? null,
  });

  const side = position === 'left' ? 'start' : position === 'bottom' ? 'bottom' : 'end';
  const className = [
    'tl-drawer',
    `tl-drawer--${side}`,
    `tl-drawer--${size}`,
    anchor === 'container' ? 'tl-drawer--container' : '',
  ].filter(Boolean).join(' ');
  const titleId = controlId + '-title';

  // A bottom drawer's extent is its height, a side drawer's its width; the stylesheet caps both at
  // the extent of the area the drawer is anchored in.
  let style: React.CSSProperties | undefined;
  if (side === 'bottom') {
    style = width === null ? undefined : { height: `${width}px` };
  } else if (placement) {
    style = {
      [side === 'start' ? 'insetInlineStart' : 'insetInlineEnd']: `${placement.offset}px`,
      width: `${placement.width}px`,
      top: placement.top ? `${placement.top}px` : undefined,
      bottom: placement.bottom ? `${placement.bottom}px` : undefined,
    };
  } else {
    style = width === null ? undefined : { width: `${width}px` };
  }

  const drawer = (
    <aside
      id={controlId}
      className={rootClassName(state, className)}
      data-tl-state={open ? 'open' : undefined}
      inert={!open}
      role={modal ? 'dialog' : undefined}
      aria-modal={modal ? true : undefined}
      aria-labelledby={title !== null ? titleId : undefined}
      aria-label={title === null ? label : undefined}
      tabIndex={-1}
      ref={rootRef}
      style={style}
    >
      {(title !== null || !!toolbar) && (
        <div ref={barFocus} className="tl-titlebar">
          {title !== null && <h2 className="tl-titlebar__title tl-type-heading-sm" id={titleId}>{title}</h2>}
          {!!toolbar && (
            <div className={ACTIONS_CLASS} {...commandFocus}>
              <TLChild control={toolbar} />
            </div>
          )}
          <Button
            label={i18n['js.drawer.close']}
            image={ICON_CLOSE}
            display="icon-only"
            appearance="ghost"
            small
            onClick={handleClose}
          />
        </div>
      )}
      <div className="tl-drawer__body tl-region">
        <SurfaceProvider value={OVERLAY_SURFACE}>
          <DrawerPlacementContext.Provider value={null}>
            <DrawerFocusFallbackContext.Provider value={null}>
              <DrawerSubjectContext.Provider value={undefined}>
                <DrawerFocusByContainerContext.Provider value={() => false}>
                  <DrawerFocusTargetContext.Provider value={null}>
                    <FillBarrier>
                      {!!child && <TLChild control={child} />}
                    </FillBarrier>
                  </DrawerFocusTargetContext.Provider>
                </DrawerFocusByContainerContext.Provider>
              </DrawerSubjectContext.Provider>
            </DrawerFocusFallbackContext.Provider>
          </DrawerPlacementContext.Provider>
        </SurfaceProvider>
      </div>
    </aside>
  );

  // A pointer's way out of a modal drawer. Keyboard and screen reader users have Escape and the close
  // button. Always the first of two children, so that the drawer itself stays mounted when it appears.
  const scrimClass = anchor === 'container' ? 'tl-drawer__scrim' : 'tl-drawer__scrim tl-drawer__scrim--viewport';
  return (
    <>
      {modal && open ? <div className={scrimClass} aria-hidden="true" onClick={handleClose} /> : null}
      {drawer}
    </>
  );
};

export default TLDrawer;
