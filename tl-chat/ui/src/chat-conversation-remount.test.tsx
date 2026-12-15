// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { TLChatConversation } from './chat-conversation'
import { chatStore, readBootstrap, type ChatStore } from './chat-store'
import { answerCommands, BACKGROUND_REPORT, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import type { CommandResponse } from 'tl-react-bridge'
import { bundle } from './i18n'
import { eventually } from '../test/eventually'

/**
 * A `<chat-conversation>` that is built anew shows what its `input` channel holds, even though the
 * store of its `chat-id` outlives the element and still shows, or is opening, the chat it showed last
 * (#30705, #30757). The channel is the selection: an empty one means "new chat", and one that names
 * another chat is not answered with the chat the store is leaving.
 *
 * The element is replaced by a new one in a single render, the way a `<switch>` builds its new case:
 * the new element joins the store of the `chat-id` before the old one leaves it, so the store and
 * what it shows stay.
 */

let root: Root | null = null
let container: HTMLElement | null = null
let serial = 0
let chatId = ''

/** The transcript loads that have not been answered yet, by session id. */
let heldLoads: Map<string, () => void>

/** Session ids whose transcript load waits until the test releases it. */
let holdLoadsOf: Set<string>

/** Session ids whose next transcript load is answered with an error, as by a control that is gone. */
let failLoadsOnce: Set<string>

/** Session ids whose transcript load has been answered, in order. */
let answeredLoads: string[]

/**
 * Lets every continuation of the answers given so far run.
 *
 * The answers of this test are promises without a timer behind them, so all that follows from them
 * is a chain of microtasks, and one task boundary is the point at which all of them have run.
 */
function drainMicrotasks(): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, 0))
}

function store(): ChatStore {
  return chatStore(chatId, readBootstrap({ chatId }))
}

/** Which element is on the page; a new value replaces it by a new one. */
let generation = 0

function render(selected: string): void {
  setTLState({ chatId, authenticated: true, language: 'de', selected })
  root!.render(React.createElement(TLChatConversation, { key: generation, controlId: 'c1', state: {} }))
}

/** Replaces the element by a new one that finds the channel holding `selected`. */
function rebuild(selected: string): void {
  generation += 1
  render(selected)
}

/**
 * Replaces the element by a new one that finds the channel holding `selected`, and waits until the
 * new one has followed the channel: the report of its busy state goes out after that.
 */
async function rebuildAndFollow(selected: string): Promise<void> {
  const reports = () => tlCommands().filter((command) => command.name === 'setBusy').length
  const before = reports()
  rebuild(selected)
  await eventually(() => expect(reports()).toBeGreaterThan(before))
}

/** Shows the given chat, and waits until it is open. */
async function show(sessionId: string): Promise<void> {
  render(sessionId)
  await eventually(() => expect(store().getState().sessionId).toBe(sessionId))
  await eventually(() => expect(field()).toBeTruthy())
}

function field(): HTMLElement {
  return container!.querySelector('.token-input') as HTMLElement
}

/** The text the editor shows, without the invisible tail it keeps for the caret. */
function shown(): string {
  return (field().textContent ?? '').replace(/​/g, '')
}

/** The user types `text` into the empty editor. */
function type(text: string): void {
  const el = field()
  el.focus()
  el.append(document.createTextNode(text))
  el.dispatchEvent(new window.InputEvent('input', { bubbles: true, data: text }))
}

/** The chats reported onto the channel, in order. */
function publishedSessions(): unknown[] {
  return tlCommands()
    .filter((command) => command.name === 'publishSession')
    .map((command) => command.args?.id)
}

/** How often the server was asked to open the given chat. */
function opensOf(sessionId: string): number {
  return tlCommands().filter(
    (command) => command.name === 'selectSession' && command.args?.sessionId === sessionId,
  ).length
}

/**
 * Holds the server's answer to the first request to open the given chat; the returned function
 * gives it. Every other request is answered at once.
 */
function holdFirstOpen(sessionId: string): (answer: CommandResponse | undefined) => void {
  let give: (answer: CommandResponse | undefined) => void = () => {}
  const held = new Promise<CommandResponse | undefined>((resolve) => {
    give = resolve
  })
  let first = true
  answerCommands(async (name, args) => {
    if (name !== 'selectSession') return { success: true }
    if (args?.sessionId === sessionId && first) {
      first = false
      return held
    }
    return { success: true, opened: true }
  })
  return (answer) => give(answer)
}

/** What a command resolves with when its control is not displayed any more: there is no reply. */
const CONTROL_GONE = undefined

/** How the server refuses to open a chat. */
const REFUSED = { success: true, opened: false }

beforeEach(() => {
  resetTLBridge()
  chatId = `remount-${++serial}`
  heldLoads = new Map()
  holdLoadsOf = new Set()
  failLoadsOnce = new Set()
  answeredLoads = []
  answerCommands(async (name) => (name === 'selectSession' ? { success: true, opened: true } : { success: true }))
  globalThis.fetch = vi.fn(async (url: string) => {
    const id = /key=session%2F([^&]+)/.exec(url)?.[1]
    if (id && holdLoadsOf.has(id)) await new Promise<void>((resolve) => heldLoads.set(id, resolve))
    if (id && failLoadsOnce.delete(id)) return { ok: false, status: 404, json: async () => ({}), text: async () => '' }
    const turnsJson = id
      ? JSON.stringify([{ id: `${id}-1`, userParts: [{ type: 'text', textData: { text: `Frage in ${id}` } }] }])
      : ''
    return {
      ok: true,
      status: 200,
      json: async () => {
        if (id) answeredLoads.push(id)
        return id ? { id, turnsJson, title: id } : {}
      },
    }
  }) as unknown as typeof fetch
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

describe('a conversation built with an empty selection channel', () => {
  it('(a) shows a new conversation although the store still shows the chat of the last element', async () => {
    await show('a')
    const kept = store()
    rebuild('')
    await eventually(() => expect(store().getState().sessionId).toBeNull())
    expect(store().getState().messages).toEqual([])
    expect(store()).toBe(kept)
  })

  it('(a) shows a new conversation although the store is still opening a chat', async () => {
    await show('a')
    holdLoadsOf.add('b')
    render('b')
    await eventually(() => expect(heldLoads.has('b')).toBe(true))
    rebuild('')
    await eventually(() => expect(store().getState().sessionId).toBeNull())
    heldLoads.get('b')!()
    // The load of the chat left behind lands after the new conversation, and must not bring it back.
    await eventually(() => expect(answeredLoads).toContain('b'))
    await drainMicrotasks()
    expect(store().getState().sessionId).toBeNull()
    expect(store().getState().messages).toEqual([])
  })

  it('(b) shows a new conversation when the channel is emptied while the element stays', async () => {
    await show('a')

    render('')
    await eventually(() => expect(store().getState().sessionId).toBeNull())
    expect(store().getState().messages).toEqual([])
  })

  it('(c) leaves an empty store alone', async () => {
    const newChat = vi.spyOn(store().actions, 'newChat')
    render('')
    await eventually(() => expect(field()).toBeTruthy())
    rebuild('')
    await eventually(() => expect(field()).toBeTruthy())
    expect(store().getState().sessionId).toBeNull()
    expect(newChat).not.toHaveBeenCalled()
  })

  it('(d) shows the chat the channel names', async () => {
    await show('a')
    const newChat = vi.spyOn(store().actions, 'newChat')
    rebuild('a')
    await eventually(() => expect(field()).toBeTruthy())
    expect(store().getState().sessionId).toBe('a')
    expect(store().getState().messages).not.toEqual([])
    expect(newChat).not.toHaveBeenCalled()
  })

  it('(e) keeps the draft of the new chat over the rebuild', async () => {
    render('')
    await eventually(() => expect(field()).toBeTruthy())
    type('Entwurf')
    await eventually(() => expect(shown()).toBe('Entwurf'))
    rebuild('')
    await eventually(() => expect(field()).toBeTruthy())
    await eventually(() => expect(shown()).toBe('Entwurf'))
  })

  it('(e) shows the draft of the new chat when it replaces the chat the store showed', async () => {
    render('')
    await eventually(() => expect(field()).toBeTruthy())
    type('Entwurf')
    await eventually(() => expect(shown()).toBe('Entwurf'))
    await show('a')
    expect(shown()).toBe('')
    rebuild('')
    await eventually(() => expect(store().getState().sessionId).toBeNull())
    await eventually(() => expect(shown()).toBe('Entwurf'))
  })
})

describe('a conversation built with another chat in its selection channel', () => {
  it('(f) shows the chat of the channel and never reports the one the store still shows', async () => {
    await show('a')
    await eventually(() => expect(publishedSessions()).toEqual(['a']))
    holdLoadsOf.add('b')

    rebuild('b')
    await eventually(() => expect(heldLoads.has('b')).toBe(true))
    expect(store().getState().sessionId).toBe('a')
    expect(publishedSessions()).toEqual(['a'])

    heldLoads.get('b')!()
    await eventually(() => expect(store().getState().sessionId).toBe('b'))
    await eventually(() => expect(publishedSessions()).toEqual(['a', 'b']))
    await eventually(() => expect(container!.textContent).toContain('Frage in b'))
  })
})

describe('a conversation whose control leaves the display while it opens a chat', () => {
  it('(g) is followed by the element built in its place, which opens the chat itself', async () => {
    await show('a')
    const answer = holdFirstOpen('b')
    render('b')
    await eventually(() => expect(opensOf('b')).toBe(1))

    await rebuildAndFollow('b')
    answer(CONTROL_GONE)

    await eventually(() => expect(store().getState().sessionId).toBe('b'))
    expect(opensOf('b')).toBe(2)
  })

  it('(g) is followed by the element built in its place when its transcript can no longer be read', async () => {
    await show('a')
    holdLoadsOf.add('b')
    failLoadsOnce.add('b')
    render('b')
    await eventually(() => expect(heldLoads.has('b')).toBe(true))

    await rebuildAndFollow('b')
    holdLoadsOf.delete('b')
    heldLoads.get('b')!()

    await eventually(() => expect(store().getState().sessionId).toBe('b'))
    expect(opensOf('b')).toBe(2)
  })

  it('(h) reports no error when no element takes its place', async () => {
    await show('a')
    const answer = holdFirstOpen('b')
    const opening = store().actions.selectSession('b')
    root!.render(null)
    await eventually(() => expect(container!.textContent).toBe(''))
    answer(CONTROL_GONE)

    await expect(opening).resolves.toBeUndefined()
  })

  it('(h) reports no error while the page still shows the element', async () => {
    await show('a')
    const answer = holdFirstOpen('b')
    const opening = store().actions.selectSession('b')
    answer(CONTROL_GONE)
    await expect(opening).resolves.toBeUndefined()

    // The element built next finds the channel naming the chat, and opens it.
    rebuild('b')
    await eventually(() => expect(store().getState().sessionId).toBe('b'))
  })

  it('(i) reports no error for a chat nobody waits for any more', async () => {
    await show('a')
    const answer = holdFirstOpen('b')
    const opening = store().actions.selectSession('b')
    rebuild('c')
    await eventually(() => expect(store().getState().sessionId).toBe('c'))
    answer(REFUSED)

    await expect(opening).resolves.toBeUndefined()
    expect(store().getState().sessionId).toBe('c')
  })

  it('(j) still reports a chat the server refuses to open', async () => {
    await show('a')
    const answer = holdFirstOpen('b')
    const opening = store().actions.selectSession('b')
    answer(REFUSED)

    await expect(opening).rejects.toThrow('chat b was not opened')
  })

  it('(k) sends what it does on its own so that a control that is gone is no failure', async () => {
    await show('a')
    type('Entwurf')
    const reports = ['publishSession', 'setBusy', 'publishTurnSettings', 'publishDraft']
    for (const name of reports) {
      await eventually(() => expect(tlCommands().map((command) => command.name)).toContain(name))
    }
    for (const command of tlCommands().filter((sent) => reports.includes(sent.name))) {
      expect(command.options, command.name).toEqual(BACKGROUND_REPORT)
    }
  })

  it('(k) opens a chat so that a page the server does not know any more is loaded again', async () => {
    // The user waits for the chat. A command that ignores a stale UI also swallows the answer for a
    // replaced session or a restarted server, and choosing a chat would silently do nothing.
    await show('a')
    const sent = tlCommands().filter((command) => command.name === 'selectSession')
    expect(sent).toHaveLength(1)
    expect(sent[0].options?.ignoreStaleUi).toBeUndefined()
  })
})

describe('a conversation whose channel names a chat that cannot be opened', () => {
  const failures: [string, () => void][] = [
    [
      'the server refuses it',
      () =>
        answerCommands(async (name, args) =>
          name === 'selectSession' && args?.sessionId === 'b' ? REFUSED : defaultAnswer(name),
        ),
    ],
    ['its transcript cannot be read', () => failLoadsOnce.add('b')],
  ]

  /** A chat that a first send creates. */
  const CREATED = 'created'

  function defaultAnswer(name: string): CommandResponse {
    if (name === 'selectSession') return { success: true, opened: true }
    if (name === 'send') return { success: true, status: 'processing', sessionId: CREATED }
    return { success: true }
  }

  /** The element stays on the page or is built anew, and finds the channel naming b. */
  const ways: [string, () => void][] = [
    ['the element stays', () => render('b')],
    ['the element is built anew', () => rebuild('b')],
  ]

  /** Waits until the conversation says that the chat could not be opened. */
  async function failed(): Promise<void> {
    await eventually(() => expect(store().getState().notice).toBe(bundle('de').chatOpenFailed))
    await eventually(() => expect(container!.textContent).toContain(bundle('de').chatOpenFailed))
  }

  for (const [failure, arrange] of failures) {
    for (const [way, follow] of ways) {
      it(`(l) shows a new conversation and leaves the channel alone: ${failure}, ${way}`, async () => {
        await show('a')
        await eventually(() => expect(publishedSessions()).toEqual(['a']))
        arrange()
        follow()
        await failed()

        expect(store().getState().sessionId).toBeNull()
        expect(store().getState().messages).toEqual([])
        expect(container!.textContent).not.toContain('Frage in a')
        // The reports of the render the failure led to have gone out with it.
        await drainMicrotasks()
        expect(publishedSessions()).toEqual(['a'])
      })
    }

    it(`(l) sends the next message into a chat of its own: ${failure}`, async () => {
      answerCommands(async (name) => defaultAnswer(name))
      await show('a')
      arrange()
      render('b')
      await failed()

      await store().actions.send('Hallo')

      const sends = tlCommands().filter((command) => command.name === 'send')
      expect(sends.map((command) => command.args?.sessionId ?? '')).toEqual([''])
      expect(store().getState().sessionId).toBe(CREATED)
      await eventually(() => expect(publishedSessions()).toEqual(['a', CREATED]))
    })

    it(`(l) opens the chat when it is chosen again: ${failure}`, async () => {
      await show('a')
      arrange()
      render('b')
      await failed()
      answerCommands(async (name) => defaultAnswer(name))

      render('c')
      await eventually(() => expect(store().getState().sessionId).toBe('c'))
      render('b')
      await eventually(() => expect(store().getState().sessionId).toBe('b'))
      expect(store().getState().notice).toBe('')
      await eventually(() => expect(publishedSessions()).toEqual(['a', 'c', 'b']))
    })

    it(`(l) tries again at once when asked for the same chat: ${failure}`, async () => {
      await show('a')
      arrange()
      render('b')
      await failed()
      answerCommands(async (name) => defaultAnswer(name))

      await store().actions.selectSession('b')
      expect(store().getState().sessionId).toBe('b')
    })
  }

  it('(l) keeps the drafts of the new chat and of the chat it left', async () => {
    render('')
    await eventually(() => expect(field()).toBeTruthy())
    type('Entwurf')
    await eventually(() => expect(shown()).toBe('Entwurf'))
    await show('a')
    type('Zu a')
    await eventually(() => expect(shown()).toBe('Zu a'))
    failLoadsOnce.add('b')
    render('b')
    await failed()
    await eventually(() => expect(shown()).toBe('Entwurf'))

    render('a')
    await eventually(() => expect(shown()).toBe('Zu a'))
  })

  it('(l) does not keep the chat it left when there was no reply', async () => {
    await show('a')
    await eventually(() => expect(publishedSessions()).toEqual(['a']))
    const answer = holdFirstOpen('b')
    render('b')
    await eventually(() => expect(opensOf('b')).toBe(1))
    answer(undefined)

    await eventually(() => expect(store().getState().sessionId).toBeNull())
    await drainMicrotasks()
    expect(store().getState().notice).toBe('')
    expect(publishedSessions()).toEqual(['a'])
  })
})

describe('a first message whose chat is kept, but can be neither sent into nor opened', () => {
  const KEPT = 'kept'
  const MESSAGE = 'Neue Frage'

  /** How the server answers the open of the kept chat. */
  const opens: [string, () => CommandResponse | undefined][] = [
    ['the server refuses it', () => REFUSED],
    [
      'its transcript cannot be read',
      () => {
        failLoadsOnce.add(KEPT)
        return { success: true, opened: true }
      },
    ],
    ['there is no reply', () => undefined],
  ]

  /** Types the first message of a new conversation and sends it; the server keeps its chat unsent. */
  async function sendInVain(openKept: () => CommandResponse | undefined): Promise<void> {
    let opened = false
    answerCommands(async (name, args) => {
      if (name === 'send') return { success: true, status: 'rejected', reason: 'Gerade nicht.', sessionId: KEPT }
      if (name !== 'selectSession') return { success: true }
      if (args?.sessionId !== KEPT || opened) return { success: true, opened: true }
      opened = true
      return openKept()
    })
    render('')
    await eventually(() => expect(field()).toBeTruthy())
    type(MESSAGE)
    await eventually(() => expect(shown()).toBe(MESSAGE))
    expect(await store().actions.send(MESSAGE)).toBe(false)
    expect(opensOf(KEPT)).toBe(1)
    expect(store().getState().sessionId).toBeNull()
  }

  for (const [failure, openKept] of opens) {
    it(`(m) leaves the message in the composer, and nowhere else: ${failure}`, async () => {
      await sendInVain(openKept)

      await eventually(() => expect(shown()).toBe(MESSAGE))
      expect(store().getState().notice).toBe('Gerade nicht.')

      // The kept chat holds no second copy of it.
      await store().actions.selectSession(KEPT)
      await eventually(() => expect(shown()).toBe(''))
      store().actions.newChat()
      await eventually(() => expect(shown()).toBe(MESSAGE))
    })
  }

  it('(m) does not replace what the user typed while the kept chat was being opened', async () => {
    let fail: () => void = () => {}
    answerCommands(async (name, args) => {
      if (name === 'send') return { success: true, status: 'rejected', reason: 'Gerade nicht.', sessionId: KEPT }
      if (name !== 'selectSession' || args?.sessionId !== KEPT) return { success: true }
      await new Promise<void>((resolve) => (fail = resolve))
      return REFUSED
    })
    render('')
    await eventually(() => expect(field()).toBeTruthy())
    type(MESSAGE)
    await eventually(() => expect(shown()).toBe(MESSAGE))
    const sending = store().actions.send(MESSAGE)
    await eventually(() => expect(opensOf(KEPT)).toBe(1))
    await eventually(() => expect(shown()).toBe(''))
    type('Noch etwas')
    await eventually(() => expect(shown()).toBe('Noch etwas'))

    fail()
    expect(await sending).toBe(false)
    await drainMicrotasks()
    expect(shown()).toBe('Noch etwas')

    // The message waits with the kept chat.
    answerCommands(async (name) => (name === 'selectSession' ? { success: true, opened: true } : { success: true }))
    await store().actions.selectSession(KEPT)
    await eventually(() => expect(shown()).toBe(MESSAGE))
  })
})
