// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { React } from 'tl-react-bridge'
import { renderToStaticMarkup } from 'react-dom/server'
import { createRoot } from 'react-dom/client'
import { approvalOutcomeText, PromptStack } from './prompts'
import { bundle, type Language } from './i18n'
import type { InteractionAnswer } from './api'
import type { ApprovalRequest, InteractionRequest } from './types'
import { eventually } from '../test/eventually'

/** An approval request as the store builds one, with whatever the test is about overwritten. */
function approval(over: Partial<ApprovalRequest> = {}): ApprovalRequest {
  return {
    type: 'approval_request',
    id: 'a1',
    approvalRequestId: 'a1',
    toolCallId: 't1',
    toolName: 'notes.recordStatement',
    argsJson: '{"text":"FACT-004 Das Service-Center hat 19 VZÄ.","code":"FACT-004"}',
    displayReason: 'Modifies shared application data.',
    toolMode: 'DATA_WRITE',
    outcome: 'pending',
    timestamp: 0,
    ...over,
  }
}

/** The card as the browser renders it. */
function card(item: ApprovalRequest, language: Language = 'de'): string {
  return renderToStaticMarkup(
    React.createElement(PromptStack, {
      approvals: [item],
      questions: [],
      onRespond: async () => undefined,
      labels: bundle(language),
      dispatch: () => undefined,
    }),
  )
}

/**
 * What the card has to say before anybody can answer it on the merits (Gitea #511).
 *
 * The captured card that the issue was filed about named the tool and a generic sentence about
 * shared data; the statement it was standing in front of carried a wrong number, and no reader
 * could have seen that.
 */
describe('the approval card', () => {
  it('shows what the tool will be given', () => {
    const html = card(approval())
    expect(html).toContain('FACT-004 Das Service-Center hat 19 VZ')
    expect(html).toContain('tool-args')
  })

  it('shows the arguments as text, never as markup', () => {
    const html = card(approval({ argsJson: '{"text":"<img src=x onerror=alert(1)> **bold**"}' }))
    expect(html).toContain('&lt;img src=x onerror=alert(1)&gt; **bold**')
    expect(html).not.toContain('<img src=x')
    expect(html).not.toContain('<strong>bold</strong>')
  })

  /*
   * The body of a section the agent is about to write is the payload a reader most needs to judge,
   * and `JSON.stringify` would hand it over as one run-on line of `\n` escapes.
   */
  it('keeps the lines of a value that has them', () => {
    const html = card(approval({ argsJson: JSON.stringify({ section: 'Konzept', body: 'Erste Zeile\nZweite Zeile' }) }))
    expect(html).toContain('section: Konzept')
    expect(html).toContain('body:\nErste Zeile\nZweite Zeile')
    expect(html).not.toContain('\\n')
  })

  it('keeps a payload it cannot parse rather than dropping it', () => {
    const html = card(approval({ argsJson: 'not json at all' }))
    expect(html).toContain('not json at all')
  })

  /*
   * The arguments name objects by their ids, which say nothing to the person asked; the summary
   * names them by their labels, and the arguments stay one click away.
   */
  it('says what the call changes and keeps the arguments behind it', () => {
    const html = card(approval({ argsJson: '{"id":"GenericObject:4711"}', summary: 'Löscht den Beleg "RE-42".' }))
    const details = html.indexOf('<details class="prompt-card-details">')
    expect(html.indexOf('Löscht den Beleg &quot;RE-42&quot;.')).toBeGreaterThan(-1)
    expect(html.indexOf('Löscht den Beleg &quot;RE-42&quot;.')).toBeLessThan(details)
    expect(html.indexOf('GenericObject:4711')).toBeGreaterThan(details)
    expect(html.indexOf('Ändert gemeinsame Anwendungsdaten.')).toBeGreaterThan(details)
    expect(html).not.toContain('<details class="prompt-card-details" open')
  })

  it('shows the arguments themselves for a tool that describes its calls only by its name', () => {
    expect(card(approval())).not.toContain('prompt-card-details')
  })

  it('has no arguments block when the call carries none', () => {
    expect(card(approval({ argsJson: '{}' }))).not.toContain('tool-args')
    expect(card(approval({ argsJson: '' }))).not.toContain('tool-args')
  })

  /* The card sits over the composer: a payload of any length must not grow it into the page. */
  it('clamps a long payload and offers the rest', () => {
    const long = JSON.stringify({ lines: Array.from({ length: 40 }, (_, i) => `Zeile ${i}`) })
    const html = card(approval({ argsJson: long }))
    expect(html).toContain('tool-args-more')
    expect(html).toContain('…')
    expect(html).not.toContain('Zeile 39')
  })

  /*
   * One line of 800 characters passes the line budget and wraps into twenty rows at the card's width
   * (#551): the block is bounded in rendered rows by its class, and opening it must not lift that.
   */
  it('keeps the block bounded while the expander shows the rest', async () => {
    const tail = 'ENDE-DES-TEXTES'
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals: [approval({ argsJson: JSON.stringify({ newText: 'weiterer Text. '.repeat(55) + tail }) })],
        questions: [],
        onRespond: async () => undefined,
        labels: bundle('de'),
        dispatch: () => undefined,
      }),
    )
    const pre = () => container.querySelector('.tool-args pre')!
    const more = () => container.querySelector<HTMLButtonElement>('.tool-args button')!
    try {
      await eventually(() => expect(more()).not.toBeNull())
      expect(pre().className).toBe('tool-args-text')
      expect(pre().textContent).not.toContain(tail)
      expect(more().getAttribute('aria-expanded')).toBe('false')

      more().click()
      await eventually(() => expect(more().getAttribute('aria-expanded')).toBe('true'))
      expect(pre().className).toBe('tool-args-text')
      expect(pre().textContent).toContain(tail)
      expect(more().textContent).toBe('Weniger anzeigen')

      more().click()
      await eventually(() => expect(more().getAttribute('aria-expanded')).toBe('false'))
      expect(pre().textContent).not.toContain(tail)
    } finally {
      root.unmount()
      container.remove()
    }
  })

  it('offers no expander for a payload that fits', () => {
    expect(card(approval())).not.toContain('tool-args-more')
  })

  it('says which tool approving for the chat will cover', () => {
    const html = card(approval())
    expect(html).toContain('jeden weiteren Aufruf')
    expect(html).toContain('<code class="tool-id">notes.recordStatement</code>')
  })

  /*
   * #550: the tool is named by its technical id, set as code - never by an English phrase made up
   * from it ("Edit text"), which the German card showed as if it were German.
   */
  it('names the tool by its id, as code, in the title and in the scope sentence', () => {
    for (const language of ['de', 'en'] as const) {
      const root = document.createElement('div')
      root.innerHTML = card(approval({ toolName: 'editText' }), language)
      const title = root.querySelector('.prompt-card-title')!
      expect(title.getAttribute('title')).toBe('editText')
      expect(title.querySelector('code.tool-id')?.textContent).toBe('editText')
      expect(title.textContent).toBe('editText')
      const note = root.querySelector('.prompt-card-note')!
      expect(note.querySelector('code.tool-id')?.textContent).toBe('editText')
      expect(root.textContent).not.toContain('Edit text')
    }
  })

  it('says the scope in the exact wording', () => {
    const note = (language: Language) => {
      const root = document.createElement('div')
      root.innerHTML = card(approval({ toolName: 'editText' }), language)
      return root.querySelector('.prompt-card-note')!.textContent
    }
    expect(note('de')).toBe(
      'Gilt in diesem Chat für jeden weiteren Aufruf des Tools editText - für kein anderes Tool dieser Runde.',
    )
    expect(note('en')).toBe(
      'Covers every further call of the tool editText in this chat - no other tool of this turn.',
    )
  })

  /* An accented button is the one a reader answers without looking at what is above it. */
  /* A restored request carries whatever the server listed as its header, which may be nothing. */
  it('says nothing about scope for a request that names no tool', () => {
    const html = card(approval({ toolName: '' }))
    expect(html).not.toContain('prompt-card-note')
    expect(html).not.toContain('tool-id')
  })

  it('accents neither answer', () => {
    expect(card(approval())).not.toContain('data-appearance="primary"')
  })

  it('says why it is asking, in the language of the reader', () => {
    expect(card(approval())).toContain('Ändert gemeinsame Anwendungsdaten.')
    expect(card(approval(), 'en')).toContain('Changes shared application data.')
  })
})

/**
 * A card whose answer cannot reach a waiting agent says so instead of taking it: its time has run
 * out, or the answer did not reach the server.
 */
describe('answering a card', () => {
  /** Mounts the stack with one approval; returns what it dispatched, and takes it down after `steps`. */
  async function mounted(
    item: ApprovalRequest,
    onRespond: (answer: InteractionAnswer) => Promise<void>,
    steps: (container: HTMLElement) => Promise<void>,
  ): Promise<unknown[]> {
    const dispatched: unknown[] = []
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals: [item],
        questions: [],
        onRespond,
        labels: bundle('de'),
        dispatch: (action: unknown) => dispatched.push(action),
      }),
    )
    try {
      await eventually(() => expect(container.querySelector('[data-appearance="secondary"]')).not.toBeNull())
      await steps(container)
      return dispatched
    } finally {
      root.unmount()
      container.remove()
    }
  }

  it('takes no answer once its time has run out', async () => {
    const expired = approval({ remainingMs: 1_000, receivedAt: Date.now() - 5_000 })
    await mounted(expired, async () => undefined, async (container) => {
      const buttons = [...container.querySelectorAll<HTMLButtonElement>('.prompt-card-footer button')]
      expect(buttons).toHaveLength(3)
      expect(buttons.every((button) => button.disabled)).toBe(true)
      expect(container.querySelector('.prompt-countdown.is-over')).not.toBeNull()
    })
  })

  it('says that an answer did not reach the server, and stays open', async () => {
    const refused = async () => {
      throw new Error('respond failed')
    }
    const dispatched = await mounted(approval(), refused, async (container) => {
      container.querySelector<HTMLButtonElement>('[data-appearance="secondary"]')!.click()
      await eventually(() => expect(container.querySelector('.prompt-card-error')).not.toBeNull())
      expect(container.querySelector('[data-appearance="secondary"]')!.hasAttribute('disabled')).toBe(false)
    })
    expect(dispatched).toEqual([])
  })
})

describe('a recorded approval', () => {
  /**
   * An approval no run waits for any more - the server restarted (#598), or the run ended without
   * the answer - says so, in the reader's language, and does not fall back to "waiting".
   */
  it('names an approval no run waits for any more', () => {
    for (const language of ['de', 'en'] as const) {
      const labels = bundle(language)
      expect(approvalOutcomeText('INTERRUPTED', labels)).toBe(labels.approvalOutcomeInterrupted)
      expect(approvalOutcomeText('INTERRUPTED', labels)).not.toBe(labels.waiting)
    }
  })
})

/** A choice question as the store builds one. */
function question(over: Partial<InteractionRequest> = {}): InteractionRequest {
  return {
    type: 'interaction_request',
    id: 'q1',
    requestId: 'interaction-1',
    question: 'How often should the report run?',
    header: 'Schedule',
    answered: false,
    timestamp: 0,
    interactionType: 'choice',
    options: [{ label: 'Monthly' }, { label: 'Quarterly' }],
    ...over,
  }
}

/**
 * A choice question also takes an answer in the user's own words (#679).
 *
 * Options that do not fit used to leave only "skip". The typed text is sent beside the picked labels,
 * never joined into them, so that the agent is told which part the user wrote.
 */
describe('the question card', () => {
  /** Renders the card, answers it the way the test says, and returns the answer it gave. */
  async function answer(item: InteractionRequest, steps: (container: HTMLElement) => Promise<void>) {
    const sent: InteractionAnswer[] = []
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals: [],
        questions: [item],
        onRespond: async (given: InteractionAnswer) => {
          sent.push(given)
        },
        labels: bundle('de'),
        dispatch: () => undefined,
      }),
    )
    try {
      await eventually(() => expect(container.querySelector('button')).not.toBeNull())
      await steps(container)
      await eventually(() => expect(sent).toHaveLength(1))
      return sent[0]
    } finally {
      root.unmount()
      container.remove()
    }
  }

  function button(container: HTMLElement, text: string): HTMLButtonElement {
    const found = [...container.querySelectorAll('button')].find((b) => b.textContent?.includes(text))
    if (!found) throw new Error(`No button "${text}".`)
    return found
  }

  /** The radio button or checkbox of the answer whose label says `text`. */
  function choice(container: HTMLElement, text: string): HTMLInputElement {
    const found = [...container.querySelectorAll<HTMLInputElement>('input[type="radio"], input[type="checkbox"]')].find(
      (input) => input.closest('label')?.textContent?.includes(text),
    )
    if (!found) throw new Error(`No choice "${text}".`)
    return found
  }

  async function type(container: HTMLElement, text: string) {
    const input = container.querySelector<HTMLInputElement>('.prompt-input')
    if (!input) throw new Error('No text field.')
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(input, text)
    input.dispatchEvent(new Event('input', { bubbles: true }))
    await eventually(() => expect(button(container, 'Weiter').disabled).toBe(false))
  }

  /** Opens the field for an answer in the user's own words. */
  async function ownAnswer(container: HTMLElement) {
    choice(container, 'Eigene Antwort…').click()
    await eventually(() => expect(container.querySelector('.prompt-input')).not.toBeNull())
  }

  it('offers an own answer and sends it apart from the options', async () => {
    const body = await answer(question(), async (container) => {
      expect(container.querySelector('.prompt-input')).toBeNull()
      await ownAnswer(container)
      expect(button(container, 'Weiter').disabled).toBe(true)
      await type(container, 'Alle zwei Wochen')
      button(container, 'Weiter').click()
    })

    expect(body).toEqual({ requestId: 'interaction-1', response: '', ownWords: 'Alle zwei Wochen' })
  })

  it('sends the own answer on Enter, but not on the Enter that ends an input method composition', async () => {
    const enter = (input: Element, composing: boolean) =>
      input.dispatchEvent(
        new KeyboardEvent('keydown', {
          key: 'Enter',
          keyCode: composing ? 229 : 13,
          isComposing: composing,
          bubbles: true,
          cancelable: true,
        }),
      )
    const body = await answer(question(), async (container) => {
      await ownAnswer(container)
      // The first word, composed with an input method (#30487): its Enter ends the composition only.
      await type(container, '毎週')
      enter(container.querySelector('.prompt-input')!, true)
      await type(container, '毎週の月曜日')
      enter(container.querySelector('.prompt-input')!, false)
    })

    expect(body).toEqual({ requestId: 'interaction-1', response: '', ownWords: '毎週の月曜日' })
  })

  it('sends the own answer beside the options picked in a multi select', async () => {
    const body = await answer(question({ multiSelect: true }), async (container) => {
      choice(container, 'Monthly').click()
      await ownAnswer(container)
      await type(container, 'und im Dezember')
      button(container, 'Weiter').click()
    })

    expect(body).toEqual({ requestId: 'interaction-1', response: 'Monthly', ownWords: 'und im Dezember' })
  })

  it('drops the own answer when an option is picked in a single select', async () => {
    const body = await answer(question(), async (container) => {
      await ownAnswer(container)
      await type(container, 'verworfen')
      choice(container, 'Quarterly').click()
      await eventually(() => expect(container.querySelector('.prompt-input')).toBeNull())
      button(container, 'Weiter').click()
    })

    expect(body).toEqual({ requestId: 'interaction-1', response: 'Quarterly' })
  })
})

/**
 * A card raised by a background subagent says so (#695): the subagent works on after its lead's turn
 * ended, and a user who believes the main agent asks answers a different question.
 */
describe('a card a subagent raised', () => {
  function html(approvals: ApprovalRequest[], questions: InteractionRequest[]): string {
    return renderToStaticMarkup(
      React.createElement(PromptStack, {
        approvals,
        questions,
        onRespond: async () => undefined,
        labels: bundle('en'),
        dispatch: () => undefined,
      }),
    )
  }

  it('names the subagent on a question', () => {
    const out = html([], [question({ askedBy: { subagentId: 'sa-2', agent: 'researcher' } })])
    expect(out).toContain('Asked by subagent sa-2 (researcher), not by the main agent')
  })

  it('names the subagent on an approval', () => {
    const out = html([approval({ askedBy: { subagentId: 'sa-3', agent: '' } })], [])
    expect(out).toContain('Asked by subagent sa-3, not by the main agent')
  })

  it('says nothing about an asker when the main agent asks', () => {
    expect(html([approval()], [question()])).not.toContain('prompt-card-asker')
  })
})
