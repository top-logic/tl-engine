// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { TLChatConversation } from './chat-conversation'
import { CMD_SET_DRAFT } from './api'
import { STATE_CONVERSATION } from './conversation-frames'
import { storeOf } from '../test/chat-handles'
import { answerCommands, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import { eventually } from '../test/eventually'
import { answerFocusRequest } from '../../../com.top_logic.layout.react/react-src/bridge/focus-request'
import { firstFocusable } from '../../../com.top_logic.layout.react/react-src/bridge/focus-trap'

vi.mock('./chat-store', async (original) =>
  (await import('../test/chat-handles')).recordHandles(await original()),
)

/**
 * A `<focus>` naming a `<chat-conversation>` puts the cursor into its composer (#30701): the bridge
 * answers the focus request of the control with the element the conversation marks as its focus
 * target, not with the first focusable element of the conversation. The draft the composer holds
 * stays as it is, the caret behind its text.
 *
 * Mounted in a live DOM, because what is asserted is the focus, the caret and the editor's text. The
 * request is answered by the bridge's own code, as for a control rendered on the page.
 */

let root: Root | null = null
let container: HTMLElement | null = null
let serial = 0
let controlId = ''

/** Somewhere else on the page the user is working when the command focuses the chat. */
let elsewhere: HTMLInputElement | null = null

/** Shows the given chat, and waits until its composer is there. */
async function show(sessionId: string): Promise<void> {
  setTLState({
    authenticated: true,
    language: 'de',
    [STATE_CONVERSATION]: { key: sessionId, sessionId, seq: 0, transcript: { id: sessionId, turnsJson: '', title: sessionId } },
  })
  root!.render(React.createElement(TLChatConversation, { controlId, state: {} }))
  await eventually(() => expect(storeOf(controlId).getState().sessionId).toBe(sessionId))
  await eventually(() => expect(field()).toBeTruthy())
}

function field(): HTMLElement {
  return container!.querySelector('.token-input') as HTMLElement
}

/** The given text without the invisible tail the editor keeps for the caret. */
function visible(text: string): string {
  return text.replace(/​/g, '')
}

/** The text the editor shows. */
function shown(): string {
  return visible(field().textContent ?? '')
}

/** The text in front of the caret, if the caret is in the editor. */
function beforeCaret(): string | null {
  const selection = window.getSelection()
  if (!selection || selection.rangeCount === 0) return null
  const caret = selection.getRangeAt(0)
  if (!caret.collapsed || !field().contains(caret.startContainer)) return null
  const range = document.createRange()
  range.selectNodeContents(field())
  range.setEnd(caret.startContainer, caret.startOffset)
  return visible(range.toString())
}

/** The user types `text` into the empty editor. */
function type(text: string): void {
  const el = field()
  el.focus()
  el.append(document.createTextNode(text))
  el.dispatchEvent(new window.InputEvent('input', { bubbles: true, data: text }))
}

/** The texts the element reported to the server, in order. */
function draftReports(): unknown[] {
  return tlCommands()
    .filter((command) => command.name === CMD_SET_DRAFT)
    .map((command) => command.args?.text)
}

beforeEach(() => {
  resetTLBridge()
  controlId = `focus-${++serial}`
  answerCommands(async () => ({ success: true }))
  globalThis.fetch = vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })) as unknown as typeof fetch
  // jsdom lays nothing out; every element counts as shown.
  vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList)
  container = document.createElement('div')
  document.body.appendChild(container)
  elsewhere = document.createElement('input')
  document.body.appendChild(elsewhere)
  root = createRoot(container)
})

afterEach(() => {
  root?.unmount()
  container?.remove()
  elsewhere?.remove()
  root = null
  container = null
  elsewhere = null
  vi.restoreAllMocks()
})

describe('a focus request for a conversation', () => {
  it('puts the cursor into the composer, not into the first focusable element', async () => {
    await show('a')
    elsewhere!.focus()
    expect(firstFocusable(container!)).not.toBe(field())

    answerFocusRequest(container!)

    expect(document.activeElement).toBe(field())
  })

  it('keeps the draft and puts the caret behind it', async () => {
    await show('a')
    type('Frage zu A')
    await eventually(() => expect(draftReports()).toContain('Frage zu A'))
    const reports = draftReports().length
    elsewhere!.focus()

    answerFocusRequest(container!)

    expect(document.activeElement).toBe(field())
    expect(shown()).toBe('Frage zu A')
    expect(beforeCaret()).toBe('Frage zu A')
    // Whatever the element reports from here on is the draft the user typed.
    expect(draftReports().slice(reports).every((text) => text === 'Frage zu A')).toBe(true)
  })

  it('keeps the keyboard of a touch device closed: the box of the composer takes the focus', async () => {
    vi.stubGlobal('matchMedia', (query: string) => ({ matches: query.includes('pointer: coarse') }))
    try {
      await show('a')
      elsewhere!.focus()
      answerFocusRequest(container!)
      expect(document.activeElement).toBe(container!.querySelector('.composer-surface'))
    } finally {
      vi.unstubAllGlobals()
    }
  })

  it('focuses again for a second request', async () => {
    await show('a')
    answerFocusRequest(container!)
    expect(document.activeElement).toBe(field())

    elsewhere!.focus()
    answerFocusRequest(container!)
    expect(document.activeElement).toBe(field())
  })
})
