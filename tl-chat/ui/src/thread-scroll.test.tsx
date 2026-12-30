// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import {
  FakeResizeObserver,
  reportResize,
} from '../../../com.top_logic.layout.react/react-src/bridge/resize-observer-testing'
import { Thread } from './thread'
import { bundle } from './i18n'
import { resetReadingPositions } from './reading-position'
import type { ChatMessage } from './types'
import { buttonName } from '../test/buttons'

/** When the button "jump to latest" is offered. jsdom lays nothing out, so the test states the heights. */

const VISIBLE = 500

const labels = bundle('en')

let contentHeight = 0
let roomHeight = VISIBLE
let root: Root
let container: HTMLElement

beforeEach(() => {
  window.sessionStorage.clear()
  resetReadingPositions()
  roomHeight = VISIBLE
  vi.stubGlobal('ResizeObserver', FakeResizeObserver)
  vi.spyOn(HTMLElement.prototype, 'scrollHeight', 'get').mockImplementation(() => Math.max(contentHeight, roomHeight))
  vi.spyOn(HTMLElement.prototype, 'clientHeight', 'get').mockImplementation(function (this: HTMLElement) {
    return this.classList.contains('thread-column') ? contentHeight : roomHeight
  })
  // Like a browser, a position is never beyond the one that shows the end.
  const positions = new WeakMap<Element, number>()
  const clamp = (value: number) => Math.min(Math.max(value, 0), Math.max(contentHeight - roomHeight, 0))
  vi.spyOn(HTMLElement.prototype, 'scrollTop', 'get').mockImplementation(function (this: HTMLElement) {
    return clamp(positions.get(this) ?? 0)
  })
  vi.spyOn(HTMLElement.prototype, 'scrollTop', 'set').mockImplementation(function (this: HTMLElement, value: number) {
    positions.set(this, clamp(value))
  })
  container = document.createElement('div')
  document.body.append(container)
  root = createRoot(container)
})

afterEach(() => {
  flushSync(() => root.unmount())
  container.remove()
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
})

function show(conversationId: string, height: number, busy = false): void {
  contentHeight = height
  const messages: ChatMessage[] = [{ type: 'user', id: `u-${conversationId}`, text: conversationId } as ChatMessage]
  flushSync(() =>
    root.render(
      React.createElement(Thread, {
        conversationId,
        messages,
        traceMode: 'detailed',
        welcomeName: 'User',
        busy,
        regenerating: false,
        feedback: [],
        labels,
        language: 'en',
        effort: '',
        onEditSend: async () => true,
        onRegenerate: () => undefined,
        onRate: () => undefined,
        title: 'Title',
      } as never),
    ),
  )
  // Runs the effects of the render, which scroll to the end.
  flushSync(() => undefined)
}

function scroller(): HTMLElement {
  return container.querySelector<HTMLElement>('.thread')!
}

/** Scrolls away from the end. React renders after a scroll event on its own time. */
async function scrollToTop(): Promise<void> {
  scroller().scrollTop = 0
  scroller().dispatchEvent(new Event('scroll'))
  await vi.waitFor(() => expect(offersJump()).toBe(true))
}

function offersJump(): boolean {
  return [...container.querySelectorAll('button')].some((button) => buttonName(button) === labels.jumpToLatest)
}

describe('the button to the latest message', () => {
  it('is offered away from the end, and stays while the end is out of view', async () => {
    show('long', 2000)
    await scrollToTop()
    show('long', 2100)
    expect(offersJump()).toBe(true)
  })

  it('goes when another conversation is opened, without a scroll event', async () => {
    show('long', 2000)
    await scrollToTop()
    show('short', 300)
    expect(offersJump()).toBe(false)
  })

  it('goes when the content becomes so short that the end is in view', async () => {
    show('long', 2000)
    await scrollToTop()
    contentHeight = 300
    flushSync(() => reportResize(container.querySelector<HTMLElement>('.thread-column')!))
    expect(offersJump()).toBe(false)
  })

  it('comes when the room becomes so small that the end goes out of view', async () => {
    roomHeight = 900
    show('long', 970)
    // Scrolled up, by so little that the end still counts as in view.
    scroller().scrollTop = 0
    scroller().dispatchEvent(new Event('scroll'))
    await new Promise((resolve) => setTimeout(resolve))
    expect(offersJump()).toBe(false)

    roomHeight = 600
    flushSync(() => reportResize(scroller()))
    expect(offersJump()).toBe(true)
    expect(scroller().scrollTop).toBe(0)
  })

  it('stands in the room of the transcript, not in that of the title bar', async () => {
    show('long', 2000)
    await scrollToTop()
    const button = container.querySelector('.jump-latest')!
    expect(button.closest('.thread-room')).not.toBeNull()
    expect(container.querySelector('.thread-bar')!.closest('.thread-room')).toBeNull()
  })

  it('is not offered while a card leaves the transcript no room, and comes back with the room', async () => {
    show('long', 2000)
    await scrollToTop()
    roomHeight = 20
    flushSync(() => reportResize(scroller()))
    expect(offersJump()).toBe(false)
    roomHeight = VISIBLE
    flushSync(() => reportResize(scroller()))
    expect(offersJump()).toBe(true)
  })

  it('comes when the content grows below who reads, without an answer', () => {
    show('long', 2000)
    scroller().firstElementChild!.dispatchEvent(new Event('pointerdown', { bubbles: true }))
    contentHeight = 2400
    flushSync(() => reportResize(container.querySelector<HTMLElement>('.thread-column')!))
    expect(offersJump()).toBe(true)
    expect(scroller().scrollTop).toBe(1500)
  })

  it('stays away in a smaller room for who reads the end, which stays in view', () => {
    show('long', 2000)
    for (roomHeight of [480, 460, 300]) flushSync(() => reportResize(scroller()))
    expect(offersJump()).toBe(false)
    expect(scroller().scrollTop).toBe(1700)
  })

  it('stays away while an answer grows for who reads the end', () => {
    show('long', 2000, true)
    contentHeight = 2400
    flushSync(() => reportResize(container.querySelector<HTMLElement>('.thread-column')!))
    expect(offersJump()).toBe(false)
    expect(scroller().scrollTop).toBe(1900)
  })

  it('leaves who scrolled up where they are while an answer grows', async () => {
    show('long', 2000, true)
    await scrollToTop()
    show('long', 2400, true)
    expect(offersJump()).toBe(true)
    expect(scroller().scrollTop).toBe(0)
  })

  /*
   * What stands below an answer comes in after the messages, and a line over the composer may take room
   * at the same moment: the end of a conversation just opened stays in view all the same.
   */
  it('keeps the end of a conversation just opened, whatever comes in after its messages', async () => {
    show('long', 2000)
    contentHeight = 2045
    // The browser reports the scroll to the end only now.
    scroller().dispatchEvent(new Event('scroll'))
    roomHeight = VISIBLE - 24
    flushSync(() => {
      reportResize(scroller())
      reportResize(container.querySelector<HTMLElement>('.thread-column')!)
    })

    expect(scroller().scrollTop).toBe(2045 - (VISIBLE - 24))
    expect(offersJump()).toBe(false)
  })

  it('opens another long conversation at its end', async () => {
    show('long', 2000)
    await scrollToTop()
    show('other', 3000)
    expect(offersJump()).toBe(false)
    expect(scroller().scrollTop).toBe(2500)
  })
})

describe('the position in a conversation', () => {
  /** Leaves the page and loads the next one, whose thread is not displayed yet. */
  function loadNextPage(): void {
    window.dispatchEvent(new Event('pagehide'))
    flushSync(() => root.unmount())
    resetReadingPositions()
    root = createRoot(container)
    roomHeight = 0
  }

  /** Displays the thread, as opening the dock does. */
  function open(conversationId: string, height: number): void {
    roomHeight = VISIBLE
    show(conversationId, height)
  }

  it('is the one the page before was left at', async () => {
    show('chat', 2000)
    await scrollToTop()
    scroller().scrollTop = 700
    scroller().dispatchEvent(new Event('scroll'))

    loadNextPage()
    show('chat', 0)
    open('chat', 2000)

    expect(scroller().scrollTop).toBe(700)
    expect(offersJump()).toBe(true)
  })

  it('is not lost when the dock closes before the page is left', async () => {
    show('chat', 2000)
    await scrollToTop()
    scroller().scrollTop = 700
    scroller().dispatchEvent(new Event('scroll'))
    roomHeight = 0
    scroller().dispatchEvent(new Event('scroll'))

    loadNextPage()
    show('chat', 0)
    open('chat', 2000)

    expect(scroller().scrollTop).toBe(700)
  })

  it('is the end where the page before showed the end', () => {
    show('chat', 2000)
    loadNextPage()
    show('chat', 0)
    open('chat', 2400)

    expect(scroller().scrollTop).toBe(1900)
    expect(offersJump()).toBe(false)
  })

  it('is the end for another conversation than the one left', async () => {
    show('chat', 2000)
    await scrollToTop()
    loadNextPage()
    show('other', 0)
    open('other', 2000)

    expect(scroller().scrollTop).toBe(1500)
  })

  it('is restored once only', async () => {
    show('chat', 2000)
    await scrollToTop()
    loadNextPage()
    show('chat', 0)
    open('chat', 2000)
    expect(scroller().scrollTop).toBe(0)

    show('other', 2000)
    show('chat', 2000)
    expect(scroller().scrollTop).toBe(1500)
  })
})
