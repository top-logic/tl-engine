// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest'
import { EscapeToClose, KeyboardScopeProvider, React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { Composer } from './composer'
import { bundle } from './i18n'
import type { ReferenceCandidate } from './extensions'
import { createDraftReporter } from './draft'
import { eventually } from '../test/eventually'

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
    connection: 'open',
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

let mounted: { root: Root; container: HTMLElement; off: () => void } | null = null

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
  mounted = { root, container, off: () => window.removeEventListener('error', onError) }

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
    const chip = () =>
      Array.from(document.querySelectorAll('.overlay-chip')).find(
        (element) => element.textContent?.includes(bundle('en').improvePrompt),
      )

    await burst(field, 'Fasse den Bericht zusammen.')
    expect(chip()).toBeUndefined()

    await new Promise((resolve) => setTimeout(resolve, 900))
    expect(chip()).toBeTruthy()

    await burst(field, ' Kurz.')
    expect(chip()).toBeUndefined()
    expect(errors).toEqual([])
  })

  /** The chip that starts an improvement, once the pause after typing has shown it. */
  async function improveChip(): Promise<HTMLButtonElement> {
    const find = () =>
      Array.from(document.querySelectorAll<HTMLButtonElement>('.overlay-chip')).find(
        (element) => element.textContent?.includes(bundle('en').improvePrompt),
      )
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
    const cancel = Array.from(document.querySelectorAll<HTMLButtonElement>('.overlay-chip')).find((element) =>
      element.textContent?.includes(bundle('en').improving),
    )
    cancel!.click()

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
    await eventually(() => expect(document.querySelector('.mention-popover button')).toBeTruthy())

    const option = document.querySelector('.mention-popover button') as HTMLButtonElement
    // The row takes the candidate on mousedown, so the editor keeps its caret.
    option.dispatchEvent(new window.MouseEvent('mousedown', { bubbles: true, cancelable: true }))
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

  function click(element: Element) {
    element.dispatchEvent(new window.MouseEvent('click', { bubbles: true }))
  }

  /** The text the ids of an `aria-labelledby` / `aria-describedby` point at, as a screen reader joins it. */
  function referenced(row: Element, attribute: string): string {
    return (row.getAttribute(attribute) ?? '')
      .split(' ')
      .filter(Boolean)
      .map((id) => document.getElementById(id)?.textContent ?? '')
      .join(' ')
  }

  function rows(): HTMLElement[] {
    return Array.from(mounted!.container.querySelectorAll<HTMLElement>('.plus-popover .plus-row'))
  }

  async function openMenu() {
    click(mounted!.container.querySelector('.plus-trigger')!)
    await eventually(() => expect(rows().length).toBeGreaterThan(0))
  }

  /** The row named `name`, once the menu shows it. */
  async function row(name: string): Promise<HTMLElement> {
    await eventually(() => expect(rows().find((item) => referenced(item, 'aria-labelledby') === name)).toBeTruthy())
    return rows().find((item) => referenced(item, 'aria-labelledby') === name)!
  }

  it('describes an agent by its whole summary, however long it is', async () => {
    await mount({ agents, labels: bundle('de') })
    await openMenu()
    click(rows().find((item) => referenced(item, 'aria-labelledby').startsWith('Agent'))!)

    const invoices = await row('Rechnungsprüfung')
    expect(referenced(invoices, 'aria-describedby')).toBe(SUMMARY)
    expect(invoices.textContent).toContain(SUMMARY)
  })

  it('names a setting by its label and value and describes it by its hint', async () => {
    const de = bundle('de')
    await mount({ agents, labels: de, traceMode: 'summary' })
    await openMenu()

    const trace = rows().find((row) => referenced(row, 'aria-labelledby').startsWith(de.traceLevel))!
    expect(referenced(trace, 'aria-labelledby')).toBe(`${de.traceLevel} ${de.traceSummary}`)
    expect(referenced(trace, 'aria-describedby')).toBe(de.traceHint)
  })

  it('gives a row without a hint no description', async () => {
    await mount({ agents })
    await openMenu()
    click(rows().find((item) => referenced(item, 'aria-labelledby').startsWith('Agent'))!)

    const albert = await row('Albert')
    expect(albert.hasAttribute('aria-describedby')).toBe(false)
  })
})

describe('the chips above the composer', () => {
  /* A subagent that waits for the user's answer is said first, before the working chip (#776). */
  it('says how many subagents wait for the user', async () => {
    const question = {
      type: 'interaction_request' as const, id: 'q1', requestId: 'r1', question: 'Welches Jahr?', answered: false,
      timestamp: 0, askedBy: { subagentId: 'sa-1', agent: 'researcher' },
    }
    const leadQuestion = { ...question, id: 'q2', requestId: 'r2', askedBy: undefined }
    await mount({ pendingQuestions: [question, leadQuestion] })
    const chip = mounted!.container.querySelector('.overlay-chip.is-waiting')
    expect(chip?.textContent).toBe('1 waiting for you')
  })

  it('says nothing while no subagent waits', async () => {
    await mount()
    expect(mounted!.container.querySelector('.overlay-chip.is-waiting')).toBeNull()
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

  function trigger(): HTMLElement | null {
    return mounted!.container.querySelector<HTMLElement>('.model-trigger')
  }

  it('is offered while there is a model to choose', async () => {
    await mount({ models, model: 'claude-sonnet-4-6' })
    expect(trigger()).not.toBeNull()
  })

  it('stays away while no model is offered, e.g. no provider has its credentials', async () => {
    await mount({ models: [] })
    expect(trigger()).toBeNull()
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
    await eventually(() => expect(document.querySelector('.mention-popover button')).toBeTruthy())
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
 * The open menu is a keyboard scope above the panel's: Escape leaves a sub-pane for the menu's root,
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

  function click(element: Element) {
    element.dispatchEvent(new window.MouseEvent('click', { bubbles: true }))
  }

  /** Escape on the focused element, as the browser delivers it. */
  function pressEscape() {
    const target = document.activeElement ?? document.body
    target.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }))
  }

  function query<T extends Element = HTMLElement>(selector: string): T | null {
    return mounted!.container.querySelector<T>(selector as never) as T | null
  }

  /** The row of the open menu whose label starts with `label`. */
  function rowLabelled(popover: string, label: string): HTMLElement {
    return Array.from(mounted!.container.querySelectorAll<HTMLElement>(`${popover} .plus-row`)).find((row) =>
      (row.textContent ?? '').startsWith(label),
    )!
  }

  it('closes the "+" menu and leaves the surface around it open; the next Escape closes the surface', async () => {
    await mount({}, closeSurface)
    click(query('.plus-trigger')!)
    await eventually(() => expect(query('.plus-popover')).not.toBeNull())

    pressEscape()
    await eventually(() => expect(query('.plus-popover')).toBeNull())
    expect(closed).toBe(0)
    expect(document.activeElement).toBe(query('.plus-trigger'))

    pressEscape()
    expect(closed).toBe(1)
  })

  it('goes back from a sub-pane of the "+" menu to its root and keeps the menu open', async () => {
    await mount({ agents: [{ name: 'assistant', label: 'Albert' }] }, closeSurface)
    click(query('.plus-trigger')!)
    await eventually(() => expect(query('.plus-popover')).not.toBeNull())
    click(rowLabelled('.plus-popover', bundle('en').agent))
    await eventually(() => expect(query('.plus-popover .plus-back')).not.toBeNull())

    pressEscape()
    await eventually(() => expect(query('.plus-popover .plus-back')).toBeNull())
    expect(query('.plus-popover')).not.toBeNull()
    expect(closed).toBe(0)

    pressEscape()
    await eventually(() => expect(query('.plus-popover')).toBeNull())
    expect(closed).toBe(0)
  })

  it('closes the model menu and leaves the surface around it open; the next Escape closes the surface', async () => {
    await mount({ models, model: 'claude-sonnet-4-6' }, closeSurface)
    click(query('.model-trigger')!)
    await eventually(() => expect(query('.model-popover')).not.toBeNull())

    pressEscape()
    await eventually(() => expect(query('.model-popover')).toBeNull())
    expect(closed).toBe(0)
    expect(document.activeElement).toBe(query('.model-trigger'))

    pressEscape()
    expect(closed).toBe(1)
  })

  it('goes back from a sub-pane of the model menu to its root and keeps the menu open', async () => {
    await mount({ models, model: 'claude-sonnet-4-6' }, closeSurface)
    click(query('.model-trigger')!)
    await eventually(() => expect(query('.model-popover')).not.toBeNull())
    click(rowLabelled('.model-popover', bundle('en').model))
    await eventually(() => expect(query('.model-popover .plus-back')).not.toBeNull())

    pressEscape()
    await eventually(() => expect(query('.model-popover .plus-back')).toBeNull())
    expect(query('.model-popover')).not.toBeNull()
    expect(closed).toBe(0)
  })
})
