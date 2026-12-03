/**
 * `tl-react-bridge` as the vitest run sees it.
 *
 * The bridge is the host application's module, external to this bundle and absent from
 * `node_modules`; the browser resolves it through a `<module-script specifier="tl-react-bridge">`.
 * The store's tests import modules that import it, so the run needs something under that name.
 *
 * `React` is the real one (a dev dependency), so a test may render a component with
 * `react-dom/server` and assert on what it produced. The keyboard scopes run on the bridge's own
 * dispatcher (its source in `com.top_logic.layout.react`), so a test in a live DOM presses a key and
 * sees which scope answers it. Everything else is the smallest stand-in that behaves: the control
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
  uploads.length = 0
  uploadForms.length = 0
  escapeHandlers.length = 0
  uploadAnswer = async () => ({ success: true })
  pageLeaving = false
  commandAnswer = async () => undefined
}

/** Whether `isPageLeaving` says the page is leaving. */
let pageLeaving = false

/** See `isPageLeaving` of the real bridge. */
export function isPageLeaving(): boolean {
  return pageLeaving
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
  const scope = RealReact.useMemo(
    () => createScope(() => (activeRef.current ? activeRef.current() : true), modal === true),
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

export function subscribe(controlId: string, listener: (patch: Record<string, unknown>) => void): void {
  const set = patchListeners.get(controlId) ?? new Set()
  set.add(listener)
  patchListeners.set(controlId, set)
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

/** The part `Button` as a plain button naming what the component asked the part to draw. */
function ButtonStub({
  label,
  image,
  onClick,
}: {
  label?: string
  image?: string
  onClick?: (event: RealReact.MouseEvent<HTMLElement>) => void
}) {
  return RealReact.createElement('button', {
    type: 'button',
    'aria-label': label,
    'data-image': image,
    onClick,
  })
}

/** See `usePart` of the real bridge; only the part `Button` is drawn in a test run. */
export function usePart(_name: 'Button'): typeof ButtonStub {
  return ButtonStub
}
