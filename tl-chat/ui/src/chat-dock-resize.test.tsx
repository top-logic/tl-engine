// @vitest-environment jsdom
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import {
  ARG_HEIGHT,
  ARG_WIDTH,
  CMD_RESET_SIZE,
  CMD_RESIZE,
  DOCK_SAVED_HEIGHT,
  DOCK_SAVED_WIDTH,
  DOCK_WIDTH,
  TLChatDock,
} from './chat-dock'

/**
 * Resizing the open `<chat-dock/>` panel at its left and top edge, in a live DOM.
 *
 * jsdom lays nothing out and loads no stylesheet: the panel is given the size it is rendered at
 * when a drag starts, and the dock's tokens take the values of its stylesheet.
 */

/** Runs `work` and commits what it caused, effects included; React's production build has no `act`. */
function act(work: () => void): void {
  flushSync(work)
}

/** The browser window. */
const VIEWPORT = { width: 1200, height: 900 }

/** The largest panel: the window less the offsets (1.5rem) and, in height, the launcher (3.5rem) and the gap (0.75rem). */
const MAX = { width: 1200 - 2 * 24, height: 900 - 56 - 12 - 2 * 24 }

/** The smallest panel: the conversation's minimum width (20rem) and its border, and the minimum height (20rem). */
const MIN = { width: 320 + 2, height: 320 }

/** The size the panel is rendered at when a drag starts. */
const RENDERED = { width: 800, height: 600 }

let host: HTMLDivElement
let root: Root

function dockState(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    authenticated: true,
    language: 'en',
    icon: 'css:bi bi-stars',
    label: 'Albert',
    dockOpen: true,
    ...overrides,
  }
}

beforeAll(() => {
  // jsdom implements no pointer capture.
  const captured = new Set<number>()
  HTMLElement.prototype.setPointerCapture = (id: number) => void captured.add(id)
  HTMLElement.prototype.releasePointerCapture = (id: number) => void captured.delete(id)
  HTMLElement.prototype.hasPointerCapture = (id: number) => captured.has(id)
})

beforeEach(() => {
  vi.stubGlobal('innerWidth', VIEWPORT.width)
  vi.stubGlobal('innerHeight', VIEWPORT.height)
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })))
  host = document.createElement('div')
  document.body.append(host)
  root = createRoot(host)
})

afterEach(() => {
  act(() => root.unmount())
  host.remove()
  vi.unstubAllGlobals()
  resetTLBridge()
})

/** Shows a dock with the given state. */
function render(overrides: Record<string, unknown> = {}): void {
  const state = dockState(overrides)
  setTLState(state)
  act(() => root.render(React.createElement(TLChatDock, { controlId: 'dock', state })))
  panel().getBoundingClientRect = () =>
    ({
      x: 0,
      y: 0,
      left: 0,
      top: 0,
      right: RENDERED.width,
      bottom: RENDERED.height,
      ...RENDERED,
      toJSON: () => ({}),
    }) as DOMRect
}

function panel(): HTMLElement {
  return host.querySelector<HTMLElement>('.tl-chat-dock__panel')!
}

function grip(edge: string): HTMLElement {
  return host.querySelector<HTMLElement>(`.tl-chat-dock__resize[data-tl-edge="${edge}"]`)!
}

function pointer(type: string, clientX: number, clientY: number): Event {
  const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientX, clientY })
  Object.defineProperty(event, 'pointerId', { value: 1 })
  return event
}

/** Drags the grip of the given edge by the given distance and releases it. */
function drag(edge: string, dx: number, dy: number): void {
  const el = grip(edge)
  act(() => {
    el.dispatchEvent(pointer('pointerdown', 500, 500))
    el.dispatchEvent(pointer('pointermove', 500 + dx, 500 + dy))
    el.dispatchEvent(pointer('pointerup', 500 + dx, 500 + dy))
  })
}

/** The size the panel is shown at. */
function shown(): { width: string; height: string } {
  const size = (name: string) => panel().style.getPropertyValue(name)
  return { width: size('--chat-dock-width'), height: size('--chat-dock-height') }
}

describe('resizing the dock', () => {
  it('has grips at the left edge, the top edge and the corner between them', () => {
    render()
    const edges = [...host.querySelectorAll('.tl-chat-dock__resize')].map((el) => el.getAttribute('data-tl-edge'))
    expect(edges).toEqual(['w', 'n', 'nw'])
  })

  it('changes the width at the left edge and remembers the size', () => {
    render()
    drag('w', -100, 40)
    expect(shown()).toEqual({ width: '900px', height: '600px' })
    const sent = tlCommands().filter((c) => c.name === CMD_RESIZE)
    expect(sent.map((c) => c.args)).toEqual([{ [ARG_WIDTH]: 900, [ARG_HEIGHT]: 600 }])
    expect(sent[0].options?.background).toBe(true)
  })

  it('changes the height at the top edge', () => {
    render()
    drag('n', 30, -100)
    expect(shown()).toEqual({ width: '800px', height: '700px' })
  })

  it('stops at the smallest size', () => {
    render()
    drag('nw', 2000, 2000)
    expect(shown()).toEqual({ width: `${MIN.width}px`, height: `${MIN.height}px` })
  })

  it('stops at the browser window', () => {
    render()
    drag('nw', -2000, -2000)
    expect(shown()).toEqual({ width: `${MAX.width}px`, height: `${MAX.height}px` })
  })

  it('stops at the largest height of the stylesheet, which knows the safe areas of the screen', () => {
    const sheet = document.createElement('style')
    sheet.textContent = '.tl-chat-dock__panel { max-height: 650px; }'
    document.head.append(sheet)
    try {
      render()
      drag('n', 0, -2000)
      expect(shown().height).toBe('650px')
      const sent = tlCommands().filter((c) => c.name === CMD_RESIZE)
      expect(sent.map((c) => c.args?.[ARG_HEIGHT])).toEqual([650])
    } finally {
      sheet.remove()
    }
  })

  it('opens at the remembered size', () => {
    render({ [DOCK_SAVED_WIDTH]: 700, [DOCK_SAVED_HEIGHT]: 500 })
    expect(shown()).toEqual({ width: '700px', height: '500px' })
  })

  it('shows a remembered size larger than the browser window limited to it', () => {
    render({ [DOCK_SAVED_WIDTH]: 2000, [DOCK_SAVED_HEIGHT]: 1500 })
    expect(shown()).toEqual({ width: `${MAX.width}px`, height: `${MAX.height}px` })
    expect(tlCommands().filter((c) => c.name === CMD_RESIZE)).toEqual([])
  })

  it('limits the size it was dragged to when the browser window becomes smaller, and returns to it', () => {
    render()
    drag('w', -300, 0)
    expect(shown().width).toBe('1100px')
    act(() => {
      vi.stubGlobal('innerWidth', 900)
      window.dispatchEvent(new Event('resize'))
    })
    expect(shown().width).toBe(`${900 - 2 * 24}px`)
    act(() => {
      vi.stubGlobal('innerWidth', VIEWPORT.width)
      window.dispatchEvent(new Event('resize'))
    })
    expect(shown().width).toBe('1100px')
  })

  it('returns to the configured size on a double click on a grip', () => {
    render({ [DOCK_WIDTH]: '700px', [DOCK_SAVED_WIDTH]: 900, [DOCK_SAVED_HEIGHT]: 500 })
    drag('w', -50, 0)
    act(() => {
      grip('n').dispatchEvent(new MouseEvent('dblclick', { bubbles: true }))
    })
    expect(shown()).toEqual({ width: 'min(700px, var(--chat-dock-max-width))', height: '' })
    expect(tlCommands().filter((c) => c.name === CMD_RESET_SIZE)).toHaveLength(1)
  })

  it('takes the stylesheet size without a configured one', () => {
    render()
    expect(shown()).toEqual({ width: '', height: '' })
  })

  describe('from right to left', () => {
    beforeEach(() => {
      document.documentElement.setAttribute('dir', 'rtl')
      document.documentElement.style.direction = 'rtl'
    })

    afterEach(() => {
      document.documentElement.removeAttribute('dir')
      document.documentElement.style.direction = ''
    })

    it('has grips at the right edge, the top edge and the corner between them', () => {
      render()
      const edges = [...host.querySelectorAll('.tl-chat-dock__resize')].map((el) => el.getAttribute('data-tl-edge'))
      expect(edges).toEqual(['e', 'n', 'ne'])
    })

    it('grows when its inline start edge is dragged away from the launcher', () => {
      render()
      drag('e', 100, 0)
      expect(shown()).toEqual({ width: '900px', height: '600px' })
    })
  })

  it('has no grips on a compact display', () => {
    vi.stubGlobal('matchMedia', (query: string) => ({
      matches: true,
      media: query,
      addEventListener: () => {},
      removeEventListener: () => {},
    }))
    render()
    expect(host.querySelectorAll('.tl-chat-dock__resize')).toHaveLength(0)
  })
})
