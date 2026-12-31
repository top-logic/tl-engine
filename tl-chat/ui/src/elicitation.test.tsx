// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot } from 'react-dom/client'
import { answerElicitation, readElicitation, readRunState, type ElicitationOutcome } from './api'
import { bundle } from './i18n'
import { renderServiceText } from './markdown'
import { PromptStack } from './prompts'
import type { ChatAction } from './reducer'
import type { ElicitationField, ElicitationPrompt, InteractionRequest } from './types'
import { eventually } from '../test/eventually'

function field(over: Partial<ElicitationField>): ElicitationField {
  return {
    name: 'f',
    title: 'Feld',
    description: '',
    kind: 'text',
    required: false,
    format: '',
    min: '',
    max: '',
    options: [],
    defaults: [],
    ...over,
  }
}

const COLORS = [
  { value: 'r', label: 'Rot' },
  { value: 'g', label: 'Grün' },
]

/** The card of a question on the page, with every answer and store action it gives recorded. */
function mount(
  over: Partial<ElicitationPrompt> = {},
  question = 'Wie weiter?',
  outcomes: (ElicitationOutcome | Error)[] = [],
) {
  const answers: { response: string; values?: unknown }[] = []
  const actions: ChatAction[] = []
  const item: InteractionRequest = {
    type: 'interaction_request',
    id: 'q1',
    requestId: 'q1',
    question,
    header: 'Rückfrage',
    timestamp: 0,
    interactionType: 'elicitation',
    elicitation: { server: 'tickets', label: 'Ticketdienst', url: '', fields: [], ...over },
  }
  const container = document.createElement('div')
  document.body.append(container)
  const root = createRoot(container)
  root.render(
    React.createElement(PromptStack, {
      approvals: [],
      questions: [item],
      onRespond: async () => {
        throw new Error('A question of a service is no question of the agent.')
      },
      onSignIn: async () => 'gone' as const,
      onStartSignIn: async () => ({ kind: 'gone' }) as const,
      onAnswerElicitation: async (_id, response, values) => {
        answers.push(values ? { response, values } : { response })
        const outcome = outcomes.shift() ?? { kind: 'answered' as const }
        if (outcome instanceof Error) throw outcome
        return outcome
      },
      labels: bundle('de'),
      dispatch: (action: ChatAction) => {
        actions.push(action)
      },
    }),
  )
  const buttons = () => [...container.querySelectorAll('button')]
  return {
    container,
    answers,
    actions,
    ready: () => eventually(() => expect(container.querySelector('.prompt-card')).not.toBeNull()),
    labels: () => buttons().map((button) => button.textContent),
    click: (text: string) => {
      const found = buttons().find((button) => button.textContent === text)
      if (!found) throw new Error(`No button "${text}".`)
      found.click()
    },
    input: (index = 0) => container.querySelectorAll<HTMLInputElement>('.elicitation-form input')[index],
    unmount: () => {
      root.unmount()
      container.remove()
    },
  }
}

async function enter(input: HTMLInputElement | HTMLSelectElement, text: string) {
  Object.getOwnPropertyDescriptor(Object.getPrototypeOf(input), 'value')!.set!.call(input, text)
  input.dispatchEvent(new Event(input instanceof HTMLSelectElement ? 'change' : 'input', { bubbles: true }))
  await eventually(() => expect(input.value).toBe(text))
}

let page: ReturnType<typeof mount> | undefined
afterEach(() => {
  page?.unmount()
  page = undefined
  vi.restoreAllMocks()
})

async function open(...args: Parameters<typeof mount>) {
  page = mount(...args)
  await page.ready()
  return page
}

describe('the card of a question of a service', () => {
  it('names the service, and says that the text is that of the service', async () => {
    const card = await open()
    expect(card.container.querySelector('h3')!.textContent).toContain('Ticketdienst')
    expect(card.container.querySelector('blockquote')!.textContent).toContain('Wie weiter?')
    expect(card.container.textContent).toContain('von dieser Anwendung nicht geprüft')
  })

  it('offers a single required choice as buttons with the labels of the service', async () => {
    const card = await open({ fields: [field({ name: 'color', kind: 'choice', required: true, options: COLORS })] })
    expect(card.labels()).toEqual(expect.arrayContaining(['Rot', 'Grün', 'Ablehnen', 'Abbrechen']))
    expect(card.container.querySelector('input, select')).toBeNull()

    card.click('Grün')

    await eventually(() => expect(card.answers).toEqual([{ response: 'accepted', values: { color: 'g' } }]))
    await eventually(() =>
      expect(card.actions).toEqual([{ type: 'RESOLVE_INTERACTION', requestId: 'q1', end: 'RESOLVED' }]),
    )
  })

  it('asks for consent only, for a question without fields', async () => {
    const card = await open()
    card.click('Zustimmen')
    await eventually(() => expect(card.answers).toEqual([{ response: 'accepted', values: {} }]))
  })

  it.each([
    ['Ablehnen', 'declined', 'RESOLVED'],
    ['Abbrechen', 'cancelled', 'CANCELLED'],
  ])('answers %s without any value', async (button, response, end) => {
    const card = await open({ fields: [field({ defaults: ['vorbelegt'] })] })
    card.click(button)
    await eventually(() => expect(card.answers).toEqual([{ response }]))
    await eventually(() => expect(card.actions).toEqual([{ type: 'RESOLVE_INTERACTION', requestId: 'q1', end }]))
  })

  it.each([
    ['text', field({}), 'text'],
    ['e-mail address', field({ format: 'email' }), 'email'],
    ['web address', field({ format: 'uri' }), 'url'],
    ['date', field({ format: 'date' }), 'date'],
    ['point in time', field({ format: 'date-time' }), 'datetime-local'],
    ['number', field({ kind: 'number', min: '1', max: '5' }), 'number'],
    ['whole number', field({ kind: 'integer' }), 'number'],
    ['yes or no', field({ kind: 'boolean' }), 'checkbox'],
    ['one of few options', field({ kind: 'choice', options: COLORS }), 'radio'],
    ['several options', field({ kind: 'choices', options: COLORS }), 'checkbox'],
  ])('takes a %s with the input of the browser for it', async (_name, asked, type) => {
    const card = await open({ fields: [asked] })
    expect(card.input().type).toBe(type)
    if (asked.min) expect(card.input().min).toBe(asked.min)
  })

  it('takes one of many options from a list', async () => {
    const options = Array.from({ length: 12 }, (_, index) => ({ value: `v${index}`, label: `Wert ${index}` }))
    const card = await open({ fields: [field({ kind: 'choice', options })] })
    const list = card.container.querySelector('select')!
    expect(list.options).toHaveLength(13)
    await enter(list, 'v7')
    card.click('Senden')
    await eventually(() => expect(card.answers).toEqual([{ response: 'accepted', values: { f: 'v7' } }]))
  })

  it('starts with the defaults and sends every value under the name of its field', async () => {
    const card = await open({
      fields: [
        field({ name: 'who', defaults: ['Ada'] }),
        field({ name: 'count', kind: 'integer', defaults: ['3'] }),
        field({ name: 'ok', kind: 'boolean', defaults: ['true'] }),
        field({ name: 'colors', kind: 'choices', options: COLORS, defaults: ['r'] }),
        field({ name: 'at', format: 'date-time', defaults: ['2026-07-28T10:30:00Z'] }),
      ],
    })
    card.click('Senden')
    await eventually(() =>
      expect(card.answers).toEqual([
        {
          response: 'accepted',
          values: { who: 'Ada', count: '3', ok: true, colors: ['r'], at: '2026-07-28T10:30:00.000Z' },
        },
      ]),
    )
  })

  it('stays open with the problem at its field, and takes the corrected value', async () => {
    const card = await open({ fields: [field({ name: 'a' }), field({ name: 'b', required: true })] }, undefined, [
      { kind: 'rejected', problems: { b: 'Bitte dieses Feld ausfüllen.' } },
    ])
    card.click('Senden')
    await eventually(() => expect(card.container.querySelector('[role=alert]')?.textContent).toContain('ausfüllen'))
    expect(card.actions).toEqual([])
    expect(card.input(1).getAttribute('aria-invalid')).toBe('true')
    expect(document.activeElement).toBe(card.input(1))

    await enter(card.input(1), 'da')
    expect(card.input(1).getAttribute('aria-invalid')).toBe('false')
    expect(card.container.querySelector('[role=alert]')).toBeNull()
    card.input(1).dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await eventually(() => expect(card.answers[1]).toEqual({ response: 'accepted', values: { a: '', b: 'da' } }))
  })

  it('stays open when the answer did not reach the server', async () => {
    const card = await open({}, undefined, [new Error('offline')])
    card.click('Zustimmen')
    await eventually(() => expect(card.container.querySelector('[role=alert]')).not.toBeNull())
    expect(card.actions).toEqual([])
  })
})

describe('the page a service wants to open', () => {
  it('opens on a click only, without a way back to this page', async () => {
    const target = { opener: window as unknown, location: { href: '' }, focus: () => undefined }
    const opened = vi.spyOn(window, 'open').mockReturnValue(target as unknown as Window)
    const card = await open({ url: 'https://user@pay.example.org/order/7?x=1' })
    expect(opened).not.toHaveBeenCalled()
    expect(card.container.querySelector('.elicitation-address')!.textContent).toBe(
      'https://user@pay.example.org/order/7?x=1',
    )
    expect(card.container.querySelector('.elicitation-address strong')!.textContent).toBe('pay.example.org')

    card.click('Seite öffnen')

    expect(target.location.href).toBe('https://user@pay.example.org/order/7?x=1')
    expect(target.opener).toBeNull()
    await eventually(() => expect(card.answers).toEqual([{ response: 'accepted' }]))
  })

  it('does not answer when the browser blocked the window', async () => {
    vi.spyOn(window, 'open').mockReturnValue(null)
    const card = await open({ url: 'http://localhost:9000/' })
    card.click('Seite öffnen')
    await eventually(() => expect(card.container.querySelector('[role=alert]')).not.toBeNull())
    expect(card.answers).toEqual([])
  })

  it.each(['http://pay.example.org/', 'javascript:alert(1)', 'http://localhost.example.org/', 'nothing'])(
    'offers no way to open %s',
    async (url) => {
      const card = await open({ url })
      expect(card.labels()).not.toContain('Seite öffnen')
      expect(card.labels()).toContain('Ablehnen')
    },
  )
})

describe('the text of a service', () => {
  it('is Markdown without anything that loads by itself', () => {
    const html = renderServiceText(
      '**wichtig** ![x](https://evil.example.org/a.png) <img src="https://evil.example.org/b.png"> ' +
        '<iframe src="https://evil.example.org"></iframe><style>@import "https://evil.example.org/c.css"</style>',
    )
    expect(html).toContain('<strong>wichtig</strong>')
    const parsed = document.createElement('div')
    parsed.innerHTML = html
    expect(parsed.querySelector('img, iframe, style, [src], [style]')).toBeNull()
    expect(parsed.textContent).toContain('<iframe')
  })

  it('runs no script and leads to web pages only', () => {
    const parsed = document.createElement('div')
    parsed.innerHTML = renderServiceText(
      '<b onclick="x()">b</b> [a](javascript:alert(1)) [b](/view/admin) [c](https://example.org/c)\n\n```js\nlet a\n```',
    )
    expect(parsed.querySelector('[onclick], script')).toBeNull()
    const links = [...parsed.querySelectorAll('a[href]')]
    expect(links.map((link) => link.getAttribute('href'))).toEqual(['https://example.org/c'])
    expect(links[0].getAttribute('rel')).toContain('noopener')
    expect(links[0].getAttribute('title')).toBe('https://example.org/c')
  })
})

describe('the answer on the wire', () => {
  it('goes out in one command, with the status read back', async () => {
    const calls: unknown[] = []
    const server = (reply: Record<string, unknown>) => async (name: string, args?: unknown) => {
      calls.push([name, args])
      return reply
    }
    await expect(answerElicitation(server({ status: 'ok' }), 'r', 'accepted', { a: 'b' })).resolves.toEqual({
      kind: 'answered',
    })
    expect(calls).toEqual([['answerElicitation', { requestId: 'r', response: 'accepted', values: { a: 'b' } }]])
    await expect(
      answerElicitation(server({ status: 'rejected', problems: { a: 'nein' } }), 'r', 'accepted', {}),
    ).resolves.toEqual({ kind: 'rejected', problems: { a: 'nein' } })
    await expect(answerElicitation(server({ status: 'ignored' }), 'r', 'declined')).resolves.toEqual({ kind: 'gone' })
    await expect(answerElicitation(server({ status: 'forbidden' }), 'r', 'declined')).rejects.toThrow()
  })

  it('comes back after a reload with everything the card needs', () => {
    const elicitation = { server: 's', label: 'S', url: '', fields: [field({ name: 'a', kind: 'choice', options: COLORS })] }
    const state = readRunState({ interactions: [{ requestId: 'r', type: 'elicitation', elicitation }] })
    expect(state.interactions[0].elicitation).toEqual(elicitation)
    expect(readElicitation(undefined)).toBeUndefined()
  })
})
