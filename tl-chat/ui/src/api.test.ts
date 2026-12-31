import { describe, expect, it } from 'vitest'

import type { CommandResponse } from 'tl-react-bridge'
import {
  ARG_ACCOUNT,
  archivedPageHref,
  ARG_REQUEST_ID,
  ARG_SECRET,
  ARG_SHARED_ACCOUNT,
  CMD_SIGN_IN,
  CMD_START_SIGN_IN,
  dataKey,
  DATA_SESSION,
  DATA_SUBAGENT,
  FIELD_REASON,
  FIELD_STATUS,
  FIELD_URL,
  readApprovalPreview,
  readRunState,
  signIn,
  startSignIn,
  STATUS_ERROR,
  STATUS_IGNORED,
  STATUS_OK,
  STATUS_REJECTED,
  turnsJsonToMessages,
} from './api'
import { groupTurns } from './turns'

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

  /** A message sent in place of an earlier one carries its mark after a reload; others carry none. */
  it('shows the files of a message, those that are gone marked', () => {
    const file = (fileId: string) => ({ fileId, name: `${fileId}.csv`, mediaType: 'text/csv', size: 12 })
    const recorded = [
      {
        id: 't1',
        timestamp: 1000,
        userParts: [
          { id: 'p1', type: 'text', timestamp: 1000, textData: { text: '' } },
          { id: 'p2', type: 'file', timestamp: 1000, fileData: file('a') },
          { id: 'p3', type: 'file', timestamp: 1000, fileData: file('b') },
        ],
      },
    ]
    expect(turnsJsonToMessages(JSON.stringify(recorded), [], 'Attachment', ['b'])).toEqual([
      { type: 'user', id: 't1-u', text: '', timestamp: 1000, files: [file('a'), { ...file('b'), missing: true }] },
    ])
  })

  it('restores the mark of an edited message', () => {
    const [turn] = JSON.parse(transcript([]))
    const messages = turnsJsonToMessages(JSON.stringify([{ ...turn, edited: true }, { ...turn, id: 't2', edited: false }]))
    expect(messages.filter((m) => m.type === 'user').map((m) => m.type === 'user' && m.edited)).toEqual([true, undefined])
  })

  /** An approval the stop of the run ended reads as stopped after a reload, not as still waiting. */
  it('restores an approval the stop ended', () => {
    const messages = turnsJsonToMessages(
      transcript([
        {
          id: 'ap1',
          type: 'approval',
          timestamp: 1100,
          approvalData: {
            toolCallId: 'tc1',
            toolName: 'writeInvoice',
            argsJson: '{}',
            displayReason: '',
            decision: 'CANCELLED',
          },
        },
      ]),
    )

    const card = messages.find((m) => m.type === 'approval_request')
    expect(card && card.type === 'approval_request' ? card.outcome : 'missing').toBe('CANCELLED')
  })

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

  /** The tokens of a recorded run are on the line of the turn it ended with, with or without a cost. */
  it('restores the tokens of a run', () => {
    const json = transcript([{ id: 'a1', type: 'text', timestamp: 1100, textData: { text: 'Erledigt.' } }])
    const usage = { inputTokens: 109, outputTokens: 9, thinkingTokens: 3, cacheReadTokens: 200, cacheWriteTokens: 65 }
    const restored = turnsJsonToMessages(json, [{ turnId: 't1', startedAt: 1000, endedAt: 2000, usage }])
    const meta = restored.find((m) => m.type === 'run_meta')
    expect(meta && meta.type === 'run_meta' ? [meta.usage, meta.currency] : []).toEqual([usage, undefined])

    const none = turnsJsonToMessages(json, [{ turnId: 't1', startedAt: 1000, endedAt: 2000, usage: {} }])
    const empty = none.find((m) => m.type === 'run_meta')
    expect(empty && empty.type === 'run_meta' ? 'usage' in empty : 'missing').toBe(false)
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

  /** The position of a turn on screen is its index in the log, whatever there is to show of it. */
  it('gives every recorded turn its place', () => {
    const user = (text: string) => [{ id: 'u', type: 'text', timestamp: 1000, textData: { text } }]
    const part = (type: string, data: object) => ({ id: type, type, timestamp: 1100, ...data })
    const news = part('system', { systemData: { eventType: 'SUBAGENT_RESULT', details: 'sa-1: done' } })
    const answer = part('text', { textData: { text: 'Antwort' } })
    const error = part('error', { errorData: { kind: 'OVERLOADED', errorMessage: 'busy' } })
    const kinds: [string, object[], object[]][] = [
      ['text', user('Frage'), [answer]],
      ['attachments only', user(''), [answer]],
      ['attachments only, with news of a subagent', user(''), [news, answer]],
      ['woken', [], [news, answer]],
      ['woken, nothing recorded yet', [], []],
      ['woken, failed', [], [error]],
      ['nothing visible', user('Abgebrochen'), []],
      ['attachments only, cancelled', user(''), []],
      ['failed', user('Fehler'), [error]],
      ['last', user('Letzte'), [answer]],
    ]
    const json = JSON.stringify(kinds.map(([id, userParts, assistantParts], index) => (
      { id, turnNumber: index + 1, timestamp: 1000, userParts, assistantParts })))

    const turns = groupTurns(turnsJsonToMessages(json, undefined, 'Anhang'))

    // The id of a turn on screen is that of its opening message, which carries the recorded turn's.
    expect(turns.map((turn) => [turn.index, turn.id.replace(/^run-|-[uw]$/g, '')])).toEqual(
      kinds.map(([id], index) => [index, id]),
    )
    expect(turns.map((turn) => turn.user?.text)).toEqual(
      ['Frage', 'Anhang', 'Anhang', undefined, undefined, undefined, 'Abgebrochen', 'Anhang', 'Fehler', 'Letzte'],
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

  /** A recovered sign-in card shows what the live one did: the service, the agent and the hint. */
  it('keeps what a waiting sign-in shows', () => {
    const state = readRunState({
      interactions: [
        {
          requestId: 'r2',
          type: 'sign_in',
          signIn: { service: 'gitea', label: 'Gitea', method: 'token', hint: 'Settings', agent: 'Recherche', multipleAccounts: false, sharedAccounts: false, account: '' },
        },
      ],
    })

    expect(state.interactions[0].signIn).toEqual({
      service: 'gitea',
      label: 'Gitea',
      method: 'token',
      hint: 'Settings',
      agent: 'Recherche',
      multipleAccounts: false,
      sharedAccounts: false,
      account: '',
    })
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

/**
 * Signing in at a service with a token. The server names the service from the waiting request, so
 * the command carries the request and the token and nothing else.
 */
describe('signing in at a service', () => {
  function server(status: string | undefined, calls: { name: string; args?: Record<string, unknown> }[] = []) {
    return async (name: string, args?: Record<string, unknown>): Promise<CommandResponse | undefined> => {
      calls.push({ name, args })
      return status === undefined ? undefined : { success: true, [FIELD_STATUS]: status }
    }
  }

  it('sends only the request and the token', async () => {
    const calls: { name: string; args?: Record<string, unknown> }[] = []

    await signIn(server(STATUS_OK, calls), 'interaction-7', 'tok-1')

    expect(calls).toEqual([{ name: CMD_SIGN_IN, args: { [ARG_REQUEST_ID]: 'interaction-7', [ARG_SECRET]: 'tok-1' } }])
  })

  it('names the account for a service that takes several', async () => {
    const calls: { name: string; args?: Record<string, unknown> }[] = []

    await signIn(server(STATUS_OK, calls), 'interaction-7', 'tok-1', { user: 'anna@example.com', shared: 'team@example.com' })

    expect(calls[0].args).toEqual({ [ARG_REQUEST_ID]: 'interaction-7', [ARG_SECRET]: 'tok-1', [ARG_ACCOUNT]: 'anna@example.com', [ARG_SHARED_ACCOUNT]: 'team@example.com' })
  })

  it('tells a refused token from a service that could not be asked and from a request nobody waits for', async () => {
    await expect(signIn(server(STATUS_OK), 'r', 't')).resolves.toBe('signed_in')
    await expect(signIn(server(STATUS_REJECTED), 'r', 't')).resolves.toBe('rejected')
    await expect(signIn(server(STATUS_ERROR), 'r', 't')).resolves.toBe('failed')
    await expect(signIn(server(STATUS_IGNORED), 'r', 't')).resolves.toBe('gone')
  })

  it('fails when the command did not reach the server', async () => {
    await expect(signIn(server(undefined), 'r', 't')).rejects.toThrow()
  })
})

/**
 * Starting a sign-in at the page of a service (OAuth). The server names the service from the waiting
 * request and answers the address of the page.
 */
describe('starting a sign-in at the page of a service', () => {
  function server(reply: Record<string, unknown> | undefined, calls: { name: string; args?: Record<string, unknown> }[] = []) {
    return async (name: string, args?: Record<string, unknown>): Promise<CommandResponse | undefined> => {
      calls.push({ name, args })
      return reply === undefined ? undefined : { success: true, ...reply }
    }
  }

  it('sends only the request', async () => {
    const calls: { name: string; args?: Record<string, unknown> }[] = []

    await startSignIn(server({ [FIELD_STATUS]: STATUS_OK, [FIELD_URL]: 'https://git.example.org/authorize' }, calls), 'interaction-8')

    expect(calls).toEqual([{ name: CMD_START_SIGN_IN, args: { [ARG_REQUEST_ID]: 'interaction-8' } }])
  })

  it('answers the page, the reason of a failure, or that nobody waits', async () => {
    await expect(
      startSignIn(server({ [FIELD_STATUS]: STATUS_OK, [FIELD_URL]: 'https://git.example.org/authorize?state=s' }), 'r'),
    ).resolves.toEqual({ kind: 'started', url: 'https://git.example.org/authorize?state=s' })
    await expect(
      startSignIn(server({ [FIELD_STATUS]: STATUS_ERROR, [FIELD_REASON]: 'Der Dienst ist nicht erreichbar.' }), 'r'),
    ).resolves.toEqual({ kind: 'failed', reason: 'Der Dienst ist nicht erreichbar.' })
    await expect(startSignIn(server({ [FIELD_STATUS]: STATUS_IGNORED }), 'r')).resolves.toEqual({ kind: 'gone' })
  })

  it('fails when the command did not reach the server or named no page', async () => {
    await expect(startSignIn(server(undefined), 'r')).rejects.toThrow()
    await expect(startSignIn(server({ [FIELD_STATUS]: STATUS_OK }), 'r')).rejects.toThrow()
    await expect(startSignIn(server({ [FIELD_STATUS]: 'forbidden' }), 'r')).rejects.toThrow()
  })
})

describe('the preview of a call', () => {
  it('knows whether what the call sends stays in the application', () => {
    expect(readApprovalPreview({ title: 'x', staysInside: true })?.staysInside).toBe(true)
    // The server leaves out a false value; a card without a statement warns.
    expect(readApprovalPreview({ title: 'x' })?.staysInside).toBeUndefined()
  })
})
