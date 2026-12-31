// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React, TLControlContext } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { pagesLeftFor, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import { ARG_OPEN, CMD_SET_OPEN, DOCK_SHOWN_OUTSIDE, TLChatDock } from './chat-dock'

/**
 * `<chat-dock/>` in a live DOM: what it mounts, and when.
 *
 * A static render performs no effect, and the question here is what the commits and the effects
 * that follow them do: whether the dock's content is mounted, even for a moment, while the server
 * says a page shows the dock's conversation itself ({@link DOCK_SHOWN_OUTSIDE}).
 */

/** Runs `work` and commits what it caused, effects included; React's production build has no `act`. */
function act(work: () => void): void {
  flushSync(work)
}

const CHAT = { controlId: 'c2', module: 'TLStack', state: {} }

function dockState(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    authenticated: true,
    language: 'en',
    icon: 'css:bi bi-stars',
    label: 'Albert',
    dockOpen: false,
    content: CHAT,
    ...overrides,
  }
}

let host: HTMLDivElement
let root: Root
/** Every child control that was ever put into the page, even for a moment. */
let mounted: string[] = []
let observer: MutationObserver

beforeEach(() => {
  const globals = globalThis as unknown as Record<string, unknown>
  globals.fetch = vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) }))
  host = document.createElement('div')
  document.body.append(host)
  root = createRoot(host)
  mounted = []
  observer = new MutationObserver((records) => {
    // Removed nodes count too: by the time this runs, a child that was mounted and dropped again
    // is no longer inside the node that was added, only inside the one that was removed.
    for (const record of records) {
      for (const node of [...record.addedNodes, ...record.removedNodes]) {
        if (!(node instanceof Element)) continue
        const children = node.matches('tl-child') ? [node] : [...node.querySelectorAll('tl-child')]
        mounted.push(...children.map((child) => child.getAttribute('data-module') ?? ''))
      }
    }
  })
  observer.observe(host, { subtree: true, childList: true })
})

afterEach(() => {
  vi.unstubAllGlobals()
  act(() => root.unmount())
  observer.disconnect()
  host.remove()
  resetTLBridge()
})

/**
 * Lets the passive effects run and the commits they cause land, and the observer deliver what they
 * did: `flushSync` commits a render and its layout effects, not the effects that follow.
 */
async function records(): Promise<void> {
  for (let i = 0; i < 3; i++) await new Promise((resolve) => setTimeout(resolve, 0))
}

describe('the dock in a live page', () => {
  it('mounts its content, hidden while closed', async () => {
    setTLState(dockState())
    act(() => root.render(React.createElement(TLChatDock, { controlId: 'dock', state: dockState() })))
    await records()
    const child = host.querySelector('.tl-chat-dock__panel tl-child')
    expect(child?.getAttribute('data-module')).toBe('TLStack')
    expect(host.querySelector<HTMLElement>('.tl-chat-dock__panel')!.hidden).toBe(true)
  })

  it('never mounts its content beside a page that shows its conversation', async () => {
    const state = dockState({ [DOCK_SHOWN_OUTSIDE]: true })
    setTLState(state)
    act(() => root.render(React.createElement(TLChatDock, { controlId: 'dock', state })))
    await records()
    expect(host.querySelector('.tl-chat-dock')!.className).toContain('is-stood-down')
    expect(mounted).toEqual([])
  })

  it('tells the server when the user opens and closes the panel', async () => {
    setTLState(dockState())
    act(() => root.render(React.createElement(TLChatDock, { controlId: 'dock', state: dockState() })))
    await records()
    const launcher = host.querySelector<HTMLButtonElement>('button[aria-controls="dock-panel"]')!
    act(() => launcher.click())
    act(() => launcher.click())
    const sent = tlCommands().filter((c) => c.name === CMD_SET_OPEN).map((c) => c.args?.[ARG_OPEN])
    expect(sent).toEqual([true, false])
  })

  it('closes an open panel when a page starts showing its conversation', async () => {
    const page = (shownOutside: boolean) => {
      const state = dockState({ dockOpen: true, [DOCK_SHOWN_OUTSIDE]: shownOutside })
      setTLState(state)
      return React.createElement(TLChatDock, { controlId: 'dock', state })
    }
    act(() => root.render(page(false)))
    await records()
    expect(tlCommands().filter((c) => c.name === CMD_SET_OPEN)).toEqual([])

    // The user navigates to the page that shows this conversation, and the server says so.
    act(() => root.render(page(true)))
    await records()
    const sent = tlCommands().filter((c) => c.name === CMD_SET_OPEN).map((c) => c.args?.[ARG_OPEN])
    expect(sent).toEqual([false])
  })

  /** Renders the dock with the state store of its control, which the server's patches arrive in. */
  function live(overrides: Record<string, unknown> = {}): (patch: Record<string, unknown>) => void {
    let state = dockState(overrides)
    const applyPatch = (patch: Record<string, unknown>) => {
      state = { ...state, ...patch }
      setTLState(state)
      draw()
    }
    const context = { store: { applyPatch } }
    const draw = () =>
      root.render(
        React.createElement(
          TLControlContext.Provider,
          { value: context },
          React.createElement(TLChatDock, { controlId: 'dock', state }),
        ),
      )
    setTLState(state)
    act(draw)
    return (patch) => act(() => applyPatch(patch))
  }

  const isOpen = () => !host.querySelector<HTMLElement>('.tl-chat-dock__panel')!.hidden

  it('shows the panel closed again when the server refuses to open it, each time', async () => {
    const patch = live()
    await records()
    for (let click = 1; click <= 2; click++) {
      act(() => host.querySelector<HTMLButtonElement>('button[aria-controls="dock-panel"]')!.click())
      await records()
      expect(isOpen()).toBe(true)

      patch({ dockOpen: false })
      await records()
      expect(isOpen()).toBe(false)
      expect(tlCommands().filter((c) => c.name === CMD_SET_OPEN).length).toBe(click)
    }
  })

  it('asks once to close when a page starts showing its conversation and the server refuses', async () => {
    const patch = live({ dockOpen: true })
    await records()
    patch({ [DOCK_SHOWN_OUTSIDE]: true })
    await records()
    patch({ dockOpen: true })
    await records()
    expect(tlCommands().filter((c) => c.name === CMD_SET_OPEN).length).toBe(1)

    patch({ [DOCK_SHOWN_OUTSIDE]: false })
    await records()
    expect(isOpen()).toBe(true)
  })
})

describe('a link inside the panel', () => {
  beforeEach(() => {
    document.body.dataset.contextPath = '/demo'
    window.history.replaceState(null, '', '/demo/view/orders')
  })

  afterEach(() => {
    delete document.body.dataset.contextPath
    window.history.replaceState(null, '', '/')
  })

  /**
   * Shows an open dock on a compact or a wide display and clicks a link with the given attributes in
   * its content. Results in whether the dock kept the browser from following the link itself.
   */
  async function clickLink(compact: boolean, attributes: Record<string, string>, init: MouseEventInit = {}): Promise<boolean> {
    vi.stubGlobal('matchMedia', (query: string) => ({
      matches: compact,
      media: query,
      addEventListener: () => {},
      removeEventListener: () => {},
    }))
    setTLState(dockState({ dockOpen: true }))
    act(() => root.render(React.createElement(TLChatDock, { controlId: 'dock', state: dockState({ dockOpen: true }) })))
    await records()
    const link = document.createElement('a')
    for (const [name, value] of Object.entries(attributes)) link.setAttribute(name, value)
    host.querySelector('.tl-chat-dock__panel tl-child')!.append(link)
    let prevented = false
    // The test page must not follow the link either; what the dock did is read before.
    const observe = (event: Event) => {
      prevented = event.defaultPrevented
      event.preventDefault()
    }
    window.addEventListener('click', observe)
    act(() => void link.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, ...init })))
    window.removeEventListener('click', observe)
    await records()
    return prevented
  }

  const isOpen = () => !host.querySelector<HTMLElement>('.tl-chat-dock__panel')!.hidden
  const reported = () => tlCommands().filter((c) => c.name === CMD_SET_OPEN).map((c) => c.args?.[ARG_OPEN])

  it('to a page of the application closes the dock on a compact display, and tells the server before the page is left', async () => {
    expect(await clickLink(true, { href: '/demo/view/customers' })).toBe(true)
    expect(isOpen()).toBe(false)
    expect(reported()).toEqual([false])
    expect(pagesLeftFor).toHaveLength(1)
    expect(pagesLeftFor[0].url).toBe(window.location.origin + '/demo/view/customers')
    expect(pagesLeftFor[0].after).toContain(CMD_SET_OPEN)
    // The content stays, and with it the message being written and the answer being received.
    expect(host.querySelector('.tl-chat-dock__panel tl-child a')).not.toBeNull()
  })

  it('has a focused field report its text before the page is left', async () => {
    const field = document.createElement('textarea')
    const order: string[] = []
    field.addEventListener('blur', () => order.push(`blur after ${pagesLeftFor.length} left`))
    const attach = new MutationObserver(() => {
      const child = host.querySelector('.tl-chat-dock__panel tl-child')
      if (child && !field.isConnected) {
        child.append(field)
        field.focus()
      }
    })
    attach.observe(host, { subtree: true, childList: true })
    await clickLink(true, { href: '/demo/view/customers' })
    attach.disconnect()
    expect(order).toEqual(['blur after 0 left'])
    expect(pagesLeftFor).toHaveLength(1)
  })

  it('leaves the dock open on a wide display, where the page is visible beside it', async () => {
    expect(await clickLink(false, { href: '/demo/view/customers' })).toBe(false)
    expect(isOpen()).toBe(true)
    expect(reported()).toEqual([])
    expect(pagesLeftFor).toEqual([])
  })

  it.each([
    ['to another site', { href: 'https://example.com/demo/view/customers' }, {}],
    ['that opens a tab', { href: '/demo/view/customers', target: '_blank' }, {}],
    ['to a section of the page', { href: '#section' }, {}],
    ['to a file', { href: '/demo/view/report', download: 'report.pdf' }, {}],
    ['clicked with the key that opens a tab', { href: '/demo/view/customers' }, { ctrlKey: true }],
  ] as [string, Record<string, string>, MouseEventInit][])('%s leaves the dock open on a compact display', async (_name, attributes, init) => {
    expect(await clickLink(true, attributes, init)).toBe(false)
    expect(isOpen()).toBe(true)
    expect(reported()).toEqual([])
    expect(pagesLeftFor).toEqual([])
  })
})
