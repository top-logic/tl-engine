import {
  BACKGROUND_COMMAND,
  EscapeToClose,
  FillBarrier,
  followedPageLink,
  ICON_CLOSE,
  isRightToLeft,
  KeyboardScopeProvider,
  leavePageWhenAnswered,
  React,
  rootClassName,
  TLChild,
  TLControlContext,
  tokenPx,
  useDisplayClass,
  usePart,
  useResizeGesture,
  useTLCommand,
  useTLState,
  useViewportSize,
  viewportLength,
} from 'tl-react-bridge'
import type { BadgeJson, ResizeEdge, ResizeSize, TLCellProps } from 'tl-react-bridge'
import { readBootstrap, useChat } from './chat-store'
import { STATE_CONVERSATION } from './conversation-frames'
import { bundle } from './i18n'

const { useCallback, useContext, useEffect, useMemo, useRef, useState } = React

/** Opens or closes the panel. Must match `ChatDockControl.CMD_SET_OPEN`. */
export const CMD_SET_OPEN = 'setOpen'

/** State key: whether the panel is open. Must match `ChatDockControl.STATE_OPEN`. */
const DOCK_OPEN = 'dockOpen'

/** Argument of {@link CMD_SET_OPEN}: whether the panel is open. Must match `ChatDockControl.ARG_OPEN`. */
export const ARG_OPEN = 'open'

/**
 * State key of the badge the launcher shows, as the server's `BadgeDisplay` writes it; absent or
 * `null` for none. Must match `ChatDockControl.BADGE`.
 */
export const DOCK_BADGE = 'badge'

/**
 * Remembers the size the user dragged the panel to, with {@link ARG_WIDTH} and {@link ARG_HEIGHT}.
 * Must match `ChatDockControl.CMD_RESIZE`.
 */
export const CMD_RESIZE = 'resize'

/** Argument of {@link CMD_RESIZE}: the width in pixels. Must match `ResizeArguments.WIDTH`. */
export const ARG_WIDTH = 'width'

/** Argument of {@link CMD_RESIZE}: the height in pixels. Must match `ResizeArguments.HEIGHT`. */
export const ARG_HEIGHT = 'height'

/** Forgets the size the user gave the panel. Must match `ChatDockControl.CMD_RESET_SIZE`. */
export const CMD_RESET_SIZE = 'resetSize'

/**
 * State key: whether a `<chat-conversation>` outside the dock shows the dock's conversation in the
 * same window, which makes the dock stand down. Must match `ChatDockControl.STATE_SHOWN_OUTSIDE`.
 */
export const DOCK_SHOWN_OUTSIDE = 'shownOutside'

/** State key of the configured width, e.g. `800px` or `60%`. Must match `ChatDockControl.STATE_WIDTH`. */
export const DOCK_WIDTH = 'dockWidth'

/** State key of the configured height. Must match `ChatDockControl.STATE_HEIGHT`. */
export const DOCK_HEIGHT = 'dockHeight'

/** State key of the width in pixels the user gave the panel. Must match `ChatDockControl.STATE_SAVED_WIDTH`. */
export const DOCK_SAVED_WIDTH = 'dockSavedWidth'

/** State key of the height in pixels the user gave the panel. Must match `ChatDockControl.STATE_SAVED_HEIGHT`. */
export const DOCK_SAVED_HEIGHT = 'dockSavedHeight'

/**
 * The edges the panel is resized at, from left to right: the left one, the top one and the corner
 * between them. The launcher holds the bottom right corner.
 */
export const DOCK_RESIZE_EDGES: readonly ResizeEdge[] = ['w', 'n', 'nw']

/**
 * The edges the panel is resized at, from right to left: the dock stands at the inline end of the
 * window, the bottom left corner, so the free edges are the right one, the top one and the corner
 * between them.
 */
export const DOCK_RESIZE_EDGES_RTL: readonly ResizeEdge[] = ['e', 'n', 'ne']

/**
 * The edges away from the launcher, in the writing direction at the given element (the document
 * without one).
 */
export function dockResizeEdges(at: Element | null): readonly ResizeEdge[] {
  if (typeof document === 'undefined') return DOCK_RESIZE_EDGES
  return isRightToLeft(at ?? document.documentElement) ? DOCK_RESIZE_EDGES_RTL : DOCK_RESIZE_EDGES
}

/** What a `<chat-dock/>` control puts into its state, as the browser reads it. */
export interface DockState {
  /** Encoded ThemeImage of the launcher glyph; empty: the launcher shows its label. */
  icon: string
  /** The dock's name, already localised; empty for the chat's own wording. */
  label: string
  /**
   * Whether the panel is open. The server's state, because a conversation in a closed dock offers
   * the agent nothing.
   */
  open: boolean
  /**
   * Whether a `<chat-conversation>` outside the dock shows the dock's conversation in the same
   * window; the server decides it.
   */
  shownOutside: boolean
  /**
   * The badge of the closed launcher, e.g. what the sections of a side rail in the panel count
   * beyond what the user has seen; `null` for none.
   */
  badge: Partial<BadgeJson> | null
  /** The configured width of the panel, e.g. `800px` or `60%`; `null` for the stylesheet's. */
  width: string | null
  /** The configured height of the panel; `null` for the stylesheet's. */
  height: string | null
  /** The size the user gave the panel, remembered for the account; `null` for none. */
  saved: ResizeSize | null
}

/** Reads the frame a `<chat-dock/>` control serialized. */
export function readDockState(state: Record<string, unknown>): DockState {
  const badge = state[DOCK_BADGE]
  const savedWidth = state[DOCK_SAVED_WIDTH]
  const savedHeight = state[DOCK_SAVED_HEIGHT]
  return {
    icon: typeof state.icon === 'string' ? state.icon : '',
    label: typeof state.label === 'string' ? state.label.trim() : '',
    open: state[DOCK_OPEN] === true,
    shownOutside: state[DOCK_SHOWN_OUTSIDE] === true,
    badge: badge && typeof badge === 'object' ? (badge as Partial<BadgeJson>) : null,
    width: typeof state[DOCK_WIDTH] === 'string' ? (state[DOCK_WIDTH] as string) : null,
    height: typeof state[DOCK_HEIGHT] === 'string' ? (state[DOCK_HEIGHT] as string) : null,
    saved:
      typeof savedWidth === 'number' && typeof savedHeight === 'number'
        ? { width: savedWidth, height: savedHeight }
        : null,
  }
}

/** The width of the panel's border on each side, which the smallest panel adds to the conversation's minimum. */
const BORDER_PX = 1

/** The smallest and the largest size of the panel. */
export interface DockLimits {
  min: ResizeSize
  max: ResizeSize
}

/**
 * The sizes the panel may take in a browser window of the given size, from the dock's tokens (read
 * at the given element; the stylesheet's values without one): the largest is the window less the
 * offsets and, in height, less the launcher below the panel - the `--chat-dock-max-*` tokens of the
 * stylesheet; the smallest keeps the conversation usable. Where the window is smaller than that, the
 * window wins.
 */
export function dockLimits(at: Element | null, viewport: { width: number; height: number }): DockLimits {
  const offset = tokenPx(at, '--chat-dock-offset', 24)
  const launcher = tokenPx(at, '--chat-dock-launcher', 56)
  const gap = tokenPx(at, '--chat-dock-gap', 12)
  const max = {
    width: viewport.width - 2 * offset,
    height: viewport.height - launcher - gap - 2 * offset,
  }
  const min = {
    width: tokenPx(at, '--chat-conversation-min-width', 320) + 2 * BORDER_PX,
    height: tokenPx(at, '--chat-dock-min-height', 320),
  }
  return {
    min: { width: Math.min(min.width, max.width), height: Math.min(min.height, max.height) },
    max,
  }
}

/** The given size limited to the given largest one. */
function fitted(size: ResizeSize, max: ResizeSize): ResizeSize {
  return { width: Math.min(size.width, max.width), height: Math.min(size.height, max.height) }
}

/**
 * The size of the panel, as inline style: the size the user is dragging it to, else the size
 * remembered for the account - limited to the browser window for as long as the window is smaller,
 * the remembered value itself stays - else the configured size, capped by the stylesheet's largest
 * one. Nothing for the stylesheet's own size.
 */
function panelStyle(
  dragged: ResizeSize | null,
  saved: ResizeSize | null,
  dock: DockState,
  limits: DockLimits | null,
): React.CSSProperties {
  const shown = dragged ?? (saved && limits ? fitted(saved, limits.max) : saved)
  if (shown) {
    return { width: `${shown.width}px`, height: `${shown.height}px` }
  }
  const style: Record<string, string> = {}
  if (dock.width) {
    style['--chat-dock-width'] = `min(${viewportLength(dock.width, 'width')}, var(--chat-dock-max-width))`
  }
  if (dock.height) {
    style['--chat-dock-height'] = `min(${viewportLength(dock.height, 'height')}, var(--chat-dock-max-height))`
  }
  return style as React.CSSProperties
}

/** What the launcher shows beside its glyph. */
export type LauncherMark = 'busy' | 'badge' | 'none'

/**
 * Which of the two marks the launcher carries.
 *
 * Both belong to the *closed* dock only: beside an open panel showing exactly those N things, "N
 * new since you last looked" says nothing, and a busy composer is already saying it is busy. A run
 * in progress wins over a count, because it is the newer fact and the count will follow it.
 */
export function launcherMark(
  open: boolean,
  busy: boolean,
  badge: Partial<BadgeJson> | null,
): LauncherMark {
  if (open) return 'none'
  if (busy) return 'busy'
  return badge ? 'badge' : 'none'
}

/**
 * `<chat-dock/>`: a floating launcher that opens the chat over the page.
 *
 * The dock is a frame. It renders a button in the corner of the window and, over the page, a card
 * holding whatever the application nested inside it - normally one `<chat>` with the session list,
 * the conversation and a side rail.
 *
 * **The panel is hidden when closed, never unmounted.** Everything the conversation is - the event
 * stream, the transcript, the open run - lives in the elements inside it, and the store drops a
 * chat when its last element leaves. A dock that unmounted its panel would therefore hand the user
 * a new, empty conversation every time they opened it, and would stop hearing about a run it
 * started.
 *
 * The launcher is what a closed dock still says: the badge the server sends ({@link DOCK_BADGE}),
 * e.g. what a side rail in the panel counts beyond what the user has seen, and a dot while the agent
 * works.
 *
 * **Whether the panel is open is the server's state too** ({@link CMD_SET_OPEN}): a conversation in a
 * closed dock offers the agent nothing - no channel to present on, no page command, no facts - while
 * nobody sees it.
 *
 * **The user resizes the open panel** at the edges away from the launcher: its inline start edge,
 * its top edge and the corner between them ({@link dockResizeEdges}); the launcher holds the
 * opposite corner. The size is remembered for
 * the account ({@link CMD_RESIZE}) and shown limited to the browser window while that is smaller; a
 * double click on a grip returns to the configured size ({@link CMD_RESET_SIZE}). A compact display
 * has no grips.
 *
 * **On a compact display a link to a page of the application closes the dock**, which covers the page
 * there. A link to another site, or one that opens a window or a tab, leaves it open.
 *
 * **A dock steps aside for a page that shows its conversation.** The page's conversation is the
 * one the user navigated to, and a second view of the same conversation in the dock says nothing
 * new. The server decides it ({@link DOCK_SHOWN_OUTSIDE}): while a `<chat-conversation/>` outside a
 * dock shows the dock's conversation in the same window, this element renders nothing at all: no
 * panel, no launcher, and its content is unmounted rather than hidden. A dock that is open when such
 * a page appears closes, so that its conversation stops offering the agent anything on the server as
 * well.
 */
export function TLChatDock({ controlId }: TLCellProps) {
  const state = useTLState()
  const boot = useMemo(() => readBootstrap(state), [state])
  const { chat } = useChat(controlId, boot, state[STATE_CONVERSATION])
  const labels = useMemo(() => bundle(chat.language), [chat.language])
  const dock = useMemo(() => readDockState(state), [state])
  const content = state.content ?? null
  const command = useTLCommand()

  // Follows the click at once and the server's state whenever it changes. The click is noted in the
  // state as well, like the value of a field, so that a panel the server keeps as it is goes back.
  const control = useContext(TLControlContext)
  const [open, setOpenState] = useState(dock.open)
  useEffect(() => setOpenState(dock.open), [dock.open])
  const setOpen = useCallback(
    (next: boolean) => {
      setOpenState(next)
      control?.store.applyPatch({ [DOCK_OPEN]: next })
      void command(CMD_SET_OPEN, { [ARG_OPEN]: next })
    },
    [command, control],
  )

  const panelRef = useRef<HTMLDivElement | null>(null)
  const launcherRef = useRef<HTMLElement | null>(null)
  const Button = usePart('Button')

  /*
   * The size. The panel stays anchored at the launcher, so dragging its inline start or top edge
   * moves only that edge. Without a browser window (a render to markup) nothing limits it.
   */
  const viewport = useViewportSize()
  const compact = useDisplayClass() === 'compact'
  const limits = typeof document === 'undefined' ? null : dockLimits(panelRef.current, viewport)
  // The remembered size, until the user resets it: the server's answer to the reset follows.
  const [savedDropped, setSavedDropped] = useState(false)
  useEffect(() => setSavedDropped(false), [dock.saved?.width, dock.saved?.height])
  const resize = useResizeGesture({
    surface: panelRef,
    edges: dockResizeEdges(panelRef.current),
    minSize: limits?.min ?? { width: 0, height: 0 },
    maxSize: () => dockLimits(panelRef.current, { width: window.innerWidth, height: window.innerHeight }).max,
    onResize: (size) => {
      void command(CMD_RESIZE, { [ARG_WIDTH]: size.width, [ARG_HEIGHT]: size.height }, BACKGROUND_COMMAND)
    },
    onReset: () => {
      setSavedDropped(true)
      void command(CMD_RESET_SIZE)
    },
  })
  const style = panelStyle(resize.size, savedDropped ? null : dock.saved, dock, limits)

  const name = dock.label || labels.dockName
  const badge = dock.badge
  const mark = launcherMark(open, chat.busy, badge)

  const toggle = useCallback(() => setOpen(!open), [open, setOpen])

  // Focus follows the panel: into it when it opens, back to the launcher when it closes. Skipped on
  // the first render, so a page configured `open="true"` does not take the focus from the page.
  const wasOpen = useRef(open)
  useEffect(() => {
    if (open === wasOpen.current) return
    wasOpen.current = open
    if (open) panelRef.current?.focus()
    else launcherRef.current?.focus()
  }, [open])

  /*
   * Escape closes the open dock while the focus is in its panel - through the keyboard dispatcher's
   * stack of scopes, so that a layer opened inside answers it first: the drawer of a side rail, a
   * popover. Closing the dock with it would take the user two steps back for one key. The Escape of
   * an input method composition is the dispatcher's to ignore.
   */
  const panelHasFocus = useCallback(
    () => open && panelRef.current != null && panelRef.current.contains(document.activeElement),
    [open],
  )
  const close = useCallback(() => setOpen(false), [setOpen])

  // A page that starts showing this conversation closes an open dock: the dock stands down, and
  // its conversation must stop offering the agent its pane, the page's is the one shown. The panel
  // follows the server's answer: a dock the server keeps open is not asked to close over and over.
  const standsDown = dock.shownOutside
  useEffect(() => {
    if (standsDown && open) void command(CMD_SET_OPEN, { [ARG_OPEN]: false })
  }, [standsDown, open, command])

  /*
   * On a compact display the panel covers the page, so a link in it to a page of the application
   * closes the dock, as choosing an entry closes the drawer of the sidebar: the user sees the page
   * the link leads to - or, if unsaved input refuses to leave the current one, the question about it.
   */
  const followLink = useCallback(
    (event: React.MouseEvent) => {
      const page = compact ? followedPageLink(event.nativeEvent) : null
      if (page === null) return
      // The page loaded shows the dock as the server knows it, so the server has to know first.
      event.preventDefault()
      // A field reports its text when it loses the focus, which a tap on a link takes from it only in
      // some browsers: the message being written must arrive before the page is left as well.
      if (panelHasFocus()) (document.activeElement as HTMLElement).blur()
      setOpen(false)
      leavePageWhenAnswered(page)
    },
    [compact, panelHasFocus, setOpen],
  )

  const panelId = `${controlId}-panel`

  // A session that is not signed in cannot chat, and the servlet refuses every call it makes. A
  // launcher onto that is an invitation to a dead end, so the dock shows nothing at all - unlike an
  // element that a view gave a place to, which says why it is empty.
  //
  // The page showing this conversation itself is the other such case: there is nothing for a dock
  // to open, and a second view of one conversation is what the window cannot carry.
  if (!chat.authenticated || standsDown) {
    return <div id={controlId} className={rootClassName(state, 'tl-chat-dock', 'is-stood-down')} />
  }

  return (
    <div
      id={controlId}
      className={rootClassName(state, 'tl-chat-dock', open && 'is-open')}
    >
      <div
        id={panelId}
        ref={panelRef}
        className="tl-chat-dock__panel"
        role="dialog"
        aria-label={name}
        tabIndex={-1}
        hidden={!open}
        style={style}
        onClick={followLink}
      >
        {compact
          ? null
          : resize.handles.map(({ edge, props }) => (
              <div key={edge} className="tl-chat-dock__resize" {...props} />
            ))}
        <KeyboardScopeProvider active={panelHasFocus}>
          <EscapeToClose onClose={close} />
          <div className="tl-chat-dock__body">
            <FillBarrier>
              {content != null ? <TLChild control={content} /> : null}
            </FillBarrier>
          </div>
        </KeyboardScopeProvider>
      </div>

      <div className="tl-chat-dock__launcher tl-fab__main">
        <Button
          ref={launcherRef}
          label={open ? labels.dockClose(name) : labels.dockOpen(name)}
          image={open ? ICON_CLOSE : dock.icon || undefined}
          display="icon-only"
          appearance="primary"
          badge={mark === 'badge' ? badge : null}
          aria-expanded={open}
          aria-controls={panelId}
          onClick={toggle}
        />
        {mark === 'busy' ? (
          <span className="tl-chat-dock__busy" role="status" aria-label={labels.dockBusy} />
        ) : null}
      </div>
    </div>
  )
}
