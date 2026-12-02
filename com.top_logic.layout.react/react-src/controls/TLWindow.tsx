import {
  BACKGROUND_REPORT, React, useTLState, useTLCommand, TLChild, useI18N, KeyboardScopeProvider, EscapeToClose, useFocusTrap,
  firstFocusable, FillBarrier, startPointerDrag, rootClassName, tooltipProps, ButtonDefaults, ThemeIcon, useTokenPx,
  ICON_CLOSE, ICON_MAXIMIZE, ICON_RESTORE, SurfaceProvider, useFloatingFrame, FloatingFrame, FloatingRail,
  useDisplayClass,
} from 'tl-react-bridge';
import type { TLCellProps, WindowStateJson, Surface } from 'tl-react-bridge';
import { buttonClassName } from './button/buttonClassName';

const { useCallback, useEffect, useRef, useState } = React;

/** What a window is for the components inside: a surface floating above the page, with the insets of a page. */
const OVERLAY_SURFACE: Surface = { level: 'overlay', inset: 'page' };

/**
 * Where focus starts when a window opens: its first field; without one, the primary button of the
 * footer, which is the window's Enter default (`ReactButtonControl.markAsDefault`) - a focused button
 * takes Enter for itself, so any other button would change what Enter does; without one, the first
 * control of the body; without one, the first footer button that is not destructive - a window
 * without a default (the question about unsaved changes) gives Enter to its least destructive
 * answer. Only a window with none of them focuses its surface, which then shows the focus ring as a
 * whole. The title bar's buttons are never the start.
 */
function initialFocus(surface: HTMLElement): HTMLElement | null {
  const field = firstFocusable(surface, true);
  if (field) {
    return field;
  }
  const footer = surface.querySelector<HTMLElement>(':scope > .tl-button-bar');
  const primary = footer && firstShown(footer, '.tl-button--primary:not([disabled])');
  if (primary) {
    return primary;
  }
  const body = surface.querySelector<HTMLElement>('.tl-dialog__body');
  const control = body && firstFocusable(body);
  if (control) {
    return control;
  }
  return footer && firstShown(footer, 'button:not([disabled]):not(.tl-button--danger)');
}

/** The first element under the root matching the selector that is rendered (not in an overflow). */
function firstShown(root: HTMLElement, selector: string): HTMLElement | null {
  for (const el of root.querySelectorAll<HTMLElement>(selector)) {
    if (el.getClientRects().length > 0) {
      return el;
    }
  }
  return null;
}

/** The smallest size a window can be resized to. */
const MIN_WIDTH = 200;
const MIN_HEIGHT = 100;

/**
 * The space a window keeps free towards each edge of the browser window before the stylesheet is
 * measured: the surface's margin to the viewport, `--tl-space-lg`.
 */
const DEFAULT_MARGIN = 24;

/**
 * The largest width a window may take in a browser window of the given width: the maximum width that the stylesheet
 * gives the surface (dialog.css: the margin on each side is at least `--tl-space-lg` and at least the safe area of the
 * screen), else the browser window less twice the given margin.
 */
function maxWindowWidth(surface: Element | null, viewportWidth: number, margin: number): number {
  return Math.max(MIN_WIDTH, surfaceLimit(surface, 'maxWidth') ?? viewportWidth - 2 * margin);
}

/** The largest height a window may take in a browser window of the given height, as {@link maxWindowWidth}. */
function maxWindowHeight(surface: Element | null, viewportHeight: number, margin: number): number {
  return Math.max(MIN_HEIGHT, surfaceLimit(surface, 'maxHeight') ?? viewportHeight - 2 * margin);
}

/** The safe areas of the screen at its four edges, in pixels. */
interface SafeArea {
  top: number;
  right: number;
  bottom: number;
  left: number;
}

/**
 * The attribute of the element that reads the safe areas: a test finds it by this attribute and gives it the values
 * that jsdom cannot compute.
 */
export const SAFE_AREA_PROBE_ATTR = 'data-safe-area-probe';

/**
 * The safe areas of the screen (the page has `viewport-fit=cover`): the notch, the Dynamic Island, the rounded
 * corners, the home indicator. They also limit the size of the surface (dialog.css). Only CSS knows them (`env()`),
 * so an invisible element with these paddings reads them. Without safe areas (a desktop browser) all are 0, and a
 * window moves up to the edges of the browser window.
 */
function safeArea(): SafeArea {
  const probe = document.createElement('div');
  probe.setAttribute(SAFE_AREA_PROBE_ATTR, '');
  probe.style.cssText = 'position: fixed; visibility: hidden; pointer-events: none; padding: '
    + 'env(safe-area-inset-top) env(safe-area-inset-right) env(safe-area-inset-bottom) env(safe-area-inset-left);';
  document.body.appendChild(probe);
  const style = getComputedStyle(probe);
  const px = (value: string) => parseFloat(value) || 0;
  const area = {
    top: px(style.paddingTop), right: px(style.paddingRight),
    bottom: px(style.paddingBottom), left: px(style.paddingLeft),
  };
  probe.remove();
  return area;
}

/**
 * The maximum size of the surface in pixels, as the browser computes it from the stylesheet, or `null` before the
 * surface is mounted and where the stylesheet gives no length (a maximized surface, no design system). The safe
 * area of the screen is known only to CSS (`env()`), so the limit is read from the surface, not computed here.
 */
function surfaceLimit(surface: Element | null, property: 'maxWidth' | 'maxHeight'): number | null {
  const value = surface ? getComputedStyle(surface)[property] : '';
  return value.endsWith('px') ? parseFloat(value) : null;
}

/**
 * The CSS value of a configured window size: a size in percent is a share of the browser window (the token
 * `--tl-size-viewport-width` or `--tl-size-viewport-height`), any other size is used as it is. The percentage cannot
 * be left to CSS, which would relate it to the box the window is placed in.
 */
function windowSize(size: string, axis: 'width' | 'height'): string {
  if (!size.endsWith('%')) {
    return size;
  }
  return `calc(${VIEWPORT_SIZE[axis]} * ${parseFloat(size) / 100})`;
}

/** The size of the browser window along each axis, as the design tokens give it. */
const VIEWPORT_SIZE = {
  width: 'var(--tl-size-viewport-width)',
  height: 'var(--tl-size-viewport-height)',
};

/** The size of the browser window, updated when the browser window is resized. */
function useViewportSize(): { width: number; height: number } {
  const [size, setSize] = useState(() => ({ width: window.innerWidth, height: window.innerHeight }));
  useEffect(() => {
    const update = () => setSize({ width: window.innerWidth, height: window.innerHeight });
    window.addEventListener('resize', update);
    return () => window.removeEventListener('resize', update);
  }, []);
  return size;
}

const I18N_KEYS = {
  'js.window.close': 'Close',
  'js.window.maximize': 'Maximize',
  'js.window.restore': 'Restore',
};

type ResizeDir = 'n' | 'ne' | 'e' | 'se' | 's' | 'sw' | 'w' | 'nw';

const RESIZE_HANDLES: ResizeDir[] = ['n', 'ne', 'e', 'se', 's', 'sw', 'w', 'nw'];

/** The cursor a resize handle shows, kept for the whole gesture by the drag shield. */
const RESIZE_CURSORS: Record<ResizeDir, string> = {
  n: 'ns-resize', s: 'ns-resize',
  e: 'ew-resize', w: 'ew-resize',
  ne: 'nesw-resize', sw: 'nesw-resize',
  nw: 'nwse-resize', se: 'nwse-resize',
};

/**
 * Window chrome: title bar, close button, scrollable body, footer button bar, resize handles.
 *
 * State:
 * - title: string
 * - width: string (pixels, e.g. "500px", or percent of the browser window's width, e.g. "80%")
 * - height: string | null (pixels or percent of the browser window's height; null: the height of the content)
 * - customWidth, customHeight: number | absent (the size the user gave the window when last resizing
 *   it; used instead of width and the automatic height only while it fits into the browser window,
 *   so a size remembered on a larger screen never pushes the title bar or footer out of reach)
 * - resizable: boolean
 * - closable: boolean (default: true)
 * - child: ChildDescriptor
 * - toolbar: ChildDescriptor (clique-grouped TLToolbar for the title bar, may be absent)
 * - footer: ChildDescriptor (the collapsing TLToolbar the footer consists of, may be absent)
 *
 * The footer holds that one toolbar and nothing beside it, so the width it is granted is the
 * footer's and the toolbar gives it up again down to its overflow trigger. A toolbar without a
 * command renders nothing, which leaves the footer strip empty and the stylesheet hides it.
 *
 * Without a height (and without a size the user gave it), the window grows with its content but never shrinks
 * while it is open: the tallest height it had stays its minimum, capped by the browser window.
 *
 * A double click on a resize handle gives the window its configured size back and makes the server
 * forget the remembered one - the way back from a size the user no longer wants.
 *
 * On a small screen (the compact display class of the browser window) the window fills the browser window without margin
 * and is displayed maximized: width, height, the grown height, moving and resizing do not apply, and title bar and
 * footer stay while the body scrolls.
 *
 * The window is a frame for floating elements (useFloatingFrame): an element floating in its content - a
 * floating action button - is placed against the edges of its body, above the footer.
 */
const TLWindow: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState<Partial<WindowStateJson>>();
  const sendCommand = useTLCommand();
  const i18n = useI18N(I18N_KEYS);

  const title = state.title ?? '';
  const serverWidth = windowSize(state.width ?? '32rem', 'width');
  const serverHeight = state.height != null ? windowSize(state.height, 'height') : null;
  const customWidth = state.customWidth ?? null;
  const customHeight = state.customHeight ?? null;
  const resizable = state.resizable === true;
  // A window held open by ongoing work: Escape is left to the enclosing scope and the close
  // button stays visible, but disabled.
  const closable = state.closable !== false;
  const child = state.child;
  const toolbar = state.toolbar;
  const footer = state.footer;

  // Local dimensions during resize (null = use server values).
  const [localWidth, setLocalWidth] = useState<number | null>(null);
  const [localHeight, setLocalHeight] = useState<number | null>(null);

  // Position state: null = centered by flexbox, set = absolute positioning.
  const [position, setPosition] = useState<{ x: number; y: number } | null>(null);
  const positionRef = useRef<{ x: number; y: number } | null>(null);

  // Maximize state.
  const [maximized, setMaximized] = useState(false);

  // On a small screen every window fills the browser window, without margin, whatever size it is given; it can be
  // neither moved nor resized there. The display class is the one of the browser window, the same the app shell
  // reports. What the user did to the window on a larger screen is kept for when the browser window grows again.
  const compact = useDisplayClass() === 'compact';
  const fullscreen = maximized || compact;
  const regularBoundsRef = useRef<{ x: number; y: number; w: number | null; h: number | null } | null>(null);

  // Refs to track latest local dimensions inside event handlers (avoids stale closures).
  const localWidthRef = useRef<number | null>(null);
  const localHeightRef = useRef<number | null>(null);

  const windowRef = useRef<HTMLDivElement>(null);
  const floating = useFloatingFrame();

  // The surface's margin to the viewport (--tl-space-lg): the scrim has no padding. The surface caps at the viewport
  // minus 2 x a margin of at least this token and at least the safe area of the screen (dialog.css). Resizing and the
  // check of a remembered size read that cap from the surface; this token is the fallback before the surface is
  // mounted.
  const margin = useTokenPx(windowRef, '--tl-space-lg', DEFAULT_MARGIN);
  const marginRef = useRef(margin);
  marginRef.current = margin;

  const viewport = useViewportSize();
  const customFits = customWidth != null && customHeight != null
    && customWidth <= maxWindowWidth(windowRef.current, viewport.width, margin)
    && customHeight <= maxWindowHeight(windowRef.current, viewport.height, margin);
  const dragState = useRef<{
    dir: ResizeDir;
    startX: number;
    startY: number;
    startW: number;
    startH: number;
    startPos: { x: number; y: number };
    symmetric: boolean;
  } | null>(null);

  // A window without a height of its own grows with its content but does not shrink back while it is open: the
  // tallest height it had becomes its minimum, so that a content getting shorter (another tab, no selection) moves
  // neither its footer nor - centered - the window itself. A size the user gives the window replaces this, and the
  // next opening is a new window starting at the height of its content.
  const growing = serverHeight == null && localHeight == null && !customFits && !fullscreen;
  const [grownHeight, setGrownHeight] = useState(0);
  useEffect(() => {
    if (!growing) {
      setGrownHeight(0);
      return;
    }
    const el = windowRef.current;
    if (!el) return;
    const observer = new ResizeObserver(() => {
      const height = Math.ceil(el.getBoundingClientRect().height);
      setGrownHeight(current => Math.max(current, height));
    });
    observer.observe(el);
    return () => observer.disconnect();
  }, [growing]);

  const handleClose = useCallback(() => {
    sendCommand('close');
  }, [sendCommand]);

  // Trap focus within the dialog while open (initial focus see initialFocus) and restore focus to
  // the opener (e.g. a table) when it closes.
  useFocusTrap(true, windowRef, initialFocus);

  const handleResizePointerDown = useCallback((dir: ResizeDir, e: React.PointerEvent) => {
    e.preventDefault();
    const el = windowRef.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();

    // Remember whether the dialog was centered before resize started.
    const wasCentered = !positionRef.current;
    const startPos = positionRef.current ?? { x: rect.left, y: rect.top };

    // Switch to absolute positioning so the backdrop click doesn't close the dialog.
    if (wasCentered) {
      positionRef.current = startPos;
      setPosition(startPos);
    }

    dragState.current = {
      dir,
      startX: e.clientX,
      startY: e.clientY,
      startW: rect.width,
      startH: rect.height,
      startPos: { ...startPos },
      symmetric: wasCentered,
    };

    startPointerDrag(e, {
      cursor: RESIZE_CURSORS[dir],

      onMove: (ev) => {
        const ds = dragState.current;
        if (!ds) return;
        const dx = ev.clientX - ds.startX;
        const dy = ev.clientY - ds.startY;
        let w = ds.startW;
        let h = ds.startH;
        let posXDelta = 0;
        let posYDelta = 0;

        if (ds.symmetric) {
          // Symmetric resize: double the size delta so the handle stays under the mouse.
          if (ds.dir.includes('e')) w = ds.startW + 2 * dx;
          if (ds.dir.includes('w')) w = ds.startW - 2 * dx;
          if (ds.dir.includes('s')) h = ds.startH + 2 * dy;
          if (ds.dir.includes('n')) h = ds.startH - 2 * dy;
        } else {
          // Non-symmetric: edge follows mouse, opposite edge stays anchored.
          if (ds.dir.includes('e')) w = ds.startW + dx;
          if (ds.dir.includes('w')) { w = ds.startW - dx; posXDelta = dx; }
          if (ds.dir.includes('s')) h = ds.startH + dy;
          if (ds.dir.includes('n')) { h = ds.startH - dy; posYDelta = dy; }
        }

        // The window never grows beyond the browser window, so the size reported and remembered
        // for it fits again when the window is opened next time.
        const surface = windowRef.current;
        const newW = Math.min(maxWindowWidth(surface, window.innerWidth, marginRef.current), Math.max(MIN_WIDTH, w));
        const newH = Math.min(maxWindowHeight(surface, window.innerHeight, marginRef.current), Math.max(MIN_HEIGHT, h));

        if (ds.symmetric) {
          // Keep center fixed: position shifts by half the size change.
          posXDelta = (ds.startW - newW) / 2;
          posYDelta = (ds.startH - newH) / 2;
        } else {
          // The opposite edge stays anchored, also where the size hit its minimum or maximum.
          if (ds.dir.includes('w')) posXDelta = ds.startW - newW;
          if (ds.dir.includes('n')) posYDelta = ds.startH - newH;
        }

        localWidthRef.current = newW;
        localHeightRef.current = newH;
        setLocalWidth(newW);
        setLocalHeight(newH);

        const newPos = {
          x: ds.startPos.x + posXDelta,
          y: ds.startPos.y + posYDelta,
        };
        positionRef.current = newPos;
        setPosition(newPos);
      },

      onEnd: (_event, dragged) => {
        // A press that stayed where it was leaves the window as it is: the local dimensions still
        // hold what an earlier drag gave it, and reporting them again says nothing new.
        const lw = localWidthRef.current;
        const lh = localHeightRef.current;
        if (dragged && (lw != null || lh != null)) {
          sendCommand('resize', {
            ...(lw != null ? { width: Math.round(lw) } : {}),
            ...(lh != null ? { height: Math.round(lh) } : {}),
          }, BACKGROUND_REPORT);
          // Keep local dimensions — server uses putStateSilent() which does not push back.
        }
        dragState.current = null;
      },

      onCancel: () => {
        // Nothing is reported, so the window returns to the size and place it had before the drag.
        const ds = dragState.current;
        if (ds) {
          localWidthRef.current = ds.startW;
          localHeightRef.current = ds.startH;
          setLocalWidth(ds.startW);
          setLocalHeight(ds.startH);
          const restored = ds.symmetric ? null : { ...ds.startPos };
          positionRef.current = restored;
          setPosition(restored);
        }
        dragState.current = null;
      },
    });
  }, [sendCommand]);

  const handleResetSize = useCallback(() => {
    localWidthRef.current = null;
    localHeightRef.current = null;
    setLocalWidth(null);
    setLocalHeight(null);
    // Centered again, as a window with its configured size is when it opens.
    positionRef.current = null;
    setPosition(null);
    sendCommand('resetSize');
  }, [sendCommand]);

  const handleTitlePointerDown = useCallback((e: React.PointerEvent) => {
    // Only left mouse button; ignore clicks on buttons inside the header.
    if (e.button !== 0 || (e.target as HTMLElement).closest('button')) return;
    e.preventDefault();

    const el = windowRef.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();

    // If first drag, initialize position from current rendered position.
    const wasCentered = positionRef.current === null;
    const startPos = positionRef.current ?? { x: rect.left, y: rect.top };
    const offsetX = e.clientX - startPos.x;
    const offsetY = e.clientY - startPos.y;
    const area = safeArea();

    // The place the window ends up at is the browser's alone: the server keeps no position, so a
    // finished move reports nothing.
    startPointerDrag(e, {
      cursor: 'grabbing',

      onMove: (ev) => {
        const viewW = window.innerWidth;
        const viewH = window.innerHeight;
        let newX = ev.clientX - offsetX;
        let newY = ev.clientY - offsetY;

        // Constrain to the viewport less the safe areas of the screen. A window larger than that space stands at
        // its top and left edge.
        const elW = el.offsetWidth;
        const elH = el.offsetHeight;
        if (newX + elW > viewW - area.right) newX = viewW - area.right - elW;
        if (newY + elH > viewH - area.bottom) newY = viewH - area.bottom - elH;
        if (newX < area.left) newX = area.left;
        if (newY < area.top) newY = area.top;

        const pos = { x: newX, y: newY };
        positionRef.current = pos;
        setPosition(pos);
      },

      onCancel: () => {
        // The window goes back where it was picked up, a centered one back to the center.
        const restored = wasCentered ? null : { ...startPos };
        positionRef.current = restored;
        setPosition(restored);
      },
    });
  }, []);

  const handleToggleMaximize = useCallback(() => {
    if (maximized) {
      // Restore.
      const rb = regularBoundsRef.current;
      if (rb) {
        setPosition(rb.x !== -1 ? { x: rb.x, y: rb.y } : null);
        setLocalWidth(rb.w);
        setLocalHeight(rb.h);
      }
      setMaximized(false);
    } else {
      // Save current bounds. A centered window is restored centered and with the size it had
      // (the configured or the remembered one), not pinned to the place and width it was rendered
      // at: pinned, its top would stay where it was while its content may have grown since, and it
      // could reach below the bottom edge of the browser window.
      regularBoundsRef.current = {
        x: positionRef.current?.x ?? -1,
        y: positionRef.current?.y ?? -1,
        w: localWidth,
        h: localHeight,
      };
      setMaximized(true);
      setPosition({ x: 0, y: 0 });
      setLocalWidth(null);
      setLocalHeight(null);
    }
  }, [maximized, localWidth, localHeight]);

  const style: React.CSSProperties = fullscreen
    ? {}
    : {
        width: localWidth != null ? localWidth + 'px' : customFits ? customWidth + 'px' : serverWidth,
        ...(localHeight != null
          ? { height: localHeight + 'px' }
          : serverHeight != null
            ? { height: serverHeight }
            : {}),
        // The remembered height is a minimum only, so content that has grown since still fits.
        ...(customFits && localHeight == null
          ? { minHeight: customHeight + 'px' }
          : {}),
        // A minimum wins over the maximum of the stylesheet, so the grown height is capped here.
        ...(growing && grownHeight > 0
          ? { minHeight: Math.min(grownHeight, maxWindowHeight(windowRef.current, viewport.height, margin)) + 'px' }
          : {}),
        ...(position
          ? { position: 'absolute' as const, left: position.x + 'px', top: position.y + 'px' }
          : {}),
      };

  const titleId = controlId + '-title';

  const maximizeLabel = maximized ? i18n['js.window.restore'] : i18n['js.window.maximize'];

  return (
    <KeyboardScopeProvider modal>
      {closable && <EscapeToClose onClose={handleClose} />}
      <div
        id={controlId}
        className={rootClassName(state, 'tl-dialog__surface')}
        style={style}
        ref={windowRef}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        data-tl-state={fullscreen ? 'maximized' : undefined}
      >
        <div
          className="tl-titlebar"
          onPointerDown={fullscreen ? undefined : handleTitlePointerDown}
          onDoubleClick={resizable && !compact ? handleToggleMaximize : undefined}
        >
          <h2 className="tl-titlebar__title tl-type-heading-sm" id={titleId}>{title}</h2>
          {!!toolbar && (
            <div className="tl-titlebar__actions">
              <TLChild control={toolbar} />
            </div>
          )}
          {/* Maximizing only makes sense for resizable windows; fixed-size dialogs (e.g. login) omit it. */}
          {resizable && !compact && (
            <button
              type="button"
              className={buttonClassName({ appearance: 'ghost', small: true, icon: true })}
              onClick={handleToggleMaximize}
              aria-label={maximizeLabel}
              {...tooltipProps(maximizeLabel)}
            >
              <ThemeIcon encoded={maximized ? ICON_RESTORE : ICON_MAXIMIZE} className="tl-button__icon tl-icon-sm" />
            </button>
          )}
          <button
            type="button"
            className={buttonClassName({ appearance: 'ghost', small: true, icon: true })}
            onClick={handleClose}
            disabled={!closable}
            aria-label={i18n['js.window.close']}
            {...tooltipProps(i18n['js.window.close'])}
          >
            <ThemeIcon encoded={ICON_CLOSE} className="tl-button__icon tl-icon-sm" />
          </button>
        </div>
        <FloatingRail host={floating} edge="top" />
        <div className="tl-dialog__body tl-region">
          <SurfaceProvider value={OVERLAY_SURFACE}>
            <FloatingFrame host={floating}>
              <FillBarrier>
                <TLChild control={child} />
              </FillBarrier>
            </FloatingFrame>
          </SurfaceProvider>
        </div>
        <FloatingRail host={floating} edge="bottom" />
        {!!footer && (
          <ButtonDefaults appearance="secondary">
            <div className="tl-button-bar">
              <TLChild control={footer} />
            </div>
          </ButtonDefaults>
        )}
        {resizable && !fullscreen && RESIZE_HANDLES.map(dir => (
          <div
            key={dir}
            className="tl-dialog__resize"
            data-tl-edge={dir}
            onPointerDown={(e) => handleResizePointerDown(dir, e)}
            onDoubleClick={handleResetSize}
          />
        ))}
      </div>
    </KeyboardScopeProvider>
  );
};

export default TLWindow;
