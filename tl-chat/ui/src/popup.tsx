import { React, anchoredOverlayProps, createPortal, usePopupSurface } from 'tl-react-bridge'
import type { PopoverPlacement } from 'tl-react-bridge'

/**
 * The class of a surface of the chat in the body, outside the elements of the chat: a root of the chat's tokens and
 * base styles of its own (`styles.css`).
 */
export const CHAT_POPUP_CLASS = 'tl-chat-popup'

/**
 * A popup of the chat showing content rather than commands - how full the context is, what the subagents do: a
 * dialog that is not modal, in the shell of every floating surface of the UI (`usePopupSurface`).
 *
 * It is a `tl-popover tl-popover--content` portaled to the body and placed at its anchor, the trigger that opened it.
 * When it opens, the focus goes into it; Escape and a press outside close it. Closed with Escape, it gives the focus
 * to its trigger; closed otherwise (its own close button) while the focus was in it, the focus goes back to where it
 * was when it opened - the trigger. The focus may leave it with Tab, as from any dialog that is not modal.
 */
export function ChatPopup({
  open,
  anchor,
  placement,
  onClose,
  id,
  label,
  className,
  children,
}: {
  open: boolean
  /** The trigger the popup stands at. */
  anchor: HTMLElement | null
  placement: PopoverPlacement
  /** Closes the popup: Escape, a press outside. */
  onClose: () => void
  id?: string
  /** The name of the dialog. */
  label: string
  /** The class of the content, which brings its own inset. */
  className?: string
  children: React.ReactNode
}) {
  const { setRefs, style } = usePopupSurface<HTMLDivElement>({
    open,
    anchor,
    placement,
    onClose,
    initialFocus: 'container',
    trapFocus: false,
  })
  if (!open) return null
  return createPortal(
    <div
      ref={setRefs}
      id={id}
      className={`tl-popover tl-popover--content ${CHAT_POPUP_CLASS}${className ? ` ${className}` : ''}`}
      role="dialog"
      aria-label={label}
      style={style}
      {...anchoredOverlayProps}
    >
      {children}
    </div>,
    document.body,
  )
}
