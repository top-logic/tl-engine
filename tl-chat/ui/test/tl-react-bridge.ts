/**
 * `tl-react-bridge` as the vitest run sees it.
 *
 * The bridge is the host application's module, external to this bundle and absent from
 * `node_modules`; the browser resolves it through a `<module-script specifier="tl-react-bridge">`.
 * The store's tests import modules that import it, so the run needs something under that name.
 *
 * `React` is the real one (a dev dependency), so a test may render a component with
 * `react-dom/server` and assert on what it produced. The keyboard scopes run on the bridge's own
 * dispatcher and the menus are the bridge's own (their source in `com.top_logic.layout.react`), so a
 * test in a live DOM presses a key and sees which scope answers it and where the focus goes. Everything else is the smallest stand-in that behaves: the control
 * state a test sets, a command sink it can read back, and a marker element in place of a mounted
 * child control - mounting one needs a module registry, an SSE subscription and a store of its own,
 * none of which exists outside a browser.
 */

import RealReact from 'react'
import {
  addBinding,
  createScope,
  initKeyboardDispatcher,
  pageScope,
  registerScope,
  type KeyboardScope,
} from '../../../com.top_logic.layout.react/react-src/bridge/keyboard-dispatcher'

// The resize gesture, the drag gesture, the keys of a separator, the display class, the clock of the account, the size of the browser window and the writing direction are the bridge's own: a test drags the
// dock's edges and sees the size the engine's windows would take. None of them touches the page while it is loaded.
export { useResizeGesture } from '../../../com.top_logic.layout.react/react-src/bridge/resize-gesture'
export { startPointerDrag } from '../../../com.top_logic.layout.react/react-src/bridge/pointer-drag'
export { PRESS_SLOP_PX } from '../../../com.top_logic.layout.react/react-src/bridge/touch-drag'
export { movedSize, separatorMove, separatorStep } from '../../../com.top_logic.layout.react/react-src/bridge/separator'
export { followedPageLink, openOutsideInOwnTab } from '../../../com.top_logic.layout.react/react-src/bridge/page-link'
export { readTabStorage, removeTabStorage, writeTabStorage } from '../../../com.top_logic.layout.react/react-src/bridge/tab-storage'
export { LINK_REL, LINK_TARGET } from '../../../com.top_logic.layout.react/react-src/bridge/address'
export { useScrollArea } from '../../../com.top_logic.layout.react/react-src/bridge/scroll-area'
export { useBarFocus } from '../../../com.top_logic.layout.react/react-src/bridge/bar-focus'
export { DisplayClassProvider, useDisplayClass } from '../../../com.top_logic.layout.react/react-src/bridge/display-class'
export {
  HeadBar,
  HeadName,
  HeadOffer,
  HeadPart,
  useHeadBar,
  useHeadTitle,
  useOfferedHead,
} from '../../../com.top_logic.layout.react/react-src/bridge/head-bar'
export { useViewportSize, viewportLength } from '../../../com.top_logic.layout.react/react-src/bridge/viewport-size'
export { useElementHeight } from '../../../com.top_logic.layout.react/react-src/bridge/element-size'
export {
  VisibleText,
  markInvisibleText,
  unmarkedText,
  visibleString,
} from '../../../com.top_logic.layout.react/react-src/bridge/visible-text'
export { getContextPath } from '../../../com.top_logic.layout.react/react-src/bridge/page-context'
export { tokenPx } from '../../../com.top_logic.layout.react/react-src/bridge/token-px'
export { wallClock } from '../../../com.top_logic.layout.react/react-src/bridge/wall-clock'
export { isRightToLeft } from '../../../com.top_logic.layout.react/react-src/bridge/scroll-strip'

/**
 * The menus and popups of the chat are the bridge's own (their source in `com.top_logic.layout.react`): a test in a
 * live DOM opens one, presses its keys and sees where the focus goes, as on the page. Their modules bring the bridge's
 * runtime along, which listens on the window and the document as soon as it is loaded; a suite without a DOM
 * (rendering to markup only) therefore never loads it, and its menus and popups stay closed and draw nothing. The document-wide listeners of the menus are installed as
 * the bridge installs them when the page loads.
 */
const bridgeMenus =
  typeof document === 'undefined'
    ? null
    : await (async () => {
        const [menu, trigger, surface, popover, icon, icons, parts, focusTrap, outsidePress, runtime] = await Promise.all([
          import('../../../com.top_logic.layout.react/react-src/bridge/menu'),
          import('../../../com.top_logic.layout.react/react-src/bridge/popup-trigger'),
          import('../../../com.top_logic.layout.react/react-src/bridge/popup-surface'),
          import('../../../com.top_logic.layout.react/react-src/bridge/popover'),
          import('../../../com.top_logic.layout.react/react-src/bridge/ThemeIcon'),
          import('../../../com.top_logic.layout.react/react-src/bridge/icons'),
          import('../../../com.top_logic.layout.react/react-src/bridge/parts'),
          import('../../../com.top_logic.layout.react/react-src/bridge/focus-trap'),
          import('../../../com.top_logic.layout.react/react-src/bridge/outside-press'),
          import('../../../com.top_logic.layout.react/react-src/bridge/tl-react-bridge'),
        ])
        initKeyboardDispatcher()
        focusTrap.initFocusTrap()
        outsidePress.initOutsidePress()
        // The line between the sections of a menu.
        parts.registerPart('Divider', () => RealReact.createElement('hr', { className: 'tl-divider' }))
        return { ...menu, ...trigger, ...surface, ...popover, ...icon, ...icons, ...focusTrap, useFocusTrap: runtime.useFocusTrap }
      })()

type MenuModule = typeof import('../../../com.top_logic.layout.react/react-src/bridge/menu')
type TriggerModule = typeof import('../../../com.top_logic.layout.react/react-src/bridge/popup-trigger')
type IconModule = typeof import('../../../com.top_logic.layout.react/react-src/bridge/ThemeIcon')
type SurfaceModule = typeof import('../../../com.top_logic.layout.react/react-src/bridge/popup-surface')
type PopoverModule = typeof import('../../../com.top_logic.layout.react/react-src/bridge/popover')
type FocusTrapModule = typeof import('../../../com.top_logic.layout.react/react-src/bridge/focus-trap')
type RuntimeModule = typeof import('../../../com.top_logic.layout.react/react-src/bridge/tl-react-bridge')

/**
 * A menu rendered to markup only: it is closed, as every menu is when a component is first drawn, and draws nothing.
 * Asked to draw an open menu without a DOM, it says what the suite lacks.
 */
export const Menu: MenuModule['Menu'] = (props) => {
  if (bridgeMenus !== null) return RealReact.createElement(bridgeMenus.Menu, props)
  if (props.open) throw new Error('An open menu of the bridge needs a DOM (`@vitest-environment jsdom`).')
  return null
}
export const MenuItem: MenuModule['MenuItem'] = (props) =>
  bridgeMenus === null ? null : RealReact.createElement(bridgeMenus.MenuItem, props)
export const MenuHeader: MenuModule['MenuHeader'] = (props) =>
  bridgeMenus === null ? null : RealReact.createElement(bridgeMenus.MenuHeader, props)
export const MenuSeparator: MenuModule['MenuSeparator'] = () =>
  bridgeMenus === null ? null : RealReact.createElement(bridgeMenus.MenuSeparator)
export const ThemeIcon: IconModule['ThemeIcon'] = (props) =>
  bridgeMenus === null ? null : RealReact.createElement(bridgeMenus.ThemeIcon, props)

/** The pages of a menu drawn to markup only: always the first level, as a menu opens. */
const FIRST_LEVEL: ReturnType<MenuModule['useMenuPages']> = {
  page: null,
  openPage: () => {},
  goBack: () => {},
  rowId: (pageId) => pageId,
  rowProps: (pageId) => ({ id: pageId, className: '', onSelect: () => {} }),
  menuProps: { id: '', style: undefined, onKeyDown: () => {}, layoutKey: null },
  level: (entries) => entries,
}

export const useMenuPages: MenuModule['useMenuPages'] = (options) =>
  bridgeMenus === null ? FIRST_LEVEL : bridgeMenus.useMenuPages(options)

/** A popup drawn to markup only is closed: no place, no focus, no listeners. */
const CLOSED_SURFACE = { surfaceRef: { current: null }, setRefs: () => {}, style: {} }

export const usePopupSurface: SurfaceModule['usePopupSurface'] = (options) =>
  bridgeMenus === null ? CLOSED_SURFACE : bridgeMenus.usePopupSurface(options)

export const usePopover: PopoverModule['usePopover'] = (options) =>
  bridgeMenus === null ? { setFloating: () => {}, style: {} } : bridgeMenus.usePopover(options)

export const firstFocusable: FocusTrapModule['firstFocusable'] = (container, fieldsOnly) =>
  bridgeMenus === null ? null : bridgeMenus.firstFocusable(container, fieldsOnly)

/** The trap of the real bridge; without a DOM nothing has the focus. */
export const useFocusTrap: RuntimeModule['useFocusTrap'] = (...args) => bridgeMenus?.useFocusTrap(...args)

/** See `anchoredOverlayProps` of the real bridge. */
export const anchoredOverlayProps = { 'data-tl-anchored-overlay': '' } as const

/** See `focusTargetProps` of the real bridge. */
export const focusTargetProps = { 'data-tl-focus-target': '' } as const

export { createPortal } from 'react-dom'

export const usePopupTrigger: TriggerModule['usePopupTrigger'] = (open, setOpen, kind) =>
  bridgeMenus === null
    ? { onClick: () => setOpen(!open), expanded: open, haspopup: kind }
    : bridgeMenus.usePopupTrigger(open, setOpen, kind)

/** See `ICON_NEXT` of the real bridge. */
export const ICON_NEXT = 'css:fa-solid fa-chevron-right'

/** See `ICON_SEARCH` of the real bridge. */
export const ICON_SEARCH = 'css:fa-solid fa-magnifying-glass'

export const React = RealReact

/** The control state `useTLState()` hands to the component under test. */
let controlState: Record<string, unknown> = {}

/** Every command the component under test dispatched, in order. */
let dispatched: { name: string; args?: Record<string, unknown>; options?: CommandOptions }[] = []

/** Sets what `useTLState()` returns; call it before rendering. */
export function setTLState(state: Record<string, unknown>): void {
  controlState = state
}

/** The commands dispatched so far, and a reset. */
export function tlCommands(): { name: string; args?: Record<string, unknown>; options?: CommandOptions }[] {
  return dispatched
}

export function resetTLBridge(): void {
  controlState = {}
  dispatched = []
  patchListeners.clear()
  subscribeHook = null
  uploads.length = 0
  uploadForms.length = 0
  escapeHandlers.length = 0
  uploadAnswer = async () => ({ success: true })
  pageLeaving = false
  pagesLeftFor.length = 0
  commandAnswer = async () => undefined
}

/** Whether `isPageLeaving` says the page is leaving. */
let pageLeaving = false

/** See `isPageLeaving` of the real bridge. */
export function isPageLeaving(): boolean {
  return pageLeaving
}

/** The addresses the page was left for since the last reset, each with the commands sent before. */
export const pagesLeftFor: { url?: string; after: string[] }[] = []

/** See `leavePageWhenAnswered` of the real bridge: records the address, and loads nothing. */
export function leavePageWhenAnswered(url?: string): void {
  pagesLeftFor.push({ url, after: dispatched.map((command) => command.name) })
}

/** The `onClose` of every `EscapeToClose` rendered, in order: what Escape in its scope runs. */
export const escapeHandlers: (() => void)[] = []

/** The keyboard scope `KeyboardScopeProvider` opens for its children, as in the real bridge. */
const KeyboardScopeContext = RealReact.createContext<KeyboardScope | null>(null)

/**
 * The bridge's provider of a keyboard scope, on the bridge's own dispatcher: the scope is created
 * when the provider first renders and is on the dispatcher's stack while it is mounted, so a test in
 * a live DOM sees which scope a key press reaches. Rendered to markup only, it just renders its
 * children.
 */
export const KeyboardScopeProvider = ({
  active,
  modal,
  children,
}: {
  active?: () => boolean
  modal?: boolean
  children?: RealReact.ReactNode
}) => {
  const activeRef = RealReact.useRef(active)
  activeRef.current = active
  const modalRef = RealReact.useRef(modal)
  modalRef.current = modal
  const scope = RealReact.useMemo(
    () => createScope(() => (activeRef.current ? activeRef.current() : true), () => modalRef.current === true),
    [],
  )
  RealReact.useEffect(() => {
    initKeyboardDispatcher()
    return registerScope(scope)
  }, [scope])
  return RealReact.createElement(KeyboardScopeContext.Provider, { value: scope }, children)
}

/**
 * Binds Escape to `onClose` in the enclosing scope, as in the real bridge, and records it, see
 * {@link escapeHandlers}.
 */
export const EscapeToClose = ({ onClose }: { onClose: () => void }) => {
  escapeHandlers.push(onClose)
  const scope = RealReact.useContext(KeyboardScopeContext) ?? pageScope()
  const onCloseRef = RealReact.useRef(onClose)
  onCloseRef.current = onClose
  RealReact.useEffect(
    () =>
      addBinding(scope, 'ESCAPE', () => {
        onCloseRef.current()
        return true
      }),
    [scope],
  )
  return null
}

/**
 * The bridge's keyboard scope of an overlay, on the bridge's own dispatcher: while `active`, a scope
 * of its own binding `bindings`, opened when it becomes active and therefore above every scope
 * already open.
 */
export function useStandaloneKeyboardScope(active: boolean, bindings: Record<string, () => boolean | void>): void {
  const bindingsRef = RealReact.useRef(bindings)
  bindingsRef.current = bindings
  RealReact.useEffect(() => {
    if (!active) return
    initKeyboardDispatcher()
    const scope = createScope(() => true)
    for (const gesture of Object.keys(bindingsRef.current)) {
      addBinding(scope, gesture, () => bindingsRef.current[gesture]?.())
    }
    return registerScope(scope)
  }, [active])
}

/** The check of the real bridge, which the key handlers of the chat depend on. */
export function isCompositionKey(event: KeyboardEvent): boolean {
  return event.isComposing || event.keyCode === 229
}

/** Sets what `isPageLeaving` answers. */
export function setPageLeaving(leaving: boolean): void {
  pageLeaving = leaving
}

/** The listeners `subscribe` added, by the id the window's stream addresses its patches to. */
const patchListeners = new Map<string, Set<(patch: Record<string, unknown>) => void>>()

/** Told the id of a control that gets its first listener; see {@link onSubscribe}. */
let subscribeHook: ((controlId: string) => void) | null = null

/** Calls `hook` whenever a control gets its first listener, until the bridge is reset. */
export function onSubscribe(hook: ((controlId: string) => void) | null): void {
  subscribeHook = hook
}

export function subscribe(controlId: string, listener: (patch: Record<string, unknown>) => void): void {
  const set = patchListeners.get(controlId) ?? new Set()
  const first = set.size === 0
  set.add(listener)
  patchListeners.set(controlId, set)
  if (first) subscribeHook?.(controlId)
}

export function unsubscribe(controlId: string, listener: (patch: Record<string, unknown>) => void): void {
  const set = patchListeners.get(controlId)
  set?.delete(listener)
  if (set?.size === 0) patchListeners.delete(controlId)
}

/** Whether anybody listens to `controlId` now. */
export function isSubscribed(controlId: string): boolean {
  return (patchListeners.get(controlId)?.size ?? 0) > 0
}

/** Delivers one patch of the window's event stream, as the bridge does. */
export function emitPatch(controlId: string, patch: Record<string, unknown>): void {
  for (const listener of [...(patchListeners.get(controlId) ?? [])]) listener(patch)
}

export function register(): void {
  /* no element registry in a test run */
}

/** See `TLControlContext` of the real bridge; `null` unless a test provides the store of the control. */
export const TLControlContext = RealReact.createContext<{
  store: { applyPatch(patch: Record<string, unknown>): void }
} | null>(null)

export function useTLState(): Record<string, unknown> {
  return controlState
}

/** The bridge's own composition: the component's classes, then the configured `cssClass`. */
export function rootClassName(
  state: Record<string, unknown>,
  ...classes: (string | false | null | undefined)[]
): string {
  const configured = state.cssClass
  const all = typeof configured === 'string' ? [...classes, configured] : classes
  return all.filter(Boolean).join(' ')
}

/** See `CommandResponse` of the real bridge. */
export type CommandResponse = Record<string, unknown>

/** Options of a command, as the bridge's `useTLCommand` function takes them. */
export interface CommandOptions {
  flushFields?: boolean
  ignoreStaleUi?: boolean
  background?: boolean
}

/** See `BACKGROUND_COMMAND` of the real bridge. */
export const BACKGROUND_COMMAND: Readonly<CommandOptions> = Object.freeze({ background: true })

/** See `BACKGROUND_REPORT` of the real bridge. */
export const BACKGROUND_REPORT: Readonly<CommandOptions> = Object.freeze({ background: true, ignoreStaleUi: true })

/** What a dispatched command is answered with; `undefined` by default, like a failed command. */
let commandAnswer: (name: string, args?: Record<string, unknown>) => Promise<CommandResponse | undefined> =
  async () => undefined

/** Sets how a dispatched command is answered, until the next reset. */
export function answerCommands(
  answer: (name: string, args?: Record<string, unknown>) => Promise<CommandResponse | undefined>,
): void {
  commandAnswer = answer
}

/**
 * The command function `useTLCommand` hands out: records the command, then answers it as
 * `answerCommands` set.
 */
export const tlCommand = async (
  name: string,
  args?: Record<string, unknown>,
  options?: CommandOptions,
): Promise<CommandResponse | undefined> => {
  dispatched.push({ name, args, options })
  return commandAnswer(name, args)
}

export function useTLCommand(): (
  command: string,
  args?: Record<string, unknown>,
  options?: CommandOptions,
) => Promise<CommandResponse | undefined> {
  return tlCommand
}

/** The uploads `useTLUpload`'s function sent since the last reset: the files of each. */
export const uploads: File[][] = []

/** The uploads `useTLUpload`'s function sent since the last reset: the whole form of each. */
export const uploadForms: FormData[] = []

/** What an upload is answered with; a plain success by default. */
let uploadAnswer: (files: File[]) => Promise<CommandResponse | undefined> = async () => ({ success: true })

/** Sets how an upload is answered, until the next reset. */
export function answerUploads(answer: (files: File[]) => Promise<CommandResponse | undefined>): void {
  uploadAnswer = answer
}

/** The upload function `useTLUpload` hands out: records the files, then answers as `answerUploads` set. */
export const tlUpload = async (formData: FormData): Promise<CommandResponse | undefined> => {
  const files = formData.getAll('file').filter((value): value is File => value instanceof File)
  uploads.push(files)
  uploadForms.push(formData)
  return uploadAnswer(files)
}

export function useTLUpload(): (formData: FormData) => Promise<CommandResponse | undefined> {
  return tlUpload
}

/** What `useTLDataUrl` hands out: a data URL of a control named for the test. */
export const TL_DATA_URL = '/react-api/data?controlId=test-control&windowName=test-window'

export function useTLDataUrl(): string {
  return TL_DATA_URL
}

/** The files saved with `downloadBlob`, in order. */
const savedFiles: { url: string; fileName: string }[] = []

/** Why `downloadBlob` does not get the data; `null` if it does. */
let downloadFailure: 'not-found' | 'error' | null = null

/** The files saved so far. */
export function tlSavedFiles(): { url: string; fileName: string }[] {
  return savedFiles
}

/** Forgets the saved files and sets why the next ones fail, if they do. */
export function resetTLDownloads(failure: 'not-found' | 'error' | null = null): void {
  savedFiles.length = 0
  downloadFailure = failure
}

/** See `downloadBlob` of the real bridge; records the file instead of saving it. */
export async function downloadBlob(
  url: string,
  fileName: string,
  onFailure?: (failure: 'not-found' | 'error') => void,
): Promise<boolean> {
  if (downloadFailure) {
    onFailure?.(downloadFailure)
    return false
  }
  savedFiles.push({ url, fileName })
  return true
}

/** Ends the fill chain, which a test has no layout for: renders the children as they are. */
export function FillBarrier({ children }: { children?: RealReact.ReactNode }) {
  return RealReact.createElement(RealReact.Fragment, null, children)
}

/** A child control as a marker element: what it is, not what it would render. */
export function TLChild({ control }: { control: unknown }) {
  const descriptor = (control ?? {}) as { controlId?: string; module?: string }
  return RealReact.createElement('tl-child', {
    'data-control-id': descriptor.controlId ?? '',
    'data-module': descriptor.module ?? '',
  })
}

/** See `BadgeJson` of the real bridge. */
export interface BadgeJson {
  content: string
  dot: boolean
  role: 'brand' | 'error' | 'warning' | 'success' | 'info'
  label: string
}

/**
 * The part `Badge` as a marker element carrying the state it was given, so a test asserts on what
 * the component asked the part to draw, not on how the default part draws it.
 */
export function StateBadge({ badge, alone }: { badge: Partial<BadgeJson>; alone: boolean }) {
  return RealReact.createElement('tl-badge', {
    'data-content': badge.content,
    'data-dot': badge.dot === true ? 'true' : undefined,
    'data-role': badge.role,
    'data-label': badge.label,
    'data-alone': alone ? 'true' : undefined,
  })
}

/** The naming rule of the real bridge's `labelWithBadge`. */
export function labelWithBadge(
  label: string | undefined,
  badge: Partial<BadgeJson> | null | undefined,
): string | undefined {
  let name: string | undefined
  if (badge) {
    if (badge.dot === true) name = badge.label
    else if (badge.label && badge.content) name = badge.label + ': ' + badge.content
    else name = badge.label ?? badge.content
  }
  if (!name) return label
  return label ? label + ', ' + name : name
}

/** See `ICON_PREVIOUS` of the real bridge. */
export const ICON_PREVIOUS = 'css:fa-solid fa-chevron-left'

/** See `ICON_CLOSE` of the real bridge. */
export const ICON_CLOSE = 'css:fa-solid fa-xmark'

/** The defaults, as the real bridge answers until the translations have arrived. */
export function useI18N<K extends string>(keys: Record<K, string>): Record<K, string> {
  return keys
}

/** See the icon constants of the real bridge. */
export const ICON_STOP = 'css:fa-solid fa-stop'
export const ICON_EDIT = 'css:fa-solid fa-pen'
export const ICON_SEND = 'css:fa-solid fa-arrow-up'
export const ICON_RATE_GOOD = 'css:fa-regular fa-thumbs-up'
export const ICON_RATE_BAD = 'css:fa-regular fa-thumbs-down'
export const ICON_REGENERATE = 'css:fa-solid fa-arrow-rotate-right'
export const ICON_SCROLL_TO_END = 'css:fa-solid fa-arrow-down'

/**
 * The part `Button` as a plain button naming what the component asked the part to draw, with the
 * accessible name and states of the real part: the label as text where the button shows it, as
 * `aria-label` where it shows an icon, the badge in the name, `aria-pressed` for a toggle.
 */
function ButtonStub({
  ref,
  label,
  image,
  display,
  appearance,
  danger: _danger,
  small: _small,
  checked,
  disabled,
  tooltip,
  badge,
  className,
  onClick,
  ...attributes
}: {
  ref?: RealReact.Ref<HTMLButtonElement>
  label?: string
  image?: string
  display?: string
  appearance?: string
  danger?: boolean
  small?: boolean
  checked?: boolean
  disabled?: boolean
  tooltip?: string
  badge?: Partial<BadgeJson> | null
  className?: string
  onClick?: (event: RealReact.MouseEvent<HTMLElement>) => void
  [attribute: string]: unknown
}) {
  const showLabel = display !== 'icon-only' || !image
  return RealReact.createElement(
    'button',
    {
      ref,
      type: 'button',
      className,
      disabled,
      'aria-label': image || display === 'icon-only' ? labelWithBadge(label, badge) : undefined,
      'aria-pressed': checked,
      'data-image': image,
      'data-appearance': appearance,
      'data-tooltip': tooltip,
      ...attributes,
      onClick,
    },
    showLabel ? label : null,
    badge ? RealReact.createElement(StateBadge, { badge, alone: !showLabel }) : null,
  )
}

/** See `ICON_ADD`, `ICON_FILE`, `ICON_UNDO` and `ICON_IMPROVE` of the real bridge. */
export const ICON_ADD = 'css:fa-solid fa-plus'
export const ICON_FILE = 'css:fa-regular fa-file'
export const ICON_UNDO = 'css:fa-solid fa-arrow-rotate-left'
export const ICON_IMPROVE = 'css:fa-solid fa-wand-magic-sparkles'

/** The tooltip attributes of the real bridge's `tooltipProps`, as one attribute a test can read. */
export function tooltipProps(text?: string | null): Record<string, string> {
  return text ? { 'data-tooltip': text } : {}
}

/** The bridge's test whether a target lies on interactive content within a surface, the surface not counted. */
export function isInteractiveWithin(target: EventTarget | null, surface: Element): boolean {
  const hit = target instanceof Element ? target.closest('input, textarea, select, button, a, [role="button"], [role="checkbox"], [role="radio"], [role="switch"]') : null
  return hit !== null && hit !== surface && surface.contains(hit)
}

/** Whether a click on the element ends a text selection within it. */
export function endsTextSelection(element: Element): boolean {
  const selection = window.getSelection()
  return Boolean(selection && !selection.isCollapsed && selection.rangeCount > 0 && element.contains(selection.getRangeAt(0).commonAncestorContainer))
}

/** What opening an element offers. */
export interface ActivationAction {
  label: string
  disabled: boolean
  tooltip?: string | null
}

/** The bridge's openable element, mode `click`: a click on the element opens it, except on interactive content. */
export function activationProps(
  action: ActivationAction | null | undefined,
  activate: () => void,
  mode: 'click' | 'double',
): Record<string, unknown> {
  if (!action || mode !== 'click') return {}
  return {
    className: 'tl-activatable',
    ...tooltipProps(action.tooltip),
    onClick: (event: RealReact.MouseEvent<HTMLElement>) => {
      if (!action.disabled && !isInteractiveWithin(event.target, event.currentTarget)) activate()
    },
  }
}

/** The bridge's button out of sight naming an element a click opens. */
export function ActivationButton({ action, activate }: { action: ActivationAction; activate: () => void }) {
  return RealReact.createElement(
    'button',
    { type: 'button', className: 'tl-activatable__action', disabled: action.disabled, onClick: activate },
    action.label,
  )
}

/**
 * The part `MenuTrigger` as a plain button: its free content, else the icon alone named by the label,
 * else the label; marked with the kind of surface it opens and whether that is open.
 */
function MenuTriggerStub({
  ref,
  appearance,
  expanded,
  haspopup = 'menu',
  label,
  icon,
  small: _small,
  children,
  className,
  onClick,
  ...attributes
}: {
  ref?: RealReact.Ref<HTMLButtonElement>
  appearance?: string
  expanded: boolean
  haspopup?: string
  label?: string
  icon?: string
  small?: boolean
  children?: RealReact.ReactNode
  className?: string
  onClick?: (event: RealReact.MouseEvent<HTMLElement>) => void
  [attribute: string]: unknown
}) {
  const iconOnly = children === undefined && !!icon
  return RealReact.createElement(
    'button',
    {
      ref,
      type: 'button',
      className,
      'aria-expanded': expanded,
      'aria-haspopup': haspopup,
      'aria-label': iconOnly ? label : undefined,
      'data-image': icon,
      'data-appearance': appearance,
      ...attributes,
      onClick,
    },
    children !== undefined ? children : iconOnly ? null : label,
  )
}

/** The part `DisclosureToggle` as a plain button named by its label and marked with `aria-expanded`. */
function DisclosureToggleStub({
  expanded,
  label,
  opens: _opens,
  disabled,
  className,
  onClick,
  ...attributes
}: {
  expanded: boolean
  label: string
  opens?: string
  disabled?: boolean
  className?: string
  onClick?: (event: RealReact.MouseEvent<HTMLElement>) => void
  [attribute: string]: unknown
}) {
  return RealReact.createElement('button', {
    type: 'button',
    className,
    disabled,
    'aria-expanded': expanded,
    'aria-label': label,
    ...attributes,
    onClick,
  })
}

/** The part `Checkbox` as a native checkbox (`role="switch"` for a switch), in a label naming it. */
function CheckboxStub({
  checked,
  display,
  label,
  disabled,
  className,
  onChange,
  ...attributes
}: {
  checked: boolean
  display?: string
  label?: RealReact.ReactNode
  disabled?: boolean
  className?: string
  onChange?: (checked: boolean) => void
  [attribute: string]: unknown
}) {
  const box = RealReact.createElement('input', {
    type: 'checkbox',
    role: display === 'switch' ? 'switch' : undefined,
    className: label === undefined ? className : undefined,
    checked,
    disabled,
    ...attributes,
    onChange: (event: RealReact.ChangeEvent<HTMLInputElement>) => onChange?.(event.target.checked),
  })
  return label === undefined ? box : RealReact.createElement('label', { className }, box, label)
}

/**
 * The part `Chip`: a button for a chip running an action, else a plain element; a removable chip
 * holds a remove button named by its `removeLabel`. The color role stands in `data-color-role`.
 */
function ChipStub({
  label,
  detail,
  icon,
  colorRole,
  disabled,
  tooltip,
  className,
  onClick,
  onRemove,
  removeLabel,
  ...attributes
}: {
  label: RealReact.ReactNode
  detail?: string
  icon?: string
  colorRole?: string
  disabled?: boolean
  tooltip?: string
  className?: string
  onClick?: (event: RealReact.MouseEvent<HTMLElement>) => void
  onRemove?: (event: RealReact.SyntheticEvent<HTMLElement>) => void
  removeLabel?: string
  [attribute: string]: unknown
}) {
  const content = [label, detail !== undefined ? ' ' + detail : null]
  const own = {
    className,
    'data-image': icon,
    'data-color-role': colorRole,
    'data-tooltip': tooltip,
    ...attributes,
  }
  const remove = onRemove
    ? RealReact.createElement('button', { type: 'button', 'aria-label': removeLabel, disabled, onClick: onRemove })
    : null
  if (onClick && !onRemove) {
    return RealReact.createElement('button', { type: 'button', disabled, ...own, onClick }, ...content)
  }
  return RealReact.createElement(
    'span',
    own,
    onClick ? RealReact.createElement('button', { type: 'button', disabled, onClick }, ...content) : content,
    remove,
  )
}

/** The part `Spinner`: a progress bar named by its label, else decoration hidden from assistive technology. */
function SpinnerStub({ size, label, className }: { size?: string; label?: string; className?: string }) {
  return RealReact.createElement('tl-spinner', {
    className,
    'data-size': size,
    role: label ? 'progressbar' : undefined,
    'aria-label': label,
    'aria-hidden': label ? undefined : 'true',
  })
}

/** The part `CopyButton` as a button named by its label that copies its text to the clipboard. */
function CopyButtonStub({
  text,
  label,
  className,
}: {
  text: string
  label: string
  copiedLabel: string
  failedLabel: string
  className?: string
}) {
  return RealReact.createElement('button', {
    type: 'button',
    className,
    'aria-label': label,
    onClick: () => void navigator.clipboard?.writeText(text),
  })
}

/** The part `TextInput` as a plain input passing on what the component gave the part. */
function TextInputStub({
  value,
  type,
  placeholder,
  onChange,
  onKeyDown,
  ...attributes
}: {
  value: string
  type?: string
  icon?: string
  placeholder?: string
  onChange?: (value: string) => void
  onKeyDown?: (event: RealReact.KeyboardEvent<HTMLInputElement>) => void
  [attribute: string]: unknown
}) {
  const aria = Object.fromEntries(Object.entries(attributes).filter(([name]) => name.startsWith('aria-')))
  return RealReact.createElement('input', {
    ...aria,
    type: type ?? 'text',
    value,
    placeholder,
    onChange: (event: RealReact.ChangeEvent<HTMLInputElement>) => onChange?.(event.target.value),
    onKeyDown,
  })
}

/** An entry of the part `Listbox`, see the real bridge. */
export interface ListboxEntry {
  id: string
  label: string
  icon?: RealReact.ReactNode
  description?: string
}

/**
 * The part `Listbox` as the plain list its contract describes: `role="listbox"` with the ID, one `role="option"` per
 * entry with `aria-selected` on the active one, the description named by `aria-describedby`. A press keeps the focus
 * where it is and picks the entry.
 */
function ListboxStub({
  id,
  entries,
  activeIndex = -1,
  onPick,
  onActivate,
  anchor: _anchor,
  placement: _placement,
  onDismiss: _onDismiss,
  className,
  ...attributes
}: {
  id: string
  anchor: Element | null
  placement?: string
  entries: readonly ListboxEntry[]
  activeIndex?: number
  onPick: (index: number) => void
  onActivate?: (index: number) => void
  onDismiss?: () => void
  className?: string
  [attribute: string]: unknown
}) {
  return RealReact.createElement(
    'div',
    { ...attributes, id, role: 'listbox', className, onMouseDown: (event: RealReact.MouseEvent) => event.preventDefault() },
    entries.map((entry, index) =>
      RealReact.createElement(
        'div',
        {
          key: entry.id,
          id: entry.id,
          role: 'option',
          'aria-selected': index === activeIndex,
          'aria-describedby': entry.description ? `${entry.id}-description` : undefined,
          onClick: () => onPick(index),
          onMouseEnter: onActivate ? () => onActivate(index) : undefined,
        },
        entry.icon,
        entry.label,
        entry.description
          ? RealReact.createElement('span', { id: `${entry.id}-description`, 'aria-hidden': 'true' }, entry.description)
          : null,
      ),
    ),
  )
}

/** The parts the stub draws, by name. */
const PARTS = {
  Button: ButtonStub,
  MenuTrigger: MenuTriggerStub,
  DisclosureToggle: DisclosureToggleStub,
  Checkbox: CheckboxStub,
  Chip: ChipStub,
  Spinner: SpinnerStub,
  CopyButton: CopyButtonStub,
  TextInput: TextInputStub,
  Listbox: ListboxStub,
}

/** See `usePart` of the real bridge; each part the chat draws is drawn in a test run by its stand-in above. */
export function usePart<K extends keyof typeof PARTS>(name: K): (typeof PARTS)[K] {
  return PARTS[name]
}
