// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { TLChatConversation } from './chat-conversation'
import { CMD_SET_DRAFT, FRAME_DRAFT, FRAME_DRAFT_FILES } from './api'
import { STATE_CONVERSATION, STATE_FRAMES } from './conversation-frames'
import { DRAFT_PAUSE } from './draft'
import { storeOf } from '../test/chat-handles'
import { answerCommands, BACKGROUND_REPORT, emitPatch, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import { eventually } from '../test/eventually'

vi.mock('./chat-store', async (original) =>
  (await import('../test/chat-handles')).recordHandles(await original()),
)

/**
 * The unsent text of a `<chat-conversation>` is the server's, one per account and conversation: the
 * composer reports it ({@link CMD_SET_DRAFT}), shows what the snapshot of a conversation switched to
 * carries, and what the account wrote in another place ({@link FRAME_DRAFT}) - without taking the
 * focus. A change of the files alone ({@link FRAME_DRAFT_FILES}) leaves the text alone.
 *
 * Mounted in a live DOM, because what is asserted is the editor's text, the focus and what the
 * element sends.
 */

let root: Root | null = null
let container: HTMLElement | null = null
let serial = 0
let controlId = ''

/** The number of the last batch of frames delivered to the element. */
let seq = 0

/** Somewhere else on the page the user is working while the text changes. */
let elsewhere: HTMLInputElement | null = null

/** A file the account attached, as a draft event lists it. */
const FILE = { id: 'f1', fileName: 'plan.pdf', mimeType: 'application/pdf', size: 1200 }

/** Mounts the element on a control whose state carries the given snapshot. */
async function render(conversation: Record<string, unknown>): Promise<void> {
  setTLState({ authenticated: true, language: 'de', [STATE_CONVERSATION]: conversation })
  root!.render(React.createElement(TLChatConversation, { controlId, state: {} }))
  await eventually(() => expect(field()).toBeTruthy())
}

/** Delivers one frame to the element, as the control's next batch. */
function frame(event: string, data: Record<string, unknown>): void {
  seq += 1
  emitPatch(controlId, { [STATE_FRAMES]: { seq, frames: [{ event, data }] } })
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

/** The texts the element reported to the server, in order. */
function draftReports(): unknown[] {
  return tlCommands()
    .filter((command) => command.name === CMD_SET_DRAFT)
    .map((command) => command.args?.text)
}

/** Waits clearly longer than the typing pause after which a report goes out. */
function afterPause(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, DRAFT_PAUSE + 100))
}

beforeEach(() => {
  resetTLBridge()
  controlId = `draft-${++serial}`
  seq = 0
  answerCommands(async () => ({ success: true }))
  globalThis.fetch = vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })) as unknown as typeof fetch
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
})

describe('the unsent text of a conversation', () => {
  it('is reported after a typing pause, and at once when the field loses the focus', async () => {
    await render({ key: 'a', sessionId: 'a', seq: 0, transcript: { id: 'a', turnsJson: '' } })

    type('Fra')
    expect(draftReports()).toEqual([])
    await eventually(() => expect(draftReports()).toEqual(['Fra']))

    type('ge')
    // The field loses the focus once the composer has rendered the text.
    await new Promise((resolve) => setTimeout(resolve, 0))
    elsewhere!.focus()
    expect(draftReports()).toEqual(['Fra', 'Frage'])
    for (const command of tlCommands().filter((sent) => sent.name === CMD_SET_DRAFT)) {
      expect(command.options).toEqual(BACKGROUND_REPORT)
    }
  })

  it('shows the text of the conversation switched to, leaves the focus where it is, and does not report it back', async () => {
    await render({ key: 'a', sessionId: 'a', seq: 0, draft: 'Zu A', transcript: { id: 'a', turnsJson: '' } })
    expect(shown()).toBe('Zu A')

    elsewhere!.focus()
    emitPatch(controlId, {
      [STATE_CONVERSATION]: { key: 'b', sessionId: 'b', seq: 0, draft: 'Zu B', draftAttachments: [FILE], transcript: { id: 'b', turnsJson: '' } },
    })

    await eventually(() => expect(shown()).toBe('Zu B'))
    expect(storeOf(controlId).getState().draftAttachments.map((file) => file.id)).toEqual(['f1'])
    expect(document.activeElement).toBe(elsewhere)
    await afterPause()
    expect(draftReports()).toEqual([])
  })

  it('shows what the account wrote in another place, without the focus, and does not report it back', async () => {
    await render({ key: 't:neu', sessionId: '', seq: 0 })
    type('Hier')
    await eventually(() => expect(draftReports()).toEqual(['Hier']))

    elsewhere!.focus()
    frame(FRAME_DRAFT, { text: 'Von dort', attachments: [FILE] })

    await eventually(() => expect(shown()).toBe('Von dort'))
    expect(storeOf(controlId).getState().draftAttachments.map((file) => file.id)).toEqual(['f1'])
    expect(document.activeElement).toBe(elsewhere)
    await afterPause()
    expect(draftReports()).toEqual(['Hier'])
  })

  it('takes a change of the files without touching the text the composer holds', async () => {
    await render({ key: 'a', sessionId: 'a', seq: 0, draft: 'Alt', transcript: { id: 'a', turnsJson: '' } })
    type(' und neu')
    await eventually(() => expect(shown()).toBe('Alt und neu'))

    // The server's text lags behind what is typed here: only the files of the frame count.
    frame(FRAME_DRAFT_FILES, { text: 'Alt', attachments: [FILE] })

    await eventually(() => expect(storeOf(controlId).getState().draftAttachments.map((file) => file.id)).toEqual(['f1']))
    expect(shown()).toBe('Alt und neu')
  })
})
