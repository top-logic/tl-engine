// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { HeadBar, HeadOffer, React, useHeadBar } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { HEADER_COMMANDS, STATE_NONE_CHOSEN, STATE_TITLE, TLChatConversation } from './chat-conversation'
import { STATE_CONVERSATION } from './conversation-frames'
import { bundle } from './i18n'
import { answerCommands, resetTLBridge, setTLState } from '../test/tl-react-bridge'

/**
 * The head of a conversation below an element that offers its own, as the bar over the detail on a phone
 * and a dock filling the window do: one head, not two.
 */

const ID = 'conversation'

const labels = bundle('de')

let root: Root
let container: HTMLElement

async function settle(): Promise<void> {
  for (let round = 0; round < 10; round++) await new Promise((resolve) => setTimeout(resolve, 0))
}

/** An element with a head, offered to the conversation or not. */
function Frame({ offers }: { offers: boolean }) {
  const bar = useHeadBar()
  return (
    <>
      <HeadBar bar={bar} title="Name des Rahmens" />
      <HeadOffer head={offers ? bar.head : null} to={ID}>
        <TLChatConversation controlId={ID} state={{}} />
      </HeadOffer>
    </>
  )
}

async function render(offers: boolean, state: Record<string, unknown> = {}): Promise<void> {
  setTLState({
    authenticated: true,
    language: 'de',
    [STATE_CONVERSATION]: { key: 'first', sessionId: 'first', seq: 0, transcript: { id: 'first', turnsJson: '', title: 'Alter Titel' } },
    sessions: [{ id: 'first', title: 'Alter Titel' }],
    [HEADER_COMMANDS]: { controlId: 'commands', module: 'TLToolbar' },
    ...state,
  })
  root.render(<Frame offers={offers} />)
  await settle()
}

const bar = () => container.querySelector('.tl-head-bar')!
const title = () => bar().querySelector('.tl-head-bar__title')!.textContent
const ownHead = () => container.querySelector('.thread-bar')
const commandsIn = (element: Element | null) => element?.querySelector('tl-child[data-control-id="commands"]') ?? null

beforeEach(() => {
  resetTLBridge()
  answerCommands(async () => ({ success: true }))
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })))
  container = document.createElement('div')
  document.body.appendChild(container)
  root = createRoot(container)
})

afterEach(() => {
  root.unmount()
  container.remove()
  vi.unstubAllGlobals()
})

describe('the head of a conversation', () => {
  it('stands in the head offered to it, title and commands', async () => {
    await render(true)
    expect(ownHead()).toBeNull()
    expect(title()).toBe('Alter Titel')
    expect(commandsIn(bar())).not.toBeNull()
  })

  it('stands above the transcript where none is offered', async () => {
    await render(false)
    expect(title()).toBe('Name des Rahmens')
    expect(ownHead()!.querySelector('h1')!.textContent).toBe('Alter Titel')
    expect(commandsIn(ownHead())).not.toBeNull()
    expect(commandsIn(bar())).toBeNull()
  })

  it('follows a rename in the head offered', async () => {
    await render(true)
    await render(true, { sessions: [{ id: 'first', title: 'Neuer Titel' }] })
    expect(title()).toBe('Neuer Titel')
  })

  it('names a new chat there', async () => {
    await render(true, { [STATE_CONVERSATION]: { key: 't:neu', sessionId: '', seq: 0 }, sessions: [], [STATE_TITLE]: '' })
    expect(ownHead()).toBeNull()
    expect(title()).toBe(labels.newChat)
    expect(commandsIn(bar())).not.toBeNull()
  })

  it('is handed over there while no chat is chosen', async () => {
    await render(true, { [STATE_NONE_CHOSEN]: true })
    expect(ownHead()).toBeNull()
    expect(title()).toBe(labels.chats)
    expect(commandsIn(bar())).not.toBeNull()
  })

  it('keeps what the user has written when the head comes and goes', async () => {
    await render(false)
    const composer = container.querySelector('.composer')
    expect(composer).not.toBeNull()
    await render(true)
    expect(container.querySelector('.composer')).toBe(composer)
    expect(ownHead()).toBeNull()
  })
})
