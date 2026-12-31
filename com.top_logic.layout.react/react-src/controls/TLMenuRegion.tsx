import { React, useTLState, useTLCommand, TLChild, pressClosedSurface, rootClassName, useButtonDefaults, usePart, useMenuTargetRegion, isContextMenuKey, useFillHost,
  FillProvider } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';

const { useCallback, useRef } = React;

/**
 * A region that wraps a child control and asks the server to open a menu for it.
 *
 * <p>The gesture is chosen by the server. {@code click} makes the region a drop-down trigger: the
 * part {@code MenuTrigger} ({@link usePart}) around the child, ghost unless its container says
 * otherwise, whose menu hangs off the trigger itself and which reports whether that menu is open
 * ({@code aria-expanded}). Enter and Space reach it as the button's native click. {@code contextmenu} leaves the region a
 * pass-through without a box of its own: the menu stands at the pointer for the right mouse
 * button, and for the context menu key and Shift+F10 below the element carrying the keyboard cursor:
 * the active descendant of the focused element, or that element itself. The content learns through
 * {@link useMenuTarget} which of its elements the open menu belongs to.</p>
 *
 * <p>Takes part in the fill contract as a container: the fill request of the child passes on to the region's own
 * container. While the child fills, the pass-through carries tl-fill as well. Without a box the class sizes nothing; it
 * tells the container that its content fills (e.g. a stacked split pane, which is then as high as the visible area of
 * its split panel).</p>
 *
 * State:
 * - child: ChildDescriptor
 * - trigger: "contextmenu" | "click"
 * - menuOpen: boolean, whether the menu this region opened is open
 * - hidden: boolean, whether the region is hidden, e.g. a drop-down trigger whose menu has no entry
 *   to offer; the region is styled away rather than not rendered, so that its child stays mounted
 *   and keeps the state it received
 */
const TLMenuRegion: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  const sendCommand = useTLCommand();
  const buttonRef = useRef<HTMLButtonElement>(null);
  const regionRef = useRef<HTMLDivElement>(null);
  const defaults = useButtonDefaults();
  const MenuTrigger = usePart('MenuTrigger');

  const child = state.child;
  const trigger = (state.trigger as string | undefined) ?? 'contextmenu';
  const isClick = trigger === 'click';
  const menuOpen = state.menuOpen === true;
  const [fillClass, fillHost] = useFillHost();
  const menuTarget = useMenuTargetRegion(menuOpen);
  const { reset: resetMenuTarget, open: openMenuTarget } = menuTarget;
  const hiddenStyle = state.hidden === true ? { display: 'none' } : undefined;

  // A drop-down hangs off the trigger itself, not off the point that was clicked: the menu stays
  // with the trigger when the page scrolls or reflows, and the keyboard reaches the same menu as
  // the mouse.
  const openAtRegion = useCallback(() => sendCommand('openMenu', { anchorId: controlId }), [sendCommand, controlId]);

  const openAtTarget = useCallback((target: Element) => {
    let at = openMenuTarget();
    if (!at) {
      const active = document.getElementById(target.getAttribute('aria-activedescendant') ?? '');
      const r = (active && target.contains(active) ? active : target).getBoundingClientRect();
      at = { x: r.left, y: r.bottom };
    }
    sendCommand('openMenu', { x: Math.round(at.x), y: Math.round(at.y) });
  }, [sendCommand, openMenuTarget]);

  const handleContextMenu = useCallback((e: React.MouseEvent) => {
    e.preventDefault();
    e.stopPropagation();
    openMenuTarget();
    sendCommand('openMenu', { x: e.clientX, y: e.clientY });
  }, [sendCommand, openMenuTarget]);

  const handleClick = useCallback((e: React.MouseEvent) => {
    e.preventDefault();
    e.stopPropagation();
    // The press of this click has closed the menu this region opens: leave it closed.
    if (pressClosedSurface()) {
      return;
    }
    openAtRegion();
  }, [openAtRegion]);

  const handleContextKey = useCallback((e: React.KeyboardEvent) => {
    if (isContextMenuKey(e)) {
      e.preventDefault();
      e.stopPropagation();
      openAtTarget(e.target as Element);
    }
  }, [openAtTarget]);

  return isClick
    ? (
      <MenuTrigger
        id={controlId}
        ref={buttonRef}
        data-tl-trigger="click"
        appearance={defaults.appearance ?? 'ghost'}
        expanded={menuOpen}
        className={rootClassName(state, 'tl-menu-region')}
        style={hiddenStyle}
        onClick={handleClick}
      >
        {child ? <TLChild control={child} /> : null}
      </MenuTrigger>
    )
    : (
      <div
        id={controlId}
        ref={regionRef}
        data-tl-trigger="contextmenu"
        className={rootClassName(state, 'tl-menu-region', fillClass)}
        style={hiddenStyle}
        onContextMenuCapture={resetMenuTarget}
        onKeyDownCapture={resetMenuTarget}
        onContextMenu={handleContextMenu}
        onKeyDown={handleContextKey}
      >
        <FillProvider host={fillHost}>
          {menuTarget.provide(!!child && <TLChild control={child} />)}
        </FillProvider>
      </div>
    );
};

export default TLMenuRegion;
