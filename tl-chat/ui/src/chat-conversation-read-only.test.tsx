// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { noConversation, readOnlyConversation, STATE_NONE_CHOSEN, STATE_READ_ONLY, TLChatConversation } from './chat-conversation'
import { STATE_CONVERSATION } from './conversation-frames'
import { bundle } from './i18n'
import { answerCommands, resetTLBridge, resetTLDownloads, setTLState } from '../test/tl-react-bridge'
import { eventually } from '../test/eventually'

/**
 * A conversation the account may read but not change (`readOnly` in the control state): the
 * transcript with its copy action, and in place of the composer a short note - no input line, no
 * approval or question cards, no stop, no editing, regenerating or rating.
 *
 * Mounted in a live DOM, because what is asserted is which controls the page offers.
 */

const LABELS = bundle('de')

/** One answered turn, so that the transcript offers its actions. */
const TRANSCRIPT = JSON.stringify([
  {
    id: 't1',
    turnNumber: 1,
    timestamp: 1000,
    userParts: [{ id: 'u1', type: 'text', timestamp: 1000, textData: { text: 'Was ist offen?' } }],
    assistantParts: [{ id: 'a1', type: 'text', timestamp: 1100, textData: { text: 'Nichts mehr.' } }],
  },
])

let root: Root | null = null
let container: HTMLElement | null = null
let serial = 0

/** The snapshot of the shared chat, as the control's state carries it. */
const SHARED = { key: 'shared', sessionId: 'shared', seq: 0, transcript: { id: 'shared', turnsJson: TRANSCRIPT, title: 'Geteilt' } }

/** The snapshot of a new conversation, not stored yet. */
const NEW = { key: 't:neu', sessionId: '', seq: 0 }

function render(extra: Record<string, unknown>): void {
  setTLState({ authenticated: true, language: 'de', [STATE_CONVERSATION]: SHARED, ...extra })
  // A control of its own per test: the element's store lives as long as its control.
  root!.render(React.createElement(TLChatConversation, { controlId: `read-only-${++serial}`, state: {} }))
}

/** The labels of the buttons the page offers. */
function buttons(): string[] {
  return [...(container?.querySelectorAll('button') ?? [])].map((button) => button.getAttribute('aria-label') ?? '')
}

function buttonTexts(): string[] {
  return [...(container?.querySelectorAll('button') ?? [])].map((button) => button.textContent ?? '')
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

describe('a read-only conversation', () => {
  it('shows the transcript with its copy action and a note in place of the composer', async () => {
    render({ [STATE_READ_ONLY]: true })

    await eventually(() => expect(buttons()).toContain(LABELS.copyAnswer))
    expect(container!.querySelector('.composer')).toBeNull()
    expect(container!.querySelector('.read-only-note')?.textContent).toBe(LABELS.readOnly)
    expect(buttons()).not.toContain(LABELS.goodAnswer)
    expect(buttons()).not.toContain(LABELS.badAnswer)
    expect(buttons()).not.toContain(LABELS.regenerate)
    expect(buttons()).not.toContain(LABELS.editAndSendAgain)
  })

  it.each([true, false])('says that a download failed (read only: %s)', async (readOnly) => {
    resetTLDownloads('error')
    const turns = JSON.parse(TRANSCRIPT)
    turns[0].userParts.push({
      id: 'f1',
      type: 'file',
      timestamp: 1000,
      fileData: { fileId: 'AgentFile:2', name: 'data.csv', mediaType: 'text/csv', size: 10 },
    })
    const transcript = { ...SHARED.transcript, turnsJson: JSON.stringify(turns) }
    render({ [STATE_CONVERSATION]: { ...SHARED, transcript }, [STATE_READ_ONLY]: readOnly })

    const chip = () => [...container!.querySelectorAll('button')].find((item) => item.textContent?.includes('data.csv'))
    await eventually(() => expect(chip()).toBeDefined())
    chip()!.click()

    const notice = LABELS.downloadFailed('data.csv')
    await eventually(() => expect(container!.querySelector('.composer-notice')?.textContent).toContain(notice))
    expect(chip()).toBeDefined()
    resetTLDownloads()
  })

  it('offers the composer and the actions that change the chat when it may be written', async () => {
    render({ [STATE_READ_ONLY]: false })

    await eventually(() => expect(buttons()).toContain(LABELS.copyAnswer))
    expect(container!.querySelector('.composer')).not.toBeNull()
    expect(container!.querySelector('.read-only-note')).toBeNull()
    expect(buttons()).toContain(LABELS.goodAnswer)
    expect(buttons()).toContain(LABELS.regenerate)
    expect(buttons()).toContain(LABELS.editAndSendAgain)
  })
})

describe('an approval another account decides', () => {
  /** A run of another account that waits for the approval of a call. */
  const waiting = (asksAnother: boolean) => {
    const turns = JSON.parse(TRANSCRIPT)
    turns[0].assistantParts.push({
      id: 'ap-1',
      type: 'approval',
      timestamp: 1200,
      approvalData: { toolCallId: 'c1', toolName: 'editText', argsJson: '{}', displayReason: 'Writes', decision: 'PENDING' },
    })
    return {
      ...SHARED,
      runState: { sessionId: 'shared', processing: true },
      transcript: { ...SHARED.transcript, turnsJson: JSON.stringify(turns), inFlight: { runId: 'r1' }, asksAnother },
    }
  }

  it.each([true, false])('offers its card only to the account that is asked (another: %s)', async (asksAnother) => {
    // The chat may be written, so that the composer with its cards is there.
    render({ [STATE_CONVERSATION]: waiting(asksAnother), [STATE_READ_ONLY]: false })

    await eventually(() => expect(container!.querySelector('.composer')).not.toBeNull())
    if (asksAnother) expect(buttonTexts()).not.toContain(LABELS.allowOnce)
    else await eventually(() => expect(buttonTexts()).toContain(LABELS.allowOnce))
  })
})

describe('a conversation element without a chosen chat', () => {
  it('invites to choose one and offers no composer', async () => {
    render({ [STATE_CONVERSATION]: { key: '', sessionId: '', seq: 0 }, [STATE_NONE_CHOSEN]: true })

    await eventually(() => expect(container!.textContent).toContain(LABELS.noneChosen))
    expect(container!.querySelector('h1')!.textContent).toBe(LABELS.chats)
    expect(container!.querySelector('.composer')).toBeNull()
  })

  it('offers the composer for a new chat', async () => {
    render({ [STATE_CONVERSATION]: NEW, [STATE_NONE_CHOSEN]: false })

    await eventually(() => expect(container!.querySelector('.composer')).not.toBeNull())
    expect(container!.textContent).not.toContain(LABELS.noneChosen)
  })

  it('is what the server states for the conversation its control shows', () => {
    expect(noConversation({ [STATE_NONE_CHOSEN]: true })).toBe(true)
    expect(noConversation({ [STATE_NONE_CHOSEN]: false })).toBe(false)
    expect(noConversation({})).toBe(false)
  })
})

describe('readOnlyConversation', () => {
  it('is what the server states for the conversation its control shows', () => {
    expect(readOnlyConversation({ [STATE_READ_ONLY]: true })).toBe(true)
    expect(readOnlyConversation({ [STATE_READ_ONLY]: false })).toBe(false)
    expect(readOnlyConversation({})).toBe(false)
  })

  it('hides the composer of a new conversation the account may not begin', async () => {
    render({ [STATE_CONVERSATION]: NEW, [STATE_READ_ONLY]: true })

    await eventually(() => expect(container!.querySelector('.read-only-note')).not.toBeNull())
    expect(container!.querySelector('.composer')).toBeNull()
  })

  it('has a note in both languages', () => {
    expect(bundle('en').readOnly).toBe('Read only')
    expect(bundle('de').readOnly).toBe('Nur lesen')
  })
})
