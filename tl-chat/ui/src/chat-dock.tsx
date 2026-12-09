import {
  EscapeToClose,
  FillBarrier,
  ICON_CLOSE,
  KeyboardScopeProvider,
  React,
  rootClassName,
  TLChild,
  usePart,
  useTLCommand,
  useTLState,
} from 'tl-react-bridge'
import type { BadgeJson, TLCellProps } from 'tl-react-bridge'
import { chatIdOf, readBootstrap, useChat } from './chat-store'
import { bundle } from './i18n'

const { useCallback, useEffect, useMemo, useRef, useState } = React

/** Opens or closes the panel. Must match `ChatDockControl.CMD_SET_OPEN`. */
export const CMD_SET_OPEN = 'setOpen'

/** Argument of {@link CMD_SET_OPEN}: whether the panel is open. Must match `ChatDockControl.ARG_OPEN`. */
export const ARG_OPEN = 'open'

/**
 * State key of the badge the launcher shows, as the server's `BadgeDisplay` writes it; absent or
 * `null` for none. Must match `ChatDockControl.BADGE`.
 */
export const DOCK_BADGE = 'badge'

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
   * The badge of the closed launcher, e.g. what the sections of a side rail in the panel count
   * beyond what the user has seen; `null` for none.
   */
  badge: Partial<BadgeJson> | null
}

/** Reads the frame a `<chat-dock/>` control serialized. */
export function readDockState(state: Record<string, unknown>): DockState {
  const badge = state[DOCK_BADGE]
  return {
    icon: typeof state.icon === 'string' ? state.icon : '',
    label: typeof state.label === 'string' ? state.label.trim() : '',
    open: state.dockOpen === true,
    badge: badge && typeof badge === 'object' ? (badge as Partial<BadgeJson>) : null,
  }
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
 * **A dock steps aside for a page that shows its conversation.** Not for the transport any more -
 * a window carries as many conversations as it shows - but because these two are the *same* one:
 * two composers on one draft channel overwrite each other's text. While a `<chat-conversation/>` of this chat id is mounted
 * outside a dock, this element therefore renders nothing at all: no panel, no launcher, and its
 * content is unmounted rather than hidden. A dock that is open when such a page appears closes, so
 * that its conversation stops offering the agent anything on the server as well.
 */
export function TLChatDock({ controlId }: TLCellProps) {
  const state = useTLState()
  const boot = useMemo(() => readBootstrap(state), [state])
  const { chat } = useChat(chatIdOf(state, controlId), boot)
  const labels = useMemo(() => bundle(chat.language), [chat.language])
  const dock = useMemo(() => readDockState(state), [state])
  const content = state.content ?? null
  const command = useTLCommand()

  // Follows the click at once and the server's state whenever it changes.
  const [open, setOpenState] = useState(dock.open)
  useEffect(() => setOpenState(dock.open), [dock.open])
  const setOpen = useCallback(
    (next: boolean) => {
      setOpenState(next)
      void command(CMD_SET_OPEN, { [ARG_OPEN]: next })
    },
    [command],
  )

  /*
   * The content from the second commit on, not the first.
   *
   * On the first commit this dock cannot know yet whether the page shows its conversation: a
   * `<chat-conversation/>` announces itself from an effect, which runs after that commit. Mounting
   * the content meanwhile would build a second copy of the page's conversation only to unmount it a
   * moment later. One commit later the answer is in.
   */
  const [settled, setSettled] = useState(false)
  useEffect(() => setSettled(true), [])
  const panelRef = useRef<HTMLDivElement | null>(null)
  const launcherRef = useRef<HTMLElement | null>(null)
  const Button = usePart('Button')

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
  // its conversation must stop offering the agent its pane, the page's is the one shown.
  const standsDown = chat.conversationsOutsideDock > 0
  useEffect(() => {
    if (standsDown && open) setOpen(false)
  }, [standsDown, open, setOpen])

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
      >
        <KeyboardScopeProvider active={panelHasFocus}>
          <EscapeToClose onClose={close} />
          <div className="tl-chat-dock__body">
            <FillBarrier>
              {content != null && settled ? <TLChild control={content} /> : null}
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
