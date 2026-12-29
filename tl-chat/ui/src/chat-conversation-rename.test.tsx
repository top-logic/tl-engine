// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { STATE_TITLE, TLChatConversation } from './chat-conversation'
import { withTitle } from './chat-store'
import { STATE_CONVERSATION } from './conversation-frames'
import { bundle } from './i18n'
import { storeOf } from '../test/chat-handles'
import { answerCommands, emitPatch, resetTLBridge, setTLState } from '../test/tl-react-bridge'

vi.mock('./chat-store', async (original) =>
  (await import('../test/chat-handles')).recordHandles(await original()),
)

/**
 * The header of an open conversation after its chat was renamed somewhere else (#596).
 *
 * The rename happens on the server - the session list's row menu calls `aiSessionRename` - and the
 * element hears of it as the chat list in its control state, which the server pushes again
 * (`SessionListWatch`).
 * Mounted in a live DOM, because what has to change is the text of the header.
 */

let root: Root | null = null
let container: HTMLElement | null = null

/** The chats the server lists, and the title a transcript answers with, by id. */
let listed: { id: string; title: string }[]

/** Every URL the store asked `fetch` for. */
let requested: string[]

/** The snapshot of the given chat, with the title the server has now. */
function snapshot(id: string): Record<string, unknown> {
  return { key: id, sessionId: id, seq: 0, transcript: { id, turnsJson: '', title: listed.find((session) => session.id === id)?.title } }
}

async function settle(): Promise<void> {
  for (let round = 0; round < 10; round++) await new Promise((resolve) => setTimeout(resolve, 0))
}

async function render(controlId: string, shownId: string, extra: Record<string, unknown>): Promise<void> {
  setTLState({ authenticated: true, language: 'de', [STATE_CONVERSATION]: snapshot(shownId), ...extra })
  root!.render(React.createElement(TLChatConversation, { controlId, state: {} }))
  await settle()
}

function header(): string | null | undefined {
  return container?.querySelector('.thread-bar h1')?.textContent
}

function rename(id: string, title: string): void {
  listed = listed.map((session) => (session.id === id ? { ...session, title } : session))
}

beforeEach(() => {
  resetTLBridge()
  listed = [
    { id: 'first', title: 'Alter Titel' },
    { id: 'second', title: 'Anderer Chat' },
  ]
  requested = []
  answerCommands(async () => ({ success: true }))
  globalThis.fetch = vi.fn(async (url: string) => {
    requested.push(url)
    return { ok: true, status: 200, json: async () => ({}) }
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

describe('a chat renamed while it is open', () => {
  it('shows the new title in the header as soon as the server sends the list again', async () => {
    await render('rename-push', 'first', { sessions: listed })
    expect(header()).toBe('Alter Titel')

    rename('first', 'Neuer Titel')
    await render('rename-push', 'first', { sessions: listed })

    expect(header()).toBe('Neuer Titel')
  })

  it('reads no chat list of its own: the list comes with the state', async () => {
    await render('rename-mount', 'first', { sessions: listed })

    expect(requested).toEqual([])
  })

  it('shows the new title after switching away and back, even without the list', async () => {
    // The window missed the change - a host that runs no refresh service, say. The snapshot of the
    // chat switched to carries its transcript, and that carries the title the server has now.
    const before = listed
    await render('rename-switch', 'first', { sessions: before })
    expect(header()).toBe('Alter Titel')

    rename('first', 'Neuer Titel')
    emitPatch('rename-switch', { [STATE_CONVERSATION]: snapshot('second') })
    emitPatch('rename-switch', { [STATE_CONVERSATION]: snapshot('first') })
    await settle()

    expect(header()).toBe('Neuer Titel')
    expect(storeOf('rename-switch').getState().sessionTitle).toBe('Neuer Titel')
  })
})

describe('the chat of another account', () => {
  it('has its title in the header, not the one of a new chat, and follows a rename', async () => {
    // The account's own list does not hold the chat.
    const own = [{ id: 'own', title: 'Eigener Chat' }]
    await render('foreign', 'first', { sessions: own, [STATE_TITLE]: 'Alter Titel' })
    expect(header()).toBe('Alter Titel')

    await render('foreign', 'first', { sessions: own, [STATE_TITLE]: 'Neuer Titel' })
    expect(header()).toBe('Neuer Titel')
  })

  it('leaves the title of a new chat to the one the first message gives it', async () => {
    setTLState({
      authenticated: true,
      language: 'de',
      [STATE_CONVERSATION]: { key: 't:neu', sessionId: '', seq: 0 },
      [STATE_TITLE]: '',
    })
    root!.render(React.createElement(TLChatConversation, { controlId: 'foreign-new', state: {} }))
    await settle()
    expect(header()).toBe(bundle('de').newChat)
  })
})

describe('withTitle', () => {
  const sessions = [
    { id: 'a', title: 'A' },
    { id: 'b', title: 'B' },
  ]

  it('retitles the one chat', () => {
    expect(withTitle(sessions, 'b', 'Neu')).toEqual([
      { id: 'a', title: 'A' },
      { id: 'b', title: 'Neu' },
    ])
  })

  it('hands back the same list when nothing differs', () => {
    expect(withTitle(sessions, 'b', 'B')).toBe(sessions)
    expect(withTitle(sessions, 'unknown', 'X')).toBe(sessions)
    expect(withTitle(sessions, 'a', undefined)).toBe(sessions)
    expect(withTitle(sessions, 'a', '')).toBe(sessions)
  })
})
