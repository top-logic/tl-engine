// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { TLChatConversation } from './chat-conversation'
import { STATE_CONVERSATION } from './conversation-frames'
import { storeOf } from '../test/chat-handles'
import { answerCommands, emitPatch, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import { eventually } from '../test/eventually'

vi.mock('./chat-store', async (original) =>
  (await import('../test/chat-handles')).recordHandles(await original()),
)

/**
 * `<chat-conversation input=…>`: the control shows the session on its `input` channel, and the
 * element shows what the control shows - the snapshot of its state, and every snapshot of another
 * conversation that follows when the channel changes.
 *
 * Mounted in a live DOM, because the element is what hands the snapshots to its store. The element
 * asks the server for nothing to follow the channel, and reports no chat back onto it: a pick in a
 * list, a command writing the channel and the chat a first send created all reach it the same way.
 */

let root: Root | null = null
let container: HTMLElement | null = null
let serial = 0

/** A recorded turn of a transcript as the server serialises it. */
function transcript(id: string, question: string, answer: string): Record<string, unknown> {
  return {
    id,
    turnsJson: JSON.stringify([
      {
        id: `${id}-t1`,
        turnNumber: 1,
        timestamp: 1000,
        userParts: [{ id: `${id}-u`, type: 'text', timestamp: 1000, textData: { text: question } }],
        assistantParts: [{ id: `${id}-a`, type: 'text', timestamp: 1100, textData: { text: answer } }],
      },
    ]),
  }
}

/** The texts of the user's messages and the answers the element's store shows. */
function texts(controlId: string): string[] {
  return storeOf(controlId)
    .getState()
    .messages.filter((message) => message.type === 'user' || message.type === 'assistant_text')
    .map((message) => String((message as { text?: string }).text))
}

/** The commands the element sent beyond its reports of the busy state and the turn settings. */
function requests(): string[] {
  return tlCommands()
    .map((command) => command.name)
    .filter((name) => name !== 'setBusy' && name !== 'publishTurnSettings')
}

async function render(conversation: Record<string, unknown>): Promise<string> {
  const controlId = `input-${++serial}`
  setTLState({ authenticated: true, language: 'de', [STATE_CONVERSATION]: conversation })
  root!.render(React.createElement(TLChatConversation, { controlId, state: {} }))
  for (let round = 0; round < 5; round++) await new Promise((resolve) => setTimeout(resolve, 0))
  return controlId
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

describe('the conversation an element shows', () => {
  it('is the one of the snapshot it mounts with, read from nowhere else', async () => {
    const controlId = await render({ key: 'open', sessionId: 'open', seq: 0, transcript: transcript('open', 'Frage', 'Antwort') })

    expect(storeOf(controlId).getState().sessionId).toBe('open')
    expect(texts(controlId)).toEqual(['Frage', 'Antwort'])
    expect(vi.mocked(globalThis.fetch)).not.toHaveBeenCalled()
    expect(requests()).toEqual([])
  })

  it('follows a snapshot of another conversation, without asking the server and without reporting it', async () => {
    const controlId = await render({ key: 'a', sessionId: 'a', seq: 0, transcript: transcript('a', 'Erste', 'Eins') })

    // The channel names another chat - a pick in the list: the control shows it and says so.
    emitPatch(controlId, { [STATE_CONVERSATION]: { key: 'b', sessionId: 'b', seq: 0, transcript: transcript('b', 'Zweite', 'Zwei') } })

    await eventually(() => expect(storeOf(controlId).getState().sessionId).toBe('b'))
    expect(texts(controlId)).toEqual(['Zweite', 'Zwei'])
    expect(vi.mocked(globalThis.fetch)).not.toHaveBeenCalled()
    expect(requests()).toEqual([])
  })

  it('shows a new conversation the server puts in place of the one it showed', async () => {
    const controlId = await render({ key: 'gone', sessionId: 'gone', seq: 0, transcript: transcript('gone', 'Frage', 'Antwort') })

    // The chat on screen was deleted: the server writes a new conversation onto the channel.
    emitPatch(controlId, { [STATE_CONVERSATION]: { key: 't:neu', sessionId: '', seq: 0 } })

    await eventually(() => expect(storeOf(controlId).getState().sessionId).toBeNull())
    expect(texts(controlId)).toEqual([])
    expect(container!.querySelector('.composer')).not.toBeNull()
  })
})
