import { describe, expect, it } from 'vitest'

import { archivedPageHref, dataKey, DATA_SESSION, DATA_SUBAGENT, readRunState, turnsJsonToMessages } from './api'

/**
 * What a re-opened chat makes of the recorded turns.
 *
 * The rollback is the case this suite was written for (#410 reporting): the live notice is gone
 * the moment the page is reloaded, so the turn has to carry it in the transcript too - which it
 * does, as the `ROLLED_BACK` transaction part `ConversationLogListener` writes.
 */
describe('a persisted turn', () => {
  /** One turn, with the assistant parts the test at hand cares about. */
  const transcript = (parts: Record<string, unknown>[]): string =>
    JSON.stringify([
      {
        id: 't1',
        turnNumber: 1,
        timestamp: 1000,
        userParts: [{ id: 'u1', type: 'text', timestamp: 1000, textData: { text: 'Bitte ändern' } }],
        assistantParts: parts,
      },
    ])

  /** The cost of a recorded run is on the line of the turn it ended with, whoever answered it. */
  it('restores what a run cost', () => {
    const json = transcript([{ id: 'a1', type: 'text', timestamp: 1100, textData: { text: 'Erledigt.' } }])
    const turnId = (JSON.parse(json) as { id: string }[])[0].id
    const costed = turnsJsonToMessages(json, [{ turnId, cost: 0.0025, currency: 'USD' }])
    const meta = costed.find((m) => m.type === 'run_meta')
    expect(meta && 'cost' in meta ? [meta.cost, meta.currency] : []).toEqual([0.0025, 'USD'])

    const plain = turnsJsonToMessages(json, [{ turnId: 'another turn', cost: 1, currency: 'USD' }])
    const unknown = plain.find((m) => m.type === 'run_meta')
    expect(unknown && 'cost' in unknown ? unknown.cost : undefined).toBeUndefined()
  })

  /**
   * A restored run lasts what it lasted live: from the moment it reported its start to its end, not
   * from the user's message, before which an external process may have been starting.
   */
  it('measures a restored run from its recorded start', () => {
    const json = transcript([{ id: 'a1', type: 'text', timestamp: 6500, textData: { text: 'Erledigt.' } }])
    const measured = turnsJsonToMessages(json, [{ turnId: 't1', startedAt: 4100, endedAt: 6600 }])
    const meta = measured.find((m) => m.type === 'run_meta')
    expect(meta && meta.type === 'run_meta' ? [meta.startedAt, meta.durationMs] : []).toEqual([4100, 2500])

    // Without recorded times the turn's own stamps are what there is.
    const unrecorded = turnsJsonToMessages(json, [{ turnId: 't1', cost: 1, currency: 'USD' }])
    const fallback = unrecorded.find((m) => m.type === 'run_meta')
    expect(fallback && fallback.type === 'run_meta' ? [fallback.startedAt, fallback.durationMs] : []).toEqual([
      1000, 5500,
    ])
  })

  it('restores a rolled-back transaction as a notice of that turn', () => {
    const messages = turnsJsonToMessages(
      transcript([
        { id: 'a1', type: 'text', timestamp: 1100, textData: { text: 'Erledigt.' } },
        {
          id: 'tx1',
          type: 'transaction',
          timestamp: 1200,
          transactionData: {
            type: 'ROLLED_BACK',
            revisionNumber: -1,
            reason: 'Pre-commit security check failed',
          },
        },
      ]),
    )

    const notice = messages.find((m) => m.type === 'notice')
    expect(notice).toBeDefined()
    expect(notice && 'kind' in notice ? notice.kind : '').toBe('transaction_rolled_back')
    expect(notice && 'detail' in notice ? notice.detail : '').toBe('Pre-commit security check failed')
    // In the turn, after the answer it contradicts - not appended to the end of the conversation.
    expect(messages.indexOf(notice!)).toBeGreaterThan(
      messages.findIndex((m) => m.type === 'assistant_text'),
    )
  })

  /** Begin and commit are the normal course of a turn that wrote something; the chat draws neither. */
  it('draws nothing for a transaction that began and committed', () => {
    const messages = turnsJsonToMessages(
      transcript([
        { id: 'tx0', type: 'transaction', timestamp: 1050, transactionData: { type: 'BEGAN', revisionNumber: -1 } },
        { id: 'a1', type: 'text', timestamp: 1100, textData: { text: 'Erledigt.' } },
        {
          id: 'tx1',
          type: 'transaction',
          timestamp: 1200,
          transactionData: { type: 'COMMITTED', revisionNumber: 42 },
        },
      ]),
    )

    expect(messages.some((m) => m.type === 'notice')).toBe(false)
  })

  /**
   * A failed call read back says why it failed. The server writes an absent field as an empty
   * string, so the result of a failed call is "" - and the error behind it was never shown.
   */
  it('restores why a call failed', () => {
    const messages = turnsJsonToMessages(
      transcript([
        {
          id: 'c1',
          type: 'tool_call',
          timestamp: 1100,
          toolCallData: {
            toolName: 'askUser',
            argsJson: '{}',
            status: 'FAILED',
            result: '',
            errorMessage: 'The server stopped while this call was running. Its result is unknown.',
            denyReason: '',
          },
        },
      ]),
    )

    const result = messages.find((m) => m.type === 'tool_result')
    expect(result).toMatchObject({
      isError: true,
      output: 'The server stopped while this call was running. Its result is unknown.',
    })
  })
})

/** What the store makes of the `run_state` frame. */
describe('the run state of a chat', () => {
  it('fills in what the server left out', () => {
    expect(readRunState({})).toEqual({
      sessionId: '',
      processing: false,
      tasksJson: '',
      interactions: [],
      subagents: [],
      budget: undefined,
    })
  })

  /** The asking subagent is what a recovered card names; dropping it made the card the lead's. */
  it('keeps who asks a waiting request', () => {
    const state = readRunState({
      sessionId: 's1',
      interactions: [{ requestId: 'r1', type: 'approval', askedBySubagentId: 'sa-1', askedByAgent: 'writer' }],
    })

    expect(state.interactions[0]).toMatchObject({ askedBySubagentId: 'sa-1', askedByAgent: 'writer' })
  })

  /** A subagent's job ends DONE whatever stopped it; a stop at a limit reads as such (#786). */
  it('reads a subagent stopped at a limit as such', () => {
    const state = readRunState({ subagents: [{ subagentId: 'sa-1', status: 'DONE', stopReason: 'MAX_TURNS' }] })

    expect(state.subagents[0].status).toBe('LIMIT')
  })
})

describe('dataKey', () => {
  it('encodes every id, so an id with a separator in it stays one part', () => {
    expect(dataKey(DATA_SESSION, 'a/b')).toBe('session/a%2Fb')
    expect(dataKey(DATA_SUBAGENT, 'sa-1', 'run 2')).toBe('subagent/sa-1/run%202')
  })
})

/** The archived copy of a web source is read from the chat element by the handle its citation names. */
describe('the address of an archived copy', () => {
  const DATA = '/react-api/data?controlId=c1&windowName=w1'

  it('takes the handle out of the reference', () => {
    expect(archivedPageHref(DATA, '/archived-page/h-1')).toBe(`${DATA}&key=archived-page%2Fh-1`)
  })

  it('takes it also out of the address an older citation carries', () => {
    expect(archivedPageHref(DATA, 'https://apps.example.com/app/archived-page/h-1?x=1')).toBe(
      `${DATA}&key=archived-page%2Fh-1`,
    )
  })

  it('is none for a citation without a copy, or without an element to read from', () => {
    expect(archivedPageHref(DATA, undefined)).toBeNull()
    expect(archivedPageHref(DATA, 'https://example.org/page')).toBeNull()
    expect(archivedPageHref('', '/archived-page/h-1')).toBeNull()
  })
})
