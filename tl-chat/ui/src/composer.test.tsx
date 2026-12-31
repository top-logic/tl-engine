// @vitest-environment jsdom
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest'
import { EscapeToClose, KeyboardScopeProvider, React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { Composer } from './composer'
import { bundle } from './i18n'
import type { ReferenceCandidate } from './extensions'
import { createDraftReporter } from './draft'
import { eventually } from '../test/eventually'
import { buttonMatching, buttonNamed } from '../test/buttons'

/**
 * The composer under input that arrives faster than React commits (#419).
 *
 * A browser delivers each keystroke in its own task and React commits the state change in the
 * microtask that follows, so a burst of keystrokes is a burst of commits with nothing but
 * microtasks in between. React counts a `setState` that runs *after* such a commit - from a passive
 * effect, say - as a nested update, and fifty in a row without an idle frame is
 * "maximum update depth exceeded" (the minified error #185 the ticket reports). The composer must
 * therefore leave no follow-up state update behind per keystroke, whatever it is configured with.
 *
 * This is the one suite in the module that needs a live DOM: the fault only exists between a real
 * commit and the passive effects that follow it, which `react-dom/server` never performs. Hence
 * `jsdom` - a dev dependency of this file alone, declared by the docblock above.
 */

const LONG = 'Schreibe bitte den Abschnitt "Beschreibung des Konzepts" für das Angebot an die Stadt.'

/** The zero-width space the editor keeps at its end; a typed character goes in front of it. */
const TAIL = '\u200b'

function baseProps(extra: Record<string, unknown> = {}) {
  return {
    onImprovePrompt: async (_draft: string, requestId: string) => ({
      requestId,
      status: 'cancelled',
      improvedText: '',
      reason: '',
    }),
    onCancelImprovePrompt: () => {},
    onRespond: async () => {},
    onSignIn: async () => 'signed_in' as const,
    onStartSignIn: async () => ({ kind: 'gone' }) as const,
    onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
    agents: [],
    models: [],
    agent: 'assistant',
    model: 'claude-opus-5',
    onAgent: () => {},
    onModel: () => {},
    mcpServers: [],
    selectedMcp: [],
    onToggleMcp: () => {},
    traceMode: 'none',
    onTraceMode: () => {},
    effort: '',
    effortLevels: [],
    onEffort: () => {},
    labels: bundle('en'),
    autoApprove: false,
    onToggleAutoApprove: () => {},
    pendingApprovals: [],
    pendingQuestions: [],
    dispatch: () => {},
    promptImprovementEnabled: false,
    subagents: [],
    onCancelSubagent: async () => {},
    onStopSubagents: async () => {},
    onLoadSubagentTranscript: async () => [],
    busy: false,
    notice: '',
    noticeDetail: '',
    noticeTone: 'info',
    onDismissNotice: () => {},
    onSend: async () => true,
    attachments: [],
    onAttach: async () => '',
    onRemoveAttachment: () => undefined,
    onStop: () => {},
    ...extra,
  }
}

let mounted: { root: Root; container: HTMLElement; labels: ReturnType<typeof bundle>; off: () => void } | null = null

/**
 * Renders a composer into the document and collects every error the page would have reported.
 *
 * With `outerEscape`, the composer sits in a keyboard scope binding Escape to it, as it sits in the
 * panel of the chat dock.
 */
async function mount(extra: Record<string, unknown> = {}, outerEscape?: () => void) {
  const container = document.createElement('div')
  document.body.append(container)
  const root = createRoot(container)
  const errors: string[] = []
  const onError = (event: ErrorEvent) => errors.push(String(event.error ?? event.message))
  window.addEventListener('error', onError)
  const labels = (baseProps(extra) as { labels: ReturnType<typeof bundle> }).labels
  mounted = { root, container, labels, off: () => window.removeEventListener('error', onError) }

  const composer = React.createElement(Composer, baseProps(extra) as never)
  root.render(
    outerEscape
      ? React.createElement(
          KeyboardScopeProvider,
          null,
          React.createElement(EscapeToClose, { onClose: outerEscape }),
          composer,
        )
      : composer,
  )
  await eventually(() => expect(container.querySelector('.token-input')).toBeTruthy())

  const field = container.querySelector('.token-input') as HTMLElement
  expect(field).toBeTruthy()
  return { field, errors, draft: () => (field.textContent ?? '').split(TAIL).join('') }
}

afterEach(() => {
  mounted?.off()
  mounted?.root.unmount()
  mounted?.container.remove()
  mounted = null
})

/** A full turn of the event loop, the way a pause between two keystrokes gives React one. */
function settle(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 20))
}

/** What the browser does for one keystroke: the character lands at the caret, then `input` fires. */
function press(field: HTMLElement, character: string) {
  insertAtCaret(field, character)
  field.dispatchEvent(new window.InputEvent('input', { bubbles: true, data: character }))
}

/** Writes `text` at the end of the field and leaves the caret behind it, as an engine would. */
function insertAtCaret(field: HTMLElement, text: string) {
  const last = field.lastChild
  if (last && last.nodeType === Node.TEXT_NODE) {
    const content = last.textContent ?? ''
    const tail = content.endsWith(TAIL)
    const head = tail ? content.slice(0, -1) : content
    last.textContent = head + text + (tail ? TAIL : '')
    caretAt(last, head.length + text.length)
    return
  }
  const node = document.createTextNode(text)
  field.append(node)
  caretAt(node, text.length)
}

function caretAt(node: Node, offset: number) {
  const range = document.createRange()
  range.setStart(node, offset)
  range.collapse(true)
  const selection = window.getSelection()
  selection?.removeAllRanges()
  selection?.addRange(range)
}

/**
 * Types `text` with nothing but a microtask between the characters.
 *
 * That is the gap a driver typing at zero delay leaves, and the one the ticket measured: React
 * commits each keystroke, but the follow-up work a commit schedules - which runs on a macrotask -
 * never gets its turn.
 */
async function burst(field: HTMLElement, text: string) {
  for (const character of text) {
    press(field, character)
    await Promise.resolve()
    await Promise.resolve()
  }
}

describe('the composer under a burst of input', () => {
  it('survives a sentence typed with no frame between the keystrokes', async () => {
    const { field, errors, draft } = await mount()

    await burst(field, LONG)
    await settle()

    expect(errors).toEqual([])
    expect(draft()).toBe(LONG)
  })

  it('survives a burst far past the nested-update limit React allows', async () => {
    const { field, errors, draft } = await mount()

    // Well over the fifty React allows: the ticket saw one error per fifty characters.
    const text = LONG.repeat(4)
    await burst(field, text)
    await settle()

    expect(errors).toEqual([])
    expect(draft()).toBe(text)
  })

  it('survives the burst with the prompt improver armed', async () => {
    // The improver's pause is what used to write state on every keystroke.
    const { field, errors, draft } = await mount({ promptImprovementEnabled: true })

    await burst(field, LONG)
    await settle()

    expect(errors).toEqual([])
    expect(draft()).toBe(LONG)
  })

  it('survives the burst while a host follows the draft', async () => {
    const reported: string[] = []
    const { field, errors } = await mount({
      onDraft: (text: string) => reported.push(text),
    })

    await burst(field, LONG)
    // The host heard the sentence, not fifty fragments that ended mid-word.
    await eventually(() => expect(reported[reported.length - 1]).toBe(LONG))

    expect(errors).toEqual([])
  })

  it('survives a paste of two kilobytes followed by more typing', async () => {
    const { field, errors, draft } = await mount()
    const pasted = 'Absatz. '.repeat(256)

    const paste = new window.Event('paste', { bubbles: true, cancelable: true }) as Event & {
      clipboardData: { files: File[]; getData: () => string }
    }
    paste.clipboardData = { files: [], getData: () => pasted }
    // The caret has to stand in the field for the paste to have somewhere to go.
    insertAtCaret(field, '')
    field.dispatchEvent(paste)
    await Promise.resolve()

    await burst(field, LONG)
    await settle()

    expect(errors).toEqual([])
    expect(draft()).toBe(pasted + LONG)
  })

  it('survives a composition committed character by character', async () => {
    const { field, errors, draft } = await mount()
    // Longer than the fifty nested updates React allows, so a regression shows here too.
    const composed = 'これは日本語の文章です。'.repeat(6)

    field.dispatchEvent(new window.Event('compositionstart', { bubbles: true }))
    for (const character of composed) {
      press(field, character)
      field.dispatchEvent(new window.Event('compositionupdate', { bubbles: true }))
      await Promise.resolve()
      await Promise.resolve()
    }
    field.dispatchEvent(new window.Event('compositionend', { bubbles: true }))
    await settle()

    expect(errors).toEqual([])
    expect(draft()).toBe(composed)
  })

  it('offers the improve chip after the pause and withdraws it on the next keystroke', async () => {
    // The chip is what the removed per-keystroke `setState` used to drive; its timing is the
    // behaviour that had to survive the fix.
    const { field, errors } = await mount({ promptImprovementEnabled: true })
    const chip = () => buttonNamed(document, bundle('en').improvePrompt)

    await burst(field, 'Fasse den Bericht zusammen.')
    expect(chip()).toBeNull()

    await new Promise((resolve) => setTimeout(resolve, 900))
    expect(chip()).toBeTruthy()

    await burst(field, ' Kurz.')
    expect(chip()).toBeNull()
    expect(errors).toEqual([])
  })

  /** The chip that starts an improvement, once the pause after typing has shown it. */
  async function improveChip(): Promise<HTMLButtonElement> {
    const find = () => buttonNamed(document, bundle('en').improvePrompt)
    await eventually(() => expect(find()).toBeTruthy())
    return find()!
  }

  it('starts an improvement and puts in the draft the result brings', async () => {
    // The command answers at once; the result comes later, as a frame on the stream, which is what
    // the promise of onImprovePrompt settles with.
    const started: { draft: string; requestId: string }[] = []
    let finish: (improvedText: string) => void = () => undefined
    const { field, draft } = await mount({
      promptImprovementEnabled: true,
      onImprovePrompt: (text: string, requestId: string) =>
        new Promise((resolve) => {
          started.push({ draft: text, requestId })
          finish = (improvedText) => resolve({ requestId, status: 'completed', improvedText, reason: '' })
        }),
    })
    await burst(field, 'bericht kurz')
    ;(await improveChip()).click()
    await eventually(() => expect(started).toHaveLength(1))
    expect(started[0].draft).toBe('bericht kurz')
    expect(document.body.textContent).toContain(bundle('en').improving)

    finish('Fasse den Bericht kurz zusammen.')

    await eventually(() => expect(draft()).toBe('Fasse den Bericht kurz zusammen.'))
  })

  it('cancels the improvement it started and keeps the draft', async () => {
    const cancelled: string[] = []
    const started: string[] = []
    const { field, draft } = await mount({
      promptImprovementEnabled: true,
      onImprovePrompt: (_text: string, requestId: string) => {
        started.push(requestId)
        return new Promise(() => undefined)
      },
      onCancelImprovePrompt: (requestId: string) => cancelled.push(requestId),
    })
    await burst(field, 'bericht kurz')
    ;(await improveChip()).click()
    await eventually(() => expect(started).toHaveLength(1))
    buttonMatching(document, new RegExp(`^${bundle('en').improving}`))!.click()

    await eventually(() => expect(cancelled).toEqual(started))
    expect(draft()).toBe('bericht kurz')
  })

  it('shows the sentence of an improvement the server refused', async () => {
    const { field } = await mount({
      promptImprovementEnabled: true,
      onImprovePrompt: async (_text: string, requestId: string) => ({
        requestId,
        status: 'forbidden',
        improvedText: '',
        reason: 'Dieses Modell ist für Sie nicht freigegeben.',
      }),
    })
    await burst(field, 'bericht kurz')
    ;(await improveChip()).click()

    await eventually(() =>
      expect(document.body.textContent).toContain('Dieses Modell ist für Sie nicht freigegeben.'),
    )
  })

  it('survives an "@" mention opened and taken in the middle of a burst', async () => {
    const candidate: ReferenceCandidate = {
      id: 'doc-1',
      label: 'Konzept.docx',
      token: { kind: 'document', id: 'doc-1', label: 'Konzept.docx', location: '', text: '' },
    }
    const { field, errors } = await mount({
      referenceCandidates: (query: string) =>
        'konzept.docx'.includes(query.toLocaleLowerCase()) ? [candidate] : [],
    })

    await burst(field, 'Bitte ')
    await burst(field, '@Konz')
    await eventually(() => expect(document.querySelector('[role="listbox"] [role="option"]')).toBeTruthy())

    const option = document.querySelector('[role="listbox"] [role="option"]') as HTMLElement
    // The press into the list keeps the editor's caret; the click takes the candidate.
    option.dispatchEvent(new window.MouseEvent('mousedown', { bubbles: true, cancelable: true }))
    option.dispatchEvent(new window.MouseEvent('click', { bubbles: true, cancelable: true }))
    await settle()

    await burst(field, ' kürzen und den Rest der Seite so lassen, wie er im Entwurf steht, bitte.')
    await eventually(() => expect(field.querySelectorAll('.ref-token').length).toBe(1))

    expect(errors).toEqual([])
  })
})

/**
 * The host's own invitation for the empty field (#420).
 *
 * The framework's German says "Frag mich etwas …", which an application whose every other surface
 * addresses the user with "Sie" cannot have on its most-read control. A host states its own
 * sentence, and it replaces both framework variants - including the one that offers "@". What it
 * does *not* replace is the wording while a run is going: that sentence is about the run.
 */
describe('the sentence about a file that was not attached', () => {
  /** Picks a file in the composer's file input, as the file dialog does. */
  function pick(name: string) {
    const input = document.querySelector('input[type="file"]') as HTMLInputElement
    expect(input).toBeTruthy()
    Object.defineProperty(input, 'files', { configurable: true, value: [new File(['x'], name)] })
    input.dispatchEvent(new Event('change', { bubbles: true }))
  }

  const noticeText = () => document.querySelector('.composer-notice span')?.textContent ?? ''

  it('stands in front of a notice of the conversation, which is back once it is dismissed', async () => {
    await mount({
      notice: 'The model refused the key.',
      onAttach: async (files: File[]) => `${files[0].name}: this file type cannot be attached`,
    })
    expect(noticeText()).toBe('The model refused the key.')

    pick('data.csv')
    await eventually(() => expect(noticeText()).toBe('data.csv: this file type cannot be attached'))

    ;(document.querySelector('.composer-notice button') as HTMLElement).click()
    await eventually(() => expect(noticeText()).toBe('The model refused the key.'))
  })

  it('stays its own time when it follows an earlier one', async () => {
    await mount({
      onAttach: async (files: File[]) => `${files[0].name}: refused`,
    })
    // Only the timers are faked: React commits on tasks of its own, which `commits` waits for.
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
    const commits = async () => {
      for (let n = 0; n < 5; n++) {
        await new Promise<void>((resolve) => {
          const channel = new MessageChannel()
          channel.port1.onmessage = () => {
            channel.port1.close()
            resolve()
          }
          channel.port2.postMessage(null)
        })
      }
    }
    try {
      pick('first.csv')
      await commits()
      expect(noticeText()).toBe('first.csv: refused')

      vi.advanceTimersByTime(5000)
      pick('second.csv')
      await commits()
      expect(noticeText()).toBe('second.csv: refused')

      // The first sentence's time is over; the second one has its own left.
      vi.advanceTimersByTime(1500)
      await commits()
      expect(noticeText()).toBe('second.csv: refused')

      vi.advanceTimersByTime(5000)
      await commits()
      expect(noticeText()).toBe('')
    } finally {
      vi.useRealTimers()
    }
  })
})

describe('a host placeholder on the composer', () => {
  const HOST = 'Fragen Sie nach diesem Projekt, seinen Dokumenten oder den Beteiligten.'

  /** What the stylesheet renders as the empty field's text (`.token-input.is-empty::before`). */
  function shown(field: HTMLElement) {
    return field.getAttribute('data-placeholder')
  }

  it('stands in the idle field in place of the framework wording', async () => {
    const { field } = await mount({ placeholder: HOST })

    expect(shown(field)).toBe(HOST)
    expect(field.getAttribute('aria-label')).toBe(HOST)
  })

  it('replaces the "@" variant as well', async () => {
    const { field } = await mount({
      placeholder: HOST,
      referenceCandidates: () => [],
    })

    expect(shown(field)).toBe(HOST)
    expect(shown(field)).not.toBe(bundle('en').askAnythingWithAt)
  })

  it('gives way to the framework wording while the agent works', async () => {
    const { field } = await mount({ placeholder: HOST, busy: true })

    expect(shown(field)).toBe(bundle('en').typeNext)
  })

  it('leaves the framework wording alone when the host states none', async () => {
    const { field } = await mount()

    expect(shown(field)).toBe(bundle('en').askAnything)
  })
})

/** A click, as the browser delivers it: the button pressed takes the focus first. */
function click(element: Element) {
  if (element instanceof HTMLElement) element.focus()
  element.dispatchEvent(new window.MouseEvent('click', { bubbles: true }))
}

/** A key on the focused element, as the browser delivers it. */
function pressKey(key: string) {
  const target = document.activeElement ?? document.body
  target.dispatchEvent(new window.KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }))
}

/** Types `text` into an input, as React learns of it. */
function type(input: HTMLInputElement, text: string) {
  const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value')!.set!
  setter.call(input, text)
  input.dispatchEvent(new window.Event('input', { bubbles: true }))
}

/** The trigger of the "+" menu. */
function plusTrigger(): HTMLButtonElement {
  return buttonNamed(mounted!.container, mounted!.labels.plusMenuLabel)!
}

/** The trigger of the model menu, named by the model it shows; `null` while none is offered. */
function modelTrigger(): HTMLButtonElement | null {
  return buttonMatching(mounted!.container, new RegExp(`^${mounted!.labels.model}: `))
}

/** The texts of the status announcements in the composer. */
function statusTexts(): string[] {
  return Array.from(mounted!.container.querySelectorAll('[role="status"]'), (element) => element.textContent ?? '')
}

/** The menu that is open; it stands in the body, over the page. */
function openedMenu(): HTMLElement | null {
  return document.querySelector<HTMLElement>('[role="menu"]')
}

/** Opens the menu of the given trigger, the focus on the trigger as after a press. */
async function openMenu(trigger: HTMLElement | null) {
  click(trigger!)
  await eventually(() => expect(openedMenu()).not.toBeNull())
}

/** The search field of the "+" menu. */
function searchField(): HTMLInputElement {
  return openedMenu()!.querySelector<HTMLInputElement>('input')!
}

/** The way back of the page shown. */
function wayBack(): HTMLElement | null {
  return document.querySelector<HTMLElement>('[role="menu"] .tl-menu__item--back')
}

/** The name a screen reader gives an element: its text without what is hidden from it. */
function accessibleName(element: Element): string {
  const copy = element.cloneNode(true) as Element
  copy.querySelectorAll('[aria-hidden="true"]').forEach((hidden) => hidden.remove())
  return (copy.textContent ?? '').replace(/\s+/g, ' ').trim()
}

/** The description of an element, the text of the elements its `aria-describedby` names. */
function description(element: Element): string {
  return (element.getAttribute('aria-describedby') ?? '')
    .split(' ')
    .filter(Boolean)
    .map((id) => document.getElementById(id)?.textContent ?? '')
    .join(' ')
}

/** The entry of the open menu whose label is `label`, if it shows one. */
function menuEntry(label: string): HTMLElement | null {
  return (
    Array.from(openedMenu()?.querySelectorAll<HTMLElement>('[role^="menuitem"]') ?? []).find(
      (item) => item.querySelector('.tl-menu__label')?.textContent === label,
    ) ?? null
  )
}

/** The entry of the open menu whose label is `label`, once the menu shows it. */
async function entry(label: string): Promise<HTMLElement> {
  await eventually(() => expect(menuEntry(label)).not.toBeNull())
  return menuEntry(label)!
}

/**
 * The "@" list of the composer (#30674): the part Listbox at the input, which keeps the focus. The input is a combobox
 * naming the list and the entry the arrows moved to, so that a screen reader says the suggestion.
 */
describe('the "@" list', () => {
  const candidates: ReferenceCandidate[] = [
    {
      id: 'doc-1',
      label: 'Konzept.docx',
      hint: 'Dokumente',
      token: { kind: 'document', id: 'doc-1', label: 'Konzept.docx', location: '', text: '' },
    },
    {
      id: 'doc-2',
      label: 'Konzept-alt.docx',
      token: { kind: 'document', id: 'doc-2', label: 'Konzept-alt.docx', location: '', text: '' },
    },
  ]

  function list(): HTMLElement | null {
    return document.querySelector<HTMLElement>('[role="listbox"]')
  }

  function options(): HTMLElement[] {
    return Array.from(document.querySelectorAll<HTMLElement>('[role="listbox"] [role="option"]'))
  }

  it('makes the input a combobox naming the list and its active entry', async () => {
    const { field } = await mount({ referenceCandidates: () => candidates })
    expect(field.getAttribute('role')).toBe('combobox')
    expect(field.getAttribute('aria-expanded')).toBe('false')
    expect(field.hasAttribute('aria-controls')).toBe(false)

    await burst(field, '@')
    await eventually(() => expect(options().length).toBe(2))
    expect(field.getAttribute('aria-expanded')).toBe('true')
    expect(field.getAttribute('aria-autocomplete')).toBe('list')
    expect(field.getAttribute('aria-controls')).toBe(list()!.id)
    expect(field.getAttribute('aria-activedescendant')).toBe(options()[0].id)
    expect(options()[0].getAttribute('aria-selected')).toBe('true')

    field.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true, cancelable: true }))
    await eventually(() => expect(field.getAttribute('aria-activedescendant')).toBe(options()[1].id))
    expect(options()[1].getAttribute('aria-selected')).toBe('true')
  })

  it('describes a suggestion by its hint', async () => {
    const { field } = await mount({ referenceCandidates: () => candidates })
    await burst(field, '@')
    await eventually(() => expect(options().length).toBe(2))

    const described = options()[0]
    const hint = document.getElementById(described.getAttribute('aria-describedby') ?? '')
    expect(hint?.textContent).toBe('Dokumente')
    expect(options()[1].hasAttribute('aria-describedby')).toBe(false)
  })

  it('closes on Escape, and the input says so', async () => {
    const { field } = await mount({ referenceCandidates: () => candidates })
    await burst(field, '@')
    await eventually(() => expect(list()).not.toBeNull())

    field.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }))
    await eventually(() => expect(list()).toBeNull())
    expect(field.getAttribute('aria-expanded')).toBe('false')
    expect(field.hasAttribute('aria-activedescendant')).toBe(false)
  })

  it('leaves the input a multi-line text box where the host offers nothing to reference', async () => {
    const { field } = await mount()
    expect(field.getAttribute('role')).toBe('textbox')
    expect(field.getAttribute('aria-multiline')).toBe('true')
    expect(field.hasAttribute('aria-expanded')).toBe(false)
  })
})

/**
 * What a row of the "+" menu tells the person reading it (#635).
 *
 * A row's hint used to end in an ellipsis wherever it did not fit beside the row's value, and there
 * was nothing - no tooltip, no description - to read the rest in. The menu's real texts are short
 * enough today, so these rows carry an agent summary of the length an installation may author: the
 * whole sentence must be in the row, and it must be the row's accessible description, apart from
 * its name, which is the label and the value.
 */
describe('a row of the "+" menu', () => {
  const SUMMARY =
    'Prüft eingehende Rechnungen gegen die Bestellungen des Projekts, markiert Abweichungen bei Menge, ' +
    'Preis und Lieferdatum und schlägt für jede Abweichung eine Rückfrage an den Lieferanten vor.'

  const agents = [
    { name: 'assistant', label: 'Albert' },
    { name: 'invoices', label: 'Rechnungsprüfung', summary: SUMMARY },
  ]

  it('describes an agent by its whole summary, however long it is', async () => {
    await mount({ agents, labels: bundle('de') })
    await openMenu(plusTrigger())
    click(await entry('Agent'))

    const invoices = await entry('Rechnungsprüfung')
    expect(accessibleName(invoices)).toBe('Rechnungsprüfung')
    expect(description(invoices)).toBe(SUMMARY)
    expect(invoices.textContent).toContain(SUMMARY)
  })

  it('names a setting by its label and value and describes it by its hint', async () => {
    const de = bundle('de')
    await mount({ agents, labels: de, traceMode: 'summary' })
    await openMenu(plusTrigger())

    const trace = await entry(de.traceLevel)
    expect(accessibleName(trace)).toBe(`${de.traceLevel} ${de.traceSummary}`)
    expect(description(trace)).toBe(de.traceHint)
  })

  it('gives a row without a hint no description', async () => {
    await mount({ agents })
    await openMenu(plusTrigger())
    click(await entry('Agent'))

    const albert = await entry('Albert')
    expect(albert.hasAttribute('aria-describedby')).toBe(false)
  })
})

/** The entry of the "+" menu that uploads a file says which files a message of the conversation may carry. */
describe('the hint of the upload entry', () => {
  const MODEL_READABLE = {
    accept: 'image/png,application/pdf',
    types: ['image/png', 'application/pdf'],
    typeNames: ['PNG', 'PDF'],
    maxFiles: 5,
    maxFileSize: 0,
    maxMessageSize: 0,
  }

  async function hint(language: 'de' | 'en', attachmentPolicy: unknown): Promise<string> {
    const labels = bundle(language)
    await mount({ labels, attachmentsEnabled: true, attachmentPolicy })
    await openMenu(plusTrigger())
    return description(await entry(labels.uploadFile))
  }

  it('names the types and the number of files', async () => {
    expect(await hint('de', MODEL_READABLE)).toBe('PNG, PDF, bis zu 5 Dateien')
  })

  it('names a single file as one', async () => {
    expect(await hint('de', { ...MODEL_READABLE, maxFiles: 1 })).toBe('PNG, PDF, 1 Datei')
  })

  it('names only the number where every type is allowed', async () => {
    const all = { ...MODEL_READABLE, accept: '', types: ['*/*'], typeNames: [] }
    expect(await hint('en', all)).toBe('Up to 5 files')
  })

  it('is absent while the policy is not known', async () => {
    expect(await hint('en', null)).toBe('')
    expect(menuEntry(bundle('en').uploadFile)!.hasAttribute('aria-describedby')).toBe(false)
  })

  it('follows the policy of the conversation shown', async () => {
    expect(await hint('en', MODEL_READABLE)).toBe('PNG, PDF, up to 5 files')

    const attachmentPolicy = { ...MODEL_READABLE, types: ['text/csv'], typeNames: ['CSV'], maxFiles: 2 }
    mounted!.root.render(
      React.createElement(Composer, baseProps({ attachmentsEnabled: true, attachmentPolicy }) as never),
    )

    await eventually(() =>
      expect(description(menuEntry(bundle('en').uploadFile)!)).toBe('CSV, up to 2 files'),
    )
  })
})

/** The button that answered a card goes with the card; the user goes on in the message box. */
describe('the focus after a card is answered', () => {
  const approval = {
    type: 'approval_request' as const, id: 'a1', approvalRequestId: 'a1', toolCallId: 't1', toolName: 'editText',
    argsJson: '{}', displayReason: '', outcome: 'pending' as const, timestamp: 0,
  }

  /** Presses the button that refuses the call; the conversation then takes the card away. */
  async function refuse(before: () => void = () => undefined, onRespond: () => Promise<void> = async () => undefined) {
    const labels = bundle('en')
    let props: Record<string, unknown> = {}
    const dispatch = () => mounted!.root.render(React.createElement(Composer, baseProps({ ...props, pendingApprovals: [] }) as never))
    props = { onRespond, dispatch }
    await mount({ ...props, pendingApprovals: [approval] })
    const button = buttonNamed(mounted!.container, labels.deny)!
    button.focus()
    button.click()
    before()
  }

  const field = () => mounted!.container.querySelector<HTMLElement>('.token-input')!

  it('is in the message box', async () => {
    await refuse()
    await eventually(() => expect(mounted!.container.querySelector('.prompt-card')).toBeNull())
    await eventually(() => expect(document.activeElement).toBe(field()))
  })

  it('opens no keyboard on a touch device', async () => {
    vi.stubGlobal('matchMedia', (query: string) => ({ matches: query.includes('pointer: coarse') }))
    try {
      await refuse()
      await eventually(() => expect(document.activeElement).toBe(mounted!.container.querySelector('.composer-surface')))
    } finally {
      vi.unstubAllGlobals()
    }
  })

  it('stays where the user has moved it meanwhile', async () => {
    const elsewhere = document.createElement('input')
    document.body.append(elsewhere)
    try {
      await refuse(() => elsewhere.focus())
      await eventually(() => expect(mounted!.container.querySelector('.prompt-card')).toBeNull())
      expect(document.activeElement).toBe(elsewhere)
    } finally {
      elsewhere.remove()
    }
  })

  it('stays at the card when the answer did not arrive', async () => {
    await refuse(undefined, async () => {
      throw new Error('offline')
    })
    await new Promise((resolve) => setTimeout(resolve, 20))
    expect(mounted!.container.querySelector('.prompt-card')).not.toBeNull()
    expect(document.activeElement).not.toBe(field())
  })
})

describe('the chips above the composer', () => {
  /* A subagent that waits for the user's answer is said first, before the working chip (#776). */
  it('says how many subagents wait for the user', async () => {
    const question = {
      type: 'interaction_request' as const, id: 'q1', requestId: 'r1', question: 'Welches Jahr?',
      timestamp: 0, askedBy: { subagentId: 'sa-1', agent: 'researcher' },
    }
    const leadQuestion = { ...question, id: 'q2', requestId: 'r2', askedBy: undefined }
    await mount({ pendingQuestions: [question, leadQuestion] })
    expect(statusTexts()).toContain('1 waiting for you')
  })

  it('says nothing while no subagent waits', async () => {
    await mount()
    expect(statusTexts().some((text) => text.includes('waiting for you'))).toBe(false)
  })
})

/**
 * The draft a host holds once the message has gone (#946).
 *
 * A conversation can go away right after a send: when the run opens a document, the window follows
 * to the document page and the dock's conversation unmounts, dropping whatever report is still
 * waiting for the pause. If the empty field after the send were only an ordinary report, the host
 * would keep the sent sentence as the draft and put it into the next page's composer.
 */
describe('the draft after a send', () => {
  it('reaches the host at once, so a conversation that goes away keeps no sent text', async () => {
    const published: string[] = []
    // Wired as `chat-conversation.tsx` wires it, including the cancel on unmount.
    const reporter = createDraftReporter((text) => published.push(text))
    let sent = ''
    const { field } = await mount({
      onDraft: (text: string, settled: boolean) =>
        settled ? reporter.flush(text) : reporter.report(text),
      onSend: async (text: string) => {
        sent = text
        return true
      },
    })

    await burst(field, 'Lege das Dokument an.')
    field.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    // The send has answered and React has committed the empty field; the pause has not run out.
    await eventually(() => expect(published[published.length - 1]).toBe(''))
    reporter.cancel()
    mounted?.root.unmount()
    mounted = null
    await new Promise((resolve) => setTimeout(resolve, 400))

    expect(sent).toBe('Lege das Dokument an.')
    expect(published[published.length - 1]).toBe('')
  })
})

describe('the model menu', () => {
  const models = [{ id: 'claude-sonnet-4-6', provider: 'anthropic' }]

  it('is offered while there is a model to choose', async () => {
    await mount({ models, model: 'claude-sonnet-4-6' })
    expect(modelTrigger()).not.toBeNull()
  })

  it('stays away while no model is offered, e.g. no provider has its credentials', async () => {
    await mount({ models: [] })
    expect(modelTrigger()).toBeNull()
  })
})

/**
 * The Enter that ends the composition of an input method (#30487).
 *
 * A person who types with an input method - for Japanese, say - ends a composition with Enter. That
 * Enter is the input method's: it neither sends the message nor takes a reference from the "@" list.
 * The next Enter does.
 */
describe('the Enter that ends a composition', () => {
  /** How a browser reports that Enter: the composition ends before or after its keydown. */
  const FORMS: [string, { endsFirst: boolean; keyCode: number; isComposing: boolean }][] = [
    ['during the composition, as Chromium and Firefox report it', { endsFirst: false, keyCode: 229, isComposing: true }],
    ['during the composition, with the key code of Enter', { endsFirst: false, keyCode: 13, isComposing: true }],
    ['after the end of the composition, as Safari reports it', { endsFirst: true, keyCode: 229, isComposing: false }],
  ]

  function endWithEnter(field: HTMLElement, form: { endsFirst: boolean; keyCode: number; isComposing: boolean }) {
    const end = () => field.dispatchEvent(new window.CompositionEvent('compositionend', { bubbles: true }))
    if (form.endsFirst) end()
    field.dispatchEvent(
      new window.KeyboardEvent('keydown', {
        key: 'Enter',
        code: 'Enter',
        keyCode: form.keyCode,
        isComposing: form.isComposing,
        bubbles: true,
        cancelable: true,
      }),
    )
    if (!form.endsFirst) end()
  }

  function pressEnter(field: HTMLElement) {
    field.dispatchEvent(
      new window.KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true, cancelable: true }),
    )
  }

  it.each(FORMS)('sends nothing when it comes %s; the next Enter sends', async (_form, form) => {
    const sent: string[] = []
    const { field } = await mount({
      onSend: async (text: string) => {
        sent.push(text)
        return true
      },
    })

    field.dispatchEvent(new window.CompositionEvent('compositionstart', { bubbles: true }))
    await burst(field, '日本語の文章')
    endWithEnter(field, form)
    await settle()

    expect(sent).toEqual([])

    pressEnter(field)
    await eventually(() => expect(sent).toEqual(['日本語の文章']))
  })

  it.each(FORMS)('takes no reference when it comes %s; the next Enter takes it', async (_form, form) => {
    const candidate: ReferenceCandidate = {
      id: 'doc-1',
      label: 'Konzept.docx',
      token: { kind: 'document', id: 'doc-1', label: 'Konzept.docx', location: '', text: '' },
    }
    const { field } = await mount({
      referenceCandidates: (query: string) =>
        'konzept.docx'.includes(query.toLocaleLowerCase()) ? [candidate] : [],
    })

    await burst(field, '@')
    field.dispatchEvent(new window.CompositionEvent('compositionstart', { bubbles: true }))
    await burst(field, 'Konz')
    await eventually(() => expect(document.querySelector('[role="listbox"] [role="option"]')).toBeTruthy())
    endWithEnter(field, form)
    await settle()

    expect(field.querySelectorAll('.ref-token').length).toBe(0)

    pressEnter(field)
    await eventually(() => expect(field.querySelectorAll('.ref-token').length).toBe(1))
  })
})

/**
 * Escape in a menu of the composer, inside a surface that Escape closes itself - the panel of the
 * chat dock (#30668).
 *
 * The open menu is a keyboard scope above the panel's: Escape leaves a page for the first level of the menu,
 * closes the menu from its root and hands the focus back to the button that opened it, and only the
 * Escape after that reaches the panel.
 */
describe('Escape in a menu of the composer', () => {
  const models = [{ id: 'claude-sonnet-4-6', provider: 'anthropic' }]

  /** How often Escape reached the surface around the composer. */
  let closed = 0
  const closeSurface = () => {
    closed++
  }

  afterEach(() => {
    closed = 0
  })

  it('closes the "+" menu and leaves the surface around it open; the next Escape closes the surface', async () => {
    await mount({}, closeSurface)
    await openMenu(plusTrigger())

    pressKey('Escape')
    await eventually(() => expect(openedMenu()).toBeNull())
    expect(closed).toBe(0)
    expect(document.activeElement).toBe(plusTrigger())

    pressKey('Escape')
    expect(closed).toBe(1)
  })

  it('goes back from a page of the "+" menu to its first level and keeps the menu open', async () => {
    await mount({ agents: [{ name: 'assistant', label: 'Albert' }] }, closeSurface)
    await openMenu(plusTrigger())
    click(await entry(bundle('en').agent))
    await eventually(() => expect(wayBack()).not.toBeNull())

    pressKey('Escape')
    await eventually(() => expect(wayBack()).toBeNull())
    expect(openedMenu()).not.toBeNull()
    expect(closed).toBe(0)

    pressKey('Escape')
    await eventually(() => expect(openedMenu()).toBeNull())
    expect(closed).toBe(0)
  })

  it('closes the model menu and leaves the surface around it open; the next Escape closes the surface', async () => {
    await mount({ models, model: 'claude-sonnet-4-6' }, closeSurface)
    await openMenu(modelTrigger())

    pressKey('Escape')
    await eventually(() => expect(openedMenu()).toBeNull())
    expect(closed).toBe(0)
    expect(document.activeElement).toBe(modelTrigger())

    pressKey('Escape')
    expect(closed).toBe(1)
  })

  it('goes back from a page of the model menu to its first level and keeps the menu open', async () => {
    await mount({ models, model: 'claude-sonnet-4-6' }, closeSurface)
    await openMenu(modelTrigger())
    click(await entry(bundle('en').model))
    await eventually(() => expect(wayBack()).not.toBeNull())

    pressKey('Escape')
    await eventually(() => expect(wayBack()).toBeNull())
    expect(openedMenu()).not.toBeNull()
    expect(closed).toBe(0)
  })
})

/**
 * The focus in the menus of the composer (#30674).
 *
 * The "+" menu and the model menu are the menus of the UI: the focus goes into a menu when it opens, into a page when
 * it opens, back to the row of a page when going back from it, and back to the trigger when the menu closes - never
 * to the document, from where the next Tab would start at the top of the page.
 */
describe('the focus in a menu of the composer', () => {
  const en = bundle('en')

  // jsdom lays nothing out; a menu only moves the focus to entries that are rendered.
  let originalGetClientRects: typeof Element.prototype.getClientRects
  beforeAll(() => {
    originalGetClientRects = Element.prototype.getClientRects
    Element.prototype.getClientRects = function () {
      return [{}] as unknown as DOMRectList
    }
  })
  afterAll(() => {
    Element.prototype.getClientRects = originalGetClientRects
  })
  const models = [
    { id: 'claude-sonnet-4-6', provider: 'anthropic', contextWindow: 200_000 },
    { id: 'claude-opus-5', provider: 'anthropic' },
  ]
  const agents = [
    { name: 'assistant', label: 'Albert' },
    { name: 'invoices', label: 'Rechnungsprüfung' },
  ]

  it('is in the search field when the "+" menu opens', async () => {
    await mount({ agents })
    await openMenu(plusTrigger())
    expect(document.activeElement).toBe(searchField())
  })

  it('goes to the first entry with ArrowDown from the search field, and on with ArrowDown', async () => {
    await mount({ agents, attachmentsEnabled: true })
    await openMenu(plusTrigger())

    pressKey('ArrowDown')
    expect(document.activeElement).toBe(await entry(en.uploadFile))
    pressKey('ArrowDown')
    expect(document.activeElement).toBe(await entry(en.agent))
  })

  it('is on the entry in force when a page opens by a click', async () => {
    await mount({ models, model: 'claude-opus-5' })
    await openMenu(plusTrigger())
    click(await entry(en.model))

    await eventually(() => expect(document.activeElement).toBe(menuEntry('Claude Opus 5')))
    expect(menuEntry('Claude Opus 5')!.getAttribute('aria-current')).toBe('true')
  })

  it('is on the entry in force when a page opens with ArrowRight', async () => {
    await mount({ agents, agent: 'invoices' })
    await openMenu(plusTrigger())
    const row = await entry(en.agent)
    row.focus()

    pressKey('ArrowRight')
    await eventually(() => expect(document.activeElement).toBe(menuEntry('Rechnungsprüfung')))
  })

  it('is on the row of the page when going back by the way back, by ArrowLeft and by Escape', async () => {
    await mount({ agents })
    await openMenu(plusTrigger())
    const row = () => menuEntry(en.agent)

    click(row()!)
    await eventually(() => expect(wayBack()).not.toBeNull())
    click(wayBack()!)
    await eventually(() => expect(document.activeElement).toBe(row()))

    pressKey('ArrowRight')
    await eventually(() => expect(wayBack()).not.toBeNull())
    pressKey('ArrowLeft')
    await eventually(() => expect(document.activeElement).toBe(row()))

    pressKey('ArrowRight')
    await eventually(() => expect(wayBack()).not.toBeNull())
    pressKey('Escape')
    await eventually(() => expect(document.activeElement).toBe(row()))
    expect(openedMenu()).not.toBeNull()
  })

  it('goes back to the trigger when a model is chosen in the "+" menu', async () => {
    const chosen: string[] = []
    await mount({ models, model: 'claude-opus-5', onModel: (id: string) => chosen.push(id) })
    await openMenu(plusTrigger())
    click(await entry(en.model))
    click(await entry('Claude Sonnet 4.6'))

    await eventually(() => expect(openedMenu()).toBeNull())
    expect(chosen).toEqual(['claude-sonnet-4-6'])
    expect(document.activeElement).toBe(plusTrigger())
  })

  it('is on the first entry of the model menu when it opens, on the model in force on its page, on the trigger after a choice', async () => {
    const chosen: string[] = []
    await mount({ models, model: 'claude-opus-5', onModel: (id: string) => chosen.push(id) })
    await openMenu(modelTrigger())
    expect(document.activeElement).toBe(await entry(en.model))

    pressKey('ArrowRight')
    await eventually(() => expect(document.activeElement).toBe(menuEntry('Claude Opus 5')))
    pressKey('ArrowUp')
    expect(document.activeElement).toBe(menuEntry('Claude Sonnet 4.6'))
    click(document.activeElement!)

    await eventually(() => expect(openedMenu()).toBeNull())
    expect(chosen).toEqual(['claude-sonnet-4-6'])
    expect(document.activeElement).toBe(modelTrigger())
  })

  it('stays in the search field while a term is typed, which lists the hits', async () => {
    await mount({ models, model: 'claude-opus-5' })
    await openMenu(plusTrigger())
    type(searchField(), 'opus')

    await eventually(() => expect(menuEntry('Claude Opus 5')).not.toBeNull())
    expect(document.activeElement).toBe(searchField())
    expect(menuEntry('Claude Sonnet 4.6')).toBeNull()

    pressKey('ArrowDown')
    expect(document.activeElement).toBe(menuEntry('Claude Opus 5'))
  })

  it('finds an effort level by the label it shows, not only by its identifier', async () => {
    await mount({ labels: bundle('de'), effortLevels: ['low', 'medium', 'high'], effort: 'medium' })
    await openMenu(plusTrigger())
    type(searchField(), 'lang')

    await eventually(() => expect(menuEntry('Lang')).not.toBeNull())
    expect(menuEntry('Kurz')).toBeNull()

    type(searchField(), 'high')
    await eventually(() => expect(menuEntry('Lang')).not.toBeNull())
  })

  it('offers the default of the agent in front of the levels, and marks it while nothing is chosen', async () => {
    const onEffort = vi.fn()
    const labels = bundle('en')
    await mount({
      labels,
      agents: [{ name: 'assistant', reasoningEffort: 'xhigh' }],
      effortLevels: ['none', 'minimal', 'xhigh'],
      onEffort,
    })
    await openMenu(plusTrigger())
    expect(menuEntry('Off')).toBeNull()
    type(searchField(), 'def')
    await eventually(() => expect(menuEntry('Default')).not.toBeNull())
    expect(menuEntry('Default')!.textContent).toContain(labels.effortOfAgent('Very high'))
    expect(menuEntry('Default')!.getAttribute('aria-current')).toBe('true')

    click(menuEntry('Default')!)
    expect(onEffort).toHaveBeenCalledWith('')
  })

  it('names the default of the model where the agent has none, and marks the chosen level', async () => {
    const labels = bundle('en')
    await mount({ labels, effortLevels: ['none', 'xhigh'], effort: 'xhigh' })
    await openMenu(plusTrigger())
    type(searchField(), 'def')
    await eventually(() => expect(menuEntry('Default')).not.toBeNull())
    expect(menuEntry('Default')!.textContent).toContain(labels.effortOfModel)
    expect(menuEntry('Default')!.getAttribute('aria-current')).not.toBe('true')

    type(searchField(), 'very')
    await eventually(() => expect(menuEntry('Very high')).not.toBeNull())
    expect(menuEntry('Very high')!.getAttribute('aria-current')).toBe('true')
  })

  it('says that nothing matches a term no entry has', async () => {
    await mount({ labels: bundle('de'), effortLevels: ['low', 'medium', 'high'], effort: 'medium' })
    await openMenu(plusTrigger())
    type(searchField(), 'xyzzy')

    await eventually(() => expect(openedMenu()!.textContent).toContain(bundle('de').nothingMatches('xyzzy')))
    expect(openedMenu()!.querySelector('[role^="menuitem"]')).toBeNull()
  })

  it('leaves Home and End to the search field', async () => {
    await mount({ agents })
    await openMenu(plusTrigger())

    pressKey('End')
    expect(document.activeElement).toBe(searchField())
  })

  it('marks the alternatives as menu entries and the MCP servers as switches', async () => {
    await mount({
      mcp: true,
      mcpServers: [
        { name: 'files', status: 'connected' },
        { name: 'web', status: 'disconnected' },
      ],
      selectedMcp: ['files'],
    })
    await openMenu(plusTrigger())
    expect((await entry(en.mcpServers)).getAttribute('role')).toBe('menuitem')
    click(await entry(en.mcpServers))

    const files = await entry('files')
    expect(files.getAttribute('role')).toBe('menuitemcheckbox')
    expect(files.getAttribute('aria-checked')).toBe('true')
    expect(menuEntry('web')!.getAttribute('aria-checked')).toBe('false')
  })
})
