// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { renderToStaticMarkup } from 'react-dom/server'
import { createRoot } from 'react-dom/client'
import { approvalOutcomeText, PromptStack } from './prompts'
import { bundle, type Language } from './i18n'
import type { InteractionAnswer, SignInOutcome, SignInStart } from './api'
import type { ChatAction } from './reducer'
import type { ApprovalRequest, InteractionRequest, SignInAccount } from './types'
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
      onSignIn: async () => 'signed_in' as const,
      onStartSignIn: async () => ({ kind: 'gone' }) as const,
      onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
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
    expect(html).toContain('<h3 class="prompt-card-title">Geplant: Löscht')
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
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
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
  })

  /*
   * #550: the tool is named by its technical id, set as code - never by an English phrase made up
   * from it ("Edit text"), which the German card showed as if it were German. The id is for whoever
   * looks into the arguments: neither the heading nor the scope sentence shows it.
   */
  it('names the tool by its id, as code, beside the arguments only', () => {
    for (const language of ['de', 'en'] as const) {
      for (const over of [
        {},
        { confirmEveryCall: true },
        { summary: 'x' },
        { confirmEveryCall: true, preview: { title: '', fields: [], files: [] } },
      ]) {
        const root = document.createElement('div')
        root.innerHTML = card(approval({ toolName: 'editText', ...over }), language)
        const names = [...root.querySelectorAll('code.tool-id')]
        expect(names.map((name) => name.textContent)).toEqual(['editText'])
        expect(names[0].parentElement!.textContent).toBe('Tool: editText')
        expect(names[0].closest('.prompt-card-title, .prompt-card-note')).toBeNull()
        expect(root.innerHTML.split('editText')).toHaveLength(2)
        expect(root.textContent).not.toContain('Edit text')
      }
    }
  })

  /** Without a title and without a summary, the heading says what kind of effect the call has. */
  it('is headed by the kind of its effect where the call does not say what it does', () => {
    for (const language of ['de', 'en'] as const) {
      const root = document.createElement('div')
      root.innerHTML = card(approval({ toolMode: 'EXTERNAL' }), language)
      const reason = bundle(language).approvalExternal
      expect(root.querySelector('.prompt-card-title')!.textContent).toBe(reason)
      expect(root.textContent!.split(reason)).toHaveLength(2)
    }
  })

  it('is headed by the planned change, and says it once', () => {
    for (const over of [{}, { confirmEveryCall: true }]) {
      const root = document.createElement('div')
      root.innerHTML = card(approval({ summary: 'Rechnung 7 angelegt', ...over }))
      expect(root.querySelector('.prompt-card-title')!.textContent).toBe('Geplant: Rechnung 7 angelegt')
      expect(root.textContent!.split('Rechnung 7 angelegt')).toHaveLength(2)
    }
  })

  it('says the scope in the exact wording', () => {
    const note = (language: Language) => {
      const root = document.createElement('div')
      root.innerHTML = card(approval({ toolName: 'editText' }), language)
      return root.querySelector('.prompt-card-note')!.textContent
    }
    expect(note('de')).toBe(
      'Gilt in diesem Chat für jeden weiteren Aufruf dieses Tools - für kein anderes Tool dieser Runde.',
    )
    expect(note('en')).toBe(
      'Covers every further call of this tool in this chat - no other tool of this turn.',
    )
  })

  /* An accented button is the one a reader answers without looking at what is above it. */
  /* A restored request carries whatever the server listed as its header, which may be nothing. */
  it('says nothing about scope for a request that names no tool', () => {
    const html = card(approval({ toolName: '' }))
    expect(html).not.toContain('prompt-card-note')
    expect(html).not.toContain('tool-id')
  })

  /* The person decides about each call of such a tool: no answer reaches past the one call. */
  it('offers no approval for the chat when the tool asks at every call', () => {
    for (const language of ['de', 'en'] as const) {
      const labels = bundle(language)
      const buttons = (html: string) => {
        const root = document.createElement('div')
        root.innerHTML = html
        // Without the button that folds the card, which has no text.
        return [...root.querySelectorAll('button')].map((button) => button.textContent).filter(Boolean)
      }
      const everyCall = card(approval({ confirmEveryCall: true }), language)
      expect(buttons(everyCall)).toEqual([labels.deny, labels.allowOnce])
      expect(everyCall).not.toContain('prompt-card-note')

      expect(buttons(card(approval(), language))).toEqual([labels.deny, labels.allowThisChat, labels.allowOnce])
    }
  })

  /* The person answers for each call of such a tool, so its payload is in sight: complete, and beside
     the summary rather than behind it. */
  it('shows all arguments of a tool that asks at every call, also beside a summary', () => {
    const text = 'weiterer Text. '.repeat(80) + 'ENDE'
    const html = card(approval({ confirmEveryCall: true, summary: 'Sendet den Bericht', argsJson: JSON.stringify({ text }) }))
    expect(html).toContain('Geplant: Sendet den Bericht')
    expect(html).toContain('ENDE')
    expect(html).not.toContain('<details')
    expect(html).not.toContain('tool-args-more')
  })

  it('shows what the call sends as plain text, with its files', () => {
    const body = '<!-- hidden --> [here](https://elsewhere.test)\nline 2\u202Eevil\u200B'
    const root = document.createElement('div')
    root.innerHTML = card(
      approval({
        confirmEveryCall: true,
        argsJson: '{"title":"Broken table"}',
        preview: {
          title: 'Issue anlegen',
          fields: [
            { label: 'Titel', text: 'Broken table' },
            { label: 'Text', text: body },
          ],
          files: [
            { file: { fileId: 'AgentFile:1', name: 'shot.png', mediaType: 'image/png', size: 2048 }, note: '' },
            { file: { name: 'log\u202E.html', mediaType: 'text/html', size: 10 }, note: 'Enthält das Gespräch.' },
          ],
        },
      }),
    )
    const texts = [...root.querySelectorAll('.tool-args')].map((block) => block.textContent)
    expect(texts[0]).toBe('TitelBroken table')
    expect(texts[1]).toBe('Text<!-- hidden --> [here](https://elsewhere.test)\nline 2U+202EevilU+200B')
    expect(root.querySelector('a')).toBeNull()

    const files = [...root.querySelectorAll('.prompt-card-files > li')]
    expect(files.map((file) => file.querySelectorAll('img').length)).toEqual([1, 0])
    expect(files[0].textContent).toContain('shot.png')
    expect(files[1].textContent).toContain('logU+202E.html')
    expect(files[1].textContent).toContain('Enthält das Gespräch.')
    expect(root.querySelector('details .tool-args')?.textContent).toContain('title: Broken table')
  })

  /** The name of a tool is for the model: a call that says what it does is headed by that. */
  it('is headed by what the call does where the call says it', () => {
    const titled = document.createElement('div')
    titled.innerHTML = card(
      approval({ toolName: 'createIssue', confirmEveryCall: true, preview: { title: 'Issue anlegen', fields: [], files: [] } }),
    )
    const heading = titled.querySelector('.prompt-card-title')!
    expect(heading.textContent).toBe('Issue anlegen')
    expect(heading.querySelector('.tool-id')).toBeNull()
  })

  /** The line that says what is planned holds a text of the model, too: a character must not turn the sentence. */
  it('names the invisible characters of the summary and of the labels', () => {
    for (const over of [{}, { confirmEveryCall: true }]) {
      const root = document.createElement('div')
      root.innerHTML = card(
        approval({
          ...over,
          summary: 'Issue "a\u202Eb"',
          askedBy: { subagentId: 's1', agent: 'Hel\u200Bfer' },
          preview: {
            title: '',
            fields: [{ label: 'T\u200Bitel', text: 'x' }],
            files: [{ file: { name: 'a.png', mediaType: 'text/plain', size: 1 }, note: 'No\u202Ete' }],
          },
        }),
      )
      expect(root.textContent).toContain('Geplant: Issue "aU+202Eb"')
      expect(root.textContent).toContain('TU+200Bitel')
      expect(root.textContent).toContain('NoU+202Ete')
      expect(root.textContent).toContain('HelU+200Bfer')
      expect(root.innerHTML).not.toMatch(/[\u202E\u200B]/)
    }
  })

  it('accents neither answer', () => {
    expect(card(approval())).not.toContain('data-appearance="primary"')
  })

  it('says why it is asking, in the language of the reader', () => {
    expect(card(approval())).toContain('Ändert gemeinsame Anwendungsdaten.')
    expect(card(approval(), 'en')).toContain('Changes shared application data.')
  })
})

describe('the reason on the card of a tool that sends data out', () => {
  const preview = { title: 'Issue anlegen', fields: [], files: [] }

  it('says that data leaves the application', () => {
    expect(card(approval({ toolMode: 'EXTERNAL', preview }))).toContain(bundle('de').approvalExternal)
  })

  it('does not say so where the target is inside', () => {
    const html = card(approval({ toolMode: 'EXTERNAL', preview: { ...preview, staysInside: true } }))
    expect(html).not.toContain(bundle('de').approvalExternal)
    expect(html).toContain(bundle('de').approvalDataWrite)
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
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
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

  /** A stop ends an approval as stopped, not as timed out. */
  it('names an approval the stop ended', () => {
    for (const language of ['de', 'en'] as const) {
      const labels = bundle(language)
      expect(approvalOutcomeText('CANCELLED', labels)).toBe(labels.approvalOutcomeCancelled)
      expect(approvalOutcomeText('CANCELLED', labels)).not.toBe(labels.approvalOutcomeTimedOut)
    }
  })
})

/** The answer of the approval card names the request and the decision, never the tool. */
describe('answering the approval card', () => {
  it('sends the decision without the tool', async () => {
    const sent: InteractionAnswer[] = []
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals: [approval()],
        questions: [],
        onRespond: async (given: InteractionAnswer) => {
          sent.push(given)
        },
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
        labels: bundle('de'),
        dispatch: () => undefined,
      }),
    )
    try {
      await eventually(() => expect(container.querySelector('button')).not.toBeNull())
      const forChat = [...container.querySelectorAll('button')].find((b) =>
        b.textContent?.includes(bundle('de').allowThisChat),
      )
      forChat!.click()
      await eventually(() => expect(sent).toHaveLength(1))
      expect(sent[0]).toEqual({ requestId: 'a1', response: 'APPROVED_FOR_SESSION' })
    } finally {
      root.unmount()
      container.remove()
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
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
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

  /** Without an option to choose there is nothing to choose: the text field is the answer. */
  it('shows the text field at once when a question offers no options', async () => {
    for (const options of [[], undefined]) {
      const body = await answer(question({ options }), async (container) => {
        expect(container.querySelectorAll('input[type="radio"], input[type="checkbox"]')).toHaveLength(0)
        await type(container, 'Alle zwei Wochen')
        button(container, 'Weiter').click()
      })
      expect(body).toEqual({ requestId: 'interaction-1', response: 'Alle zwei Wochen' })
    }
  })

  it('names the invisible characters of the question and its options', async () => {
    await answer(
      question({
        header: 'Kopf\u200B',
        question: 'Wie\u202E oft?',
        options: [{ label: 'Mo\u200Bnthly', description: 'je\u202Eden' }],
      }),
      async (container) => {
        expect(container.textContent).toContain('KopfU+200B')
        expect(container.textContent).toContain('WieU+202E oft?')
        expect(container.textContent).toContain('MoU+200Bnthly')
        expect(container.textContent).toContain('jeU+202Eden')
        expect(container.innerHTML).not.toMatch(/[\u202E\u200B]/)
        // The answer is the label as the agent wrote it.
        choice(container, 'MoU+200Bnthly').click()
        await eventually(() => expect(button(container, 'Weiter').disabled).toBe(false))
        button(container, 'Weiter').click()
      },
    )
  })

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
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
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

/** A sign-in card as the store builds one from the server's request. */
function signInRequest(over: Partial<InteractionRequest> = {}): InteractionRequest {
  return {
    type: 'interaction_request',
    id: 'interaction-7',
    requestId: 'interaction-7',
    question: 'Recherche möchte Gitea nutzen. Dafür ist eine Anmeldung nötig.',
    header: 'Anmeldung',
    timestamp: 0,
    interactionType: 'sign_in',
    signIn: {
      service: 'gitea',
      label: 'Gitea',
      method: 'token',
      hint: 'Create a token under Settings > Applications.',
      agent: 'Recherche',
      multipleAccounts: false,
      sharedAccounts: false,
      account: '',
    },
    ...over,
  }
}

/**
 * The card that asks the user to sign in at a service an agent wants to use, and the dialog that
 * takes the token. The token goes to the server in the sign-in command and nowhere else.
 */
describe('the sign-in card', () => {
  const TOKEN = 'tok-0123456789-secret'

  /** The card on the page, with every answer, sign-in, start and store action it gives recorded. */
  function mount(
    item: InteractionRequest,
    outcomes: SignInOutcome[] = ['signed_in'],
    start: () => Promise<SignInStart> = async () => ({ kind: 'gone' }),
  ) {
    const answers: InteractionAnswer[] = []
    const signIns: { requestId: string; token: string; account?: SignInAccount }[] = []
    const starts: string[] = []
    const actions: ChatAction[] = []
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals: [],
        questions: [item],
        onRespond: async (given: InteractionAnswer) => {
          answers.push(given)
        },
        onSignIn: async (requestId: string, token: string, account?: SignInAccount) => {
          signIns.push(account === undefined ? { requestId, token } : { requestId, token, account })
          return outcomes.shift() ?? 'signed_in'
        },
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
        onStartSignIn: (requestId: string) => {
          starts.push(requestId)
          return start()
        },
        labels: bundle('de'),
        dispatch: (action: ChatAction) => {
          actions.push(action)
        },
      }),
    )
    return {
      container,
      answers,
      signIns,
      starts,
      actions,
      dialog: () => container.querySelector('dialog'),
      field: () => container.querySelector<HTMLInputElement>('dialog input[type=password]'),
      account: () => container.querySelector<HTMLInputElement>('dialog input[type=text]'),
      button: (text: string, scope: ParentNode = container) => {
        const found = [...scope.querySelectorAll('button')].find((b) => b.textContent === text)
        if (!found) throw new Error(`No button "${text}".`)
        return found
      },
      unmount: () => {
        root.unmount()
        container.remove()
      },
    }
  }

  async function enter(field: HTMLInputElement, text: string) {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(field, text)
    field.dispatchEvent(new Event('input', { bubbles: true }))
    await eventually(() => expect(field.value).toBe(text))
  }

  it('names the agent and the service, and asks for the token only once the user signs in', async () => {
    const page = mount(signInRequest())
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      const text = page.container.textContent ?? ''
      expect(text).toContain('Recherche')
      expect(text).toContain('Gitea')
      expect(page.dialog()).toBeNull()

      page.button('Anmelden').click()

      await eventually(() => expect(page.field()).not.toBeNull())
      expect(page.field()!.type).toBe('password')
      expect(page.dialog()!.textContent).toContain('Create a token under Settings > Applications.')
    } finally {
      page.unmount()
    }
  })

  it('signs in with the token and answers the card', async () => {
    const page = mount(signInRequest())
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      await enter(page.field()!, `  ${TOKEN} `)
      page.button('Anmelden', page.dialog()!).click()

      await eventually(() =>
        expect(page.actions).toEqual([{ type: 'RESOLVE_INTERACTION', requestId: 'interaction-7', end: 'RESOLVED' }]),
      )
      expect(page.signIns).toEqual([{ requestId: 'interaction-7', token: TOKEN }])
      expect(page.answers).toEqual([])
      await eventually(() => expect(page.dialog()).toBeNull())
    } finally {
      page.unmount()
    }
  })

  /** A service that takes several accounts of the user has to know which one signs in. */
  it('asks for the account at a service that takes several, and sends it with the token', async () => {
    const page = mount(signInRequest({ signIn: { ...signInRequest().signIn!, multipleAccounts: true } }))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.account()).not.toBeNull())
      await enter(page.field()!, TOKEN)
      expect(page.button('Anmelden', page.dialog()!).disabled).toBe(true)

      await enter(page.account()!, ' anna@example.com ')
      await eventually(() => expect(page.button('Anmelden', page.dialog()!).disabled).toBe(false))
      page.button('Anmelden', page.dialog()!).click()

      await eventually(() => expect(page.actions).toHaveLength(1))
      expect(page.signIns).toEqual([{ requestId: 'interaction-7', token: TOKEN, account: { user: 'anna@example.com' } }])
    } finally {
      page.unmount()
    }
  })

  it('signs in with account and password, as typed, and names the shared account', async () => {
    const signIn = { ...signInRequest().signIn!, method: 'password', multipleAccounts: true, sharedAccounts: true }
    const page = mount(signInRequest({ signIn: { ...signIn, account: 'anna@example.com' } }), ['rejected', 'signed_in'])
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      expect(page.account()!.value).toBe('anna@example.com')
      expect(page.dialog()!.textContent).toContain('Passwort')
      await enter(page.field()!, ' geheim ')
      const shared = [...page.container.querySelectorAll<HTMLInputElement>('dialog input[type=text]')][1]
      await enter(shared, 'team@example.com')
      expect(page.container.innerHTML).not.toContain('geheim')
      page.button('Anmelden', page.dialog()!).click()

      await eventually(() => expect(page.dialog()!.textContent).toContain('Konto und Passwort prüfen'))
      page.button('Anmelden', page.dialog()!).click()
      await eventually(() => expect(page.actions).toHaveLength(1))
      const sent = { requestId: 'interaction-7', token: ' geheim ', account: { user: 'anna@example.com', shared: 'team@example.com' } }
      expect(page.signIns).toEqual([sent, sent])
    } finally {
      page.unmount()
    }
  })

  it('asks for no account at a service that takes one only', async () => {
    const page = mount(signInRequest())
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      expect(page.account()).toBeNull()
    } finally {
      page.unmount()
    }
  })

  it('writes the token into no attribute of the page while the dialog is open', async () => {
    const page = mount(signInRequest())
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      await enter(page.field()!, TOKEN)
      await eventually(() => expect(page.button('Anmelden', page.dialog()!).disabled).toBe(false))

      expect(page.container.innerHTML).not.toContain(TOKEN)
    } finally {
      page.unmount()
    }
  })

  it('keeps the dialog open and says so when the service refuses the token', async () => {
    const page = mount(signInRequest(), ['rejected', 'signed_in'])
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      await enter(page.field()!, 'wrong-token')
      page.button('Anmelden', page.dialog()!).click()

      await eventually(() => expect(page.container.querySelector('[role="alert"]')).not.toBeNull())
      expect(page.dialog()).not.toBeNull()
      expect(page.field()!.getAttribute('aria-invalid')).toBe('true')
      expect(page.actions).toEqual([])

      await enter(page.field()!, TOKEN)
      page.button('Anmelden', page.dialog()!).click()

      await eventually(() => expect(page.actions).toHaveLength(1))
      expect(page.signIns.map((call) => call.token)).toEqual(['wrong-token', TOKEN])
    } finally {
      page.unmount()
    }
  })

  it('keeps the dialog open when the request ended before the token arrived', async () => {
    const page = mount(signInRequest(), ['gone'])
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      await enter(page.field()!, TOKEN)
      page.button('Anmelden', page.dialog()!).click()

      await eventually(() => expect(page.dialog()!.querySelector('[role="alert"]')).not.toBeNull())
      expect(page.actions).toEqual([])
      expect(page.field()!.value).toBe('')
      expect(page.button('Anmelden', page.dialog()!).disabled).toBe(true)

      // Nothing waits for the card any more: closing the dialog takes the card away too.
      page.button('Schließen', page.dialog()!).click()

      await eventually(() => expect(page.dialog()).toBeNull())
      expect(page.actions).toEqual([{ type: 'RESOLVE_INTERACTION', requestId: 'interaction-7', end: 'CANCELLED' }])
      expect(page.signIns).toHaveLength(1)
    } finally {
      page.unmount()
    }
  })

  it('cancels the sign-in without a token', async () => {
    const page = mount(signInRequest())
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Abbrechen').click()

      await eventually(() => expect(page.actions).toHaveLength(1))
      expect(page.answers).toEqual([{ requestId: 'interaction-7', response: 'cancelled' }])
      expect(page.signIns).toEqual([])
    } finally {
      page.unmount()
    }
  })

  it('closing the dialog leaves the card waiting', async () => {
    const page = mount(signInRequest())
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      page.button('Abbrechen', page.dialog()!).click()

      await eventually(() => expect(page.dialog()).toBeNull())
      expect(page.answers).toEqual([])
      expect(page.actions).toEqual([])
    } finally {
      page.unmount()
    }
  })

  it('keeps the token out of the store and out of every answer', async () => {
    const page = mount(signInRequest(), ['rejected', 'failed', 'signed_in'])
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button('Anmelden').click()
      await eventually(() => expect(page.field()).not.toBeNull())
      for (let attempt = 1; attempt <= 3; attempt++) {
        await enter(page.field()!, TOKEN)
        // The dialog takes the next try once it has the answer to the last one.
        await eventually(() => expect(page.button('Anmelden', page.dialog()!).disabled).toBe(false))
        page.button('Anmelden', page.dialog()!).click()
        await eventually(() => expect(page.signIns).toHaveLength(attempt))
      }

      await eventually(() => expect(page.actions).toHaveLength(1))
      await eventually(() => expect(page.dialog()).toBeNull())
      expect(JSON.stringify(page.actions)).not.toContain(TOKEN)
      expect(JSON.stringify(page.answers)).not.toContain(TOKEN)
      expect(page.container.innerHTML).not.toContain(TOKEN)
    } finally {
      page.unmount()
    }
  })

  /** A card for a way of signing in this page does not know offers no button it cannot serve. */
  it('offers no sign-in for a method it does not know', async () => {
    const page = mount(signInRequest({ signIn: { ...signInRequest().signIn!, method: 'unknown' } }))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      expect(() => page.button('Anmelden')).toThrow()
      expect(() => page.button('Abbrechen')).not.toThrow()
    } finally {
      page.unmount()
    }
  })
})

/**
 * The card of a sign-in at the page of the service (OAuth). The page opens in a window of its own;
 * its address holds the state of the login and goes into that window only. The server answers the
 * card once the service sent the browser back, so the card waits until then.
 */
describe('the sign-in card for a sign-in at the page of the service', () => {
  const PAGE = 'https://git.example.org/login/oauth/authorize?client_id=tl&state=state-0123456789-secret'

  afterEach(() => {
    vi.restoreAllMocks()
  })

  function oauthRequest(hint = '', multipleAccounts = false): InteractionRequest {
    return {
      type: 'interaction_request',
      id: 'interaction-8',
      requestId: 'interaction-8',
      question: 'Recherche möchte Gitea nutzen. Dafür ist eine Anmeldung nötig.',
      header: 'Anmeldung',
      timestamp: 0,
      interactionType: 'sign_in',
      signIn: { service: 'gitea', label: 'Gitea', method: 'oauth', hint, agent: 'Recherche', multipleAccounts, sharedAccounts: false, account: '' },
    }
  }

  /** A window as `window.open` answers it, recording where it was sent and whether it was closed. */
  function blankWindow() {
    return {
      opener: {} as unknown, location: { href: 'about:blank' }, closed: false, focused: false,
      close() { this.closed = true },
      focus() { this.focused = true },
    }
  }

  function mount(start: () => Promise<SignInStart>, hint = '', multipleAccounts = false) {
    const starts: string[] = []
    const accounts: (SignInAccount | undefined)[] = []
    const actions: ChatAction[] = []
    const answers: InteractionAnswer[] = []
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals: [],
        questions: [oauthRequest(hint, multipleAccounts)],
        onRespond: async (given: InteractionAnswer) => {
          answers.push(given)
        },
        onSignIn: async () => 'signed_in' as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
        onStartSignIn: (requestId: string, account?: SignInAccount) => {
          starts.push(requestId)
          accounts.push(account)
          return start()
        },
        labels: bundle('de'),
        dispatch: (action: ChatAction) => {
          actions.push(action)
        },
      }),
    )
    return {
      container,
      starts,
      accounts,
      actions,
      answers,
      button: () => {
        const found = [...container.querySelectorAll('button')].find((b) => b.textContent === 'Anmelden')
        if (!found) throw new Error('No sign-in button.')
        return found
      },
      unmount: () => {
        root.unmount()
        container.remove()
      },
    }
  }

  it('shows the hint of the server, as for a sign-in with a token', async () => {
    const page = mount(() => new Promise<SignInStart>(() => {}), 'Mit dem Konto der Firma anmelden.')
    try {
      await eventually(() => expect(page.container.textContent).toContain('Mit dem Konto der Firma anmelden.'))
    } finally {
      page.unmount()
    }
  })

  it('opens the window inside the click and sends it to the page once the server answered', async () => {
    const opened = blankWindow()
    let answer: (start: SignInStart) => void = () => {}
    const open = vi.spyOn(window, 'open').mockReturnValue(opened as unknown as Window)
    const page = mount(() => new Promise<SignInStart>((resolve) => (answer = resolve)))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()

      // Inside the click, before the server answered: a browser opens a window only then.
      expect(open).toHaveBeenCalledTimes(1)
      expect(open.mock.calls[0][0]).toBe('')
      await eventually(() => expect(page.starts).toEqual(['interaction-8']))
      expect(page.button().disabled).toBe(true)

      answer({ kind: 'started', url: PAGE })

      await eventually(() => expect(opened.location.href).toBe(PAGE))
      expect(opened.opener).toBeNull()
      // The page of the service comes to the front, so the person need not look for it.
      expect(opened.focused).toBe(true)
      expect(opened.closed).toBe(false)
      await eventually(() => expect(page.container.querySelector('[role="status"]')).not.toBeNull())
      expect(page.container.textContent).toContain('Gitea')
      // The server answers the card once the service sent the browser back, not the click.
      expect(page.actions).toEqual([])
      expect(page.answers).toEqual([])
      expect(page.button().disabled).toBe(false)
    } finally {
      page.unmount()
    }
  })

  /** The account is part of the sign-in: the window opens in the click that confirms it. */
  it('asks for the account first at a service that takes several', async () => {
    const opened = blankWindow()
    const open = vi.spyOn(window, 'open').mockReturnValue(opened as unknown as Window)
    const page = mount(async () => ({ kind: 'started', url: PAGE }), '', true)
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()
      await eventually(() => expect(page.container.querySelector('dialog input')).not.toBeNull())
      expect(open).not.toHaveBeenCalled()
      expect(page.container.querySelector('dialog input[type=password]')).toBeNull()

      const field = page.container.querySelector<HTMLInputElement>('dialog input')!
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(field, 'anna@example.com')
      field.dispatchEvent(new Event('input', { bubbles: true }))
      const confirm = [...page.container.querySelectorAll<HTMLButtonElement>('dialog button')].find(
        (button) => button.textContent === 'Anmelden',
      )!
      await eventually(() => expect(confirm.disabled).toBe(false))
      confirm.click()

      expect(open).toHaveBeenCalledTimes(1)
      await eventually(() => expect(opened.location.href).toBe(PAGE))
      expect(page.accounts).toEqual([{ user: 'anna@example.com' }])
      await eventually(() => expect(page.container.querySelector('dialog')).toBeNull())
    } finally {
      page.unmount()
    }
  })

  it('keeps the address of the page out of this page', async () => {
    const opened = blankWindow()
    vi.spyOn(window, 'open').mockReturnValue(opened as unknown as Window)
    const page = mount(async () => ({ kind: 'started', url: PAGE }))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()
      await eventually(() => expect(opened.location.href).toBe(PAGE))

      expect(page.container.innerHTML).not.toContain('state-0123456789-secret')
      expect(JSON.stringify(page.actions)).not.toContain('state-0123456789-secret')
    } finally {
      page.unmount()
    }
  })

  it('asks to allow the window and starts nothing when the browser refuses to open one', async () => {
    vi.spyOn(window, 'open').mockReturnValue(null)
    const page = mount(async () => ({ kind: 'started', url: PAGE }))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()

      await eventually(() => expect(page.container.querySelector('[role="alert"]')).not.toBeNull())
      expect(page.container.querySelector('[role="alert"]')!.textContent).toBe(bundle('de').signInPopupBlocked)
      expect(page.starts).toEqual([])
      expect(page.actions).toEqual([])
    } finally {
      page.unmount()
    }
  })

  it('closes the window and says why when the sign-in cannot start', async () => {
    const opened = blankWindow()
    vi.spyOn(window, 'open').mockReturnValue(opened as unknown as Window)
    const page = mount(async () => ({ kind: 'failed', reason: 'Der Dienst ist nicht erreichbar.' }))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()

      await eventually(() => expect(opened.closed).toBe(true))
      await eventually(() =>
        expect(page.container.querySelector('[role="alert"]')!.textContent).toBe('Der Dienst ist nicht erreichbar.'),
      )
      expect(opened.location.href).toBe('about:blank')
      expect(page.actions).toEqual([])
    } finally {
      page.unmount()
    }
  })

  it('closes the window and says so when the command did not reach the server', async () => {
    const opened = blankWindow()
    vi.spyOn(window, 'open').mockReturnValue(opened as unknown as Window)
    const page = mount(async () => {
      throw new Error('offline')
    })
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()

      await eventually(() => expect(opened.closed).toBe(true))
      await eventually(() =>
        expect(page.container.querySelector('[role="alert"]')!.textContent).toBe(bundle('de').signInStartFailed),
      )
    } finally {
      page.unmount()
    }
  })

  it('closes the window and the card when no run waits for the sign-in any more', async () => {
    const opened = blankWindow()
    vi.spyOn(window, 'open').mockReturnValue(opened as unknown as Window)
    const page = mount(async () => ({ kind: 'gone' }))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()

      await eventually(() =>
        expect(page.actions).toEqual([{ type: 'RESOLVE_INTERACTION', requestId: 'interaction-8', end: 'CANCELLED' }]),
      )
      expect(opened.closed).toBe(true)
      expect(page.answers).toEqual([])
    } finally {
      page.unmount()
    }
  })

  /** The window is blank and of this page until it navigates: a script address would run in this page's origin. */
  it('opens no address that is not one of a web page', async () => {
    const opened = blankWindow()
    vi.spyOn(window, 'open').mockReturnValue(opened as unknown as Window)
    const page = mount(async () => ({ kind: 'started', url: 'javascript:alert(document.cookie)' }))
    try {
      await eventually(() => expect(page.container.querySelector('.prompt-card')).not.toBeNull())
      page.button().click()

      await eventually(() => expect(opened.closed).toBe(true))
      expect(opened.location.href).toBe('about:blank')
      await eventually(() =>
        expect(page.container.querySelector('[role="alert"]')!.textContent).toBe(bundle('de').signInStartFailed),
      )
    } finally {
      page.unmount()
    }
  })
})

describe('an answer that did not arrive', () => {
  /** The line saying that the answer was lost is where the user has just clicked, not scrolled away. */
  it('says beside the buttons that an answer did not arrive', async () => {
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals: [approval()],
        questions: [],
        onRespond: async () => {
          throw new Error('lost')
        },
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
        labels: bundle('de'),
        dispatch: () => undefined,
      }),
    )
    try {
      await eventually(() => expect(container.querySelector('[data-appearance="secondary"]')).not.toBeNull())
      container.querySelector<HTMLButtonElement>('[data-appearance="secondary"]')!.click()
      await eventually(() => expect(container.querySelector('.prompt-card-panel > .prompt-card-error')).not.toBeNull())
    } finally {
      root.unmount()
      container.remove()
    }
  })
})

/**
 * The user confirms with a card what leaves the application, so the card shows that its text goes on, also
 * where the browser hides the scroll bar. What the class and the state draw is a matter of the design system.
 */
describe('a card whose content goes on', () => {
  /** Gives the element the geometry a browser would report; jsdom has neither layout nor the stylesheet. */
  function layOut(element: HTMLElement, clientHeight: number, scrollHeight: number, scrollTop: number): void {
    element.style.overflowY = 'auto'
    for (const [name, value] of Object.entries({ clientHeight, scrollHeight, scrollTop })) {
      Object.defineProperty(element, name, { value, configurable: true })
    }
    element.dispatchEvent(new Event('scroll'))
  }

  const question: InteractionRequest = {
    type: 'interaction_request', id: 'q', requestId: 'q', interactionType: 'text', question: 'Warum?', timestamp: 0,
  }
  const signIn: InteractionRequest = {
    ...question, interactionType: 'sign_in', signIn: { method: 'token', agent: 'Albert', label: 'Dienst' } as InteractionRequest['signIn'],
  }

  async function withStack(approvals: ApprovalRequest[], questions: InteractionRequest[], check: (container: HTMLElement) => void) {
    const container = document.createElement('div')
    document.body.append(container)
    const root = createRoot(container)
    root.render(
      React.createElement(PromptStack, {
        approvals,
        questions,
        onRespond: async () => undefined,
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
        labels: bundle('de'),
        dispatch: () => undefined,
      }),
    )
    try {
      await eventually(() => expect(container.querySelector('.prompt-card-content')).not.toBeNull())
      check(container)
    } finally {
      root.unmount()
      container.remove()
    }
  }

  function followsScrolling(area: HTMLElement): void {
    expect(area.classList).toContain('tl-scroll-area')
    layOut(area, 100, 100, 0)
    expect(area.getAttribute('data-tl-state')).toBeNull()
    layOut(area, 100, 300, 0)
    expect(area.getAttribute('data-tl-state')).toBe('more-below')
    layOut(area, 100, 300, 200)
    expect(area.getAttribute('data-tl-state')).toBe('more-above')
  }

  it('says so on the card of an approval, a question and a sign-in', async () => {
    for (const [approvals, questions] of [[[approval()], []], [[], [question]], [[], [signIn]]] as [ApprovalRequest[], InteractionRequest[]][]) {
      await withStack(approvals, questions, (container) =>
        followsScrolling(container.querySelector<HTMLElement>('.prompt-card-content')!))
    }
  })

  it('says so on the stack when several cards wait', async () => {
    await withStack([approval()], [question], (container) =>
      followsScrolling(container.querySelector<HTMLElement>('.prompt-stack')!))
  })
})
