import { describe, expect, it } from 'vitest'
import { chatReducer, isOpenPrompt, type ChatAction } from './reducer'
import type { AssistantText, ChatMessage } from './types'

function run(actions: ChatAction[]): ChatMessage[] {
  return actions.reduce(chatReducer, [] as ChatMessage[])
}

function answer(messages: ChatMessage[]): AssistantText {
  const found = messages.find((m): m is AssistantText => m.type === 'assistant_text')
  if (!found) throw new Error('no assistant message')
  return found
}

describe('the streamed answer', () => {
  const CONTENT = 'Die Hauptstadt von Portugal ist Lissabon.'

  /**
   * The regression behind the truncated answers.
   *
   * `message_complete` used to overtake the text deltas still queued on the server, and the client
   * threw its payload away, so the last fragment was lost and the reader saw a sentence that
   * stopped mid-word. The authoritative text now wins, whenever it arrives.
   */
  it('ends as the authoritative text even when a delta arrives after message_complete', () => {
    const messages = run([
      { type: 'ADD_ASSISTANT', id: 'a1', text: '', isStreaming: true },
      { type: 'APPEND_TEXT', id: 'a1', delta: 'Die Hauptstadt von Portugal ist' },
      { type: 'APPEND_TEXT', id: 'a1', delta: ' L' },
      { type: 'SET_TEXT', id: 'a1', text: CONTENT },
      { type: 'APPEND_TEXT', id: 'a1', delta: 'issabon.' },
    ])
    expect(answer(messages).text).toBe(CONTENT)
  })

  /**
   * The order the server actually produces.
   *
   * Measured on every run: `text_delta …, turn_completed, run_completed, message_complete`. The
   * run's end finalizes the message, and only then does the authoritative text arrive - so it has
   * to land on a message that is already closed. The earlier version of this test asserted
   * `SET_TEXT` before `FINALIZE_TEXT`, an order the product never produces, which is how the
   * client half of the fix could sit there unable to fire.
   */
  it('is the authoritative text when it arrives after the run has finalized the message', () => {
    const messages = run([
      { type: 'ADD_ASSISTANT', id: 'a1', text: '', isStreaming: true },
      { type: 'APPEND_TEXT', id: 'a1', delta: 'Die Hauptstadt von Portugal ist' },
      { type: 'APPEND_TEXT', id: 'a1', delta: ' L' },
      { type: 'FINALIZE_TEXT', id: 'a1' },
      { type: 'SET_TEXT', id: 'a1', text: CONTENT },
    ])
    expect(answer(messages).text).toBe(CONTENT)
    expect(answer(messages).isStreaming).toBe(false)
  })

  it('is the authoritative text when it arrives before the message is finalized', () => {
    const messages = run([
      { type: 'ADD_ASSISTANT', id: 'a1', text: '', isStreaming: true },
      { type: 'APPEND_TEXT', id: 'a1', delta: 'Die Hauptstadt von Portugal ist' },
      { type: 'APPEND_TEXT', id: 'a1', delta: ' L' },
      { type: 'SET_TEXT', id: 'a1', text: CONTENT },
      { type: 'FINALIZE_TEXT', id: 'a1' },
    ])
    expect(answer(messages).text).toBe(CONTENT)
    expect(answer(messages).isStreaming).toBe(false)
  })

  it('keeps the deltas when no authoritative text arrives', () => {
    const messages = run([
      { type: 'ADD_ASSISTANT', id: 'a1', text: '', isStreaming: true },
      { type: 'APPEND_TEXT', id: 'a1', delta: 'Teil eins' },
      { type: 'APPEND_TEXT', id: 'a1', delta: ' und zwei' },
      { type: 'FINALIZE_TEXT', id: 'a1' },
    ])
    expect(answer(messages).text).toBe('Teil eins und zwei')
  })

  it('leaves other answers alone', () => {
    const messages = run([
      { type: 'ADD_ASSISTANT', id: 'a1', text: 'erste', isStreaming: false },
      { type: 'ADD_ASSISTANT', id: 'a2', text: '', isStreaming: true },
      { type: 'SET_TEXT', id: 'a2', text: 'zweite' },
    ])
    const texts = messages.filter((m): m is AssistantText => m.type === 'assistant_text').map((m) => m.text)
    expect(texts).toEqual(['erste', 'zweite'])
  })
})

describe('the end of a request', () => {
  const ASKED: ChatAction[] = [
    {
      type: 'ADD_APPROVAL',
      approvalRequestId: 'p1',
      toolCallId: 't1',
      toolName: 'writeInvoice',
      argsJson: '{}',
      displayReason: '',
    },
    { type: 'ADD_INTERACTION', requestId: 'q1', question: 'Welche Region?' },
  ]

  it('closes an open approval with the reported end', () => {
    const messages = run([...ASKED, { type: 'RESOLVE_APPROVAL', approvalRequestId: 'p1', outcome: 'CANCELLED' }])

    const card = messages.find((m) => m.type === 'approval_request')
    expect(card && card.type === 'approval_request' ? card.outcome : 'missing').toBe('CANCELLED')
  })

  it('leaves a closed approval as it closed', () => {
    const closed = run([...ASKED, { type: 'RESOLVE_APPROVAL', approvalRequestId: 'p1', outcome: 'REJECTED' }])

    const again = chatReducer(closed, { type: 'RESOLVE_APPROVAL', approvalRequestId: 'p1', outcome: 'APPROVED' })

    expect(again).toBe(closed)
  })

  it('closes an open question with the reported end', () => {
    const messages = run([...ASKED, { type: 'RESOLVE_INTERACTION', requestId: 'q1', end: 'TIMED_OUT' }])

    const question = messages.find((m) => m.type === 'interaction_request')
    expect(question && question.type === 'interaction_request' ? question.end : 'missing').toBe('TIMED_OUT')
  })

  it('leaves a closed question as it closed', () => {
    const stopped = run([...ASKED, { type: 'RESOLVE_INTERACTION', requestId: 'q1', end: 'CANCELLED' }])

    expect(chatReducer(stopped, { type: 'RESOLVE_INTERACTION', requestId: 'q1', end: 'RESOLVED' })).toBe(stopped)
  })
})

describe('removing turns', () => {
  it('drops a user message and everything after it', () => {
    const messages = run([
      { type: 'ADD_USER', id: 'u1', text: 'eins' },
      { type: 'ADD_ASSISTANT', id: 'a1', text: 'antwort eins', isStreaming: false },
      { type: 'ADD_USER', id: 'u2', text: 'zwei' },
      { type: 'ADD_ASSISTANT', id: 'a2', text: 'antwort zwei', isStreaming: false },
      { type: 'REMOVE_FROM_USER', id: 'u2' },
    ])
    expect(messages.map((m) => m.id)).toEqual(['u1', 'a1'])
  })

  it('takes back a single message that was never sent', () => {
    const messages = run([
      { type: 'ADD_USER', id: 'u1', text: 'eins' },
      { type: 'ADD_USER', id: 'u2', text: 'zwei' },
      { type: 'REMOVE_MESSAGE', id: 'u1' },
    ])
    expect(messages.map((m) => m.id)).toEqual(['u2'])
  })
})

describe('the totals of a run', () => {
  it('put the cost on the line of the run it was reported for', () => {
    const messages = run([
      { type: 'START_RUN', runId: 'r1' },
      { type: 'START_RUN', runId: 'r2' },
      { type: 'SET_RUN_TOTALS', runId: 'r2', cost: 0.0024, currency: 'USD' },
    ])
    const metas = messages.filter((m) => m.type === 'run_meta')
    expect(metas.map((m) => ('cost' in m ? m.cost : undefined))).toEqual([undefined, 0.0024])
    expect(metas.map((m) => ('currency' in m ? m.currency : undefined))).toEqual([undefined, 'USD'])
  })

  /** A run without a price still reports its tokens at its end, and they land on its line. */
  it('put the tokens on the line of the run, with or without a cost', () => {
    const usage = { inputTokens: 109, outputTokens: 9, thinkingTokens: 3, cacheReadTokens: 200, cacheWriteTokens: 65 }
    const messages = run([
      { type: 'START_RUN', runId: 'r1' },
      { type: 'START_RUN', runId: 'r2' },
      { type: 'SET_RUN_TOTALS', runId: 'r2', usage },
    ])
    const metas = messages.filter((m) => m.type === 'run_meta')
    expect(metas.map((m) => (m.type === 'run_meta' ? m.usage : 'missing'))).toEqual([undefined, usage])
    expect(metas.map((m) => (m.type === 'run_meta' ? m.currency : 'missing'))).toEqual([undefined, undefined])
  })
})

/**
 * A model request opens its answer message when it starts and thinks before it writes; the thought
 * stands in front of that message, in the order it happened (#30143).
 */
describe('a thought of a model request', () => {
  it('stands before the answer message the request opened', () => {
    const messages = run([
      { type: 'ADD_ASSISTANT', id: 'a1', text: '', isStreaming: true },
      { type: 'APPEND_THINKING', delta: 'Erst ' },
      { type: 'APPEND_THINKING', delta: 'überlegen' },
      { type: 'APPEND_TEXT', id: 'a1', delta: 'Lissabon' },
    ])
    expect(messages.map((m) => m.type)).toEqual(['thinking', 'assistant_text'])
    expect(messages[0].type === 'thinking' && messages[0].content).toBe('Erst überlegen')
  })

  it('follows an answer that has text already', () => {
    const messages = run([
      { type: 'ADD_ASSISTANT', id: 'a1', text: '', isStreaming: true },
      { type: 'APPEND_TEXT', id: 'a1', delta: 'Lissabon' },
      { type: 'APPEND_THINKING', delta: 'Noch etwas' },
    ])
    expect(messages.map((m) => m.type)).toEqual(['assistant_text', 'thinking'])
  })
})

/**
 * A card nobody can answer any more is closed: its run has ended, or its time has run out. A card
 * that was answered keeps its answer.
 */
describe('closing cards nobody waits for', () => {
  const CARDS: ChatAction[] = [
    { type: 'ADD_APPROVAL', approvalRequestId: 'r1', toolCallId: 't1', toolName: 'edit', argsJson: '{}', displayReason: '' },
    { type: 'ADD_APPROVAL', approvalRequestId: 'r2', toolCallId: 't2', toolName: 'edit', argsJson: '{}', displayReason: '' },
    { type: 'RESOLVE_APPROVAL', approvalRequestId: 'r2', outcome: 'APPROVED' },
    { type: 'ADD_INTERACTION', requestId: 'q1', question: 'Welche?' },
  ]

  /** How each card stands: an approval by its outcome, a question by how it ended. */
  function states(messages: ChatMessage[]): (string | undefined)[] {
    return messages.map((m) => (m.type === 'approval_request' ? m.outcome : m.type === 'interaction_request' ? m.end : m.type))
  }

  it('closes the open ones it names, as it names them', () => {
    const messages = run([...CARDS, { type: 'END_PROMPTS', ended: { r1: 'INTERRUPTED', r2: 'INTERRUPTED', q1: 'TIMED_OUT' } }])

    expect(states(messages)).toEqual(['INTERRUPTED', 'APPROVED', 'TIMED_OUT'])
    expect(messages.filter(isOpenPrompt)).toEqual([])
  })

  it('leaves a card it does not name open', () => {
    const messages = run([...CARDS, { type: 'END_PROMPTS', ended: { r1: 'INTERRUPTED' } }])

    expect(messages.filter(isOpenPrompt).map((m) => m.id)).toEqual(['q1'])
  })
})
