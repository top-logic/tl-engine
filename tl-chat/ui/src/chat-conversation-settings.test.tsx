// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { TLChatConversation } from './chat-conversation'
import { STATE_CONVERSATION } from './conversation-frames'
import { storeOf } from '../test/chat-handles'
import { answerCommands, emitPatch, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import { eventually } from '../test/eventually'

vi.mock('./chat-store', async (original) =>
  (await import('../test/chat-handles')).recordHandles(await original()),
)

/**
 * The turn-setting channels beside the settings an opened chat brings: a chat opened with the agent,
 * the model and the effort it last ran with wins over a value that merely stands on a channel, and a
 * write to the channel wins over the chat.
 */

const CONTROL = 'c1'

const CAPABILITIES = {
  entryPointAgent: 'Albert',
  agents: [
    { name: 'Albert', model: 'm1', mcpServers: ['files'] },
    { name: 'Berta', model: 'm2', mcpServers: ['issues'] },
  ],
  models: [
    { id: 'm1', effortLevels: ['low', 'high'] },
    { id: 'm2', effortLevels: ['low', 'high'] },
    { id: 'm3', effortLevels: ['low', 'high'] },
  ],
  mcpServers: [{ name: 'files' }, { name: 'issues' }],
}

let root: Root | null = null
let container: HTMLElement | null = null

/** The state of the control, as the bridge merges it from its patches. */
let state: Record<string, unknown> = {}

/** Merges the given entries into the state of the control and renders the element with it. */
async function update(entries: Record<string, unknown>): Promise<void> {
  state = { ...state, ...entries }
  setTLState(state)
  if (STATE_CONVERSATION in entries) emitPatch(CONTROL, { [STATE_CONVERSATION]: entries[STATE_CONVERSATION] })
  root!.render(React.createElement(TLChatConversation, { controlId: CONTROL, state: {} }))
  for (let round = 0; round < 5; round++) await new Promise((resolve) => setTimeout(resolve, 0))
}

/** The snapshot of a chat that last ran with the given settings. */
function chat(id: string, lastAgent: string, lastModel: string, lastEffort = ''): Record<string, unknown> {
  return { [STATE_CONVERSATION]: { key: id, sessionId: id, seq: 0, transcript: { id, turnsJson: '', lastAgent, lastModel, lastEffort } } }
}

const NEW_CHAT = { [STATE_CONVERSATION]: { key: 't:neu', sessionId: '', seq: 0 } }

function settings(): string[] {
  const { agent, model, effort } = storeOf(CONTROL).getState()
  return [agent, model, effort]
}

/** What the element reported to the channels last. */
function published(): Record<string, unknown> | undefined {
  return tlCommands().filter((command) => command.name === 'publishTurnSettings').pop()?.args
}

beforeEach(() => {
  resetTLBridge()
  answerCommands(async () => ({ success: true }))
  globalThis.fetch = vi.fn(async () => ({ ok: true, status: 200, json: async () => ({}) })) as unknown as typeof fetch
  state = { authenticated: true, language: 'de', capabilities: CAPABILITIES }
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

describe('the settings of a chat and the channels', () => {
  const STANDING = { agentSelected: 'Albert', modelSelected: 'm1', effortSelected: 'low', mcpSelected: ['files'] }

  it('mounts with the settings of the opened chat, and reports them to the channels', async () => {
    await update({ ...STANDING, ...chat('a', 'Berta', 'm3', 'high') })

    expect(settings()).toEqual(['Berta', 'm3', 'high'])
    expect(storeOf(CONTROL).getState().mcp).toEqual(['issues'])
    await eventually(() =>
      expect(published()).toEqual({ agent: 'Berta', model: 'm3', effort: 'high', mcpServers: ['issues'] }),
    )
  })

  it('follows a value standing on the channels when it mounts on a new conversation', async () => {
    await update({ ...STANDING, agentSelected: 'Berta', modelSelected: 'm3', mcpSelected: undefined, ...NEW_CHAT })

    expect(settings()).toEqual(['Berta', 'm3', 'low'])
  })

  it('shows the settings of the chat switched to, and then follows a write to a channel', async () => {
    await update({ ...STANDING, ...NEW_CHAT })
    await update(chat('a', 'Berta', 'm3', 'high'))
    expect(settings()).toEqual(['Berta', 'm3', 'high'])

    // The channels learn what the composer shows; that is no write to follow.
    await update({ agentSelected: 'Berta', modelSelected: 'm3', effortSelected: 'high', mcpSelected: ['issues'] })
    expect(settings()).toEqual(['Berta', 'm3', 'high'])

    await update({ modelSelected: 'm1' })
    expect(settings()).toEqual(['Berta', 'm1', 'high'])
  })

  it('follows a write after it mounted on an opened chat', async () => {
    await update({ ...STANDING, ...chat('a', 'Gone', 'gone-model') })
    expect(settings()).toEqual(['Gone', 'gone-model', ''])

    // The server takes a value back from the state that the account may not be given.
    await update({ agentSelected: null, modelSelected: null })
    expect(settings()).toEqual(['Gone', 'gone-model', ''])

    await update({ agentSelected: 'Albert' })
    expect(settings()).toEqual(['Albert', 'm1', ''])
  })

  it('names an agent and a model that are not offered by their identifiers, and offers the others', async () => {
    await update(chat('a', 'Gone', 'gone-model'))

    await eventually(() => expect(container!.textContent).toContain('Gone Model'))
  })

  it('goes back to all settings in force when a pick is refused, and publishes them once', async () => {
    await update({ ...STANDING, ...NEW_CHAT })
    storeOf(CONTROL).actions.selectAgent('Berta')
    await eventually(() => expect(published()?.agent).toBe('Berta'))
    expect(settings()).toEqual(['Berta', 'm2', 'low'])

    const albert = { agent: 'Albert', model: 'm3', effort: 'high', mcpServers: ['files', 'issues'] }
    await update({ turnSettingsWrite: { seq: 1, ...albert } })
    expect(settings()).toEqual(['Albert', 'm3', 'high'])
    expect(storeOf(CONTROL).getState().mcp).toEqual(['files', 'issues'])

    // The same pick, refused again.
    storeOf(CONTROL).actions.selectAgent('Berta')
    await eventually(() => expect(published()?.agent).toBe('Berta'))
    await update({ turnSettingsWrite: { seq: 2, ...albert } })
    expect(settings()).toEqual(['Albert', 'm3', 'high'])
    expect(published()?.agent).toBe('Berta')
  })

  it('does not ask for a setting it cannot show again and again', async () => {
    await update({ ...STANDING, ...NEW_CHAT, capabilities: { ...CAPABILITIES, models: [{ id: 'm1', effortLevels: [] }] } })
    const before = tlCommands().length

    await update({ turnSettingsWrite: { seq: 1, agent: 'Albert', model: 'm1', effort: 'high', mcpServers: ['files'] } })
    expect(settings()).toEqual(['Albert', 'm1', ''])
    expect(tlCommands().length).toBe(before)
  })

  it('does not follow a refusal that was told before it mounted', async () => {
    const old = { turnSettingsWrite: { seq: 4, agent: 'Berta', model: 'm2', effort: '', mcpServers: [] } }
    await update({ ...STANDING, ...old, ...NEW_CHAT })
    expect(settings()).toEqual(['Albert', 'm1', 'low'])
  })
})
