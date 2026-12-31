// @vitest-environment jsdom
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import {
  ARG_OPEN,
  ARG_POSITION,
  CMD_MOVE,
  CMD_RESIZE,
  CMD_SET_OPEN,
  DOCK_SAVED_HEIGHT,
  DOCK_SAVED_POSITION,
  DOCK_SAVED_WIDTH,
  TLChatDock,
} from './chat-dock'

/**
 * Moving the launcher of a `<chat-dock/>` with the pointer and with the keys, in a live DOM.
 *
 * jsdom lays nothing out: {@link layout} places the row, the launcher and the panel as the dock's
 * stylesheet does, from the tokens the dock writes.
 */

/** Runs `work` and commits what it caused, effects included; React's production build has no `act`. */
function act(work: () => void): void {
  flushSync(work)
}

/** The offset of the dock from the edges of the window (1.5rem). */
const MARGIN = 24

/** The width of the launcher (3.5rem). */
const LAUNCHER = 56

/** The width of the panel without one of the user, where the window has room for it. */
const PANEL = 800

/** The step of an arrow key. */
const STEP = 16

let host: HTMLDivElement
let root: Root
let rtl = false

const px = (value: string) => (value === '' ? null : parseFloat(value))

/** The place of an element of the dock, by the rules of its stylesheet. */
function layout(this: HTMLElement): DOMRect {
  const dock = this.closest<HTMLElement>('.tl-chat-dock')
  const row = window.innerWidth - 2 * MARGIN
  let width = 0
  let fromEnd = 0
  if (dock && this.matches('.tl-chat-dock, .tl-chat-dock__row')) {
    width = row
    fromEnd = MARGIN
  } else if (dock && this.matches('.tl-chat-dock__launcher, .tl-chat-dock__panel')) {
    const wanted = this.matches('.tl-chat-dock__launcher')
      ? LAUNCHER
      : (px(this.style.getPropertyValue('--chat-dock-width')) ?? PANEL)
    width = Math.min(wanted, row)
    const position = px(dock.style.getPropertyValue('--chat-dock-position')) ?? MARGIN
    fromEnd = MARGIN + Math.min(Math.max(0, position - MARGIN), row - width)
  }
  const left = rtl ? fromEnd : window.innerWidth - fromEnd - width
  const [top, height] = this.matches('.tl-chat-dock__panel') ? [100, 600] : [820, LAUNCHER]
  return { x: left, y: top, left, top, right: left + width, bottom: top + height, width, height,
    toJSON: () => ({}) } as DOMRect
}

beforeAll(() => {
  // jsdom implements no pointer capture.
  const captured = new Set<number>()
  HTMLElement.prototype.setPointerCapture = (id: number) => void captured.add(id)
  HTMLElement.prototype.releasePointerCapture = (id: number) => void captured.delete(id)
  HTMLElement.prototype.hasPointerCapture = (id: number) => captured.has(id)
})

beforeEach(() => {
  rtl = false
  vi.stubGlobal('innerWidth', 1280)
  vi.stubGlobal('innerHeight', 900)
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })))
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(layout)
  host = document.createElement('div')
  document.body.append(host)
  root = createRoot(host)
})

afterEach(() => {
  act(() => root.unmount())
  host.remove()
  document.documentElement.style.direction = ''
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  resetTLBridge()
})

/** Shows a dock with the given state. */
function render(overrides: Record<string, unknown> = {}): void {
  const state = {
    authenticated: true,
    language: 'en',
    icon: 'css:bi bi-stars',
    label: 'Albert',
    dockOpen: false,
    ...overrides,
  }
  setTLState(state)
  act(() => root.render(React.createElement(TLChatDock, { controlId: 'dock', state })))
}

function resizeWindow(width: number): void {
  act(() => {
    vi.stubGlobal('innerWidth', width)
    window.dispatchEvent(new Event('resize'))
  })
}

const dock = () => host.querySelector<HTMLElement>('.tl-chat-dock')!
const launcher = () => host.querySelector<HTMLElement>('.tl-chat-dock__launcher')!
const button = () => launcher().querySelector<HTMLButtonElement>('button')!
const panel = () => host.querySelector<HTMLElement>('.tl-chat-dock__panel')!
const edges = () => [...host.querySelectorAll('.tl-chat-dock__resize')].map((el) => el.getAttribute('data-tl-edge'))
const isOpen = () => !panel().hidden
const place = (el: HTMLElement) => {
  const { left, right } = el.getBoundingClientRect()
  return { left, right }
}

/** The positions sent to the server. */
const stored = () => tlCommands().filter((c) => c.name === CMD_MOVE).map((c) => c.args)

function pointer(type: string, clientX: number, clientY: number, pointerType = 'mouse'): Event {
  const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientX, clientY, detail: 1 })
  Object.defineProperty(event, 'pointerId', { value: 1 })
  Object.defineProperty(event, 'pointerType', { value: pointerType })
  Object.defineProperty(event, 'isPrimary', { value: true })
  return event
}

/** Dispatches a pointer event to the button, the given distance from its center. */
function at(type: string, dx: number, dy = 0, pointerType = 'mouse', from = center): void {
  act(() => void button().dispatchEvent(pointer(type, from + dx, 848 + dy, pointerType)))
}

let center = 0

function press(pointerType = 'mouse'): void {
  const { left, right } = place(launcher())
  center = (left + right) / 2
  at('pointerdown', 0, 0, pointerType)
}

/** Presses, moves and releases, with the click a mouse produces at the end. */
function drag(dx: number, dy = 0): void {
  press()
  at('pointermove', dx / 2, dy / 2)
  at('pointermove', dx, dy)
  at('pointerup', dx, dy)
  at('click', dx, dy)
}

function key(type: 'keydown' | 'keyup', name: string, init: KeyboardEventInit = {}): KeyboardEvent {
  const event = new KeyboardEvent(type, { key: name, bubbles: true, cancelable: true, ...init })
  act(() => void button().dispatchEvent(event))
  return event
}

describe('dragging the launcher', () => {
  it('moves it, stores the position once and does not open the dock', () => {
    render()
    drag(-400)
    expect(place(launcher())).toEqual({ left: 1200 - 400, right: 1256 - 400 })
    expect(stored()).toEqual([{ [ARG_POSITION]: MARGIN + 400 }])
    expect(tlCommands().find((c) => c.name === CMD_MOVE)?.options?.background).toBe(true)
    expect(isOpen()).toBe(false)
    expect(tlCommands().some((c) => c.name === CMD_SET_OPEN)).toBe(false)
  })

  it('leaves the next click alone', () => {
    render()
    drag(-400)
    press()
    at('pointerup', 0)
    at('click', 0)
    expect(isOpen()).toBe(true)
  })

  it('leaves a click without a pointer alone, e.g. of the Enter key', () => {
    render()
    press()
    at('pointermove', -100)
    at('pointerup', -100)
    act(() => button().click())
    expect(isOpen()).toBe(true)
  })

  it('leaves an open dock open', () => {
    render({ dockOpen: true })
    drag(-400)
    expect(isOpen()).toBe(true)
    expect(stored()).toHaveLength(1)
  })

  it('stops at both ends of the window', () => {
    render()
    drag(-5000)
    expect(place(launcher()).left).toBe(MARGIN)
    drag(5000)
    expect(place(launcher()).right).toBe(1280 - MARGIN)
    expect(stored()).toEqual([{ [ARG_POSITION]: 1280 - MARGIN - LAUNCHER }, { [ARG_POSITION]: MARGIN }])
  })

  it('stores nothing when it ends where it began', () => {
    render()
    press()
    at('pointermove', -100)
    at('pointermove', 0)
    at('pointerup', 0)
    at('click', 0)
    expect(stored()).toEqual([])
    expect(isOpen()).toBe(false)
  })

  it('ignores another button of the mouse', () => {
    render()
    const event = new MouseEvent('pointerdown', { bubbles: true, button: 2 })
    act(() => void button().dispatchEvent(event))
    at('pointermove', -400)
    expect(place(launcher()).right).toBe(1280 - MARGIN)
  })
})

describe('a click on the launcher', () => {
  it('opens the dock and stores no position, also when the pointer trembles', () => {
    render()
    press()
    at('pointermove', 2, 9)
    at('pointerup', 2, 9)
    at('click', 2, 9)
    expect(tlCommands().filter((c) => c.name === CMD_SET_OPEN).map((c) => c.args)).toEqual([{ [ARG_OPEN]: true }])
    expect(stored()).toEqual([])
    expect(dock().style.getPropertyValue('--chat-dock-position')).toBe('')
  })

  it('takes a finger trembling a little more as a tap', () => {
    render()
    press('touch')
    at('pointermove', 6, 0, 'touch')
    at('pointerup', 6, 0, 'touch')
    at('click', 6)
    expect(isOpen()).toBe(true)
    expect(stored()).toEqual([])
  })

  it('is given up by releasing the pointer beside it', () => {
    render()
    press()
    at('pointermove', 1, -300)
    at('pointerup', 1, -300)
    at('click', 1, -300)
    expect(isOpen()).toBe(false)
    expect(stored()).toEqual([])
  })
})

describe('a cancelled drag', () => {
  it.each([
    ['Escape', () => key('keydown', 'Escape')],
    ['the browser taking over the pointer', () => at('pointercancel', -400)],
    ['the loss of the pointer', () => at('lostpointercapture', -400)],
  ])('returns the launcher on %s', (_name, cancel) => {
    render({ [DOCK_SAVED_POSITION]: 200, dockOpen: true })
    press()
    at('pointermove', -400)
    expect(place(launcher()).right).toBe(1280 - 600)
    cancel()
    expect(place(launcher()).right).toBe(1280 - 200)
    at('pointermove', -500)
    at('pointerup', -500)
    at('click', -500)
    expect(place(launcher()).right).toBe(1280 - 200)
    expect(stored()).toEqual([])
    expect(isOpen()).toBe(true)
  })
})

describe('the arrow keys', () => {
  it('move the launcher and store the position when the key is released', () => {
    render()
    for (let i = 0; i < 5; i++) expect(key('keydown', 'ArrowLeft', { repeat: i > 0 }).defaultPrevented).toBe(true)
    expect(place(launcher()).right).toBe(1280 - MARGIN - 5 * STEP)
    expect(stored()).toEqual([])
    key('keyup', 'ArrowLeft')
    expect(stored()).toEqual([{ [ARG_POSITION]: MARGIN + 5 * STEP }])

    key('keydown', 'ArrowRight')
    key('keyup', 'ArrowRight')
    expect(stored()).toHaveLength(2)
    expect(place(launcher()).right).toBe(1280 - MARGIN - 4 * STEP)
    expect(isOpen()).toBe(false)
  })

  it('store the position when the focus leaves with the key held', () => {
    render()
    act(() => button().focus())
    key('keydown', 'ArrowLeft')
    act(() => button().blur())
    expect(stored()).toHaveLength(1)
    key('keyup', 'ArrowLeft')
    expect(stored()).toHaveLength(1)
  })

  it('stop at the end of the window and store nothing there', () => {
    render()
    key('keydown', 'ArrowRight')
    key('keyup', 'ArrowRight')
    expect(place(launcher()).right).toBe(1280 - MARGIN)
    expect(stored()).toEqual([])
  })

  it('belong to the browser together with a modifier', () => {
    render()
    expect(key('keydown', 'ArrowLeft', { altKey: true }).defaultPrevented).toBe(false)
    expect(place(launcher()).right).toBe(1280 - MARGIN)
  })

  it('are told by the tooltip and by the description of the button, which keeps its name', () => {
    render()
    const hint = document.getElementById(button().getAttribute('aria-describedby')!)!.textContent!
    expect(hint).toMatch(/drag.*arrow key/)
    expect(button().getAttribute('aria-label')).toBe('Open Albert')
    expect(button().getAttribute('data-tooltip')).toContain(hint)
  })

  it('announce where the launcher stands', () => {
    render()
    const announced = () => host.querySelector('.tl-visually-hidden[role="status"]')!.textContent
    expect(announced()).toBe('')
    key('keydown', 'Home')
    key('keyup', 'Home')
    expect(announced()).toContain('0%')
  })
})

describe('the remembered position', () => {
  it('is where the launcher starts', () => {
    render({ [DOCK_SAVED_POSITION]: 500 })
    expect(place(launcher()).right).toBe(1280 - 500)
  })

  it('stays while a window is too narrow for it', () => {
    render({ [DOCK_SAVED_POSITION]: 1000 })
    resizeWindow(390)
    expect(place(launcher()).left).toBe(MARGIN)
    expect(stored()).toEqual([])
    resizeWindow(1280)
    expect(place(launcher()).right).toBe(1280 - 1000)
  })

  it('is followed by the place a drag starts from in a window too narrow for it', () => {
    render({ [DOCK_SAVED_POSITION]: 1000 })
    resizeWindow(390)
    drag(100)
    expect(place(launcher()).left).toBe(MARGIN + 100)
  })
})

describe('the grips of the panel', () => {
  it('are at the start edge, as far as the panel ends at the launcher', () => {
    render({ dockOpen: true, [DOCK_SAVED_POSITION]: 300 })
    expect(edges()).toEqual(['w', 'n', 'nw'])
  })

  it('are at the end edge where the panel starts at the margin of the window', () => {
    render({ dockOpen: true, [DOCK_SAVED_POSITION]: 1200 })
    expect(place(panel())).toEqual({ left: MARGIN, right: MARGIN + PANEL })
    expect(edges()).toEqual(['e', 'n', 'ne'])
  })

  it('change sides with the launcher', () => {
    render({ dockOpen: true })
    expect(edges()).toEqual(['w', 'n', 'nw'])
    drag(-1100)
    expect(edges()).toEqual(['e', 'n', 'ne'])
    drag(1100)
    expect(edges()).toEqual(['w', 'n', 'nw'])
  })

  /** Drags a grip and returns the place of the panel before and after. */
  function dragGrip(edge: string, dx: number) {
    const el = host.querySelector<HTMLElement>(`.tl-chat-dock__resize[data-tl-edge="${edge}"]`)!
    const before = place(panel())
    act(() => void el.dispatchEvent(pointer('pointerdown', 500, 300)))
    act(() => void el.dispatchEvent(pointer('pointermove', 500 + dx, 300)))
    act(() => void el.dispatchEvent(pointer('pointerup', 500 + dx, 300)))
    return { before, after: place(panel()) }
  }

  it('keep the other edge in place at the end edge', () => {
    render({ dockOpen: true, [DOCK_SAVED_POSITION]: 1200 })
    const { before, after } = dragGrip('e', 150)
    expect(after).toEqual({ left: before.left, right: before.right + 150 })
    expect(tlCommands().filter((c) => c.name === CMD_RESIZE)).toHaveLength(1)
  })

  it('stop at the margin of the window at the start edge, where the end edge becomes free as well', () => {
    render({ dockOpen: true, [DOCK_SAVED_POSITION]: 300 })
    const { before, after } = dragGrip('w', -1000)
    expect(after).toEqual({ left: MARGIN, right: before.right })
    expect(edges()).toEqual(['w', 'e', 'n', 'nw', 'ne'])

    const wider = dragGrip('e', 100)
    expect(wider.after).toEqual({ left: MARGIN, right: before.right + 100 })
  })

  it.each([
    ['w', 300, -1000],
    ['e', 600, -900],
  ])('stay in the document while the other side edge becomes free: %s', (edge, position, dx) => {
    render({ dockOpen: true, [DOCK_SAVED_POSITION]: position, [DOCK_SAVED_WIDTH]: 800, [DOCK_SAVED_HEIGHT]: 500 })
    const el = host.querySelector(`.tl-chat-dock__resize[data-tl-edge="${edge}"]`)!
    const observer = new MutationObserver(() => {})
    observer.observe(panel(), { childList: true })
    dragGrip(edge, dx)
    // Moving an element removes it, and the browser takes a captured pointer from it.
    const removed = observer.takeRecords().flatMap((record) => [...record.removedNodes])
    observer.disconnect()
    expect(edges()).toHaveLength(5)
    expect(removed).not.toContain(el)
  })

  it('stop at the launcher at the end edge', () => {
    render({ dockOpen: true, [DOCK_SAVED_POSITION]: 600, [DOCK_SAVED_WIDTH]: 1000, [DOCK_SAVED_HEIGHT]: 500 })
    const { after } = dragGrip('e', -900)
    expect(after).toEqual({ left: MARGIN, right: 1280 - 600 })
  })
})

describe('from right to left', () => {
  beforeEach(() => {
    rtl = true
    document.documentElement.style.direction = 'rtl'
  })

  it('counts the position from the left edge', () => {
    render()
    expect(place(launcher()).left).toBe(MARGIN)
    drag(400)
    expect(place(launcher()).left).toBe(MARGIN + 400)
    expect(stored()).toEqual([{ [ARG_POSITION]: MARGIN + 400 }])
  })

  it('moves with the arrow keys to where they point', () => {
    render()
    key('keydown', 'ArrowRight')
    key('keyup', 'ArrowRight')
    expect(place(launcher()).left).toBe(MARGIN + STEP)
  })

  it('has its grips at the left edge once the panel starts at the right margin', () => {
    render({ dockOpen: true })
    expect(edges()).toEqual(['e', 'n', 'ne'])
    drag(1100)
    expect(edges()).toEqual(['w', 'n', 'nw'])
  })
})
