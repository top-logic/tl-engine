// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import {
  ARG_FILLING,
  ARG_OPEN,
  CMD_RESIZE,
  CMD_SET_FILLING,
  CMD_SET_OPEN,
  DOCK_HEIGHT,
  DOCK_SAVED_HEIGHT,
  DOCK_SAVED_WIDTH,
  DOCK_WIDTH,
  TLChatDock,
} from './chat-dock'
import { bundle } from './i18n'

/**
 * The open `<chat-dock/>` in a window too small for a card, in a live DOM: it fills the window, with one
 * head that takes the one of the content.
 *
 * jsdom loads no stylesheet: the tokens of the dock take the values of its stylesheet, and what is
 * drawn where is the matter of the browser.
 */

/** The content of the dock: an element with a head and an input of its own, which tells its display class. */
vi.mock('tl-react-bridge', async (original) => {
  const bridge = await original<typeof import('tl-react-bridge')>()
  const Content = ({ control }: { control: unknown }) => {
    const { controlId, title } = control as { controlId: string; title?: string }
    const head = bridge.useOfferedHead(controlId)
    bridge.useHeadTitle(head, !!title)
    return bridge.React.createElement(
      'section',
      { 'data-display': bridge.useDisplayClass(), 'data-offered': head !== null },
      head && title
        ? bridge.React.createElement(bridge.HeadPart, { head, place: 'title' }, title)
        : null,
      bridge.React.createElement('input'),
    )
  }
  return { ...bridge, TLChild: Content }
})

const labels = bundle('en')

const PHONE = { width: 390, height: 844 }
const SIDEWAYS = { width: 844, height: 390 }
const DESKTOP = { width: 1200, height: 900 }

let host: HTMLDivElement
let outside: HTMLButtonElement
let root: Root
let mediaListeners: Set<() => void>

/** Runs `work` and commits what it caused; React's production build has no `act`. */
function act(work: () => void): void {
  flushSync(work)
}

/** Lets the effects run and the commits they cause land. */
async function settle(): Promise<void> {
  for (let i = 0; i < 3; i++) await new Promise((resolve) => setTimeout(resolve, 0))
}

async function resizeTo(size: { width: number; height: number }): Promise<void> {
  vi.stubGlobal('innerWidth', size.width)
  vi.stubGlobal('innerHeight', size.height)
  act(() => {
    for (const listener of [...mediaListeners]) listener()
    window.dispatchEvent(new Event('resize'))
  })
  await settle()
}

async function render(overrides: Record<string, unknown> = {}): Promise<void> {
  const state = {
    authenticated: true,
    language: 'en',
    icon: 'css:bi bi-stars',
    label: 'Albert',
    dockOpen: true,
    content: { controlId: 'content', module: 'TLStack', state: {} },
    ...overrides,
  }
  setTLState(state)
  act(() => root.render(React.createElement(TLChatDock, { controlId: 'dock', state })))
  await settle()
}

const panel = () => host.querySelector<HTMLElement>('.tl-chat-dock__panel')!
const head = () => host.querySelector<HTMLElement>('.tl-chat-dock__head')
const title = () => head()!.querySelector('.tl-head-bar__title')!.textContent
const launcher = () => host.querySelector<HTMLElement>('.tl-chat-dock__launcher')!
const launcherButton = () => launcher().querySelector('button')!
const closeButton = () => head()!.querySelector('button')!
const content = () => host.querySelector<HTMLElement>('section')!
const sent = (name: string) => tlCommands().filter((command) => command.name === name)

function press(key: string): void {
  act(() => {
    ;(document.activeElement ?? document.body).dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }))
  })
}

beforeEach(async () => {
  mediaListeners = new Set()
  vi.stubGlobal('matchMedia', () => ({
    get matches() {
      return window.innerWidth <= 768
    },
    addEventListener: (_type: string, listener: () => void) => void mediaListeners.add(listener),
    removeEventListener: (_type: string, listener: () => void) => void mediaListeners.delete(listener),
  }))
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })))
  // jsdom lays nothing out: every element counts as displayed.
  vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([{}] as unknown as DOMRectList)
  outside = document.createElement('button')
  host = document.createElement('div')
  document.body.append(outside, host)
  root = createRoot(host)
})

afterEach(() => {
  act(() => root.unmount())
  host.remove()
  outside.remove()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  resetTLBridge()
})

for (const [name, size] of [['held upright', PHONE], ['held sideways', SIDEWAYS]] as const) {
  describe(`the open dock on a phone ${name}`, () => {
    beforeEach(() => resizeTo(size))

    it('fills the window, whatever size is configured or remembered', async () => {
      await render({ [DOCK_WIDTH]: '800px', [DOCK_HEIGHT]: '60%', [DOCK_SAVED_WIDTH]: 700, [DOCK_SAVED_HEIGHT]: 500 })
      expect(panel().classList).toContain('is-filling')
      expect(panel().getAttribute('style') ?? '').toBe('')
      expect(host.querySelectorAll('.tl-chat-dock__resize')).toHaveLength(0)
      expect(launcher().hidden).toBe(true)
    })

    it('has a head with its name and the button that closes it', async () => {
      await render()
      expect(title()).toBe('Albert')
      expect(closeButton().getAttribute('aria-label')).toBe(labels.dockClose('Albert'))
      act(() => closeButton().click())
      await settle()
      expect(sent(CMD_SET_OPEN).map((command) => command.args?.[ARG_OPEN])).toEqual([false])
      expect(launcher().hidden).toBe(false)
      expect(document.activeElement).toBe(launcherButton())
    })

    it('takes the title of its content into the head', async () => {
      await render({ content: { controlId: 'content', title: 'Chats' } })
      expect(title()).toBe('Chats')
    })

    it('gives its content the compact display class and tells the server', async () => {
      await render()
      expect(content().dataset.display).toBe('compact')
      expect(sent(CMD_SET_FILLING).map((command) => command.args?.[ARG_FILLING])).toEqual([true])
    })

    it('is modal: keeps the focus, and Escape closes it wherever the focus is', async () => {
      await render()
      expect(panel().getAttribute('aria-modal')).toBe('true')
      expect(panel().contains(document.activeElement)).toBe(true)
      act(() => outside.focus())
      expect(panel().contains(document.activeElement)).toBe(true)
      ;(document.activeElement as HTMLElement).blur()
      press('Escape')
      expect(sent(CMD_SET_OPEN).map((command) => command.args?.[ARG_OPEN])).toEqual([false])
    })
  })
}

describe('the dock in a window with room for a card', () => {
  beforeEach(() => resizeTo(DESKTOP))

  it('is a card with grips above the launcher, and not modal', async () => {
    await render({ [DOCK_SAVED_WIDTH]: 700, [DOCK_SAVED_HEIGHT]: 500 })
    expect(panel().classList).not.toContain('is-filling')
    expect(head()).toBeNull()
    expect(launcher().hidden).toBe(false)
    expect(host.querySelectorAll('.tl-chat-dock__resize').length).toBeGreaterThan(0)
    expect(panel().style.getPropertyValue('--chat-dock-width')).toBe('700px')
    expect(panel().hasAttribute('aria-modal')).toBe(false)
    expect(content().dataset).toMatchObject({ display: 'regular', offered: 'false' })
    expect(sent(CMD_SET_FILLING)).toEqual([])
    act(() => outside.focus())
    expect(document.activeElement).toBe(outside)
  })
})

describe('turning the device while the dock is open', () => {
  it('keeps the content and the focus, and returns to the remembered size', async () => {
    await resizeTo(DESKTOP)
    await render({ [DOCK_SAVED_WIDTH]: 700, [DOCK_SAVED_HEIGHT]: 500 })
    const input = content().querySelector('input')!
    input.value = 'Unsent'
    act(() => input.focus())
    // A field reports its text when it loses the focus: before the content is arranged anew.
    const reportedBefore: number[] = []
    input.addEventListener('blur', () => reportedBefore.push(sent(CMD_SET_FILLING).length))

    await resizeTo(SIDEWAYS)
    expect(head()).not.toBeNull()
    expect(content().querySelector('input')).toBe(input)
    expect(document.activeElement).toBe(input)
    expect(reportedBefore[0]).toBe(0)

    await resizeTo(DESKTOP)
    expect(head()).toBeNull()
    expect(content().querySelector('input')).toBe(input)
    expect(input.value).toBe('Unsent')
    expect(document.activeElement).toBe(input)
    expect(panel().style.getPropertyValue('--chat-dock-width')).toBe('700px')
    expect(sent(CMD_RESIZE)).toEqual([])
    expect(sent(CMD_SET_FILLING).map((command) => command.args?.[ARG_FILLING])).toEqual([true, false])
  })
})

describe('a closed dock on a phone', () => {
  it('shows its launcher and leaves the page the focus', async () => {
    await resizeTo(PHONE)
    outside.focus()
    await render({ dockOpen: false })
    expect(launcher().hidden).toBe(false)
    expect(panel().hidden).toBe(true)
    expect(document.activeElement).toBe(outside)
  })
})
