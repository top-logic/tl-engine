// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { TLChatConversation } from './chat-conversation'
import { CMD_SET_DRAFT } from './api'
import { STATE_CONVERSATION } from './conversation-frames'
import { DRAFT_PAUSE } from './draft'
import { storeOf, type ElementStore } from '../test/chat-handles'
import { answerCommands, BACKGROUND_REPORT, emitPatch, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import { eventually } from '../test/eventually'

vi.mock('./chat-store', async (original) =>
  (await import('../test/chat-handles')).recordHandles(await original()),
)

/**
 * A `<chat-conversation>` that is built anew - a view switch, a `<switch>` building its new case, a
 * reload of the page - has a store of its own, which starts from the snapshot its control state
 * carries: the conversation the control shows, and the account's unsent text in it. Nothing of the
 * element before survives in the browser, and nothing needs to: the server holds both.
 *
 * The element is replaced by a new one in a single render, the way a `<switch>` builds its new case.
 */

let root: Root | null = null
let container: HTMLElement | null = null

/** Which element is on the page; a new value replaces it by a new one. */
let generation = 0

const CONTROL = 'c1'

function store(): ElementStore {
  return storeOf(CONTROL)
}

/** A transcript of one turn of the given chat, as the server serialises it. */
function transcript(id: string): Record<string, unknown> {
  return {
    id,
    turnsJson: JSON.stringify([{ id: `${id}-1`, userParts: [{ type: 'text', textData: { text: `Frage in ${id}` } }] }]),
  }
}

/** Mounts the element on a control whose state carries the given snapshot. */
function render(conversation: Record<string, unknown>): void {
  setTLState({ authenticated: true, language: 'de', [STATE_CONVERSATION]: conversation })
  root!.render(React.createElement(TLChatConversation, { key: generation, controlId: CONTROL, state: {} }))
}

/** Replaces the element by a new one, on a control whose state carries the given snapshot. */
async function rebuild(conversation: Record<string, unknown>): Promise<void> {
  generation += 1
  render(conversation)
  for (let round = 0; round < 5; round++) await new Promise((resolve) => setTimeout(resolve, 0))
  await eventually(() => expect(field()).toBeTruthy())
}

function field(): HTMLElement {
  return container!.querySelector('.token-input') as HTMLElement
}

/** The text the editor shows, without the invisible tail it keeps for the caret. */
function shown(): string {
  return (field().textContent ?? '').replace(/​/g, '')
}

/** The user types `text` behind what the editor shows. */
function type(text: string): void {
  const el = field()
  el.focus()
  el.append(document.createTextNode(text))
  el.dispatchEvent(new window.InputEvent('input', { bubbles: true, data: text }))
}

beforeEach(() => {
  resetTLBridge()
  answerCommands(async () => ({ success: true }))
  globalThis.fetch = vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })) as unknown as typeof fetch
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
})

afterEach(() => {
  root?.unmount()
  container?.remove()
  root = null
  container = null
})

describe('a conversation built anew', () => {
  it('(a) shows the conversation of its snapshot, not the one the element before showed', async () => {
    render({ key: 'a', sessionId: 'a', seq: 0, transcript: transcript('a') })
    await eventually(() => expect(container!.textContent).toContain('Frage in a'))

    await rebuild({ key: 't:neu', sessionId: '', seq: 0 })

    expect(store().getState().sessionId).toBeNull()
    expect(store().getState().messages).toEqual([])
    expect(container!.textContent).not.toContain('Frage in a')
  })

  it('(d) shows the chat its snapshot names, and reads nothing for it', async () => {
    render({ key: 'a', sessionId: 'a', seq: 0, transcript: transcript('a') })
    await rebuild({ key: 'a', sessionId: 'a', seq: 0, transcript: transcript('a') })

    expect(store().getState().sessionId).toBe('a')
    expect(container!.textContent).toContain('Frage in a')
    expect(vi.mocked(globalThis.fetch)).not.toHaveBeenCalled()
  })

  it('(e) shows the unsent text its snapshot carries, and does not report it back', async () => {
    render({ key: 't:neu', sessionId: '', seq: 0 })
    await eventually(() => expect(field()).toBeTruthy())
    type('Entwurf')
    await eventually(() => expect(tlCommands().map((command) => command.args?.text)).toContain('Entwurf'))

    // The server holds what was reported; the element built next finds it in its snapshot.
    const reported = tlCommands().filter((command) => command.name === CMD_SET_DRAFT).length
    await rebuild({ key: 't:neu', sessionId: '', seq: 0, draft: 'Entwurf' })

    await eventually(() => expect(shown()).toBe('Entwurf'))
    await new Promise((resolve) => setTimeout(resolve, DRAFT_PAUSE + 100))
    expect(tlCommands().filter((command) => command.name === CMD_SET_DRAFT)).toHaveLength(reported)
  })

  it('(k) sends what it does on its own so that a control that is gone is no failure', async () => {
    render({ key: 'a', sessionId: 'a', seq: 0, transcript: transcript('a') })
    await eventually(() => expect(field()).toBeTruthy())
    type('Entwurf')
    const reports = ['setBusy', 'publishTurnSettings', CMD_SET_DRAFT]
    for (const name of reports) {
      await eventually(() => expect(tlCommands().map((command) => command.name)).toContain(name))
    }
    for (const command of tlCommands().filter((sent) => reports.includes(sent.name))) {
      expect(command.options, command.name).toEqual(BACKGROUND_REPORT)
    }
  })
})

describe('a first message whose chat is kept, but could not be sent into', () => {
  const KEPT = 'kept'
  const MESSAGE = 'Neue Frage'

  it('(m) leaves the message in the composer once, beside the chat the server shows', async () => {
    answerCommands(async (name) =>
      name === 'send' ? { success: true, status: 'rejected', reason: 'Gerade nicht.', sessionId: KEPT } : { success: true },
    )
    render({ key: 't:neu', sessionId: '', seq: 0 })
    await eventually(() => expect(field()).toBeTruthy())
    type(MESSAGE)
    await eventually(() => expect(shown()).toBe(MESSAGE))

    // The server shows the chat it kept: the new conversation's text went with it.
    const sending = store().actions.send(MESSAGE)
    emitPatch(CONTROL, {
      [STATE_CONVERSATION]: { key: KEPT, sessionId: KEPT, seq: 0, draft: MESSAGE, transcript: { id: KEPT, turnsJson: '' } },
    })
    expect(await sending).toBe(false)

    await eventually(() => expect(store().getState().sessionId).toBe(KEPT))
    expect(shown()).toBe(MESSAGE)
    expect(store().getState().notice).toBe('Gerade nicht.')
    expect(store().getState().messages.filter((message) => message.type === 'user')).toEqual([])
  })
})
