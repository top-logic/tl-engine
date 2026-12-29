// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { Thread } from './thread'
import { chatReducer, type ChatAction } from './reducer'
import { bundle, type Language } from './i18n'
import type { ApprovalOutcome, ChatMessage } from './types'
import { buttonName } from '../test/buttons'

/**
 * What the recorded trace says about an approval, once a reader opens it (Gitea #512).
 *
 * The history printed the server's English `displayReason` and the wire word for the outcome, so a
 * German chat recorded "Modifies shared application data." and "approved for session" under a card
 * that had been German throughout. Both now come from the same two functions the live card uses.
 *
 * A live DOM, because the trace panel renders its entries only when it is open and
 * `react-dom/server` cannot open it.
 */

let mounted: { root: Root; container: HTMLElement } | null = null

afterEach(() => {
  mounted?.root.unmount()
  mounted?.container.remove()
  mounted = null
})

/**
 * Runs `work` and commits what it caused, effects included. Waiting a fixed time for the commit
 * instead failed on a loaded machine, where React's scheduled render had not run yet.
 */
function commit(work: () => void): void {
  flushSync(work)
}

/**
 * The transcript in the document, with every collapsed trace panel opened - and, unless `entries`
 * is `false`, every entry in it.
 */
async function openTrace(actions: ChatAction[], language: Language, entries = true): Promise<string> {
  let messages: ChatMessage[] = []
  for (const action of actions) messages = chatReducer(messages, action)

  const container = document.createElement('div')
  document.body.append(container)
  const root = createRoot(container)
  mounted = { root, container }
  commit(() => root.render(
    React.createElement(Thread, {
      messages,
      traceMode: 'detailed',
      welcomeName: 'Nutzer',
      busy: false,
      regenerating: false,
      feedback: [],
      labels: bundle(language),
      language,
      effort: '',
      onEditSend: async () => true,
      onRegenerate: () => undefined,
      onRate: () => undefined,
      title: 'Titel',
    } as never),
  ))
  /* The panel renders its entries only once it is open, so the entry toggles are pressed afterwards. */
  const labels = bundle(language)
  for (const toggle of container.querySelectorAll('button[aria-expanded="false"]')) {
    if (buttonName(toggle) === labels.expand(labels.trace)) commit(() => (toggle as HTMLElement).click())
  }
  if (entries) {
    for (const toggle of container.querySelectorAll('.trace-panel button[aria-expanded="false"]')) {
      commit(() => (toggle as HTMLElement).click())
    }
  }
  return container.innerHTML
}

const APPROVED: ChatAction[] = [
  { type: 'ADD_USER', id: 'u1', text: 'Schreib das auf' },
  { type: 'START_RUN', runId: 'r1' },
  {
    type: 'ADD_APPROVAL',
    approvalRequestId: 'p1',
    toolCallId: 't1',
    toolName: 'notes.recordStatement',
    argsJson: '{"text":"FACT-004"}',
    displayReason: 'Modifies shared application data.',
    toolMode: 'DATA_WRITE',
  },
  { type: 'RESOLVE_APPROVAL', approvalRequestId: 'p1', outcome: 'APPROVED_FOR_SESSION' },
  { type: 'END_RUN', runId: 'r1' },
]

describe('the recorded approval', () => {
  it('reads in German in a German chat', async () => {
    const html = await openTrace(APPROVED, 'de')
    expect(html).toContain('Ändert gemeinsame Anwendungsdaten.')
    expect(html).toContain('für diesen Chat freigegeben')
    expect(html).not.toContain('Modifies shared application data.')
    expect(html).not.toContain('approved for session')
  })

  it('reads in English in an English chat', async () => {
    const html = await openTrace(APPROVED, 'en')
    expect(html).toContain('Changes shared application data.')
    expect(html).toContain('approved for this chat')
  })

  it('says a denied one was denied', async () => {
    const denied: ChatAction[] = [
      ...APPROVED.slice(0, -2),
      { type: 'RESOLVE_APPROVAL', approvalRequestId: 'p1', outcome: 'REJECTED' },
      { type: 'END_RUN', runId: 'r1' },
    ]
    expect(await openTrace(denied, 'de')).toContain('abgelehnt')
  })
})

/** The summary is the commit message of the call, which words the change as done. */
describe('the change of a recorded approval', () => {
  const asked = APPROVED.slice(0, -2).map((action) =>
    action.type === 'ADD_APPROVAL' ? { ...action, summary: 'Rechnung angelegt' } : action,
  )
  const ended = (outcome: ApprovalOutcome): ChatAction[] => [
    ...asked,
    { type: 'RESOLVE_APPROVAL', approvalRequestId: 'p1', outcome },
    { type: 'END_RUN', runId: 'r1' },
  ]

  it('reads as planned while the approval waits', async () => {
    expect(await openTrace(asked, 'de', false)).toContain('Geplant: Rechnung angelegt')
  })

  it.each(['REJECTED', 'TIMED_OUT', 'CANCELLED', 'INTERRUPTED'] as const)('reads as not done after %s', async (outcome) => {
    const html = await openTrace(ended(outcome), 'de', false)
    expect(html).toContain('Nicht ausgeführt: Rechnung angelegt')
    expect(html).not.toContain('Geplant')
  })

  it('stands alone once the call was approved', async () => {
    const html = await openTrace(ended('APPROVED'), 'de', false)
    expect(html).toContain('Rechnung angelegt')
    expect(html).not.toContain('Geplant')
    expect(html).not.toContain('Nicht ausgeführt')
  })
})

/** A recorded turn whose one tool call was given `input`. */
function callWith(input: unknown): ChatAction[] {
  return [
    { type: 'ADD_USER', id: 'u1', text: 'Schreib das auf' },
    { type: 'START_RUN', runId: 'r1' },
    { type: 'ADD_TOOL', toolUseId: 't1', name: 'notes.recordStatement', input },
    { type: 'ADD_TOOL_RESULT', toolUseId: 't1', output: 'ok' },
    { type: 'UPDATE_TOOL', toolUseId: 't1', status: 'done', durationMs: 12 },
    { type: 'END_RUN', runId: 'r1' },
  ]
}

/**
 * What the trace says a tool was given, once a reader opens the entry.
 *
 * It printed `JSON.stringify` of the call's input, directly under the approval card that had shown
 * the same arguments as lines since #511 - so the payload the reader most needs to judge, the body
 * of a section the agent is about to write, arrived as one run-on line of `\n` escapes. Card and
 * trace entry now render the one component.
 */
describe('the recorded tool call', () => {
  it('shows a value that spans lines as lines', async () => {
    const html = await openTrace(callWith({ section: 'Konzept', body: 'Erste Zeile\nZweite Zeile' }), 'de')
    expect(html).toContain('section: Konzept')
    expect(html).toContain('body:\nErste Zeile\nZweite Zeile')
    expect(html).not.toContain('\\n')
  })

  it('reads the same arguments out of the JSON string the stream carried', async () => {
    const html = await openTrace(callWith('{"text":"Erste Zeile\\nZweite Zeile"}'), 'de')
    expect(html).toContain('text:\nErste Zeile\nZweite Zeile')
    expect(html).toContain('Argumente')
  })

  it('clamps a long payload and offers the rest', async () => {
    const html = await openTrace(callWith({ lines: Array.from({ length: 40 }, (_, i) => `Zeile ${i}`) }), 'de')
    expect(html).toContain('tool-args-more')
    expect(html).toContain('…')
    expect(html).not.toContain('Zeile 39')
  })

  /* The payload is model output: whatever it says is shown, and nothing in it is markup. */
  it('shows markup inside an argument as text', async () => {
    const html = await openTrace(callWith({ text: '<b>fett</b>' }), 'de')
    expect(html).toContain('&lt;b&gt;fett&lt;/b&gt;')
    expect(html).not.toContain('<b>fett</b>')
  })
})

/**
 * What a collapsed entry of a tool call says about it, like a thought or an output does (#30143):
 * the call's description when it has one, else its first argument, else nothing.
 */
describe('the collapsed tool call', () => {
  function preview(html: string): string[] {
    const container = document.createElement('div')
    container.innerHTML = html
    return [...container.querySelectorAll('.trace-preview')].map((node) => node.textContent ?? '')
  }

  it('is previewed by its description', async () => {
    const html = await openTrace(callWith({ command: 'mvn install', description: 'Build with tests' }), 'de', false)
    expect(preview(html)).toEqual(['Build with tests'])
  })

  it('is previewed by its first argument without one, also from the JSON the stream carried', async () => {
    expect(preview(await openTrace(callWith({ section: 'Konzept', body: 'x' }), 'de', false))).toEqual(['Konzept'])
    expect(preview(await openTrace(callWith('{"text":"Erste Zeile\\nZweite"}'), 'de', false))).toEqual([
      'Erste Zeile Zweite',
    ])
  })

  it('has no preview without arguments', async () => {
    expect(preview(await openTrace(callWith({}), 'de', false))).toEqual([])
  })

  it('hides the preview once the entry is open', async () => {
    expect(preview(await openTrace(callWith({ description: 'Build with tests' }), 'de'))).toEqual([])
  })
})

/** A question in the trace says how it ended: "answered" only for a question somebody answered. */
describe('the recorded question', () => {
  it('says whether it was answered, timed out or stopped', async () => {
    const html = await openTrace(
      [
        { type: 'ADD_USER', id: 'u1', text: 'Leg den Bericht an' },
        { type: 'START_RUN', runId: 'r1' },
        { type: 'ADD_INTERACTION', requestId: 'q1', question: 'Welche Region?' },
        { type: 'RESOLVE_INTERACTION', requestId: 'q1', end: 'RESOLVED' },
        { type: 'ADD_INTERACTION', requestId: 'q2', question: 'Welches Jahr?' },
        { type: 'RESOLVE_INTERACTION', requestId: 'q2', end: 'TIMED_OUT' },
        { type: 'ADD_INTERACTION', requestId: 'q3', question: 'Welcher Kunde?' },
        { type: 'RESOLVE_INTERACTION', requestId: 'q3', end: 'CANCELLED' },
        { type: 'END_RUN', runId: 'r1' },
      ],
      'de',
      false,
    )
    const container = document.createElement('div')
    container.innerHTML = html
    const de = bundle('de')

    expect([...container.querySelectorAll('.trace-meta')].map((node) => node.textContent)).toEqual([
      de.answered,
      de.timedOut,
      de.stopped,
    ])
  })
})