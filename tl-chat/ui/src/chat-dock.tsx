import {
  BACKGROUND_COMMAND,
  BACKGROUND_REPORT,
  DisplayClassProvider,
  EscapeToClose,
  FillBarrier,
  followedPageLink,
  HeadBar,
  HeadOffer,
  ICON_CLOSE,
  isRightToLeft,
  KeyboardScopeProvider,
  leavePageWhenAnswered,
  movedSize,
  PRESS_SLOP_PX,
  React,
  rootClassName,
  separatorMove,
  separatorStep,
  startPointerDrag,
  TLChild,
  TLControlContext,
  tokenPx,
  useBarFocus,
  useDisplayClass,
  useFocusTrap,
  useHeadBar,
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

const { useCallback, useContext, useEffect, useLayoutEffect, useMemo, useRef, useState } = React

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
 * Remembers where the user moved the launcher, with {@link ARG_POSITION}. Must match
 * `ChatDockControl.CMD_MOVE`.
 */
export const CMD_MOVE = 'move'

/**
 * Argument of {@link CMD_MOVE}: the distance of the launcher from the inline end edge of the browser
 * window in pixels. Must match `ChatDockControl.ARG_POSITION`.
 */
export const ARG_POSITION = 'position'

/**
 * Reports whether the panel fills the browser window when it is open, with {@link ARG_FILLING}. Must match
 * `ChatDockControl.CMD_SET_FILLING`.
 */
export const CMD_SET_FILLING = 'setFilling'

/** Argument of {@link CMD_SET_FILLING}. Must match `ChatDockControl.ARG_FILLING`. */
export const ARG_FILLING = 'filling'

/** State key of what was reported last with {@link CMD_SET_FILLING}. Must match `ChatDockControl.STATE_FILLING`. */
export const DOCK_FILLING = 'dockFilling'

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
 * State key of the distance in pixels of the launcher from the inline end edge of the browser window
 * the user gave it. Must match `ChatDockControl.STATE_SAVED_POSITION`.
 */
export const DOCK_SAVED_POSITION = 'dockSavedPosition'

/** The token of the stylesheet for the distance of the launcher from the inline end edge of the window. */
const POSITION_TOKEN = '--chat-dock-position'

/** The edges the panel is resized at with a grip at its left edge, and with one at its right edge. */
const LEFT_EDGES: readonly ResizeEdge[] = ['w', 'n', 'nw']
const RIGHT_EDGES: readonly ResizeEdge[] = ['e', 'n', 'ne']

/**
 * The edges of both sides. The edges of either side follow each other as they do there: the second side
 * comes and goes while the user drags a grip of the first one, whose element must not be moved in the
 * document meanwhile, or the browser takes the pointer from it.
 */
const BOTH_EDGES: readonly ResizeEdge[] = ['w', 'e', 'n', 'nw', 'ne']

/** Which side edges of the panel can be dragged while the other one stays in place. */
export interface DockSides {
  /** The inline start edge: the panel ends where the launcher ends. */
  start: boolean
  /** The inline end edge: the panel starts at the margin of the window. */
  end: boolean
}

/** The free side edge of a panel above a launcher at the inline end of the window. */
const START_SIDE: DockSides = { start: true, end: false }

/**
 * The edges the panel is resized at: the top edge, the given side edges and the corners between them,
 * in the writing direction at the given element (the document without one).
 */
export function dockResizeEdges(at: Element | null, sides: DockSides = START_SIDE): readonly ResizeEdge[] {
  const rtl = typeof document !== 'undefined' && isRightToLeft(at ?? document.documentElement)
  if (sides.start && sides.end) return BOTH_EDGES
  return sides.end === rtl ? LEFT_EDGES : RIGHT_EDGES
}

/** The part of the bridge's description of a child control the dock reads. */
interface ContentDescriptor {
  controlId?: string
}

/** The place of the launcher, as distances in pixels from the inline end edge of the browser window. */
interface LauncherPlace {
  /** Where it is shown. */
  position: number
  /** Its place at the inline end of the window. */
  min: number
  /** Its place at the inline start of the window. */
  max: number
}

/** Measures the place of the launcher in the row of the dock. */
function launcherPlace(launcher: Element): LauncherPlace {
  const row = launcher.parentElement!.getBoundingClientRect()
  const box = launcher.getBoundingClientRect()
  const rtl = isRightToLeft(launcher)
  const fromEnd = (rect: DOMRect) => (rtl ? rect.left : window.innerWidth - rect.right)
  const min = fromEnd(row)
  return { position: fromEnd(box), min, max: Math.max(min, min + row.width - box.width) }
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
  /**
   * The distance of the launcher from the inline end edge of the window the user gave it, remembered
   * for the account; `null` for the stylesheet's.
   */
  position: number | null
  /** Whether the server knows the panel as filling the browser window. */
  filling: boolean
}

/** Reads the frame a `<chat-dock/>` control serialized. */
export function readDockState(state: Record<string, unknown>): DockState {
  const badge = state[DOCK_BADGE]
  const savedWidth = state[DOCK_SAVED_WIDTH]
  const savedHeight = state[DOCK_SAVED_HEIGHT]
  const savedPosition = state[DOCK_SAVED_POSITION]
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
    position: typeof savedPosition === 'number' ? savedPosition : null,
    filling: state[DOCK_FILLING] === true,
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
 * at the given element, the panel; the stylesheet's values without one): the largest is the row the
 * panel stands in - the window less its margins - and, in height, the window less the offsets and the
 * launcher below the panel, or the largest height the stylesheet gives the panel: only CSS knows the
 * safe areas of the screen (`env()`). The smallest keeps the conversation usable. Where the window is
 * smaller than that, the window wins.
 */
export function dockLimits(at: Element | null, viewport: { width: number; height: number }): DockLimits {
  const offset = tokenPx(at, '--chat-dock-offset', 24)
  const launcher = tokenPx(at, '--chat-dock-launcher', 56)
  const gap = tokenPx(at, '--chat-dock-gap', 12)
  const cssHeight = at ? getComputedStyle(at).maxHeight : ''
  const windowHeight = viewport.height - launcher - gap - 2 * offset
  const max = {
    width: at?.parentElement?.getBoundingClientRect().width || viewport.width - 2 * offset,
    height: cssHeight.endsWith('px') ? Math.min(windowHeight, parseFloat(cssHeight)) : windowHeight,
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

/**
 * Whether a browser window leaves the panel less height than its smallest one, as that of a phone held
 * sideways does: a card there would not hold a conversation.
 *
 * @param limits The sizes the panel may take, from {@link dockLimits} at the same element.
 */
function tooLowForCard(at: Element | null, limits: DockLimits): boolean {
  // The token itself: the smallest size of the limits gives way to the largest one.
  return limits.max.height < tokenPx(at, '--chat-dock-min-height', 320)
}

/** The given size limited to the given largest one. */
function fitted(size: ResizeSize, max: ResizeSize): ResizeSize {
  return { width: Math.min(size.width, max.width), height: Math.min(size.height, max.height) }
}

/**
 * The width the panel may take while it ends where the launcher ends: the largest one less the
 * distance the launcher was moved.
 */
function widthBeforeLauncher(launcher: Element, max: ResizeSize): number {
  const { position, min } = launcherPlace(launcher)
  return max.width - (position - min)
}

/**
 * The size of the panel, as values of the tokens of the stylesheet: the size the user dragged it to,
 * else the size remembered for the account - limited to the browser window for as long as the window
 * is smaller, the value itself stays - else the configured size, capped by the stylesheet's largest
 * one. Nothing for the stylesheet's own size.
 */
function panelStyle(
  dragged: ResizeSize | null,
  saved: ResizeSize | null,
  dock: DockState,
  limits: DockLimits | null,
): React.CSSProperties {
  const style: Record<string, string> = {}
  const given = dragged ?? saved
  if (given) {
    const shown = limits ? fitted(given, limits.max) : given
    style['--chat-dock-width'] = `${shown.width}px`
    style['--chat-dock-height'] = `${shown.height}px`
    return style as React.CSSProperties
  }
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
 * **The user moves the launcher** along the lower edge of the window, by dragging it or with the
 * arrow keys left and right while it has the focus: it may cover a command of the page there. The
 * place is remembered for the account once the drag or the key press ends ({@link CMD_MOVE}), as the
 * distance from the inline end edge of the window; a window too narrow for it shows the launcher at
 * the nearest place that is entirely visible and leaves the remembered one alone. The panel ends
 * where the launcher ends, or as far beyond it as it needs to be entirely visible. A press that does
 * not move the launcher sideways is a click, a drag never is.
 *
 * **The user resizes the open panel** at its top edge, at a side edge and at the corner between them
 * ({@link dockResizeEdges}). The side edge is the one that is free: the inline start edge while the
 * panel ends where the launcher ends, the inline end edge while the panel starts at the margin of
 * the window, and both where both is the case. The other edge stays in place, so the grip stays under
 * the pointer. The size is remembered for
 * the account ({@link CMD_RESIZE}) and shown limited to the browser window while that is smaller; a
 * double click on a grip returns to the configured size ({@link CMD_RESET_SIZE}).
 *
 * **Where the window is too small for a card, the open panel fills it**: on a compact display, and in a
 * window too low for the smallest card, as that of a phone held sideways. A head at the top edge takes the
 * place of the launcher: it shows the title and the commands of the content, which draws no head of its own
 * below it, and the button that closes the dock. The panel covers the page there and is therefore modal,
 * and its content has the compact display class, here and on the server ({@link CMD_SET_FILLING}). It has
 * no grips and none of the sizes configured or remembered; as soon as the window has room for a card, they
 * apply again. The content stays mounted in between.
 *
 * **A link to a page of the application closes a dock that fills the window**, which covers the page. A
 * link to another site, or one that opens a window or a tab, leaves it open.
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
  // Rendered again with the panel, whose stylesheet gives the limits of its size.
  const [panelElement, setPanelElement] = useState<HTMLDivElement | null>(null)
  const setPanel = useCallback((element: HTMLDivElement | null) => {
    panelRef.current = element
    setPanelElement(element)
  }, [])
  const launcherRef = useRef<HTMLElement | null>(null)
  const launcherBoxRef = useRef<HTMLDivElement | null>(null)
  const Button = usePart('Button')

  /*
   * The position of the launcher: where the user moved it, else the remembered one. The stylesheet
   * keeps it within the window.
   */
  const [moved, setMoved] = useState<number | null>(null)
  const position = moved ?? dock.position
  const [movedText, setMovedText] = useState('')
  const storePosition = useCallback(
    (at: number) => {
      void command(CMD_MOVE, { [ARG_POSITION]: at }, BACKGROUND_COMMAND)
    },
    [command],
  )

  // Whether the press on the launcher did something else than clicking it: the click that follows its
  // release, wherever that happens, does not open or close the dock.
  const pressUsed = useRef(false)
  const startMove = (event: React.PointerEvent<HTMLElement>) => {
    const launcher = launcherBoxRef.current
    if (!launcher || event.button !== 0 || event.isPrimary === false) return
    pressUsed.current = false
    const start = launcherPlace(launcher)
    const towardsEnd = isRightToLeft(launcher) ? -1 : 1
    const pressX = event.clientX
    let at = Math.round(start.position)
    startPointerDrag(event, {
      cursor: 'ew-resize',
      axis: 'x',
      threshold: event.pointerType === 'touch' ? PRESS_SLOP_PX : undefined,
      onMove: (move, dragged) => {
        if (!dragged) return
        pressUsed.current = true
        const { min, max } = launcherPlace(launcher)
        at = Math.round(Math.min(max, Math.max(min, start.position - towardsEnd * (move.clientX - pressX))))
        setMoved(at)
      },
      onEnd: (release, dragged) => {
        if (!dragged) {
          // Released beside the button, the press is given up.
          const box = launcher.getBoundingClientRect()
          pressUsed.current =
            release.clientX < box.left || release.clientX > box.right ||
            release.clientY < box.top || release.clientY > box.bottom
        } else if (at === Math.round(start.position)) {
          setMoved(moved)
        } else {
          storePosition(at)
        }
      },
      onCancel: () => setMoved(moved),
    })
  }

  // The place the keys moved the launcher to, until it is stored: not for every repetition of a key held.
  const keyPosition = useRef<number | null>(null)
  const moveByKey = (event: React.KeyboardEvent) => {
    const launcher = launcherBoxRef.current
    if (!launcher || event.altKey || event.ctrlKey || event.metaKey || event.shiftKey) return
    const move = separatorMove(event.key, 'vertical', launcher)
    if (!move) return
    event.preventDefault()
    event.stopPropagation()
    const { position: shown, min, max } = launcherPlace(launcher)
    // The launcher separates the space before it from the one behind it.
    const at = Math.round(max - movedSize(max - shown, move, 0, max - min, separatorStep(launcher)))
    if (at === Math.round(shown)) return
    keyPosition.current = at
    setMoved(at)
  }
  const endMoveByKey = () => {
    const at = keyPosition.current
    keyPosition.current = null
    const launcher = launcherBoxRef.current
    if (at === null || !launcher) return
    storePosition(at)
    const { min, max } = launcherPlace(launcher)
    const fromStart = max > min ? Math.round((100 * (max - at)) / (max - min)) : 100
    setMovedText(labels.dockMoved(isRightToLeft(launcher) ? 100 - fromStart : fromStart))
  }

  /*
   * The size. The stylesheet keeps the panel at the launcher and within the window, so one side edge
   * stays in place while the other one is dragged: see `sides`. Without a browser window (a render to
   * markup) nothing limits it.
   */
  const viewport = useViewportSize()
  const compact = useDisplayClass() === 'compact'
  const limits = typeof document === 'undefined' ? null : dockLimits(panelElement, viewport)
  const fills = compact || (limits !== null && tooLowForCard(panelElement, limits))
  const covers = open && fills
  // The remembered size, until the user resets it: the server's answer to the reset follows.
  const [savedDropped, setSavedDropped] = useState(false)
  useEffect(() => setSavedDropped(false), [dock.saved?.width, dock.saved?.height])
  const [sides, setSides] = useState(START_SIDE)
  // An edge is dragged only as far as the other one stays in place.
  const dragLimits = (edge: ResizeEdge): DockLimits => {
    const { min, max } = dockLimits(panelRef.current, { width: window.innerWidth, height: window.innerHeight })
    const launcher = launcherBoxRef.current
    if (launcher && edge !== 'n') {
      const room = widthBeforeLauncher(launcher, max)
      const atStart = edge.endsWith('w') !== isRightToLeft(launcher)
      if (atStart) {
        max.width = Math.min(max.width, room)
        min.width = Math.min(min.width, max.width)
      } else {
        min.width = Math.min(max.width, Math.max(min.width, room))
      }
    }
    return { min, max }
  }
  const resize = useResizeGesture({
    surface: panelRef,
    edges: dockResizeEdges(panelRef.current, sides),
    minSize: (edge) => dragLimits(edge).min,
    maxSize: (edge) => dragLimits(edge).max,
    onResize: (size) => {
      void command(CMD_RESIZE, { [ARG_WIDTH]: size.width, [ARG_HEIGHT]: size.height }, BACKGROUND_COMMAND)
    },
    onReset: () => {
      setSavedDropped(true)
      void command(CMD_RESET_SIZE)
    },
  })
  const style = fills ? undefined : panelStyle(resize.size, savedDropped ? null : dock.saved, dock, limits)

  // Which side edges are free follows from where the stylesheet puts the panel.
  const width = (style as Record<string, string> | undefined)?.['--chat-dock-width']
  useLayoutEffect(() => {
    const panel = panelRef.current
    const launcher = launcherBoxRef.current
    if (!panel || !launcher || !open || fills || position === null) {
      setSides(START_SIDE)
      return
    }
    const { position: shown, min } = launcherPlace(launcher)
    const room = widthBeforeLauncher(launcher, dockLimits(panel, viewport).max)
    const taken = panel.getBoundingClientRect().width
    // Within a pixel: the browser places in fractions of one, the sizes and places are whole.
    const start = taken <= room + 1
    const end = taken >= room - 1 && shown > min + 1
    setSides((now) => (now.start === start && now.end === end ? now : { start, end }))
  }, [open, fills, position, width, viewport, dock.shownOutside])

  const name = dock.label || labels.dockName
  const badge = dock.badge
  const mark = launcherMark(open, chat.busy, badge)

  const toggle = (event: React.MouseEvent) => {
    // A click without a pointer (a key, a screen reader) belongs to no press.
    const used = pressUsed.current && event.detail !== 0
    pressUsed.current = false
    if (!used) setOpen(!open)
  }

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
   * Escape closes the open dock while the focus is in its panel, or wherever it is while the panel covers
   * the page - through the keyboard dispatcher's
   * stack of scopes, so that a layer opened inside answers it first: the drawer of a side rail, a
   * popover. Closing the dock with it would take the user two steps back for one key. The Escape of
   * an input method composition is the dispatcher's to ignore.
   */
  const panelHasFocus = useCallback(
    () => open && panelRef.current != null && panelRef.current.contains(document.activeElement),
    [open],
  )
  const close = useCallback(() => setOpen(false), [setOpen])
  const answersKeys = useCallback(() => covers || panelHasFocus(), [covers, panelHasFocus])

  // A page that starts showing this conversation closes an open dock: the dock stands down, and
  // its conversation must stop offering the agent its pane, the page's is the one shown. The panel
  // follows the server's answer: a dock the server keeps open is not asked to close over and over.
  const standsDown = dock.shownOutside
  useEffect(() => {
    if (standsDown && open) void command(CMD_SET_OPEN, { [ARG_OPEN]: false })
  }, [standsDown, open, command])

  // The content is laid out on the server as well, which therefore learns whether the panel fills the
  // window before it is opened. A dock that stands down has no panel to say it of.
  const shown = chat.authenticated && !standsDown && panelElement !== null
  const reported = useRef(dock.filling)
  useEffect(() => {
    if (!shown || reported.current === fills) return
    reported.current = fills
    // The server arranges the content anew, which may mount it again. A field reports its text when it loses
    // the focus: what was typed a moment ago has to arrive before that.
    const focused = panelHasFocus() ? (document.activeElement as HTMLElement) : null
    focused?.blur()
    void command(CMD_SET_FILLING, { [ARG_FILLING]: fills }, BACKGROUND_REPORT)
    focused?.focus({ preventScroll: true })
  }, [shown, fills, command, panelHasFocus])

  // A panel covering the page keeps the focus. It begins and ends with the window turned while the dock
  // is open, too: the user then goes on where they are, e.g. in the message being written.
  const focusInPanel = (panel: HTMLElement) =>
    panel.contains(document.activeElement) ? (document.activeElement as HTMLElement) : null
  useFocusTrap(covers && shown, panelRef, focusInPanel, {
    beneath: true,
    restoreTo: () => {
      const panel = panelRef.current
      return open && panel ? focusInPanel(panel) ?? panel : launcherRef.current
    },
  })
  const bar = useHeadBar()
  // A command of the content leaves the page together with its toolbar: the head keeps the focus.
  const barRef = useBarFocus(controlId)

  /*
   * A panel that fills the window covers the page, so a link in it to a page of the application
   * closes the dock, as choosing an entry closes the drawer of the sidebar: the user sees the page
   * the link leads to - or, if unsaved input refuses to leave the current one, the question about it.
   */
  const followLink = useCallback(
    (event: React.MouseEvent) => {
      const page = fills ? followedPageLink(event.nativeEvent) : null
      if (page === null) return
      // The page loaded shows the dock as the server knows it, so the server has to know first.
      event.preventDefault()
      // A field reports its text when it loses the focus, which a tap on a link takes from it only in
      // some browsers: the message being written must arrive before the page is left as well.
      if (panelHasFocus()) (document.activeElement as HTMLElement).blur()
      setOpen(false)
      leavePageWhenAnswered(page)
    },
    [fills, panelHasFocus, setOpen],
  )

  const panelId = `${controlId}-panel`
  const hintId = `${controlId}-move-hint`
  const action = open ? labels.dockClose(name) : labels.dockOpen(name)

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
      style={position === null ? undefined : ({ [POSITION_TOKEN]: `${position}px` } as React.CSSProperties)}
    >
      <div className="tl-chat-dock__row">
        <div
          id={panelId}
          ref={setPanel}
          className={fills ? 'tl-chat-dock__panel is-filling' : 'tl-chat-dock__panel'}
          role="dialog"
          aria-modal={covers || undefined}
          aria-label={name}
          tabIndex={-1}
          hidden={!open}
          style={style}
          onClick={followLink}
        >
          {fills
            ? null
            : resize.handles.map(({ edge, props }) => (
                <div key={edge} className="tl-chat-dock__resize" {...props} />
              ))}
          <KeyboardScopeProvider active={answersKeys} modal={fills}>
            <EscapeToClose onClose={close} />
            <DisplayClassProvider value={fills ? 'compact' : 'regular'}>
              {fills ? (
                <HeadBar
                  bar={bar}
                  barRef={barRef}
                  className="tl-chat-dock__head"
                  title={name}
                  end={
                    <Button
                      label={labels.dockClose(name)}
                      image={ICON_CLOSE}
                      display="icon-only"
                      appearance="ghost"
                      onClick={close}
                    />
                  }
                />
              ) : null}
              <div className="tl-chat-dock__body">
                <FillBarrier>
                  <HeadOffer
                    head={fills ? bar.head : null}
                    to={(content as ContentDescriptor | null)?.controlId ?? ''}
                  >
                    {content != null ? <TLChild control={content} /> : null}
                  </HeadOffer>
                </FillBarrier>
              </div>
            </DisplayClassProvider>
          </KeyboardScopeProvider>
        </div>
      </div>

      <div className="tl-chat-dock__row">
        <div
          ref={launcherBoxRef}
          className="tl-chat-dock__launcher tl-fab__main"
          hidden={covers}
          onKeyDown={moveByKey}
          onKeyUp={endMoveByKey}
          onBlur={endMoveByKey}
          // The icon may be a picture, which the browser would drag as such.
          onDragStart={(event) => event.preventDefault()}
        >
          <Button
            ref={launcherRef}
            label={action}
            tooltip={`${action}. ${labels.dockMoveHint}`}
            aria-describedby={hintId}
            onPointerDown={startMove}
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
      <span id={hintId} hidden>{labels.dockMoveHint}</span>
      <span role="status" className="tl-visually-hidden">{movedText}</span>
    </div>
  )
}
