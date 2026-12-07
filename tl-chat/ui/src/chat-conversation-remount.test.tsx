// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { TLChatConversation } from './chat-conversation'
import { chatStore, readBootstrap, type ChatStore } from './chat-store'
import { answerCommands, resetTLBridge, setTLState } from '../test/tl-react-bridge'
import { eventually } from '../test/eventually'

/**
 * A `<chat-conversation>` that is built while its `input` channel is empty shows a new conversation,
 * even though the store of its `chat-id` outlives the element and still shows, or is opening, the
 * chat it showed last (#30705). The channel is the selection: an empty one means "new chat".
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

beforeEach(() => {
  resetTLBridge()
  chatId = `remount-${++serial}`
  heldLoads = new Map()
  holdLoadsOf = new Set()
  answeredLoads = []
  answerCommands(async (name) => (name === 'selectSession' ? { success: true, opened: true } : { success: true }))
  globalThis.fetch = vi.fn(async (url: string) => {
    const id = /key=session%2F([^&]+)/.exec(url)?.[1]
    if (id && holdLoadsOf.has(id)) await new Promise<void>((resolve) => heldLoads.set(id, resolve))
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
