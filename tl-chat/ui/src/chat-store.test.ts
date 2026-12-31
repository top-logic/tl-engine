import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import {
  chatStore,
  eventBelongsToChat,
  readBootstrap,
  type ChatBootstrap,
} from './chat-store'
import { readComposerControls } from './chat-conversation'
import { gateComposerControls, STATE_SUBJECT_FEATURES, type ConversationFeatures } from './features'
import { bundle, PROVIDER_ERROR_NO_CREDENTIALS } from './i18n'
import { cardsForTurn } from './subagent-card'
import { groupTurns } from './turns'
import type { ApprovalRequest, ChatMessage, SubagentRef } from './types'
import {
  ARG_KEEP_FILES,
  FRAME_MESSAGE_SENT,
  ARG_DRAFT,
  ARG_FROM_TURN,
  turnsJsonToMessages,
  ARG_MODE,
  ARG_REQUEST_ID,
  ARG_ATTACHMENT_ID,
  ARG_SESSION_ID,
  ARG_SUBAGENT_ID,
  ARG_KEY,
  ARG_TEXT,
  CMD_CANCEL,
  CMD_CANCEL_PROMPT_IMPROVEMENT,
  CMD_DELETE_SESSION,
  CMD_IMPROVE_PROMPT,
  CMD_MESSAGE_SUBAGENT,
  CMD_SET_APPROVAL_MODE,
  CMD_EDIT_SEND,
  CMD_REGENERATE,
  CMD_RESPOND,
  CMD_SIGN_IN,
  CMD_START_SIGN_IN,
  STATUS_IGNORED,
  CMD_REMOVE_ATTACHMENT,
  CMD_SEND,
  CMD_SET_DRAFT,
  FIELD_CANCELLED,
  FIELD_DELETED,
  FIELD_FILES,
  FIELD_MESSAGE_ID,
  FIELD_REASON,
  FIELD_REMOVED_TURNS,
  FIELD_SESSION_ID,
  FIELD_STATUS,
  FIELD_TEXT,
  FIELD_TITLE,
  FRAME_DRAFT,
  FRAME_DRAFT_FILES,
  FRAME_RUN_WAITING,
  RefusedError,
  STATUS_ASKED,
  STATUS_BUSY,
  STATUS_FORBIDDEN,
  STATUS_NOT_FOUND,
  STATUS_OK,
  STATUS_PROCESSING,
  STATUS_REJECTED,
  STATUS_STARTED,
} from './api'
import type { ChatCommand } from './api'
import { STATE_CONVERSATION, STATE_PROMPT_IMPROVED } from './conversation-frames'
import { DRAFT_PAUSE } from './draft'
import {
  emitPatch,
  isSubscribed,
  onSubscribe,
  resetTLBridge,
  setPageLeaving,
  tlUpload,
  uploadForms,
  uploads,
  answerUploads,
  type CommandResponse,
} from '../test/tl-react-bridge'

/**
 * The store's world, without a browser.
 *
 * `chat-store.ts` is deliberately free of the DOM apart from timers and the stream, so the whole
 * surface a test has to stand in for is `window.setTimeout`, `window.location`, `fetch`, the
 * window's event stream, which the bridge stub delivers, and the commands of the chat controls,
 * which {@link control} answers as the server's `ChatControl` would. Rendering is not what these
 * tests are about - what a chat element does with the state is tested by the suites of the
 * elements.
 */

/** The data URL of the chat elements; what the store reads a transcript from. */
const DATA_URL = '/react-api/data?controlId=c1&windowName=w1'

/** What the URL of a chat's transcript holds: its data key, `session/<id>`. */
const SESSION_DATA = 'key=session%2F'

/** What the URL of a chat's run state holds: its data key, `run-state/<id>`. */
const RUN_STATE_DATA = 'key=run-state%2F'

/** The control of every store that listens to its patches, in the order they started listening. */
let streams: FakeStream[] = []


/** The text of every send, in order - what the model would actually receive. */
let sentTexts: string[] = []

/** The arguments of every send, edit and regenerate, in order. */
let sentBodies: Record<string, unknown>[] = []

/** The name of every send, edit and regenerate command, in order. */
let turnCommands: string[] = []

/**
 * Answers a send, an edit or a regenerate instead of the default, which sends it into the chat it
 * names or into the chat `s1` it creates.
 */
let turnAnswer: ((name: string, args: Record<string, unknown>) => Promise<CommandResponse | undefined>) | null = null

/** Every URL the store asked `fetch` for, in order. */
let requested: string[] = []

/** The arguments of every stop (`cancel`), in order. */
let cancelBodies: Record<string, unknown>[] = []

/** The arguments of every message to a subagent, in order. */
let subagentMessages: Record<string, unknown>[] = []

/**
 * Every command the store sent, in order: the conversation whose control it went to, its name and
 * its arguments.
 */
let commands: { conversation: string; name: string; args: Record<string, unknown> }[] = []

/** Answers an `improvePrompt` instead of the default, which starts it. */
let improveAnswer: CommandResponse | undefined | null = null

/**
 * What the server answers as the run state of a chat (the answer to an open, the data route
 * `run-state/<id>`); `null` answers none, which is what a conversation with nothing to recover
 * answers in effect.
 */
let runStateFrame: (() => Record<string, unknown>) | null = null

/** Held to make the run state of the data route arrive late, so a frame can arrive before it. */
let runStateGate: Promise<void> = Promise.resolve()

/** The chats the store deleted, in order. */
let deleted: string[] = []

/**
 * The command function of a chat element of the given conversation: answers the commands as the
 * server's `ChatControl` does, and every other command with success.
 */
function control(conversation = 'chat'): ChatCommand {
  return async (name: string, args?: Record<string, unknown>): Promise<CommandResponse | undefined> => {
    commands.push({ conversation, name, args: { ...(args ?? {}) } })
    if (name === CMD_CANCEL) {
      cancelBodies.push({ ...(args ?? {}) })
      return { success: true, [FIELD_CANCELLED]: true }
    }
    if (name === CMD_MESSAGE_SUBAGENT) {
      subagentMessages.push({ ...(args ?? {}) })
      return { success: true, [FIELD_STATUS]: 'sent', [FIELD_MESSAGE_ID]: 'm1' }
    }
    if (name === CMD_SET_APPROVAL_MODE) {
      return { success: true, [FIELD_STATUS]: STATUS_OK }
    }
    if (name === CMD_IMPROVE_PROMPT) {
      return improveAnswer === null ? { success: true, [FIELD_STATUS]: STATUS_STARTED } : improveAnswer
    }
    if (name === CMD_DELETE_SESSION) {
      deleted.push(String(args?.[ARG_SESSION_ID]))
      return { success: true, [FIELD_DELETED]: true }
    }
    if (name === CMD_SEND || name === CMD_EDIT_SEND || name === CMD_REGENERATE) {
      const body = { ...(args ?? {}) }
      sentBodies.push(body)
      turnCommands.push(name)
      if (name !== CMD_REGENERATE) sentTexts.push(String(body[ARG_TEXT]))
      if (turnAnswer) return turnAnswer(name, body)
      return {
        success: true,
        [FIELD_STATUS]: STATUS_PROCESSING,
        [FIELD_SESSION_ID]: (body[ARG_SESSION_ID] as string) || 's1',
        // Only a chat the send created has its title in the answer.
        ...(body[ARG_SESSION_ID] ? {} : { [FIELD_TITLE]: `Titel: ${String(body[ARG_TEXT])}` }),
      }
    }
    return { success: true }
  }
}

/**
 * The patches of one chat control a store listens to - the server's `ChatControl` on the other end,
 * which delivers what the runs of its conversation do as numbered batches of frames.
 */
class FakeStream {
  /** The control the store listens to. */
  readonly conversation: string

  /** The number of the last batch delivered. */
  private seq = 0

  constructor(controlId: string) {
    this.conversation = controlId
    streams.push(this)
  }

  /** Whether the store stopped listening. */
  get closed(): boolean {
    return !isSubscribed(this.conversation)
  }

  /** Delivers one frame, as the server's flush would. */
  emit(name: string, data: unknown = {}): void {
    this.seq += 1
    emitPatch(this.conversation, { frames: { seq: this.seq, frames: [{ event: name, data }] } })
  }

  /** Delivers the given frames in one batch. */
  emitBatch(frames: { event: string; data?: unknown }[]): void {
    this.seq += 1
    emitPatch(this.conversation, {
      frames: { seq: this.seq, frames: frames.map((frame) => ({ event: frame.event, data: frame.data ?? {} })) },
    })
  }

  /** Counts a batch the store does not get, as one that went by while it could not listen. */
  skip(): void {
    this.seq += 1
  }

  /** The number of the last batch delivered. */
  get lastSeq(): number {
    return this.seq
  }

  /** Delivers a full state of the control with the given snapshot of the conversation. */
  snapshot(conversation: Record<string, unknown>): void {
    emitPatch(this.conversation, { [STATE_CONVERSATION]: conversation })
  }

  /** Delivers the result of a prompt improvement as transient state of the control. */
  improved(result: Record<string, unknown>): void {
    emitPatch(this.conversation, { [STATE_PROMPT_IMPROVED]: result })
  }
}

const BOOT: ChatBootstrap = {
  authenticated: true,
  userName: 'Sandra',
  welcomeName: 'Sandra',
  language: 'de',
  traceMode: 'summary',
  autoApprove: false,
}

/** Lets every scheduled microtask and the pending `await`s of the bootstrap run. */
async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await new Promise((resolve) => setTimeout(resolve, 0))
  }
}

beforeEach(() => {
  streams = []
  sentTexts = []
  sentBodies = []
  turnCommands = []
  turnAnswer = null
  requested = []
  cancelBodies = []
  subagentMessages = []
  commands = []
  improveAnswer = null
  runStateFrame = null
  runStateGate = Promise.resolve()
  deleted = []
  const globals = globalThis as unknown as Record<string, unknown>
  globals.window = {
    location: { pathname: '/app/view/chat' },
    setTimeout: (fn: () => void, ms?: number) => setTimeout(fn, ms) as unknown as number,
    clearTimeout: (id: number) => clearTimeout(id),
  }
  resetTLBridge()
  onSubscribe((controlId) => new FakeStream(controlId))
  globals.fetch = vi.fn(async (url: string) => {
    requested.push(url)
    // The run state of the chat on screen.
    if (url.includes(RUN_STATE_DATA)) {
      await runStateGate
      return { ok: true, status: 200, json: async () => runStateFrame?.() ?? {} }
    }
    // The transcript of a chat the store opened.
    if (url.includes(SESSION_DATA)) {
      return { ok: true, status: 200, json: async () => ({ id: 's1', turnsJson: '' }) }
    }
    return { ok: true, status: 200, json: async () => ({}) }
  })
})

afterEach(() => {
  expect(streams.filter((stream) => !stream.closed)).toEqual([])
})

/** The stream of the control the given store listens to. */
function streamOf(store: ReturnType<typeof chatStore>): FakeStream {
  const controlId = (store as unknown as { controlId: string }).controlId
  const stream = [...streams].reverse().find((candidate) => candidate.conversation === controlId)
  if (!stream) throw new Error(`store ${controlId} does not listen`)
  return stream
}

/**
 * Shows the given chat in the store's element, as the server does when the control's `input`
 * channel names it: the control writes the snapshot of the chat - its transcript, as the data route
 * answers it, and its run state. The read of the transcript is the server's, not the store's, so it
 * is not among {@link requested}.
 */
async function show(store: ReturnType<typeof chatStore>, sessionId: string, extra: Record<string, unknown> = {}): Promise<void> {
  const stream = streamOf(store)
  const before = requested.length
  const response = await (globalThis.fetch as unknown as (url: string) => Promise<{ ok: boolean; json: () => Promise<unknown> }>)(
    `${DATA_URL}&${SESSION_DATA}${encodeURIComponent(sessionId)}`,
  )
  requested.splice(before)
  if (!response.ok) throw new Error(`chat ${sessionId} cannot be read`)
  const transcript = await response.json()
  const runState = runStateFrame?.()
  stream.snapshot({ key: sessionId, sessionId, seq: stream.lastSeq, transcript, ...(runState ? { runState } : {}), ...extra })
  await settle()
}

/** Shows a new conversation in the store's element, as the server does after a delete or "new chat". */
async function showNew(store: ReturnType<typeof chatStore>, key = 't:neu', extra: Record<string, unknown> = {}): Promise<void> {
  const stream = streamOf(store)
  stream.snapshot({ key, sessionId: '', seq: stream.lastSeq, ...extra })
  await settle()
}

/** A file the account attached, as the server lists it. */
function attached(id: string, fileName: string, mimeType: string, size: number): Record<string, unknown> {
  return { id, fileName, mimeType, size }
}

/** Tells the store's element that the files of the account changed, as the server does. */
function filesChanged(store: ReturnType<typeof chatStore>, files: Record<string, unknown>[], text = ''): void {
  streamOf(store).emit(FRAME_DRAFT_FILES, { text, attachments: files })
}

/** A recorded turn of a transcript as the server serialises it: the user's text and the answer. */
function recordedTurn(id: string, turnNumber: number, question: string, answer: string): Record<string, unknown> {
  return {
    id,
    turnNumber,
    timestamp: 1000,
    userParts: [{ id: `${id}-u`, type: 'text', timestamp: 1000, textData: { text: question } }],
    assistantParts: [{ id: `${id}-a`, type: 'text', timestamp: 1100, textData: { text: answer } }],
  }
}

/** The texts of the user's messages and the answers a store shows, in order. */
function texts(store: ReturnType<typeof chatStore>): string[] {
  return store
    .getState()
    .messages.filter((message) => message.type === 'user' || message.type === 'assistant_text')
    .map((message) => String((message as { text?: string }).text))
}

describe('the frames of a store', () => {
  afterEach(() => {
    delete (globalThis as unknown as Record<string, unknown>).EventSource
  })

  it('opens no connection of its own: its frames are patches of its control on the window stream', async () => {
    // A browser opens at most six connections to one server over HTTP/1.1, for all its tabs, and
    // the window's own stream holds one per page. A chat stream of its own made it two per page:
    // three tabs held all six, and no click of any tab reached the server any more (#867).
    const opened: string[] = []
    ;(globalThis as unknown as Record<string, unknown>).EventSource = class {
      constructor(url: string) {
        opened.push(url)
      }
      addEventListener(): void {}
      close(): void {}
    }
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    expect(opened).toEqual([])
    expect(commands).toEqual([])
    expect(streams.map((stream) => stream.conversation)).toEqual(['alpha'])
    streams[0].emit('run_started', { runId: 'r1' })
    expect(store.getState().busy).toBe(true)

    release()
  })

  it('listens to its control while an element holds it, and again when it comes back', async () => {
    const store = chatStore('alpha', BOOT)
    const first = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    expect(streams).toHaveLength(1)

    first()
    expect(streams[0].closed).toBe(true)

    // React remounts an effect on the same component in development: the instance comes back.
    const second = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    expect(streams).toHaveLength(2)
    expect(streams[1].closed).toBe(false)

    second()
    expect(streams[1].closed).toBe(true)
  })

  it('gives two elements of one conversation a store each, fed by its own control', async () => {
    const page = chatStore('page', BOOT)
    const dock = chatStore('dock', BOOT)
    expect(dock).not.toBe(page)
    const releasePage = page.subscribe(() => undefined, control('page'), DATA_URL)
    const releaseDock = dock.subscribe(() => undefined, control('dock'), DATA_URL)
    page.attach(BOOT)
    dock.attach(BOOT)
    await settle()

    expect(streams.map((stream) => stream.conversation).sort()).toEqual(['dock', 'page'])
    streams.find((stream) => stream.conversation === 'dock')!.emit('run_started', { runId: 'r1' })
    expect(dock.getState().busy).toBe(true)
    expect(page.getState().busy).toBe(false)

    releasePage()
    releaseDock()
  })

  it('applies every frame of a batch, as one message of the window stream may bring several', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    streams[0].emitBatch([
      { event: 'run_started', data: { runId: 'r1' } },
      { event: 'turn_started', data: { runId: 'r1' } },
      { event: 'text_delta', data: { runId: 'r1', text: 'Guten ' } },
      { event: 'text_delta', data: { runId: 'r1', text: 'Tag.' } },
    ])
    expect(store.getState().messages[store.getState().messages.length - 1]).toMatchObject({ type: 'assistant_text', text: 'Guten Tag.' })

    release()
  })

  it('drops a batch it holds already, and reads the conversation again after one it missed', async () => {
    runStateFrame = () => ({ sessionId: 's1', processing: true, tasksJson: '' })
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    streams[0].snapshot({ key: 's1', sessionId: 's1', seq: 0, transcript: { id: 's1', turnsJson: '' } })
    expect(store.getState().sessionId).toBe('s1')
    await settle()
    requested = []

    streams[0].emit('run_started', { runId: 'r1', sessionId: 's1' })
    expect(store.getState().busy).toBe(true)

    // The same batch again - in the snapshot of a full state that followed it, say - changes nothing.
    emitPatch('alpha', { frames: { seq: 1, frames: [{ event: 'run_completed', data: { sessionId: 's1' } }] } })
    expect(store.getState().busy).toBe(true)
    expect(requested).toEqual([])

    // A batch that went by unheard: the store reads transcript and run state instead of guessing.
    streams[0].skip()
    streams[0].emit('text_delta', { runId: 'r1', text: 'verloren' })
    await settle()
    expect(requested.filter((url) => url.includes(SESSION_DATA))).toHaveLength(1)
    expect(requested.filter((url) => url.includes(RUN_STATE_DATA))).toHaveLength(1)
    expect(texts(store)).not.toContain('verloren')

    // And goes on from the batch it took that news from.
    streams[0].emit('run_completed', { sessionId: 's1' })
    expect(store.getState().busy).toBe(false)

    release()
  })

  it('shows the conversation of the first snapshot, and of a later one only when it is newer', async () => {
    const store = chatStore('alpha', BOOT, {
      key: 's1',
      sessionId: 's1',
      seq: 3,
      transcript: { id: 's1', turnsJson: JSON.stringify([recordedTurn('t1', 1, 'Frage', 'Antwort')]) },
    })
    expect(store.getState().sessionId).toBe('s1')
    expect(texts(store)).toEqual(['Frage', 'Antwort'])

    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    // A full state taken before the batch the store applied shows what the store has already.
    emitPatch('alpha', { frames: { seq: 4, frames: [{ event: 'run_started', data: { runId: 'r2', sessionId: 's1' } }] } })
    streams[0].snapshot({
      key: 's1',
      sessionId: 's1',
      seq: 4,
      transcript: { id: 's1', turnsJson: JSON.stringify([recordedTurn('t1', 1, 'Frage', 'Veraltet')]) },
    })
    expect(texts(store)).not.toContain('Veraltet')

    // One taken after batches the store did not get - after a reconnect - is the conversation now.
    streams[0].snapshot({
      key: 's1',
      sessionId: 's1',
      seq: 9,
      transcript: {
        id: 's1',
        turnsJson: JSON.stringify([recordedTurn('t1', 1, 'Frage', 'Antwort'), recordedTurn('t2', 2, 'Noch eine', 'Neu')]),
      },
    })
    expect(texts(store)).toEqual(['Frage', 'Antwort', 'Noch eine', 'Neu'])

    // And the batches go on from there.
    emitPatch('alpha', { frames: { seq: 10, frames: [{ event: 'run_completed', data: { sessionId: 's1' } }] } })
    expect(store.getState().busy).toBe(false)
    expect(requested.filter((url) => url.includes(SESSION_DATA))).toEqual([])

    release()
  })

  it('follows the run of a snapshot without a transcript, as the dock launcher does', async () => {
    const store = chatStore('dock', BOOT, {
      key: 's1',
      sessionId: 's1',
      seq: 0,
      runState: { sessionId: 's1', processing: true, tasksJson: '' },
    })
    expect(store.getState().sessionId).toBe('s1')
    expect(store.getState().busy).toBe(true)
  })
})

describe('the transcript', () => {
  it('is what chatReducer makes of the dispatched actions', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    store.actions.dispatch({ type: 'ADD_USER', id: 'u1', text: 'Wie hoch ist die Rechnung?' })
    store.actions.dispatch({ type: 'ADD_ASSISTANT', id: 'a1', text: '', isStreaming: true })
    store.actions.dispatch({ type: 'APPEND_TEXT', id: 'a1', delta: 'Sie liegt bei ' })
    store.actions.dispatch({ type: 'APPEND_TEXT', id: 'a1', delta: '1.240 €.' })
    store.actions.dispatch({ type: 'FINALIZE_TEXT', id: 'a1' })

    const messages = store.getState().messages
    expect(messages.map((m) => m.type)).toEqual(['user', 'assistant_text'])
    expect(messages[1]).toMatchObject({ text: 'Sie liegt bei 1.240 €.', isStreaming: false })

    await settle()
    release()
  })

  it('tells its subscribers once per change', async () => {
    const store = chatStore('alpha', BOOT)
    const seen = vi.fn()
    const release = store.subscribe(seen)

    store.actions.dispatch({ type: 'ADD_USER', id: 'u1', text: 'eins' })
    expect(seen).toHaveBeenCalledTimes(1)
    // START_RUN is idempotent per run id, so the second one changes nothing and says nothing.
    store.actions.dispatch({ type: 'START_RUN', runId: 'r1' })
    store.actions.dispatch({ type: 'START_RUN', runId: 'r1' })
    expect(seen).toHaveBeenCalledTimes(2)

    await settle()
    release()
  })
})

/**
 * A host's own turn counter, as an application built on the chat writes one.
 *
 * It is the reason this matters: the host does not read the transcript for display, it counts it,
 * and an extra message shifts every number it writes into the prompt.
 */
function turnCounter(seen: number[]) {
  return (ctx: { messages: ChatMessage[] }) => {
    const turn = ctx.messages.filter((message) => message.type === 'user').length + 1
    seen.push(turn)
    return `turn: ${turn}`
  }
}

describe('the host\'s context prefix', () => {
  /**
   * The prefix describes the conversation the message is being added to, not the one it is already
   * in.
   *
   * The store's dispatch updates its state at once, so composing the outbound text after it would
   * hand the host the outgoing message - and a host that counts user messages would write turn 2
   * into the first message of a fresh chat.
   */
  it('contextTag sees the transcript without the outgoing message', async () => {
    const fresh = chatStore('alpha', BOOT)
    const releaseFresh = fresh.subscribe(() => undefined, control(), DATA_URL)
    const firstTurn: number[] = []

    await fresh.actions.send('allererste Frage', { contextTag: turnCounter(firstTurn) })

    expect(firstTurn).toEqual([1])
    expect(sentTexts[0]).toBe('<context>turn: 1</context>\nallererste Frage')

    await settle()
    releaseFresh()

    const ongoing = chatStore('beta', BOOT)
    const releaseOngoing = ongoing.subscribe(() => undefined, control(), DATA_URL)
    // One completed exchange already in the transcript.
    ongoing.actions.dispatch({ type: 'ADD_USER', id: 'u1', text: 'erste Frage' })
    ongoing.actions.dispatch({ type: 'ADD_ASSISTANT', id: 'a1', text: 'Antwort', isStreaming: false })
    const secondTurn: number[] = []

    await ongoing.actions.send('zweite Frage', { contextTag: turnCounter(secondTurn) })

    expect(secondTurn).toEqual([2])
    expect(sentTexts[1]).toBe('<context>turn: 2</context>\nzweite Frage')

    await settle()
    releaseOngoing()
  })

  it('sends the draft unchanged when the host contributes no prefix', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    await store.actions.send('ohne Prefix')

    expect(sentTexts).toEqual(['ohne Prefix'])

    await settle()
    release()
  })
})

/**
 * Sending is a command of the chat controls (`ChatControl#CMD_SEND`): one command creates the chat
 * a first message goes to, an edit drops and sends in one, and the files attached to the message
 * wait on the server.
 */
describe('sending', () => {
  /** The policy a chat control publishes for images and PDF. */
  const IMAGES_AND_PDF = {
    accept: 'image/png,image/jpeg,application/pdf',
    types: ['image/png', 'image/jpeg', 'application/pdf'],
    typeNames: ['PNG', 'JPEG', 'PDF'],
    maxFiles: 5,
    maxFileSize: 10 * 1024 * 1024,
    maxMessageSize: 50 * 1024 * 1024,
  }

  /** A labelled stand-in for a picked file. */
  function file(name: string, type: string, size = 4): File {
    return new File([new Uint8Array(size)], name, { type })
  }

  it('creates the chat a first message goes to with the send, in one command', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    expect(await store.actions.send('Wie viele Rechnungen sind offen?')).toBe(true)

    expect(turnCommands).toEqual([CMD_SEND])
    expect(sentBodies[0][ARG_SESSION_ID]).toBe('')
    expect(store.getState().sessionId).toBe('s1')
    expect(store.getState().sessions.map((session) => session.title)).toEqual(['Titel: Wie viele Rechnungen sind offen?'])

    await store.actions.send('Und davon überfällig?')
    expect(sentBodies[1][ARG_SESSION_ID]).toBe('s1')
    expect(store.getState().sessions.map((session) => session.title)).toEqual(['Titel: Wie viele Rechnungen sind offen?'])

    await settle()
    release()
  })

  it('shows the reason of a refusal, keeps no chat, and takes the message back', async () => {
    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_FORBIDDEN, [FIELD_REASON]: 'Nicht erlaubt.' })
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    expect(await store.actions.send('Hallo')).toBe(false)

    expect(store.getState().notice).toBe('Nicht erlaubt.')
    expect(store.getState().noticeTone).toBe('info')
    expect(store.getState().sessionId).toBeNull()
    expect(store.getState().sessions).toEqual([])
    expect(store.getState().messages).toEqual([])
    expect(store.getState().busy).toBe(false)
    // The server takes back the chat it created for the refused send; the browser asks nothing.
    expect(deleted).toEqual([])

    await settle()
    release()
  })

  it('tells a ceiling that will pass from a refusal, and the busy chat from both', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_REJECTED, [FIELD_REASON]: 'Gleich wieder.' })
    expect(await store.actions.send('Hallo')).toBe(false)
    expect(store.getState().notice).toBe('Gleich wieder.')
    expect(store.getState().noticeTone).toBe('info')

    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_BUSY })
    expect(await store.actions.send('Hallo')).toBe(false)
    expect(store.getState().notice).toBe(bundle('de').busyHint)
    expect(store.getState().busy).toBe(false)

    await settle()
    release()
  })

  /** The hint asks to wait for the end of the run, so the end of the run takes it down. */
  it('takes the hint to wait down when the run has ended', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    streams[0].emit('run_started', { runId: 'r1' })
    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_BUSY })
    expect(await store.actions.send('Zu früh')).toBe(false)
    expect(store.getState().notice).toBe(bundle('de').busyHint)

    streams[0].emit('run_completed', { runId: 'r1' })
    expect(store.getState().busy).toBe(false)
    expect(store.getState().notice).toBe('')

    // Another line said since is not the hint, and stays.
    streams[0].emit('run_started', { runId: 'r2' })
    expect(await store.actions.send('Zu früh')).toBe(false)
    store.actions.showNotice('Etwas anderes')
    streams[0].emit('run_completed', { runId: 'r2' })
    expect(store.getState().notice).toBe('Etwas anderes')

    await settle()
    release()
  })

  it('keeps the text without a word while the user is asked', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_ASKED })
    expect(await store.actions.send('Hallo')).toBe(false)
    expect(store.getState().notice).toBe('')
    expect(store.getState().busy).toBe(false)
    expect(store.getState().messages).toEqual([])

    await settle()
    release()
  })

  it('keeps showing the run that made the chat refuse a send as busy', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    streams[0].emit('run_started', { runId: 'r1' })
    expect(store.getState().busy).toBe(true)

    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_BUSY })
    expect(await store.actions.send('Zu früh')).toBe(false)

    expect(store.getState().notice).toBe(bundle('de').busyHint)
    expect(store.getState().busy).toBe(true)

    await settle()
    release()
  })

  describe('the files of a sent message', () => {
    const CSV = { fileId: 'AgentFile:7', name: 'daten.csv', mediaType: 'text/csv', size: 12 }
    const PNG = { fileId: 'AgentFile:8', name: 'bild.png', mediaType: 'image/png', size: 4 }
    const went = (files: object[], more: object = {}) => async () =>
      ({ success: true, [FIELD_STATUS]: STATUS_PROCESSING, [FIELD_SESSION_ID]: 's1', [FIELD_FILES]: files, ...more })
    const message = (store: ReturnType<typeof chatStore>) => store.getState().messages.find((m) => m.type === 'user')!
    const filesOf = (store: ReturnType<typeof chatStore>) => {
      const user = message(store)
      return user.type === 'user' ? user.files : undefined
    }

    it('shows them at once, and names them by the reply', async () => {
      const store = chatStore('alpha', BOOT)
      const release = store.subscribe(() => undefined, control(), DATA_URL)
      store.attach(BOOT)
      await settle()
      filesChanged(store, [attached('f1', 'daten.csv', 'text/csv', 12)])
      let reply: (answer: CommandResponse) => void = () => undefined
      turnAnswer = () => new Promise((resolve) => (reply = resolve))

      const sending = store.actions.send('')
      await settle()
      expect(filesOf(store)).toEqual([{ name: 'daten.csv', mediaType: 'text/csv', size: 12 }])
      expect(message(store)).toMatchObject({ text: '' })
      // Its own message comes back as a frame, too.
      streams[0].emit(FRAME_MESSAGE_SENT, { turnId: 't1', userText: '', turnNumber: 1, files: [CSV] })
      expect(store.getState().messages).toHaveLength(1)

      reply(await went([CSV])())
      await sending
      expect(filesOf(store)).toEqual([CSV])
      release()
    })

    it('stay as the edit says, and all of them when the message is answered again', async () => {
      const store = chatStore('alpha', BOOT)
      const release = store.subscribe(() => undefined, control(), DATA_URL)
      store.attach(BOOT)
      await settle()
      turnAnswer = went([CSV, PNG])
      await store.actions.send('Frage')
      streams[0].emit('run_started', { runId: 'r1' })

      turnAnswer = went([PNG], { [FIELD_REMOVED_TURNS]: 1 })
      await store.actions.editSend(message(store).id, 0, '', { keepFiles: ['AgentFile:8'] })
      expect(sentBodies[1][ARG_KEEP_FILES]).toEqual(['AgentFile:8'])
      expect(message(store)).toMatchObject({ text: '', edited: true, files: [PNG] })
      streams[0].emit('run_started', { runId: 'r2' })

      await store.actions.regenerate(message(store).id, 0)
      expect(message(store)).toMatchObject({ text: '', edited: true, files: [PNG] })
      release()
    })

    it('stay on the message when the edit is refused', async () => {
      const store = chatStore('alpha', BOOT)
      const release = store.subscribe(() => undefined, control(), DATA_URL)
      store.attach(BOOT)
      await settle()
      turnAnswer = went([CSV])
      await store.actions.send('Frage')
      turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_BUSY })
      await store.actions.editSend(message(store).id, 0, 'Anders', { keepFiles: [] })
      expect(message(store)).toMatchObject({ text: 'Frage', files: [CSV] })
      release()
    })
  })

  it('edits in one command, and puts the conversation back when the edit is refused', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    await store.actions.send('erste Frage')
    store.actions.dispatch({ type: 'ADD_ASSISTANT', id: 'a1', text: 'Antwort', isStreaming: false })
    const userId = store.getState().messages[0].id
    const before = store.getState().messages

    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_BUSY })
    expect(await store.actions.editSend(userId, 0, 'andere Frage')).toBe(false)
    expect(turnCommands).toEqual([CMD_SEND, CMD_EDIT_SEND])
    expect(sentBodies[1][ARG_FROM_TURN]).toBe(0)
    expect(sentBodies[1][ARG_SESSION_ID]).toBe('s1')
    expect(store.getState().messages).toEqual(before)

    turnAnswer = async () => ({
      success: true,
      [FIELD_STATUS]: STATUS_PROCESSING,
      [FIELD_SESSION_ID]: 's1',
      [FIELD_REMOVED_TURNS]: 1,
    })
    expect(await store.actions.editSend(userId, 0, 'andere Frage')).toBe(true)
    const texts = store.getState().messages.filter((m) => m.type === 'user').map((m) => (m as { text: string }).text)
    expect(texts).toEqual(['andere Frage'])

    // The message answered again is the edited one, so it keeps its mark.
    turnAnswer = async () => ({
      success: true,
      [FIELD_STATUS]: STATUS_PROCESSING,
      [FIELD_REMOVED_TURNS]: 1,
      [FIELD_TEXT]: 'andere Frage',
    })
    await store.actions.regenerate(store.getState().messages[0].id, 0)
    expect(store.getState().messages).toMatchObject([{ type: 'user', text: 'andere Frage', edited: true }])

    await settle()
    release()
  })

  it('answers the last message again, with the message the server sent again', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    await store.actions.send('erste Frage')
    store.actions.dispatch({ type: 'ADD_ASSISTANT', id: 'a1', text: 'Antwort', isStreaming: false })
    const userId = store.getState().messages[0].id
    turnAnswer = async () => ({
      success: true,
      [FIELD_STATUS]: STATUS_PROCESSING,
      [FIELD_REMOVED_TURNS]: 1,
      [FIELD_TEXT]: 'erste Frage',
    })

    await store.actions.regenerate(userId, 0)

    expect(turnCommands).toEqual([CMD_SEND, CMD_REGENERATE])
    expect(store.getState().messages.map((m) => m.type)).toEqual(['user'])
    expect(store.getState().messages[0]).toMatchObject({ edited: undefined })
    expect(store.getState().busy).toBe(true)

    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_FORBIDDEN, [FIELD_REASON]: 'Nein.' })
    await store.actions.regenerate(store.getState().messages[0].id, 0)
    expect(store.getState().notice).toBe('Nein.')

    await settle()
    release()
  })

  it('uploads the files the server takes, and says why it left the others out', async () => {
    answerUploads(async () => ({ success: true, [FIELD_REASON]: ['zwei.png: zu viele'] }))
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL, tlUpload)

    store.takeSubjectFeatures({ attachments: IMAGES_AND_PDF })

    const refused = await store.actions.attach([
      file('eins.png', 'image/png'),
      file('zwei.png', 'image/png'),
      file('notiz.txt', 'text/plain'),
    ])

    expect(uploads.map((files) => files.map((f) => f.name))).toEqual([['eins.png', 'zwei.png']])
    expect(refused).toBe(
      `notiz.txt: ${bundle('de').typeNotAllowed('PNG, JPEG, PDF')} · zwei.png: zu viele`,
    )

    await settle()
    release()
  })

  it('shows the files the server lists, and sends a message with them once they arrived', async () => {
    let arrive: () => void = () => undefined
    answerUploads(
      () =>
        new Promise((resolve) => {
          arrive = () => resolve({ success: true })
        }),
    )
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL, tlUpload)
    store.attach(BOOT)
    await settle()

    const attaching = store.actions.attach([file('bild.png', 'image/png')])
    const sending = store.actions.send('Was zeigt das Bild?')
    await settle()
    // The send waits for the file on its way.
    expect(turnCommands).toEqual([])

    filesChanged(store, [attached('f1', 'bild.png', 'image/png', 4)])
    expect(store.getState().draftAttachments.map((f) => f.fileName)).toEqual(['bild.png'])
    arrive()
    await attaching
    expect(await sending).toBe(true)

    expect(turnCommands).toEqual([CMD_SEND])
    expect(store.getState().draftAttachments).toEqual([])

    await settle()
    release()
  })

  it('checks the files of a new chat against the policy of the subject features, counting what is attached', async () => {
    answerUploads(async () => ({ success: true, [FIELD_REASON]: [] }))
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL, tlUpload)
    store.attach(BOOT)
    await settle()
    store.takeSubjectFeatures({
      attachments: { ...IMAGES_AND_PDF, maxFiles: 3, maxFileSize: 100, maxMessageSize: 150 },
    })
    filesChanged(store, [attached('f1', 'a.pdf', 'application/pdf', 90)])

    const refused = await store.actions.attach([
      file('gross.png', 'image/png', 101),
      file('passt.png', 'image/png', 50),
      file('zuviel.png', 'image/png', 20),
    ])

    const labels = bundle('de')
    expect(uploads.map((files) => files.map((f) => f.name))).toEqual([['passt.png']])
    expect(refused).toBe(
      `gross.png: ${labels.largerThan('100 B')} · zuviel.png: ${labels.messageLargerThan('150 B')}`,
    )
    release()
  })

  it('uploads a file whose type only the server can tell, and shows its refusal', async () => {
    const sentence = 'bericht: Dieser Dateityp kann nicht angehängt werden. Erlaubte Typen: PNG, JPEG, PDF.'
    answerUploads(async () => ({ success: true, [FIELD_REASON]: [sentence] }))
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL, tlUpload)
    store.takeSubjectFeatures({ attachments: IMAGES_AND_PDF })

    // The chat is not created yet.
    expect(store.getState().sessionId).toBeNull()
    expect(await store.actions.attach([file('bericht', '')])).toBe(sentence)
    expect(uploads.map((files) => files.map((f) => f.name))).toEqual([['bericht']])

    release()
  })

  it('leaves the decision to the server while no policy is known', async () => {
    answerUploads(async () => ({ success: true, [FIELD_REASON]: [] }))
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL, tlUpload)

    expect(await store.actions.attach([file('notiz.txt', 'text/plain')])).toBe('')
    expect(uploads.map((files) => files.map((f) => f.name))).toEqual([['notiz.txt']])
    release()
  })

  it('takes a file off the message through the command', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL, tlUpload)
    store.attach(BOOT)
    await settle()
    filesChanged(store, [attached('f1', 'a.pdf', 'application/pdf', 4)])

    store.actions.removeAttachment('f1')

    expect(store.getState().draftAttachments).toEqual([])
    const removal = commands.find((command) => command.name === CMD_REMOVE_ATTACHMENT)
    expect(removal?.args).toEqual({ [ARG_ATTACHMENT_ID]: 'f1', [ARG_SESSION_ID]: '' })

    await settle()
    release()
  })

  it('shows the files of the conversation on screen, and attaches in that conversation', async () => {
    const store = chatStore('alpha', BOOT, {
      key: 't:neu',
      sessionId: '',
      seq: 0,
      draftAttachments: [attached('f2', 'neu.png', 'image/png', 4)],
    })
    const release = store.subscribe(() => undefined, control(), DATA_URL, tlUpload)
    store.attach(BOOT)
    await settle()
    expect(store.getState().draftAttachments.map((f) => f.fileName)).toEqual(['neu.png'])
    await store.actions.attach([file('noch.png', 'image/png')])
    expect(uploadForms[0].get('sessionId')).toBe('')

    await show(store, 's1', { draftAttachments: [attached('f1', 'a.png', 'image/png', 4)] })
    expect(store.getState().draftAttachments.map((f) => f.fileName)).toEqual(['a.png'])
    await store.actions.attach([file('b.png', 'image/png')])
    expect(uploadForms[1].get('sessionId')).toBe('s1')

    store.actions.removeAttachment('f1')
    expect(store.getState().draftAttachments).toEqual([])
    expect(commands.find((command) => command.name === CMD_REMOVE_ATTACHMENT)?.args).toEqual({
      [ARG_ATTACHMENT_ID]: 'f1',
      [ARG_SESSION_ID]: 's1',
    })

    await showNew(store, 't:neu', { draftAttachments: [attached('f2', 'neu.png', 'image/png', 4)] })
    expect(store.getState().draftAttachments.map((f) => f.fileName)).toEqual(['neu.png'])

    await settle()
    release()
  })
})

/**
 * What a page states about the situation travels beside the message, never inside it (#437): the
 * server evaluates the chat element's `<context>` when the message is sent, so the browser carries
 * none of it.
 */
describe('context facts', () => {
  it('sends the text alone: the server states the facts itself', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    await store.actions.send('Was steht an?')

    expect(sentTexts).toEqual(['Was steht an?'])
    expect(sentBodies[0].facts).toBeUndefined()

    await settle()
    release()
  })
})

describe('the stream', () => {
  /*
   * A background subagent asks while its lead may be resting (#695). The card has to say whose
   * question it is, so the store keeps who asks - from the question frame, and for an approval from
   * the subagent id of the delegation frame, named through the subagent list.
   */
  it('keeps which subagent asks a question or an approval', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('subagent_started', { subagentId: 'sa-2', targetAgentName: 'researcher' })
    stream.emit('user_interaction', {
      requestId: 'interaction-x-1',
      question: 'Which region?',
      type: 'text',
      askedBySubagentId: 'sa-2',
      askedByAgent: 'researcher',
    })
    stream.emit('delegation_event', {
      subagentId: 'sa-2',
      eventType: 'approval_required',
      eventData: JSON.stringify({ approvalRequestId: 'ap-1', toolName: 'createObject', argsJson: '{}' }),
    })
    stream.emit('user_interaction', { requestId: 'interaction-y-1', question: 'Main agent asks', type: 'text' })

    const messages = store.getState().messages
    expect(messages.find((m) => m.id === 'interaction-x-1')).toMatchObject({
      askedBy: { subagentId: 'sa-2', agent: 'researcher' },
    })
    expect(messages.find((m) => m.id === 'ap-1')).toMatchObject({
      askedBy: { subagentId: 'sa-2', agent: 'researcher' },
    })
    expect(messages.find((m) => m.id === 'interaction-y-1')).not.toHaveProperty('askedBy.subagentId')

    await settle()
    release()
  })

  /**
   * A refused call never starts, and neither does one the run was stopped before. The recorded turn
   * holds both as calls that ended, and the live turn has to, or its steps change with a reload.
   */
  it('keeps a call that ended without having started, as the recorded turn does', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    const call = { toolCallId: 'call-1', toolName: 'createObject' }
    const argsJson = '{"name":"Test B"}'

    stream.emit('approval_required', { ...call, approvalRequestId: 'ap-1', argsJson, displayReason: 'Creates data.' })
    stream.emit('approval_resolved', { ...call, approvalRequestId: 'ap-1', outcome: 'REJECTED' })
    stream.emit('tool_denied', { ...call, reason: 'User denied.' })
    stream.emit('tool_failed', { toolCallId: 'call-2', toolName: 'query', errorMessage: 'Cancelled.', durationMs: 0 })

    const steps = (messages: ChatMessage[]) =>
      messages.flatMap((m) =>
        m.type === 'approval_request'
          ? [[m.type, m.toolCallId, m.toolName, m.outcome]]
          : m.type === 'tool_call'
            ? [[m.type, m.toolUseId, m.name, m.status, m.toolUseId === 'call-1' ? m.input : null]]
            : m.type === 'tool_result'
              ? [[m.type, m.toolUseId, m.output, m.isError]]
              : [],
      )
    const recorded = turnsJsonToMessages(
      JSON.stringify([
        {
          id: 't1',
          turnNumber: 1,
          timestamp: 1,
          userParts: [{ id: 'u', type: 'text', timestamp: 1, textData: { text: 'Create it.' } }],
          assistantParts: [
            {
              id: 'ap-1',
              type: 'approval',
              timestamp: 2,
              approvalData: { ...call, argsJson, displayReason: 'Creates data.', decision: 'DENIED' },
            },
            {
              id: 'call-1',
              type: 'tool_call',
              timestamp: 3,
              toolCallData: { toolName: 'createObject', argsJson, status: 'DENIED', denyReason: 'User denied.' },
            },
            {
              id: 'call-2',
              type: 'tool_call',
              timestamp: 4,
              toolCallData: { toolName: 'query', argsJson: '{}', status: 'FAILED', errorMessage: 'Cancelled.' },
            },
          ],
        },
      ]),
    )
    expect(steps(store.getState().messages)).toEqual(steps(recorded))
    expect(steps(recorded)).toHaveLength(5)

    await settle()
    release()
  })

  /** A sign-in card is a card of its own kind: it names the service, the agent and the hint. */
  it('keeps what a sign-in card shows', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    streams[0].emit('user_interaction', {
      requestId: 'interaction-s-1',
      question: 'Recherche möchte Gitea nutzen. Dafür ist eine Anmeldung nötig.',
      header: 'Anmeldung',
      type: 'sign_in',
      signIn: { server: 'gitea', label: 'Gitea', method: 'token', hint: 'Settings', agent: 'Recherche' },
    })

    expect(store.getState().messages.find((m) => m.id === 'interaction-s-1')).toMatchObject({
      type: 'interaction_request',
      interactionType: 'sign_in',
      signIn: { server: 'gitea', label: 'Gitea', method: 'token', hint: 'Settings', agent: 'Recherche' },
    })

    await settle()
    release()
  })

  /*
   * Two subagents at work: each one's steps and text go to its own card, none into the lead's
   * transcript, where they used to be drawn flat and nameless (#702). Its approval still reaches the
   * prompt stack.
   */
  it('keeps each subagent\'s steps and text apart from the transcript', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    const child = (subagentId: string, eventType: string, data: unknown) =>
      stream.emit('delegation_event', { subagentId, eventType, eventData: JSON.stringify(data) })

    stream.emit('subagent_started', { subagentId: 'sa-1', targetAgentName: 'researcher', detail: 'find X', parentToolCallId: 'call-1' })
    stream.emit('subagent_started', { subagentId: 'sa-2', targetAgentName: 'writer', detail: 'draft Y', parentToolCallId: 'call-2' })
    child('sa-1', 'turn_started', { turnNumber: 1 })
    child('sa-1', 'text_delta', { text: 'Searching first.' })
    child('sa-1', 'tool_started', { toolCallId: 't1', toolName: 'webSearch', argsJson: '{"q":"X"}' })
    child('sa-2', 'tool_started', { toolCallId: 't2', toolName: 'query', argsJson: '{}' })
    child('sa-2', 'tool_completed', { toolCallId: 't2', toolName: 'query' })
    child('sa-2', 'approval_required', { approvalRequestId: 'ap-1', toolName: 'createObject', argsJson: '{}' })

    const state = store.getState()
    expect(state.subagents.find((s) => s.subagentId === 'sa-1')).toMatchObject({ parentToolCallId: 'call-1', task: 'find X' })
    expect(state.subagentLive['sa-1'].steps).toEqual([
      { toolUseId: 't1', name: 'webSearch', summary: 'X', status: 'running' },
    ])
    expect(state.subagentLive['sa-1'].turns).toBe(1)
    expect(state.subagentLive['sa-2'].steps).toEqual([
      { toolUseId: 't2', name: 'query', summary: '', status: 'done' },
    ])
    expect(state.messages.some((m) => m.type === 'tool_call')).toBe(false)
    expect(state.messages.find((m) => m.id === 'ap-1')).toMatchObject({ askedBy: { subagentId: 'sa-2', agent: 'writer' } })

    // The end frame names no agent; the card keeps the name it had.
    stream.emit('subagent_completed', { subagentId: 'sa-1', targetAgentName: '', detail: 'X is 42.' })
    expect(store.getState().subagents.find((s) => s.subagentId === 'sa-1')).toMatchObject({
      targetAgentName: 'researcher',
      status: 'DONE',
      task: 'find X',
    })

    await settle()
    release()
  })

  /*
   * A window that opened the chat while the subagent was at work never saw it start: its card stands
   * on the recorded part. The end frame says which call started it, so that card ends too, and its
   * transcript opens by the run the frame names.
   */
  it('ends the card of a subagent this window did not see start', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('subagent_completed', {
      subagentId: 'sa-1',
      targetAgentName: '',
      detail: 'X is 42.',
      parentToolCallId: 'call-1',
      childRunId: 'run-1',
    })

    const running: SubagentRef = {
      type: 'subagent_ref', id: 'p1', subagentId: 'sa-1', agentName: 'researcher', task: 'find X',
      parentToolCallId: 'call-1', childRunId: '', status: 'RUNNING', summary: '', timestamp: 0,
    }
    const spawn: ChatMessage = {
      type: 'tool_call', id: 'c1', toolUseId: 'call-1', name: 'spawn_subagent', input: {}, status: 'done', depth: 0, timestamp: 0,
    }
    const cards = cardsForTurn([spawn, running], store.getState().subagents, {}, new Set())
    expect(cards).toHaveLength(1)
    expect(cards[0]).toMatchObject({ status: 'DONE', summary: 'X is 42.', task: 'find X', childRunId: 'run-1' })

    await settle()
    release()
  })

  /*
   * The user writes to a subagent from its card: the message goes to that subagent of this chat, the
   * card shows it as sent, and as read once the subagent's frame says it read it.
   */
  it('sends a message to one subagent and marks it read when the subagent has read it', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    stream.emit('subagent_started', { subagentId: 'sa-1', targetAgentName: 'researcher', detail: 'find X', parentToolCallId: 'call-1' })

    expect(await store.actions.messageSubagent('sa-1', 'call-1', 'Only 2026.')).toBe('sent')

    expect(subagentMessages).toHaveLength(1)
    expect(subagentMessages[0]).toMatchObject({
      [ARG_SUBAGENT_ID]: 'sa-1',
      parentToolCallId: 'call-1',
      text: 'Only 2026.',
    })
    expect(store.getState().subagentLive['sa-1'].notes).toEqual([{ id: 'm1', text: 'Only 2026.', read: false }])

    stream.emit('delegation_event', {
      subagentId: 'sa-1',
      eventType: 'user_message_read',
      eventData: JSON.stringify({ messages: [{ id: 'm1', text: 'Only 2026.' }] }),
    })
    expect(store.getState().subagentLive['sa-1'].notes).toEqual([{ id: 'm1', text: 'Only 2026.', read: true }])

    await settle()
    release()
  })

  /*
   * A synchronous delegation's steps go to its card at the lead's delegate_to_* call; the lead's
   * transcript keeps only the lead's own steps (#703).
   */
  it('keeps a synchronous delegation\'s steps out of the lead\'s transcript', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    const before = store.getState().messages.length

    const frame = (eventType: string, data: unknown) =>
      stream.emit('delegation_event', { subagentId: '', delegationToolCallId: 'call-d', eventType, eventData: JSON.stringify(data) })
    frame('tool_started', { toolCallId: 't1', toolName: 'webSearch', argsJson: '{"q":"X"}' })
    frame('tool_completed', { toolCallId: 't1', toolName: 'webSearch', result: 'r', durationMs: 5 })
    frame('run_completed', { runId: 'child', reason: 'COMPLETE' })

    expect(store.getState().messages).toHaveLength(before)
    const live = store.getState().delegationLive['call-d']
    expect(live.steps).toEqual([{ toolUseId: 't1', name: 'webSearch', summary: 'X', status: 'done' }])
    expect(live.ended).toBe('DONE')

    await settle()
    release()
  })

  /* The end frame names the stop reason: a stop at a limit reads as such, not as done (#786). */
  it('ends a subagent stopped at its limit as such', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    stream.emit('subagent_started', { subagentId: 'sa-1', targetAgentName: 'researcher', detail: 'find X', parentToolCallId: 'call-1' })
    stream.emit('subagent_started', { subagentId: 'sa-2', targetAgentName: 'researcher', detail: 'find Y', parentToolCallId: 'call-2' })

    stream.emit('subagent_completed', { subagentId: 'sa-1', detail: 'X is 4..', stopReason: 'MAX_TURNS' })
    stream.emit('subagent_completed', { subagentId: 'sa-2', detail: 'Y is 7.', stopReason: 'COMPLETE' })

    expect(store.getState().subagents.map((item) => item.status)).toEqual(['LIMIT', 'DONE'])
    await settle()
    release()
  })

  /*
   * A subagent beyond the cap waits; its card says so until the server says it has started - its
   * own steps say nothing about that.
   */
  it('shows a queued subagent as waiting until the server says it started', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    const sa5 = () => store.getState().subagents.find((s) => s.subagentId === 'sa-5')

    stream.emit('subagent_started', { subagentId: 'sa-5', targetAgentName: 'researcher', detail: 'find X', queued: true })
    // Not started, so no run yet whose transcript could be opened (#834).
    expect(sa5()).toMatchObject({ status: 'QUEUED', task: 'find X', hasTranscript: false })

    stream.emit('subagent_running', { subagentId: 'sa-5', parentToolCallId: 'call-5' })
    expect(sa5()).toMatchObject({
      status: 'RUNNING',
      targetAgentName: 'researcher',
      task: 'find X',
      hasTranscript: true,
      parentToolCallId: 'call-5',
    })

    await settle()
    release()
  })

  /*
   * A queued subagent whose first act is a request for approval: the request goes to the prompt
   * stack, never to the card, and the card still says the subagent works - it used to stay "queued".
   */
  it('shows a queued subagent whose first act is an approval as running', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    const sa6 = () => store.getState().subagents.find((s) => s.subagentId === 'sa-6')

    stream.emit('subagent_started', { subagentId: 'sa-6', targetAgentName: 'writer', detail: 'draft Y', queued: true })
    stream.emit('subagent_running', { subagentId: 'sa-6' })
    stream.emit('delegation_event', {
      subagentId: 'sa-6',
      eventType: 'approval_required',
      eventData: JSON.stringify({ approvalRequestId: 'ap-6', toolName: 'createObject', argsJson: '{}' }),
    })

    expect(sa6()).toMatchObject({ status: 'RUNNING' })
    expect(store.getState().messages.find((m) => m.id === 'ap-6')).toMatchObject({
      askedBy: { subagentId: 'sa-6', agent: 'writer' },
    })

    await settle()
    release()
  })

  /* A step of a queued subagent is no evidence that it started; only the server's frame is. */
  it('leaves a queued subagent queued on a step of its own', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('subagent_started', { subagentId: 'sa-7', targetAgentName: 'researcher', detail: 'find Z', queued: true })
    stream.emit('delegation_event', { subagentId: 'sa-7', eventType: 'turn_started', eventData: '{"turnNumber":1}' })

    expect(store.getState().subagents.find((s) => s.subagentId === 'sa-7')).toMatchObject({ status: 'QUEUED' })

    await settle()
    release()
  })

  /* A start frame that arrives after the subagent's end does not bring it back to life. */
  it('keeps an ended subagent ended on a late start frame', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('subagent_started', { subagentId: 'sa-8', targetAgentName: 'researcher', detail: 'find W', queued: true })
    stream.emit('subagent_cancelled', { subagentId: 'sa-8' })
    stream.emit('subagent_running', { subagentId: 'sa-8' })

    expect(store.getState().subagents.find((s) => s.subagentId === 'sa-8')).toMatchObject({ status: 'CANCELLED' })

    await settle()
    release()
  })

  /*
   * Subagents reported back while the agent was idle, and the server started a turn for them: the
   * line opens that turn, ahead of its run; when no more are started, the strip says so.
   */
  it('opens a turn started for subagent news with the wake line', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('lead_woken', {
      finished: 1,
      asking: 0,
      subagents: [{ subagentId: 'sa-1', agentName: 'researcher', reason: 'FINISHED', parentToolCallId: 'call-1', question: '' }],
    })
    stream.emit('run_started', { runId: 'r9' })
    stream.emit('turn_started', {})
    stream.emit('message_complete', { contentText: 'Der Subagent hat X gefunden.' })

    const messages = store.getState().messages
    const woken = messages.findIndex((m) => m.type === 'notice' && m.kind === 'lead_woken')
    expect(woken).toBeGreaterThanOrEqual(0)
    expect(woken).toBeLessThan(messages.findIndex((m) => m.type === 'assistant_text'))
    expect(messages[woken]).toMatchObject({ woken: [{ subagentId: 'sa-1', reason: 'FINISHED', parentToolCallId: 'call-1' }] })
    expect(store.getState().busy).toBe(false)

    stream.emit('lead_wakes_exhausted', { wakes: 5 })
    expect(store.getState().notice).toBe(bundle(BOOT.language).leadWakesExhausted)

    await settle()
    release()
  })

  it('drives the run state and the transcript', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    expect(store.getState().busy).toBe(true)

    stream.emit('turn_started', {})
    stream.emit('text_delta', { text: 'Teil eins' })
    stream.emit('message_complete', { contentText: 'Teil eins und zwei' })

    const answer = store.getState().messages.find((m) => m.type === 'assistant_text')
    expect(answer).toMatchObject({ text: 'Teil eins und zwei', isStreaming: false })
    expect(store.getState().busy).toBe(false)

    await settle()
    release()
  })

  /*
   * The same chat is open in two windows and the other one sends: this window learns of the message
   * only from the run's start, and shows the answer as a turn of its own rather than as more of the
   * turn before.
   */
  it('opens the turn of a run another window sent for with its message', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1', userText: 'Frage aus dem anderen Fenster' })
    stream.emit('turn_started', {})
    stream.emit('text_delta', { text: 'Antwort' })
    stream.emit('message_complete', { contentText: 'Antwort' })

    const messages = store.getState().messages
    expect(messages.map((m) => m.type)).toEqual(['user', 'run_meta', 'assistant_text'])
    expect(messages[0]).toMatchObject({ text: 'Frage aus dem anderen Fenster' })

    await settle()
    release()
  })

  describe('a run another window sent for', () => {
    const USER = (id: string, text: string, edited?: boolean): ChatMessage =>
      ({ type: 'user', id, text, timestamp: 1, ...(edited ? { edited } : {}) })
    const ANSWER = (id: string, text: string): ChatMessage =>
      ({ type: 'assistant_text', id, text, isStreaming: false, timestamp: 2 })
    const TWO_TURNS = [USER('u1', 'Erste'), ANSWER('a1', 'Antwort 1'), USER('u2', 'Zweite'), ANSWER('a2', 'Antwort 2')]

    /** What the window shows, as one line a message; the line of a run is left out. */
    const shown = (store: ReturnType<typeof chatStore>) =>
      store.getState().messages.filter((m) => m.type !== 'run_meta').map((m) => {
        if (m.type === 'user') return `user: ${m.text}${m.edited ? ' (edited)' : ''}`
        if (m.type === 'assistant_text') return `answer: ${m.text}`
        return m.type === 'notice' ? m.kind : m.type
      })

    /** Has a window that shows `before` see the frames of a run, and checks it with `verify`. */
    async function watch(
      before: ChatMessage[],
      frames: [string, unknown][],
      verify: (store: ReturnType<typeof chatStore>) => void,
    ) {
      const store = chatStore('alpha', BOOT)
      const release = store.subscribe(() => undefined, control(), DATA_URL)
      store.attach(BOOT)
      await settle()
      store.actions.dispatch({ type: 'REPLACE', messages: before })
      // The ratings come with a chat that is opened; here they are put in place directly.
      const ratings = { feedback: [{ turnIndex: 0, rating: 'up' }, { turnIndex: 1, rating: 'down' }] }
      ;(store as unknown as { patch(next: object): void }).patch(ratings)
      for (const [name, data] of frames) streams[0].emit(name, data)
      try {
        verify(store)
      } finally {
        await settle()
        release()
      }
    }

    const run = (start: object, answer: string): [string, unknown][] => [
      ['run_started', { runId: 'r1', ...start }],
      ['turn_started', {}],
      ['text_delta', { text: answer }],
      ['message_complete', { contentText: answer }],
    ]

    it('takes the place of the turns an edited message removed', () =>
      watch(TWO_TURNS, run({ turnId: 't3', userText: 'Anders', turnNumber: 1, edited: true }, 'Neu'), (store) => {
        expect(shown(store)).toEqual(['user: Anders (edited)', 'answer: Neu'])
        expect(store.getState().feedback).toEqual([])
      }))

    it('takes the place of the answer that is given again', () =>
      watch(TWO_TURNS, run({ turnId: 't3', userText: 'Zweite', turnNumber: 2, edited: false }, 'Neu'), (store) => {
        expect(shown(store)).toEqual(['user: Erste', 'answer: Antwort 1', 'user: Zweite', 'answer: Neu'])
        expect(store.getState().feedback).toEqual([{ turnIndex: 0, rating: 'up' }])
        // Answered again, the message opens another turn, and is named by it.
        expect(store.getState().messages[2].id).toBe('t3-u')
      }))

    it('follows the turns before it when nothing was removed', () =>
      watch(TWO_TURNS, run({ turnId: 't3', userText: 'Dritte', turnNumber: 3, edited: false }, 'Neu'), (store) => {
        expect(shown(store)).toEqual([
          'user: Erste', 'answer: Antwort 1', 'user: Zweite', 'answer: Antwort 2', 'user: Dritte', 'answer: Neu',
        ])
        expect(store.getState().feedback).toHaveLength(2)
      }))

    it('removes nothing when the number of its turn is not known', () =>
      watch(TWO_TURNS, run({ userText: 'Zweite', turnNumber: 0 }, 'Neu'), (store) => {
        expect(shown(store)).toEqual([
          'user: Erste', 'answer: Antwort 1', 'user: Zweite', 'answer: Antwort 2', 'user: Zweite', 'answer: Neu',
        ])
        expect(store.getState().feedback).toHaveLength(2)
      }))

    it('shows its turn once when the transcript held it already', () =>
      watch(
        [...TWO_TURNS.slice(0, 2), USER('t2-u', 'Zweite', true), ANSWER('a2', 'Ne')],
        run({ turnId: 't2', userText: 'Zweite', turnNumber: 2, edited: true }, 'Neu'),
        (store) => {
          expect(shown(store)).toEqual(['user: Erste', 'answer: Antwort 1', 'user: Zweite (edited)', 'answer: Neu'])
          expect(store.getState().messages[2].id).toBe('t2-u')
        },
      ))

    it('shows a message with attachments only, once', () => {
      const start = { turnId: 't3', userText: '', turnNumber: 3, edited: false, fromUser: true }
      const label = bundle(BOOT.language).attachmentOnly
      return watch(TWO_TURNS, [...run(start, 'Neu'), ...run(start, 'Noch einmal')], (store) => {
        expect(shown(store).slice(4)).toEqual([`user: ${label}`, 'answer: Noch einmal'])
      })
    })

    const FILE = { fileId: 'AgentFile:7', name: 'daten.csv', mediaType: 'text/csv', size: 12 }
    const filesOf = (store: ReturnType<typeof chatStore>) =>
      store.getState().messages.map((m) => (m.type === 'user' ? m.files : undefined)).filter(Boolean)

    it('shows the files of the message in place of the label', () =>
      watch(TWO_TURNS, run({ turnId: 't3', userText: '', turnNumber: 3, fromUser: true, files: [FILE] }, 'Neu'), (store) => {
        expect(shown(store).slice(4)).toEqual(['user: ', 'answer: Neu'])
        expect(filesOf(store)).toEqual([[FILE]])
      }))

    it('shows a message with its files as soon as it is sent, and once', () => {
      const turn = { turnId: 't3', userText: 'Dritte', turnNumber: 3, edited: false, files: [FILE] }
      const seen: string[][] = []
      return watch(TWO_TURNS, [[FRAME_MESSAGE_SENT, turn]], (store) => {
        seen.push(shown(store))
        expect(seen[0].slice(4)).toEqual(['user: Dritte'])
        expect(filesOf(store)).toEqual([[FILE]])
        for (const [name, data] of run({ ...turn, fromUser: true }, 'Neu')) streams[0].emit(name, data)
        expect(shown(store).slice(4)).toEqual(['user: Dritte', 'answer: Neu'])
        expect(filesOf(store)).toEqual([[FILE]])
      })
    })

    it('takes the replaced turns away when the edited message is sent', () =>
      watch(TWO_TURNS, [[FRAME_MESSAGE_SENT, { turnId: 't3', userText: 'Anders', turnNumber: 1, edited: true, files: [] }]], (store) => {
        expect(shown(store)).toEqual(['user: Anders (edited)'])
        expect(filesOf(store)).toEqual([])
      }))

    it('keeps the line of a woken lead', () =>
      watch(
        TWO_TURNS,
        [
          ['lead_woken', { turnId: 't3', subagents: [{ subagentId: 'sa-1', reason: 'FINISHED' }] }],
          ...run({ turnId: 't3', userText: '', turnNumber: 3 }, 'Neu'),
        ],
        (store) => {
          expect(shown(store)).toEqual([
            'user: Erste', 'answer: Antwort 1', 'user: Zweite', 'answer: Antwort 2', 'lead_woken', 'answer: Neu',
          ])
          expect(store.getState().feedback).toHaveLength(2)
        },
      ))

    it('keeps the line of a woken lead in place of a turn that was removed', () =>
      watch(
        TWO_TURNS,
        [
          ['lead_woken', { turnId: 't3', subagents: [{ subagentId: 'sa-1', reason: 'FINISHED' }] }],
          ...run({ turnId: 't3', userText: '', turnNumber: 2 }, 'Neu'),
        ],
        (store) => {
          expect(shown(store)).toEqual(['user: Erste', 'answer: Antwort 1', 'lead_woken', 'answer: Neu'])
          expect(store.getState().feedback).toEqual([{ turnIndex: 0, rating: 'up' }])
        },
      ))
  })

  it('shows the message of a run this window sent once', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    expect(await store.actions.send('Hallo')).toBe(true)
    stream.emit('run_started', { runId: 'r1', userText: 'Hallo' })
    stream.emit('turn_started', {})
    stream.emit('message_complete', { contentText: 'Guten Tag' })

    expect(store.getState().messages.filter((m) => m.type === 'user')).toHaveLength(1)

    // The next run is another window's again.
    stream.emit('run_started', { runId: 'r2', userText: 'Noch eine Frage' })
    expect(store.getState().messages.filter((m) => m.type === 'user')).toHaveLength(2)

    await settle()
    release()
  })

  /**
   * `lastAssistantId` outliving the run.
   *
   * The frames arrive as `text_delta …, run_completed, message_complete`, so the authoritative text
   * lands after the run's end has already cleared the id it streamed into.
   */
  it('applies the authoritative text that arrives after the run ended', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('text_delta', { text: 'Die Hauptstadt von Portugal ist L' })
    stream.emit('run_completed', {})
    stream.emit('message_complete', { contentText: 'Die Hauptstadt von Portugal ist Lissabon.' })

    const answer = store.getState().messages.find((m) => m.type === 'assistant_text')
    expect(answer).toMatchObject({ text: 'Die Hauptstadt von Portugal ist Lissabon.' })

    await settle()
    release()
  })

  /** The time under an answer is the recorded one, so that it stays when the chat is opened again. */
  it('shows the time the server recorded for the answer', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('run_completed', {})
    stream.emit('message_complete', { contentText: 'Fertig.', timestamp: 5000 })

    const live = store.getState().messages.find((m) => m.type === 'assistant_text')
    const restored = turnsJsonToMessages(
      JSON.stringify([
        {
          id: 't1',
          timestamp: 1000,
          userParts: [],
          assistantParts: [{ id: 'a1', type: 'text', timestamp: 5000, textData: { text: 'Fertig.' } }],
        },
      ]),
    ).find((m) => m.type === 'assistant_text')
    expect(live?.timestamp).toBe(5000)
    expect(live?.timestamp).toBe(restored?.timestamp)

    await settle()
    release()
  })

  /**
   * The figures the end of a run reports land on the line of that run: its tokens whether or not it
   * was priced, its cost only when it was.
   */
  it.each([
    ['without a price', {}, undefined],
    ['with a price', { totalCost: 0.0123, currency: 'USD' }, { cost: 0.0123, currency: 'USD' }],
  ])('puts the tokens of a run %s on its line', async (_case, price, expectedCost) => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await vi.waitFor(() => {
      expect(streams.length).toBe(1)
    })
    const stream = streams[0]
    const usage = { inputTokens: 109, outputTokens: 9, thinkingTokens: 3, cacheReadTokens: 200, cacheWriteTokens: 65 }

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('text_delta', { text: 'Erledigt.' })
    stream.emit('run_completed', { reason: 'COMPLETE', totalUsage: usage, ...price })
    stream.emit('message_complete', { contentText: 'Erledigt.' })

    await vi.waitFor(() => expect(store.getState().busy).toBe(false))
    const meta = store.getState().messages.find((m) => m.type === 'run_meta')
    expect(meta && meta.type === 'run_meta' ? meta.usage : 'missing').toEqual(usage)
    expect(meta && meta.type === 'run_meta' ? (meta.currency ? { cost: meta.cost, currency: meta.currency } : undefined) : 'missing')
      .toEqual(expectedCost)

    release()
  })

  /**
   * The sticky notice surviving exactly one run start.
   *
   * "3 spätere Antworten entfernt" is written by the edit whose send starts the next run; a run
   * start that cleared the strip unconditionally wiped it in the same instant.
   */
  it('keeps a sticky notice over one run start and no further one', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    store.actions.showNotice('3 spätere Antworten entfernt', '', { tone: 'info', sticky: true })
    stream.emit('run_started', { runId: 'r1' })
    expect(store.getState().notice).toBe('3 spätere Antworten entfernt')

    stream.emit('run_started', { runId: 'r2' })
    expect(store.getState().notice).toBe('')

    await settle()
    release()
  })

  /**
   * A failed run leaving its mark in the transcript (#429).
   *
   * The thread is the record of the turn, so the error card stands there. The composer's notice strip
   * does not repeat its sentence.
   */
  it('writes a provider error into the transcript and not into the notice strip', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('provider_error', { kind: 'OVERLOADED', errorMessage: 'upstream 529' })

    // Recorded the way a re-opened session records it: the provider's own words and the kind. The
    // sentence the user reads is derived from the kind when the thread renders it.
    const error = store.getState().messages.find((m) => m.type === 'error')
    expect(error).toBeDefined()
    expect(error && 'message' in error ? error.message : '').toBe('upstream 529')
    expect(error && 'code' in error ? error.code : '').toBe('OVERLOADED')
    expect(store.getState().notice).toBe('')
    expect(store.getState().busy).toBe(false)

    await settle()
    release()
  })

  /**
   * A provider without credentials is announced in the server's words, which name the secret to set,
   * once and in the thread.
   */
  it('keeps the message of a provider without credentials out of the notice strip', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    const message = 'The credentials of provider mistral are not available. Set the secret tl_mistral_api_key.'

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('provider_error', { kind: PROVIDER_ERROR_NO_CREDENTIALS, errorMessage: message })

    const error = store.getState().messages.find((m) => m.type === 'error')
    expect(error && 'message' in error ? error.message : '').toBe(message)
    expect(error && 'code' in error ? error.code : '').toBe(PROVIDER_ERROR_NO_CREDENTIALS)
    expect(store.getState().notice).toBe('')

    await settle()
    release()
  })

  /**
   * A run that waits for a rate-limited model says so while it waits (#678), and stops saying it
   * once the model answers. Without the line the chat sat frozen for as long as the wait.
   */
  it('says that the agent waits for a busy model, until the model answers', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('retry_scheduled', { kind: 'RATE_LIMITED', attempt: 3, waitMs: 20000 })

    expect(store.getState().notice).toContain('20 s')
    expect(store.getState().noticeTone).toBe('info')
    expect(store.getState().busy).toBe(true)

    stream.emit('text_delta', { text: 'Here', end: 4 })

    expect(store.getState().notice).toBe('')

    await settle()
    release()
  })

  /**
   * A send that finds every worker of the installation busy says so while it waits, with its place
   * in the queue as the server updates it, and stops saying it once its run starts (#30053).
   */
  it('says that the send waits for a free worker, until its run starts', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit(FRAME_RUN_WAITING, { position: 2, text: 'Warte auf einen freien Bearbeiter - Position 2' })
    expect(store.getState().notice).toBe('Warte auf einen freien Bearbeiter - Position 2')
    expect(store.getState().noticeTone).toBe('info')

    stream.emit(FRAME_RUN_WAITING, { position: 1, text: 'Warte auf einen freien Bearbeiter - Position 1' })
    expect(store.getState().notice).toBe('Warte auf einen freien Bearbeiter - Position 1')

    stream.emit(FRAME_RUN_WAITING, { position: 0, text: '' })
    stream.emit('run_started', { runId: 'r1' })
    expect(store.getState().notice).toBe('')

    await settle()
    release()
  })

  /** The run start alone takes the waiting line down, also when the frame clearing it was lost. */
  it('takes the waiting line down when the run starts', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit(FRAME_RUN_WAITING, { position: 1, text: 'Waiting for a free worker - position 1' })
    expect(store.getState().notice).not.toBe('')

    stream.emit('run_started', { runId: 'r1' })
    expect(store.getState().notice).toBe('')

    await settle()
    release()
  })

  /** A send stopped while it waits takes the line down, and leaves another notice alone. */
  it('takes only its own line down when a waiting send is stopped', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit(FRAME_RUN_WAITING, { position: 1, text: 'Waiting for a free worker - position 1' })
    stream.emit(FRAME_RUN_WAITING, { position: 0, text: '' })
    expect(store.getState().notice).toBe('')

    stream.emit('lead_wakes_exhausted', { wakes: 3 })
    const other = store.getState().notice
    expect(other).not.toBe('')
    stream.emit(FRAME_RUN_WAITING, { position: 0, text: '' })
    expect(store.getState().notice).toBe(other)

    await settle()
    release()
  })

  /**
   * A run that lost its model continued somewhere else, and the thread says so where the answer
   * is. A notice, not an error: nothing failed for the user (#344).
   */
  it('writes a model switch into the transcript as a notice', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('model_switched', {
      fromModel: 'claude-sonnet-5',
      toModel: 'gpt-5',
      reason: 'OVERLOADED: upstream 529',
    })

    const notice = store.getState().messages.find((m) => m.type === 'notice')
    expect(notice).toBeDefined()
    // The server's own line, character for character, so the notice reads the same live as it
    // does after a reload.
    expect(notice && 'detail' in notice ? notice.detail : '').toBe(
      'claude-sonnet-5 -> gpt-5: OVERLOADED: upstream 529',
    )
    expect(store.getState().messages.some((m) => m.type === 'error')).toBe(false)

    await settle()
    release()
  })

  /**
   * The turn wrote something and none of it was kept (#410). Nobody else tells the user: the model
   * is told in a tool result and may still answer "done", and the answer is all the chat shows.
   */
  it('writes a rolled-back transaction into the transcript as a notice', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('tx_began', {})
    stream.emit('tx_rollback', { reason: 'Pre-commit security check failed' })

    const notices = store.getState().messages.filter((m) => m.type === 'notice')
    expect(notices).toHaveLength(1)
    // The server's own line, character for character - what the recorded transaction part carries,
    // so the notice reads the same live as after a reload.
    expect(notices[0] && 'detail' in notices[0] ? notices[0].detail : '').toBe(
      'Pre-commit security check failed',
    )
    expect(notices[0] && 'kind' in notices[0] ? notices[0].kind : '').toBe('transaction_rolled_back')
    // The run itself did not fail; an error card would say it did.
    expect(store.getState().messages.some((m) => m.type === 'error')).toBe(false)

    await settle()
    release()
  })

  /** A committed turn is the normal course of things and says nothing. */
  it('writes no notice for a transaction that committed', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('tx_began', {})
    stream.emit('tx_committed', { revisionNumber: 42 })

    expect(store.getState().messages.some((m) => m.type === 'notice')).toBe(false)

    await settle()
    release()
  })

  /**
   * A run the user stopped is not a failure (#549).
   *
   * The frames in the order the server sends them for a cancel mid-answer: what was streamed, the
   * turn's end, `run_completed` with `ABORTED`, and the authoritative text of what was streamed.
   * The server sends no `provider_error` for it any more; the stop says so once, as a notice under
   * the partial answer, and not a second time in the composer's strip.
   */
  it('writes a cancel into the transcript as one notice, not as an error', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]

    stream.emit('run_started', { runId: 'r1' })
    stream.emit('turn_started', {})
    stream.emit('text_delta', { text: 'Eins, zwei, ' })
    stream.emit('turn_completed', {})
    stream.emit('run_completed', { reason: 'ABORTED' })
    stream.emit('message_complete', { contentText: 'Eins, zwei, ' })

    const messages = store.getState().messages
    expect(messages.some((m) => m.type === 'error')).toBe(false)
    const notices = messages.filter((m) => m.type === 'notice')
    expect(notices).toHaveLength(1)
    expect(notices[0]).toMatchObject({ kind: 'cancelled', detail: '' })
    // Under what was streamed before the stop, which stays.
    const answer = messages.findIndex((m) => m.type === 'assistant_text' && m.text === 'Eins, zwei, ')
    expect(answer).toBeGreaterThanOrEqual(0)
    expect(messages.indexOf(notices[0])).toBeGreaterThan(answer)
    expect(store.getState().notice).toBe('')
    expect(store.getState().busy).toBe(false)

    await settle()
    release()
  })
})

describe('the bootstrap', () => {
  it('is what the control put into its state', () => {
    expect(
      readBootstrap({
        userName: 'Sandra',
        welcomeName: 'Sandra',
        language: 'de-DE',
        traceMode: 'detailed',
        approvalMode: 'AUTO_APPROVE',
      }),
    ).toEqual({
      authenticated: true,
      userName: 'Sandra',
      welcomeName: 'Sandra',
      language: 'de',
      traceMode: 'detailed',
      autoApprove: true,
    })
  })

  it('falls back to a readable chat when the state says nothing', () => {
    expect(readBootstrap({})).toEqual({
      authenticated: true,
      userName: 'User',
      welcomeName: '',
      language: 'en',
      traceMode: 'summary',
      autoApprove: false,
    })
  })

  /** The element's configured default is what a user who never chose starts with. */
  it('seeds the chat with the configured trace mode', () => {
    const store = chatStore('alpha', { ...BOOT, traceMode: 'detailed' })
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    expect(store.getState().traceMode).toBe('detailed')

    release()
  })
})

/**
 * What a reload in mid-run gets back.
 *
 * Opening a chat brings the transcript, but the stream replays nothing: before this the
 * page came back with an empty Fortschritt list, an idle composer and no sign of the approval the
 * agent was blocked on, while the run carried on server-side. The `run_state` frame the server
 * sends after a chat was opened brings them back.
 */
describe('recovering a run on boot', () => {
  /** What the `run_state` frame says in the test at hand. */
  let runState: { processing: boolean; tasksJson: string }
  let waiting: Record<string, unknown>[]
  /** Which chat the frame is about. */
  let about: string

  beforeEach(() => {
    runState = { processing: false, tasksJson: '' }
    waiting = []
    about = 's1'
    runStateFrame = () => ({ sessionId: about, ...runState, interactions: waiting })
  })

  it('takes the run state of the chat it has opened from the open, once the chat is open', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    expect(commands.map((command) => command.name)).toEqual([])
    expect(requested.filter((url) => /\/chat\/(updates|interactions|subagents)\b/.test(url))).toEqual([])

    release()
  })

  it('brings back the progress list and the busy composer', async () => {
    runState = {
      processing: true,
      tasksJson: JSON.stringify({
        tasks: [{ id: '1', subject: 'Rechnungen lesen', status: 'in_progress' }],
      }),
    }
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    expect(store.getState().busy).toBe(true)
    expect(store.getState().tasks.map((task) => task.subject)).toEqual(['Rechnungen lesen'])

    release()
  })

  it('puts an open sign-in back in front of the user', async () => {
    waiting = [
      {
        requestId: 'interaction-s-2',
        type: 'sign_in',
        header: 'Anmeldung',
        prompt: 'Recherche möchte Gitea nutzen. Dafür ist eine Anmeldung nötig.',
        signIn: { server: 'gitea', label: 'Gitea', method: 'token', hint: '', agent: 'Recherche' },
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const cards = store.getState().messages.filter((m) => m.type === 'interaction_request')
    expect(cards).toHaveLength(1)
    expect(cards[0]).toMatchObject({
      requestId: 'interaction-s-2',
      interactionType: 'sign_in',
      signIn: { server: 'gitea', label: 'Gitea', agent: 'Recherche' },
    })

    release()
  })

  it('puts the open approval back in front of the user', async () => {
    waiting = [
      {
        requestId: 'r1',
        type: 'approval',
        header: 'writeInvoice',
        prompt: 'Rechnung schreiben?',
        payload: '{"id":7}',
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const approvals = store.getState().messages.filter((m) => m.type === 'approval_request')
    expect(approvals).toHaveLength(1)
    expect(approvals[0]).toMatchObject({
      approvalRequestId: 'r1',
      toolName: 'writeInvoice',
      argsJson: '{"id":7}',
      outcome: 'pending',
    })

    release()
  })

  /**
   * The subagent panel asks for the run state again when it opens: the live `subagent_*` frames keep
   * the statuses current, but not what the subagents cost or the budget they spend from.
   */
  it('refreshes the subagents through the run state of the data route', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    runStateFrame = () => ({ sessionId: 's1', subagents: [{ subagentId: 'sa-9', status: 'DONE', cost: 0.25 }] })

    await store.actions.refreshSubagents()

    expect(commands.map((command) => command.name)).toEqual([])
    expect(requested.filter((url) => url.includes(RUN_STATE_DATA))).toHaveLength(1)
    expect(store.getState().subagents).toMatchObject([{ subagentId: 'sa-9', cost: 0.25 }])

    release()
  })

  /**
   * A recovered card says which background subagent asks, and the subagent list comes with it:
   * both travel in the one `run_state` frame, the list applied first so the card can name the agent.
   */
  it('names the subagent that asks, and brings the subagents back', async () => {
    waiting = [
      {
        requestId: 'r6',
        type: 'approval',
        header: 'writeInvoice',
        sessionId: 's1',
        remainingMs: 40_000,
        askedBySubagentId: 'sa-3',
        askedByAgent: '',
      },
    ]
    const frame = runStateFrame
    runStateFrame = () => ({
      ...frame?.(),
      subagents: [{ subagentId: 'sa-3', targetAgentName: 'writer', status: 'RUNNING' }],
      budget: { tokens: 1000, money: -1, currency: '' },
    })
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    expect(store.getState().subagents.map((item) => item.subagentId)).toEqual(['sa-3'])
    expect(store.getState().subagentBudget).toMatchObject({ tokens: 1000 })
    const card = store.getState().messages.find((m) => m.type === 'approval_request')
    expect(card).toMatchObject({ askedBy: { subagentId: 'sa-3', agent: 'writer' } })

    release()
  })

  /**
   * A request whose deadline has passed is not rebuilt: the agent has stopped waiting for it, so a
   * card offering that decision leads nowhere. This holds for a question exactly as for an approval.
   */
  it('leaves an expired request alone', async () => {
    waiting = [
      { requestId: 'r3', type: 'approval', header: 't', sessionId: 's1', remainingMs: 0 },
      { requestId: 'r4b', type: 'choice', header: 't', sessionId: 's1', remainingMs: 0 },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    expect(store.getState().messages.filter((m) => m.type === 'approval_request')).toHaveLength(0)
    expect(store.getState().messages.filter((m) => m.type === 'interaction_request')).toHaveLength(0)

    release()
  })

  /** The run state of another chat - the one the window showed before, say - is not this chat's. */
  it('ignores the run state of another chat', async () => {
    about = 's2'
    runState = { processing: true, tasksJson: '' }
    waiting = [{ requestId: 'r2', type: 'approval', header: 't', sessionId: 's2', remainingMs: 40_000 }]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    expect(store.getState().busy).toBe(false)
    expect(store.getState().messages.filter((m) => m.type === 'approval_request')).toHaveLength(0)

    release()
  })

  /**
   * The question the agent asked comes back with the shape it was asked in (#466).
   *
   * `multiSelect` is persisted nowhere; the feed reads it off the run that is still parked on the
   * question. A card that turned it into a radio group would take a different answer from the one
   * the agent asked for.
   */
  it('recovers a multi-select question as multi-select', async () => {
    waiting = [
      {
        requestId: 'q1',
        type: 'choice',
        header: 'Rechnungen',
        prompt: 'Welche soll ich verschicken?',
        payload: '["RE-1","RE-2"]',
        options: [{ label: 'RE-1' }, { label: 'RE-2', description: 'Vom Montag' }],
        multiSelect: true,
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const cards = store.getState().messages.filter((m) => m.type === 'interaction_request')
    expect(cards).toHaveLength(1)
    expect(cards[0]).toMatchObject({
      requestId: 'q1',
      question: 'Welche soll ich verschicken?',
      header: 'Rechnungen',
      interactionType: 'choice',
      multiSelect: true,
      options: [{ label: 'RE-1' }, { label: 'RE-2', description: 'Vom Montag' }],
    })
    expect(cards[0].type === 'interaction_request' ? cards[0].end : 'missing').toBeUndefined()

    release()
  })

  /** A single-select question stays single-select; the shape is read, not assumed. */
  it('leaves a single-select question single-select', async () => {
    waiting = [
      {
        requestId: 'q2',
        type: 'choice',
        header: 'Weiter?',
        prompt: 'Soll ich fortfahren?',
        options: [{ label: 'Ja' }, { label: 'Nein' }],
        multiSelect: false,
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const card = store
      .getState()
      .messages.find((m) => m.type === 'interaction_request' && m.requestId === 'q2')
    expect(card && card.type === 'interaction_request' ? card.multiSelect : 'missing').toBe(false)

    release()
  })

  /** A free-text question comes back as a text field, not as an empty choice. */
  it('recovers a free-text question as a text question', async () => {
    waiting = [
      {
        requestId: 'q3',
        type: 'question',
        header: 'Kundennummer',
        prompt: 'Wie lautet die Kundennummer?',
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const card = store
      .getState()
      .messages.find((m) => m.type === 'interaction_request' && m.requestId === 'q3')
    expect(card).toMatchObject({ interactionType: 'text', options: undefined, multiSelect: false })

    release()
  })

  /** The stream and the run state both report the same question; the user must see one card. */
  it('does not double a question the snapshot and the stream both deliver', async () => {
    waiting = [
      {
        requestId: 'q4',
        type: 'choice',
        header: 'Weiter?',
        options: [{ label: 'Ja' }],
        multiSelect: true,
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    streams[0].emit('user_interaction', {
      requestId: 'q4',
      question: 'Soll ich fortfahren?',
      type: 'choice',
      options: [{ label: 'Ja' }],
      multiSelect: true,
    })

    expect(store.getState().messages.filter((m) => m.type === 'interaction_request')).toHaveLength(1)

    release()
  })

  /** The stream and the run state both report the same approval; the user must see one card. */
  it('does not double a card the snapshot and the stream both deliver', async () => {
    waiting = [
      {
        requestId: 'r5',
        type: 'approval',
        header: 'writeInvoice',
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    streams[0].emit('approval_required', {
      approvalRequestId: 'r5',
      toolName: 'writeInvoice',
      argsJson: '{}',
    })

    expect(store.getState().messages.filter((m) => m.type === 'approval_request')).toHaveLength(1)

    release()
  })

  /** A recovered card offers no more than the live one. */
  it('recovers that the tool of an approval asks at every call', async () => {
    waiting = [
      {
        requestId: 'r10',
        type: 'approval',
        header: 'fileIssue',
        confirmEveryCall: true,
        preview: { fields: [{ label: 'Title', text: 'Broken' }], files: [{ file: { fileId: '', name: 'log.html', mediaType: 'text/html', size: 3 }, note: 'All of it.' }] },
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const recovered = store.getState().messages.find((m) => m.id === 'r10')
    expect(recovered).toMatchObject({
      confirmEveryCall: true,
      preview: {
        fields: [{ label: 'Title', text: 'Broken' }],
        files: [{ file: { name: 'log.html', mediaType: 'text/html', size: 3 }, note: 'All of it.' }],
      },
    })
    // Without an id there is nothing the card could offer to open.
    expect((recovered as ApprovalRequest).preview?.files[0].file.fileId).toBeUndefined()
    release()
  })

  /** The recovered card is phrased from the tool's mode, as the live one is (#393). */
  it('recovers an approval with the mode its sentence is phrased from', async () => {
    waiting = [
      {
        requestId: 'r8',
        type: 'approval',
        header: 'changeData',
        toolMode: 'DATA_WRITE',
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const card = store
      .getState()
      .messages.find((m) => m.type === 'approval_request' && m.approvalRequestId === 'r8')
    expect(card && card.type === 'approval_request' ? card.toolMode : 'missing').toBe('DATA_WRITE')

    release()
  })

  /** A recovered card says what the call changes, as the live one does. */
  it('recovers an approval with the summary of its call', async () => {
    waiting = [
      {
        requestId: 'r9',
        type: 'approval',
        header: 'deleteObject',
        toolMode: 'DATA_WRITE',
        summary: 'Löscht den Beleg "RE-42".',
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    expect(store.getState().messages.find((m) => m.id === 'r9')).toMatchObject({
      summary: 'Löscht den Beleg "RE-42".',
    })

    release()
  })

  /**
   * Another window of this account answered the card this one is showing (#393).
   *
   * A window that only listed the request has no run of its own to hear `approval_resolved` from;
   * `interaction_resolved` is what stops it from showing a card nobody is waiting on.
   */
  it('takes back a card another window answered', async () => {
    waiting = [
      {
        requestId: 'r7',
        type: 'approval',
        header: 'writeInvoice',
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    const shown = store
      .getState()
      .messages.find((m) => m.type === 'approval_request' && m.approvalRequestId === 'r7')
    expect(shown).toBeDefined()

    streams[0].emit('interaction_resolved', { requestId: 'r7', outcome: 'REJECTED' })
    await settle()

    const card = store
      .getState()
      .messages.find((m) => m.type === 'approval_request' && m.approvalRequestId === 'r7')
    expect(card && card.type === 'approval_request' ? card.outcome : 'missing').toBe('REJECTED')

    release()
  })

  /**
   * The run's own window hears the end twice: from the store (`interaction_resolved`) and from the
   * run (`approval_resolved`). The first report closes the card, the second changes nothing.
   */
  it('keeps the first end of an approval reported twice', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    streams[0].emit('approval_required', { approvalRequestId: 'r9', toolName: 'writeInvoice', argsJson: '{}' })
    await settle()

    streams[0].emit('interaction_resolved', { requestId: 'r9', outcome: 'CANCELLED' })
    await settle()
    const closed = store.getState().messages
    streams[0].emit('approval_resolved', { approvalRequestId: 'r9', outcome: 'TIMED_OUT' })
    await settle()

    const card = store
      .getState()
      .messages.find((m) => m.type === 'approval_request' && m.approvalRequestId === 'r9')
    expect(card && card.type === 'approval_request' ? card.outcome : 'missing').toBe('CANCELLED')
    expect(store.getState().messages).toBe(closed)

    release()
  })

  /**
   * A question's card closes on every end the store reports and keeps how it ended; an end the
   * client does not know counts as answered. The end of a question is no approval.
   */
  it('closes a question on its answer, its timeout and its stop', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    for (const [requestId, outcome] of [
      ['q-answered', 'RESOLVED'],
      ['q-late', 'TIMED_OUT'],
      ['q-stopped', 'CANCELLED'],
      ['q-unknown', 'SOMETHING_NEW'],
    ]) {
      streams[0].emit('user_interaction', { requestId, question: 'Welche Region?', type: 'text' })
      await settle()
      streams[0].emit('interaction_resolved', { requestId, outcome })
    }
    await settle()

    const questions = store.getState().messages.filter((m) => m.type === 'interaction_request')
    expect(questions.map((m) => (m.type === 'interaction_request' ? m.end : 'missing'))).toEqual([
      'RESOLVED',
      'TIMED_OUT',
      'CANCELLED',
      'RESOLVED',
    ])
    expect(store.getState().messages.some((m) => m.type === 'approval_request')).toBe(false)

    release()
  })

  /** A chat with nothing in flight comes back exactly as it did before. */
  it('says nothing about a chat whose run has ended', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    expect(store.getState().busy).toBe(false)
    expect(store.getState().tasks).toEqual([])
    expect(store.getState().messages).toEqual([])

    release()
  })
})

/**
 * What the four turn-setting channels write into the store.
 *
 * Attaching a set of servers at once is the one action the pickers did not already have: the MCP
 * toggles change one name at a time, while a `mcp-servers` channel states the whole attachment. It
 * counts as an override of what the agent declares, exactly as a toggle does - otherwise the next
 * send would silently drop it and run on the agent's own servers.
 */
describe('the turn settings', () => {
  /**
   * An application with two agents: the entry point declares one server, and there is a second of
   * each to move to.
   */
  const CAPABILITIES = {
    entryPointAgent: 'Albert',
    agents: [
      { name: 'Albert', model: 'm1', mcpServers: ['files'] },
      { name: 'Berta', model: 'm2', mcpServers: [] },
    ],
    models: [{ id: 'm1' }, { id: 'm2' }],
    mcpServers: [{ name: 'files' }, { name: 'issues' }],
  }

  it('attaches exactly the servers it is given, and marks the attachment as chosen', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    store.takeLists(CAPABILITIES, undefined)
    await settle()

    expect(store.getState().mcp).toEqual(['files'])
    expect(store.getState().mcpDirty).toBe(false)

    store.actions.selectMcpServers(['files', 'issues'])
    expect(store.getState().mcp).toEqual(['files', 'issues'])
    expect(store.getState().mcpDirty).toBe(true)

    store.actions.selectMcpServers([])
    expect(store.getState().mcp).toEqual([])
    expect(store.getState().mcpDirty).toBe(true)

    release()
  })

  /**
   * An agent chosen before the catalogue arrived survives it, and is then given its model.
   *
   * The `agent` channel can name one in the control state the element boots from, which is a whole
   * state earlier than the conversation's state brings the catalogue. Applying the entry point regardless
   * would silently overrule a host that pre-selected an agent for its page.
   */
  it('keeps an agent chosen before the catalogue arrived, and gives it its model', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    // Not the entry point, so applying the entry point regardless would be visible here.
    store.actions.selectAgent('Berta')
    store.attach(BOOT)
    // The catalogue comes with the conversation's state, which may be later than the agent.
    store.takeLists(CAPABILITIES, undefined)
    await settle()

    expect(store.getState().agent).toBe('Berta')
    expect(store.getState().model).toBe('m2')

    release()
  })

  /**
   * Picking an agent brings that agent's model and servers with it - which is why a host writing
   * both channels has the conversation apply the agent first.
   */
  it('resets the model and the attachment to what the agent itself uses', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    store.takeLists(CAPABILITIES, undefined)
    await settle()

    store.actions.selectModel('m2')
    store.actions.selectMcpServers(['issues'])
    expect(store.getState().model).toBe('m2')

    store.actions.selectAgent('Albert')
    expect(store.getState().model).toBe('m1')
    expect(store.getState().mcp).toEqual(['files'])
    expect(store.getState().mcpDirty).toBe(false)

    release()
  })
})

/**
 * The agent, the model and the effort belong to the chat: opening one selects what it last ran with,
 * as the server names it, whether or not the catalogue offers it.
 */
describe('the turn settings of an opened chat', () => {
  const LEVELS = ['low', 'medium', 'high']

  const CAPABILITIES = {
    entryPointAgent: 'Albert',
    agents: [
      { name: 'Albert', model: 'm1', mcpServers: ['files'] },
      { name: 'Berta', model: 'm2', mcpServers: ['issues'] },
    ],
    models: [
      { id: 'm1', contextWindow: 1000, effortLevels: LEVELS },
      { id: 'm2', contextWindow: 2000, effortLevels: LEVELS },
      { id: 'm3', contextWindow: 3000, effortLevels: LEVELS },
    ],
    mcpServers: [{ name: 'files' }, { name: 'issues' }],
  }

  /** The transcript of a chat that last ran with the given settings, as the server answers it. */
  function ranWith(lastAgent: string, lastModel: string, lastEffort = '', extra: Record<string, unknown> = {}) {
    return { transcript: { id: 'x', turnsJson: '', lastAgent, lastModel, lastEffort, ...extra } }
  }

  /** What the composer shows for the next turn. */
  function settings(store: ReturnType<typeof chatStore>): string[] {
    const { agent, model, effort } = store.getState()
    return [agent, model, effort]
  }

  async function mounted(boot: ChatBootstrap = { ...BOOT, capabilities: CAPABILITIES }) {
    const store = chatStore('alpha', boot)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(boot)
    await settle()
    return { store, release }
  }

  it('selects all three, with the servers of the agent, and follows a switch between chats', async () => {
    const { store, release } = await mounted()
    store.actions.selectMcpServers([])

    await show(store, 'a', ranWith('Berta', 'm3', 'high'))
    expect(settings(store)).toEqual(['Berta', 'm3', 'high'])
    expect(store.getState().mcp).toEqual(['issues'])
    expect(store.getState().mcpDirty).toBe(false)

    await show(store, 'b', ranWith('Albert', 'm1', 'low'))
    expect(settings(store)).toEqual(['Albert', 'm1', 'low'])
    expect(store.getState().mcp).toEqual(['files'])

    await show(store, 'a', ranWith('Berta', 'm3', 'high'))
    expect(settings(store)).toEqual(['Berta', 'm3', 'high'])

    release()
  })

  it('selects the default effort for a chat without one', async () => {
    const { store, release } = await mounted()

    await show(store, 'a', ranWith('Berta', 'm2', 'high'))
    await show(store, 'b', ranWith('Albert', 'm1'))
    expect(settings(store)).toEqual(['Albert', 'm1', ''])

    release()
  })

  it('keeps an agent and a model that are not offered, sends them, and lets the user pick another', async () => {
    const { store, release } = await mounted()

    await show(store, 'a', ranWith('Gone', 'gone-model', 'high'))
    expect(settings(store)).toEqual(['Gone', 'gone-model', 'high'])

    turnAnswer = async () => ({
      success: true,
      [FIELD_STATUS]: STATUS_NOT_FOUND,
      [FIELD_REASON]: 'Es gibt keinen Agenten namens Gone.',
    })
    expect(await store.actions.send('weiter')).toBe(false)
    expect(sentBodies[0]).toMatchObject({ agent: 'Gone', model: 'gone-model', effort: 'high' })
    expect(store.getState().notice).toBe('Es gibt keinen Agenten namens Gone.')
    expect(store.getState().noticeTone).toBe('info')
    expect(settings(store)).toEqual(['Gone', 'gone-model', 'high'])

    store.actions.selectAgent('Berta')
    expect(settings(store).slice(0, 2)).toEqual(['Berta', 'm2'])

    release()
  })

  it('says why an answer is not given again by an agent that does not exist', async () => {
    const { store, release } = await mounted()
    await show(store, 'a', ranWith('Gone', 'm1'))

    turnAnswer = async () => ({ success: true, [FIELD_STATUS]: STATUS_NOT_FOUND, [FIELD_REASON]: 'Kein Agent.' })
    await store.actions.regenerate('u1', 0)
    expect(turnCommands).toEqual([CMD_REGENERATE])
    expect(sentBodies[0]).toMatchObject({ agent: 'Gone', model: 'm1' })
    expect(store.getState().notice).toBe('Kein Agent.')

    release()
  })

  it('starts a new chat with what the window has selected', async () => {
    const { store, release } = await mounted()

    await show(store, 'a', ranWith('Berta', 'm3', 'high'))
    await showNew(store)
    expect(settings(store)).toEqual(['Berta', 'm3', 'high'])

    release()
  })

  it('starts a new chat with the default agent when the selected one is not offered', async () => {
    const { store, release } = await mounted()

    await show(store, 'a', ranWith('Gone', 'gone-model', 'high'))
    await showNew(store)
    expect(settings(store).slice(0, 2)).toEqual(['Albert', 'm1'])
    expect(store.getState().mcp).toEqual(['files'])

    // The chat itself still shows what it ran with.
    await show(store, 'a', ranWith('Gone', 'gone-model', 'high'))
    expect(settings(store)).toEqual(['Gone', 'gone-model', 'high'])

    release()
  })

  it("starts a new chat with the agent's own model when the selected one is not offered", async () => {
    const { store, release } = await mounted()

    await show(store, 'a', ranWith('Berta', 'gone-model'))
    await showNew(store)
    expect(settings(store).slice(0, 2)).toEqual(['Berta', 'm2'])

    release()
  })

  it('starts a new chat with what is offered when the catalogue arrives after it', async () => {
    const { store, release } = await mounted(BOOT)
    await show(store, 'a', ranWith('Gone', 'gone-model'))
    await showNew(store)
    store.takeLists(CAPABILITIES, undefined)
    await settle()
    expect(settings(store).slice(0, 2)).toEqual(['Albert', 'm1'])

    release()
  })

  it('keeps an offered selection in a new chat when the catalogue arrives after it', async () => {
    const { store, release } = await mounted(BOOT)
    await show(store, 'a', ranWith('Berta', 'm3'))
    await showNew(store)
    store.takeLists(CAPABILITIES, undefined)
    await settle()
    expect(settings(store).slice(0, 2)).toEqual(['Berta', 'm3'])

    release()
  })

  it('keeps a choice not sent yet when the open chat is read again', async () => {
    const { store, release } = await mounted()
    const transcript = ranWith('Berta', 'm3', 'high')
    await show(store, 's1', transcript)
    store.actions.selectAgent('Albert')
    store.actions.selectModel('m2')
    store.actions.selectEffort('low')

    // A newer snapshot of the same chat, as after a reconnect.
    const stream = streamOf(store)
    stream.skip()
    stream.snapshot({ key: 's1', sessionId: 's1', seq: stream.lastSeq, ...transcript })
    await settle()
    expect(settings(store)).toEqual(['Albert', 'm2', 'low'])

    // A gap in the frames: the store reads the chat itself.
    const answer = globalThis.fetch
    globalThis.fetch = vi.fn(async (url: string) =>
      url.includes(SESSION_DATA)
        ? { ok: true, status: 200, json: async () => transcript.transcript }
        : (answer as unknown as (url: string) => Promise<unknown>)(url),
    ) as unknown as typeof fetch
    stream.skip()
    stream.emit('heartbeat')
    await settle()
    expect(vi.mocked(globalThis.fetch).mock.calls.some(([url]) => String(url).includes(SESSION_DATA))).toBe(true)
    expect(settings(store)).toEqual(['Albert', 'm2', 'low'])

    release()
  })

  it('leaves the selection alone when the first send turns the conversation into a chat', async () => {
    const { store, release } = await mounted()
    await showNew(store)
    store.actions.selectAgent('Berta')
    store.actions.selectModel('m3')

    const stream = streamOf(store)
    turnAnswer = async () => {
      // The snapshot of the created chat overtakes the reply; its run knows other settings.
      stream.snapshot({ key: 's1', sessionId: 's1', seq: stream.lastSeq, ...ranWith('Albert', 'm1', 'low') })
      return { success: true, [FIELD_STATUS]: STATUS_PROCESSING, [FIELD_SESSION_ID]: 's1' }
    }
    expect(await store.actions.send('hallo')).toBe(true)
    await settle()
    expect(store.getState().sessionId).toBe('s1')
    expect(settings(store)).toEqual(['Berta', 'm3', ''])

    release()
  })

  it('keeps the settings of the chat when the catalogue arrives after it was opened', async () => {
    const { store, release } = await mounted(BOOT)
    await show(store, 'a', ranWith('Berta', 'm3', 'high'))
    await settle()
    expect(settings(store)).toEqual(['Berta', 'm3', 'high'])

    store.takeLists(CAPABILITIES, undefined)
    await settle()
    expect(settings(store)).toEqual(['Berta', 'm3', 'high'])
    expect(store.getState().mcp).toEqual(['issues'])

    release()
  })

  it('keeps an agent and a model the late catalogue does not offer', async () => {
    const { store, release } = await mounted(BOOT)
    await show(store, 'a', ranWith('Gone', 'gone-model', 'high'))
    store.takeLists(CAPABILITIES, undefined)
    await settle()
    expect(settings(store)).toEqual(['Gone', 'gone-model', 'high'])
    expect(store.getState().mcp).toEqual([])

    release()
  })

  it('keeps what the user picked in the opened chat before the catalogue arrived', async () => {
    const { store, release } = await mounted(BOOT)
    await show(store, 'a', ranWith('Berta', 'm3'))
    store.actions.selectModel('m1')
    store.takeLists(CAPABILITIES, undefined)
    await settle()
    expect(settings(store)).toEqual(['Berta', 'm1', ''])

    release()
  })

  it('opens the chat of the first snapshot with its settings', async () => {
    const boot = { ...BOOT, capabilities: CAPABILITIES }
    const store = chatStore('alpha', boot, { key: 'a', sessionId: 'a', seq: 0, ...ranWith('Berta', 'm3', 'high') })
    expect(settings(store)).toEqual(['Berta', 'm3', 'high'])
    expect(store.getState().settingsOfChat).toBe(true)
  })

  it('leaves the selection alone in a chat that names no settings, as one of a backend', async () => {
    const { store, release } = await mounted()
    store.actions.selectAgent('Berta')
    store.actions.selectEffort('low')

    await show(store, 'a', { transcript: { id: 'a', turnsJson: '', promptModel: 'backend-model', contextWindow: 500 } })
    expect(settings(store)).toEqual(['Berta', 'm2', 'low'])
    expect(store.runs.get().contextWindow).toBe(500)

    release()
  })

  it('shows the measured figures with the window they belong to until another model is picked', async () => {
    const { store, release } = await mounted()
    const measured = { promptModel: 'm1', contextWindow: 1000, lastPromptUsage: { inputTokens: 400 } }

    // The last run chose m3 and failed before it was measured.
    await show(store, 'a', ranWith('Berta', 'm3', '', measured))
    expect(settings(store)).toEqual(['Berta', 'm3', ''])
    expect(store.runs.get()).toMatchObject({ model: 'm1', contextWindow: 1000, measuredTokens: 400 })

    store.actions.selectModel('m2')
    await settle()
    expect(store.runs.get()).toMatchObject({ model: 'm2', contextWindow: 2000, measuredTokens: 400 })

    // A chat that was never measured shows the window of its own model.
    await show(store, 'b', ranWith('Berta', 'm3'))
    expect(store.runs.get()).toMatchObject({ model: 'm3', contextWindow: 3000, measuredTokens: 0 })

    // Leaving a measured chat for a new one shows the window of the selected model.
    await show(store, 'a', ranWith('Berta', 'm3', '', measured))
    await showNew(store)
    expect(store.runs.get()).toMatchObject({ model: 'm3', contextWindow: 3000, measuredTokens: 0 })

    release()
  })

  it('names no effort in a turn while none is chosen', async () => {
    const capabilities = {
      ...CAPABILITIES,
      agents: [{ name: 'Albert', model: 'm1', reasoningEffort: 'high' }],
    }
    const { store, release } = await mounted({ ...BOOT, capabilities })
    await store.actions.send('hello')
    expect(sentBodies[0].effort).toBeUndefined()

    release()
  })

  it('drops an effort the selected model does not offer', async () => {
    const { store, release } = await mounted({
      ...BOOT,
      capabilities: { ...CAPABILITIES, models: [{ id: 'm1', effortLevels: LEVELS }, { id: 'm2' }] },
    })
    store.actions.selectEffort('high')
    await settle()
    expect(settings(store)).toEqual(['Albert', 'm1', 'high'])
    store.actions.selectModel('m2')
    await settle()
    expect(settings(store)).toEqual(['Albert', 'm2', ''])

    release()
  })
})

/**
 * The frames of somebody else's turn.
 *
 * A stream belongs to one conversation of the window. A frame naming a session that is not the
 * open one is of a run the conversation has since moved away from.
 */
describe('eventBelongsToChat', () => {
  it('drops a run-scoped frame that names another session', () => {
    expect(eventBelongsToChat('text_delta', { sessionId: '77', text: 'x' }, '42')).toBe(false)
    expect(eventBelongsToChat('run_started', { sessionId: '77' }, '42')).toBe(false)
    expect(eventBelongsToChat('message_complete', { sessionId: '42' }, '42')).toBe(true)
  })

  /**
   * Inert where the server says nothing: most frames carry no session id today, and a guard that
   * dropped those would leave every transcript empty. It tightens by itself once they do.
   */
  it('delivers a frame that names no session, and anything unparsable', () => {
    expect(eventBelongsToChat('text_delta', { text: 'x' }, '42')).toBe(true)
    expect(eventBelongsToChat('text_delta', 'not json', '42')).toBe(true)
    expect(eventBelongsToChat('text_delta', { sessionId: '' }, '42')).toBe(true)
  })

  /** What is addressed to the window rather than to a turn is never filtered. */
  it('always delivers the frames that belong to the window', () => {
    for (const name of ['connected', 'heartbeat', 'approval_required', 'user_interaction']) {
      expect(eventBelongsToChat(name, { sessionId: '77' }, '42')).toBe(true)
    }
  })

  /** A store with no session open yet must not swallow the run that is creating one. */
  it('drops a named frame while no session is open, and keeps an unnamed one', () => {
    expect(eventBelongsToChat('text_delta', { sessionId: '77' }, null)).toBe(false)
    expect(eventBelongsToChat('text_delta', { text: 'x' }, null)).toBe(true)
  })
})

/**
 * How a host reaches the composer: through the store, never through the DOM.
 *
 * The composer binds itself once it is mounted, and unbinds when it goes. What the `draft` and the
 * `reference` channels do is exactly these two calls, so the store is where "a write replaces the
 * text" and "a write inserts a token" can be held without a browser.
 */
describe('the composer seam', () => {
  it('replaces the draft, and the composer is what focuses and moves the caret', () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    const drafts: string[] = []
    store.actions.bindComposer({
      insertReference: () => undefined,
      setDraft: (text) => drafts.push(text),
      restoreDraft: () => undefined,
      focus: () => undefined,
    })

    store.actions.setDraft('Bitte erkläre die Rechnung R-2024-014.')
    store.actions.setDraft('')

    expect(drafts).toEqual(['Bitte erkläre die Rechnung R-2024-014.', ''])

    release()
  })

  it('inserts a reference token, as picking it from the "@" menu does', () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    const tokens: string[] = []
    store.actions.bindComposer({
      insertReference: (token) => tokens.push(token.label),
      setDraft: () => undefined,
      restoreDraft: () => undefined,
      focus: () => undefined,
    })

    store.actions.insertReference({
      kind: 'Invoice',
      id: 'aaa-bbb',
      label: 'Hotelrechnung Berlin',
      text: 'Hotelrechnung Berlin (1.240,00 €)',
    })

    expect(tokens).toEqual(['Hotelrechnung Berlin'])

    release()
  })

  it('does nothing at all while no composer is mounted', () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.actions.bindComposer(null)

    expect(() => store.actions.setDraft('Bitte erkläre die Rechnung.')).not.toThrow()

    release()
  })
})

/**
 * The unsent text belongs to the conversation and the account, and the server holds it: the
 * composer reports it, a switch shows what the snapshot of the conversation switched to carries,
 * and a text written in another place arrives as a frame - all without taking the focus.
 */
describe('the unsent text of a conversation', () => {
  /** A composer that reports what it shows, as the mounted one does through `onDraft`. */
  function composer(store: ReturnType<typeof chatStore>) {
    const shown = { text: '', restored: [] as string[], written: [] as string[], focused: 0 }
    store.actions.bindComposer({
      insertReference: () => undefined,
      setDraft: (text) => {
        shown.written.push(text)
        shown.focused += 1
        shown.text = text
        store.actions.reportDraft(text, false)
      },
      restoreDraft: (text) => {
        shown.restored.push(text)
        shown.text = text
        store.actions.reportDraft(text, false)
      },
      focus: () => {
        shown.focused += 1
      },
    })
    return shown
  }

  /** The user types: the composer reports its new text. */
  function type(store: ReturnType<typeof chatStore>, shown: { text: string }, text: string) {
    shown.text = text
    store.actions.reportDraft(text, false)
  }

  /** The texts the store reported to the server, in order. */
  function reports(): unknown[] {
    return commands.filter((command) => command.name === CMD_SET_DRAFT).map((command) => command.args[ARG_TEXT])
  }

  /** Waits clearly longer than the typing pause after which a report goes out. */
  function afterPause(): Promise<void> {
    return new Promise((resolve) => setTimeout(resolve, DRAFT_PAUSE + 100))
  }

  async function mounted(conversation?: Record<string, unknown>) {
    const store = chatStore('alpha', BOOT, conversation)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    return { store, release }
  }

  it('is reported after a typing pause, at once when it settles, and once', async () => {
    const { store, release } = await mounted()
    const shown = composer(store)

    type(store, shown, 'Fra')
    type(store, shown, 'Frage')
    expect(reports()).toEqual([])
    await afterPause()
    expect(reports()).toEqual(['Frage'])

    // A blur, and the moment before a send, do not wait; the same text again says nothing.
    store.actions.reportDraft('Frage?', true)
    store.actions.reportDraft('Frage?', true)
    expect(reports()).toEqual(['Frage', 'Frage?'])

    release()
  })

  it('names the conversation the text was written in', async () => {
    const { store, release } = await mounted()
    const shown = composer(store)
    await show(store, 'a')

    type(store, shown, 'Frage zu A')
    store.actions.reportDraft('Frage zu A', true)

    const sent = commands.filter((command) => command.name === CMD_SET_DRAFT)
    expect(sent[sent.length - 1]?.args[ARG_KEY]).toBe('a')

    release()
  })

  it('shows the text of the conversation switched to, without the focus and without reporting it back', async () => {
    const { store, release } = await mounted()
    const shown = composer(store)
    await show(store, 'a', { draft: 'Frage zu A' })
    expect(shown.text).toBe('Frage zu A')

    await show(store, 'b')
    expect(shown.text).toBe('')

    await show(store, 'a', { draft: 'Frage zu A' })
    expect(shown.text).toBe('Frage zu A')
    expect(shown.focused).toBe(0)
    expect(shown.written).toEqual([])
    await afterPause()
    expect(reports()).toEqual([])

    release()
  })

  it('does not carry a pending report of the conversation left into the one switched to', async () => {
    const { store, release } = await mounted()
    const shown = composer(store)
    await show(store, 'a')
    type(store, shown, 'Frage zu A')

    await show(store, 'b', { draft: 'Zu B' })
    await afterPause()

    expect(reports()).toEqual([])
    expect(shown.text).toBe('Zu B')

    release()
  })

  it('shows what the account wrote in another place, with its files, and does not report it back', async () => {
    const { store, release } = await mounted()
    const shown = composer(store)
    await show(store, 'a')

    streamOf(store).emit(FRAME_DRAFT, { text: 'Von dort', attachments: [attached('f1', 'plan.png', 'image/png', 4)] })

    expect(shown.text).toBe('Von dort')
    expect(shown.focused).toBe(0)
    expect(store.getState().draftAttachments.map((f) => f.fileName)).toEqual(['plan.png'])
    await afterPause()
    expect(reports()).toEqual([])

    release()
  })

  it('takes a change of the files alone without touching the text', async () => {
    const { store, release } = await mounted()
    const shown = composer(store)
    await show(store, 'a')
    type(store, shown, 'Noch nicht gemeldet')
    const restored = shown.restored.length

    filesChanged(store, [attached('f1', 'plan.png', 'image/png', 4)], 'Alt')

    expect(shown.text).toBe('Noch nicht gemeldet')
    expect(shown.restored).toHaveLength(restored)
    expect(store.getState().draftAttachments.map((f) => f.fileName)).toEqual(['plan.png'])

    release()
  })

  it('writes a text from outside into the composer, which reports it', async () => {
    const { store, release } = await mounted()
    const shown = composer(store)
    await show(store, 'b')

    store.actions.setDraft('Bitte erkläre B.')

    expect(shown.text).toBe('Bitte erkläre B.')
    await afterPause()
    expect(reports()).toEqual(['Bitte erkläre B.'])

    release()
  })

  it('reports a text written from outside while no composer is mounted', async () => {
    const { store, release } = await mounted()
    await show(store, 'b')

    store.actions.setDraft('Bitte erkläre B.')

    expect(reports()).toEqual(['Bitte erkläre B.'])
    // The composer that mounts next shows it.
    expect(composer(store).restored).toEqual(['Bitte erkläre B.'])

    release()
  })

  it('keeps the text of a first send the server kept the chat of, without a second copy', async () => {
    // The server created the chat and its subject, and the send failed only afterwards: it shows the
    // kept chat, which carries the text of the new conversation.
    turnAnswer = async () => {
      turnAnswer = null
      return { success: true, [FIELD_STATUS]: STATUS_REJECTED, [FIELD_REASON]: 'Gerade nicht.', [FIELD_SESSION_ID]: 'kept' }
    }
    const { store, release } = await mounted({ key: 't:neu', sessionId: '', seq: 0 })
    const shown = composer(store)
    type(store, shown, 'Neue Frage')

    expect(await store.actions.send('Neue Frage')).toBe(false)
    expect(store.getState().sessions.map((session) => session.id)).toEqual(['kept'])
    await show(store, 'kept', {
      draft: 'Neue Frage',
      draftAttachments: [attached('f1', 'plan.png', 'image/png', 4)],
    })

    expect(store.getState().sessionId).toBe('kept')
    expect(store.getState().messages).toEqual([])
    expect(store.getState().notice).toBe('Gerade nicht.')
    expect(shown.text).toBe('Neue Frage')
    expect(store.getState().draftAttachments.map((f) => f.fileName)).toEqual(['plan.png'])

    // Sent again, the message goes into the kept chat.
    expect(await store.actions.send('Neue Frage')).toBe(true)
    expect(sentBodies[1][ARG_SESSION_ID]).toBe('kept')

    release()
  })

  it('gives a composer that mounts again the text of the conversation on screen', async () => {
    const { store, release } = await mounted()
    const first = composer(store)
    await show(store, 'a')
    type(store, first, 'Frage zu A')
    store.actions.bindComposer(null)

    const again = composer(store)

    expect(again.restored).toEqual(['Frage zu A'])
    expect(again.focused).toBe(0)

    release()
  })

  it('gives the composer of an element that mounts anew the text its snapshot carries', async () => {
    const { store, release } = await mounted({ key: 'a', sessionId: 'a', seq: 0, draft: 'Vom Server', transcript: { id: 'a', turnsJson: '' } })

    expect(composer(store).restored).toEqual(['Vom Server'])
    await afterPause()
    expect(reports()).toEqual([])

    release()
  })
})

/**
 * The element shows the conversation its control shows: a snapshot of another conversation switches
 * it, whatever its number. The first send of a new conversation creates the chat, and its snapshot
 * and the send's reply arrive in either order - neither may lose or double the message or the run.
 */
describe('the conversation the control shows', () => {
  async function mounted(conversation: Record<string, unknown>) {
    const store = chatStore('alpha', BOOT, conversation)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    return { store, release }
  }

  /** The transcript of the created chat, holding the turn of the first send. */
  function created(question: string): Record<string, unknown> {
    return {
      id: 's1',
      turnsJson: JSON.stringify([
        { id: 'turn-1', turnNumber: 1, timestamp: 1000, userParts: [{ id: 'u', type: 'text', timestamp: 1000, textData: { text: question } }] },
      ]),
    }
  }

  function userTexts(store: ReturnType<typeof chatStore>): string[] {
    return store
      .getState()
      .messages.filter((message) => message.type === 'user')
      .map((message) => String((message as { text?: string }).text))
  }

  it('switches from a stored chat to another one, whatever the number of the snapshot', async () => {
    const { store, release } = await mounted({
      key: 'a',
      sessionId: 'a',
      seq: 0,
      transcript: { id: 'a', turnsJson: JSON.stringify([recordedTurn('ta', 1, 'Frage A', 'Antwort A')]) },
    })
    streamOf(store).emit('run_started', { runId: 'r1', sessionId: 'a' })
    streamOf(store).emit('run_completed', { sessionId: 'a' })

    // A control that was built again counts its batches from the start.
    streamOf(store).snapshot({
      key: 'b',
      sessionId: 'b',
      seq: 0,
      transcript: { id: 'b', turnsJson: JSON.stringify([recordedTurn('tb', 1, 'Frage B', 'Antwort B')]) },
    })

    expect(store.getState().sessionId).toBe('b')
    expect(texts(store)).toEqual(['Frage B', 'Antwort B'])
    expect(store.getState().busy).toBe(false)

    release()
  })

  it('switches to a new conversation the server shows after the chat on screen was deleted', async () => {
    const { store, release } = await mounted({
      key: 'a',
      sessionId: 'a',
      seq: 0,
      transcript: { id: 'a', turnsJson: JSON.stringify([recordedTurn('ta', 1, 'Frage A', 'Antwort A')]) },
    })

    await store.actions.deleteSession('a')
    expect(deleted).toEqual(['a'])
    await showNew(store, 't:neu')

    expect(store.getState().sessionId).toBeNull()
    expect(store.getState().messages).toEqual([])
    expect(store.getState().autoApprove).toBe(BOOT.autoApprove)

    release()
  })

  it('keeps the message and the run of a first send whose snapshot arrives before the reply', async () => {
    let reply: (answer: CommandResponse) => void = () => undefined
    turnAnswer = () => new Promise((resolve) => (reply = resolve))
    const { store, release } = await mounted({ key: 't:neu', sessionId: '', seq: 0 })

    const sending = store.actions.send('Erste Frage')
    await settle()
    expect(userTexts(store)).toEqual(['Erste Frage'])

    // The server wrote the created chat to the channel before the run started.
    streamOf(store).snapshot({ key: 's1', sessionId: 's1', seq: 0, transcript: created('Erste Frage') })
    expect(store.getState().sessionId).toBe('s1')
    expect(userTexts(store)).toEqual(['Erste Frage'])
    expect(store.getState().busy).toBe(true)

    reply({ success: true, [FIELD_STATUS]: STATUS_PROCESSING, [FIELD_SESSION_ID]: 's1', [FIELD_TITLE]: 'Erste Frage' })
    expect(await sending).toBe(true)
    streamOf(store).emit('run_started', { runId: 'r1', sessionId: 's1', turnId: 'turn-1', userText: 'Erste Frage', turnNumber: 1 })
    streamOf(store).emit('turn_started', { runId: 'r1' })
    streamOf(store).emit('text_delta', { runId: 'r1', text: 'Antwort' })

    expect(store.getState().sessionId).toBe('s1')
    expect(texts(store)).toEqual(['Erste Frage', 'Antwort'])
    expect(store.getState().busy).toBe(true)
    expect(store.getState().sessions.map((session) => session.id)).toEqual(['s1'])

    release()
  })

  it('keeps the message and the run of a first send whose reply arrives before the snapshot', async () => {
    const { store, release } = await mounted({ key: 't:neu', sessionId: '', seq: 0 })

    expect(await store.actions.send('Erste Frage')).toBe(true)
    expect(store.getState().sessionId).toBe('s1')
    expect(userTexts(store)).toEqual(['Erste Frage'])

    streamOf(store).snapshot({ key: 's1', sessionId: 's1', seq: 0, transcript: created('Erste Frage') })
    streamOf(store).emit('run_started', { runId: 'r1', sessionId: 's1', turnId: 'turn-1', userText: 'Erste Frage', turnNumber: 1 })
    streamOf(store).emit('turn_started', { runId: 'r1' })
    streamOf(store).emit('text_delta', { runId: 'r1', text: 'Antwort' })

    expect(store.getState().sessionId).toBe('s1')
    expect(texts(store)).toEqual(['Erste Frage', 'Antwort'])
    expect(store.getState().busy).toBe(true)

    release()
  })

  it('stays at work while the run of a first send waits for a worker', async () => {
    let reply: (answer: CommandResponse) => void = () => undefined
    turnAnswer = () => new Promise((resolve) => (reply = resolve))
    const { store, release } = await mounted({ key: 't:neu', sessionId: '', seq: 0 })
    const sending = store.actions.send('Erste Frage')
    await settle()

    // The created chat is shown before the run is registered: no turn, and nothing at work.
    streamOf(store).snapshot({
      key: 's1',
      sessionId: 's1',
      seq: 0,
      transcript: { id: 's1', turnsJson: '[]' },
      runState: { sessionId: 's1', processing: false },
    })
    streamOf(store).emit('run_waiting', { sessionId: 's1', position: 1, text: 'Place 1' })
    streamOf(store).emit('message_sent', { sessionId: 's1', turnId: 'turn-1', userText: 'Erste Frage', turnNumber: 1 })
    reply({ success: true, [FIELD_STATUS]: STATUS_PROCESSING, [FIELD_SESSION_ID]: 's1', [FIELD_TITLE]: 'Erste Frage' })
    expect(await sending).toBe(true)

    expect(userTexts(store)).toEqual(['Erste Frage'])
    expect(store.getState().busy).toBe(true)
    expect(store.getState().notice).toBe('Place 1')

    // Stopped while it waits: the run is told to have started and ended.
    streamOf(store).emit('run_waiting', { sessionId: 's1', position: 0, text: '' })
    streamOf(store).emit('run_started', { runId: 'r1', sessionId: 's1', turnId: 'turn-1', userText: 'Erste Frage', turnNumber: 1 })
    streamOf(store).emit('run_completed', { runId: 'r1', sessionId: 's1', reason: 'ABORTED' })
    expect(store.getState().busy).toBe(false)

    release()
  })

  it('believes a state that knows the turn of the send: its run is over', async () => {
    const { store, release } = await mounted({ key: 't:neu', sessionId: '', seq: 0 })
    expect(await store.actions.send('Erste Frage')).toBe(true)

    streamOf(store).snapshot({
      key: 's1',
      sessionId: 's1',
      seq: 5,
      transcript: created('Erste Frage'),
      runState: { sessionId: 's1', processing: false },
    })
    expect(store.getState().busy).toBe(false)

    release()
  })

  it('is at work in another window as soon as a message was sent, also while its run waits', async () => {
    const { store, release } = await mounted({
      key: 's1',
      sessionId: 's1',
      seq: 0,
      transcript: { id: 's1', turnsJson: '[]' },
      runState: { sessionId: 's1', processing: false },
    })
    streamOf(store).emit('message_sent', { sessionId: 's1', turnId: 'turn-1', userText: 'Frage', turnNumber: 1 })

    expect(userTexts(store)).toEqual(['Frage'])
    expect(store.getState().busy).toBe(true)

    release()
  })

  it('takes the run started before the snapshot of the created chat arrived', async () => {
    let reply: (answer: CommandResponse) => void = () => undefined
    turnAnswer = () => new Promise((resolve) => (reply = resolve))
    const { store, release } = await mounted({ key: 't:neu', sessionId: '', seq: 0 })

    const sending = store.actions.send('Erste Frage')
    await settle()
    // The run of the created chat starts while the element still shows the new conversation.
    streamOf(store).emit('run_started', { runId: 'r1', sessionId: 's1', turnId: 'turn-1', userText: 'Erste Frage', turnNumber: 1 })
    reply({ success: true, [FIELD_STATUS]: STATUS_PROCESSING, [FIELD_SESSION_ID]: 's1', [FIELD_TITLE]: 'Erste Frage' })
    expect(await sending).toBe(true)
    streamOf(store).snapshot({ key: 's1', sessionId: 's1', seq: streamOf(store).lastSeq, transcript: created('Erste Frage') })

    expect(userTexts(store)).toEqual(['Erste Frage'])
    expect(store.getState().busy).toBe(true)

    release()
  })
})

/**
 * Which conversation a request is for, beside which window it comes from.
 *
 * A window can show more than one - a page's chat beside a `<chat-dock>`'s, two `<agent-chat>`
 * elements - and the server holds an active session, a run and an event stream for each. It used to
 * hold one per window, so the second conversation to send took the first one's stream and the first
 * waited for an answer that never came. Every command therefore goes to a chat control of its own
 * conversation.
 */
describe('every request names its conversation', () => {
  it('attaches through a control of its own conversation', async () => {
    const store = chatStore('belege', BOOT)
    const release = store.subscribe(() => undefined, control('belege'), DATA_URL)
    store.attach(BOOT)
    await settle()

    expect(streams[0].conversation).toBe('belege')
    expect(commands.every((item) => item.conversation === 'belege')).toBe(true)
    expect(requested.filter((url) => url.includes('/chat/'))).toEqual([])

    release()
  })

  it('gives two conversations of one window two different addresses', async () => {
    const page = chatStore('page', BOOT)
    const dock = chatStore('dock', BOOT)
    const releasePage = page.subscribe(() => undefined, control('page'), DATA_URL)
    const releaseDock = dock.subscribe(() => undefined, control('dock'), DATA_URL)
    page.attach(BOOT)
    dock.attach(BOOT)
    await settle()

    expect(streams).toHaveLength(2)
    expect(streams.map((stream) => stream.conversation).sort()).toEqual(['dock', 'page'])

    releasePage()
    releaseDock()
  })
})

/**
 * The stop button names the chat it is stopping (#465).
 *
 * The run's state lives in the window that started it, and a second tab or a reloaded page is a
 * different window to the server. Without the chat in the body the server has nothing but the
 * asking window to look in, and the stop of every other window did nothing at all.
 */
describe('stopping a run', () => {
  it('names the chat, so a window that did not start the run can stop it', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    await store.actions.send('Mach etwas Langes.')
    // The chat the send created.
    const chat = store.getState().sessionId
    expect(chat).toBe('s1')

    store.actions.stop()
    await settle()

    expect(cancelBodies).toEqual([{ [ARG_SESSION_ID]: chat }])

    release()
  })
})

/**
 * Improving a prompt: the command answers at once, and the result comes as transient state of the
 * control (`promptImproved`), so the window's other commands do not wait for the model.
 */
describe('improving a prompt', () => {
  it('settles with the result its control states for its request', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    const result = store.actions.improvePrompt('bericht kurz', 'r1')
    await settle()
    const started = commands.filter((item) => item.name === CMD_IMPROVE_PROMPT)
    expect(started.map((item) => item.args)).toEqual([{ [ARG_DRAFT]: 'bericht kurz', [ARG_REQUEST_ID]: 'r1' }])

    // The result of another request is not this one's.
    streams[0].improved({ requestId: 'r0', status: 'completed', improvedText: 'Falsch.' })
    streams[0].improved({
      requestId: 'r1',
      status: 'completed',
      improvedText: 'Fasse den Bericht kurz zusammen.',
    })

    await expect(result).resolves.toEqual({
      requestId: 'r1',
      status: 'completed',
      improvedText: 'Fasse den Bericht kurz zusammen.',
      reason: '',
    })
    release()
  })

  it('settles a cancelled improvement at once and tells the server', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    const result = store.actions.improvePrompt('bericht kurz', 'r2')
    store.actions.cancelPromptImprovement('r2')

    await expect(result).resolves.toMatchObject({ requestId: 'r2', status: 'cancelled' })
    await settle()
    expect(commands.filter((item) => item.name === CMD_CANCEL_PROMPT_IMPROVEMENT).map((item) => item.args)).toEqual([
      { [ARG_REQUEST_ID]: 'r2' },
    ])
    // A late result of the cancelled request changes nothing.
    streams[0].improved({ requestId: 'r2', status: 'cancelled' })
    release()
  })

  it('fails with the sentence of a start the server has no room for', async () => {
    improveAnswer = { success: true, [FIELD_STATUS]: STATUS_REJECTED, [FIELD_REASON]: 'Gerade ist kein Platz.' }
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    const failure = await store.actions.improvePrompt('bericht kurz', 'r3').catch((err: unknown) => err)

    expect(failure).toBeInstanceOf(RefusedError)
    expect((failure as RefusedError).reason).toBe('Gerade ist kein Platz.')
    release()
  })
})

/**
 * A window that opens a conversation while a run of it is still going (#512).
 *
 * The transcript it is handed now contains the open turn - the user's message, what the agent has
 * said so far, the approval it is parked on - because the server reads it off the run rather than
 * out of the database, which does not have it until the run ends. This is what the store has to
 * make of it: one card, in its place under that turn, wearing the shape the waiting run knows.
 */
describe('a window opened while the run is in flight', () => {
  /** What the transcript of the chat hands back in the test at hand. */
  let turnsJson: string
  let runState: { processing: boolean; tasksJson: string }
  let waiting: Record<string, unknown>[]
  /** Every transcript read the store made, so a reload can be counted. */
  let loads: number
  /** Where the snapshot ends in the run's text; `undefined` for a chat with no run in flight. */
  let inFlight: { streamedChars: number } | undefined
  /** Holds the transcript back until the test lets it go. */
  let gate: Promise<void> | null

  /** The in-flight turn as the server serialises it: user text, partial answer, pending approval. */
  const IN_FLIGHT = JSON.stringify([
    {
      id: 't1',
      turnNumber: 1,
      timestamp: 1000,
      userParts: [{ id: 'u1', type: 'text', timestamp: 1000, textData: { text: 'Bitte ändern' } }],
      assistantParts: [
        { id: 'a1', type: 'text', timestamp: 1100, textData: { text: 'Dafür brauche ich eine Freigabe.' } },
        {
          id: 'r1',
          type: 'approval',
          timestamp: 1200,
          approvalData: {
            toolCallId: 'tc1',
            toolName: 'editText',
            argsJson: '{"objectId":"Invoice:1"}',
            displayReason: 'Modifies shared application data.',
            decision: '',
          },
        },
      ],
    },
  ])

  beforeEach(() => {
    turnsJson = ''
    runState = { processing: true, tasksJson: '' }
    waiting = []
    loads = 0
    inFlight = undefined
    gate = null
    runStateFrame = () => ({ sessionId: 's1', ...runState, interactions: waiting })
    const globals = globalThis as unknown as Record<string, unknown>
    const inner = globals.fetch as (url: string, init?: unknown) => Promise<unknown>
    globals.fetch = vi.fn(async (url: string, init?: { method?: string; body?: string }) => {
      if (url.includes(SESSION_DATA)) {
        loads++
        // Read now, not when the test lets the answer go: the snapshot is what it was when asked.
        const answer = { id: 's1', turnsJson, inFlight }
        if (gate) await gate
        return { ok: true, status: 200, json: async () => answer }
      }
      return inner(url, init)
    })
  })

  /** The position on screen is what an edit names the turn by, so no recorded turn may be missing. */
  it('edits the turn that was recorded, behind one with attachments only', async () => {
    const recorded = (id: string, turnNumber: number, text: string) => ({
      id, turnNumber, timestamp: 1000,
      userParts: [{ id: `${id}-u`, type: 'text', timestamp: 1000, textData: { text } }],
      assistantParts: [{ id: `${id}-a`, type: 'text', timestamp: 1100, textData: { text: 'Antwort' } }],
    })
    turnsJson = JSON.stringify([recorded('t1', 1, 'Erste'), recorded('t2', 2, ''), recorded('t3', 3, 'Dritte')])
    runState = { processing: false, tasksJson: '' }
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    const turns = groupTurns(store.getState().messages)
    expect(turns.map((turn) => turn.user?.text)).toEqual(['Erste', bundle(BOOT.language).attachmentOnly, 'Dritte'])
    const third = turns.find((turn) => turn.user?.text === 'Dritte')!
    await store.actions.editSend(third.user!.id, third.index, 'Anders')
    expect(sentBodies[sentBodies.length - 1][ARG_FROM_TURN]).toBe(2)

    await settle()
    release()
  })

  /**
   * The whole of the defect in one assertion: the question the approval is about stands above it.
   * Before the fix the transcript stopped at the previous turn and the card floated at the end of
   * whatever was there, which is how a decision came to sit under an unrelated turn.
   */
  it('renders the open turn, with the approval inside it', async () => {
    turnsJson = IN_FLIGHT
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const kinds = store.getState().messages.map((m) => m.type)
    expect(kinds.indexOf('user')).toBe(0)
    expect(kinds.indexOf('assistant_text')).toBeGreaterThan(0)
    expect(kinds.indexOf('approval_request')).toBeGreaterThan(kinds.indexOf('assistant_text'))
    expect(store.getState().busy).toBe(true)

    release()
  })

  /** A turn that is still being written carries no copy/rate/regenerate row. */
  it('shows the last answer of a running turn as still streaming', async () => {
    turnsJson = IN_FLIGHT
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const answer = store.getState().messages.find((m) => m.type === 'assistant_text')
    expect(answer).toMatchObject({ isStreaming: true })

    release()
  })

  /**
   * The pending feed completes the restored card rather than appending a second one: only the
   * waiting run knows the tool's mode and how long is left, and only the transcript knows where the
   * card belongs.
   */
  it('completes the restored card instead of adding one at the end', async () => {
    turnsJson = IN_FLIGHT
    waiting = [
      {
        requestId: 'r1',
        type: 'approval',
        header: 'editText',
        prompt: 'Modifies shared application data.',
        payload: '{"objectId":"Invoice:1"}',
        toolMode: 'DATA_WRITE',
        sessionId: 's1',
        remainingMs: 40_000,
      },
    ]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const approvals = store.getState().messages.filter((m) => m.type === 'approval_request')
    expect(approvals).toHaveLength(1)
    expect(approvals[0]).toMatchObject({
      approvalRequestId: 'r1',
      toolMode: 'DATA_WRITE',
      remainingMs: 40_000,
      outcome: 'pending',
    })
    // Still inside the turn it was asked in, not appended after everything.
    const messages = store.getState().messages
    expect(messages[messages.length - 1].type).toBe('approval_request')
    expect(messages.filter((m) => m.type === 'user')).toHaveLength(1)

    release()
  })

  /**
   * A recorded approval says in the reader's language what the agent wanted to do.
   *
   * The reason the security context wrote is one English sentence for everybody, so the history
   * printed "Modifies shared application data." into a German transcript. The tool's mode is what
   * the live card phrases its own sentence from, and it is now recorded with the approval (#512).
   */
  it('carries the recorded tool mode of an approval', async () => {
    turnsJson = JSON.stringify([
      {
        id: 't1',
        turnNumber: 1,
        timestamp: 1000,
        userParts: [{ id: 'u1', type: 'text', timestamp: 1000, textData: { text: 'Bitte ändern' } }],
        assistantParts: [
          {
            id: 'r1',
            type: 'approval',
            timestamp: 1200,
            approvalData: {
              toolCallId: 'tc1',
              toolName: 'editText',
              argsJson: '{}',
              displayReason: 'Modifies shared application data.',
              mode: 'DATA_WRITE',
              decision: 'APPROVED_FOR_SESSION',
            },
          },
        ],
      },
    ])
    runState = { processing: false, tasksJson: '' }
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const approval = store.getState().messages.find((m) => m.type === 'approval_request')
    expect(approval).toMatchObject({ toolMode: 'DATA_WRITE', outcome: 'APPROVED_FOR_SESSION' })

    release()
  })

  /** A turn the agent is writing, as the snapshot of it reads: `Ich pruefe das ` so far. */
  const WRITING = JSON.stringify([
    {
      id: 't1',
      turnNumber: 1,
      timestamp: 1000,
      userParts: [{ id: 'u1', type: 'text', timestamp: 1000, textData: { text: 'Bitte pruefen' } }],
      assistantParts: [
        { id: 'streaming-t1', type: 'text', timestamp: 1100, textData: { text: 'Ich pruefe das ' } },
      ],
    },
  ])

  /**
   * Reads the chat on screen again, as after a batch that went by unheard, and holds the transcript
   * back until the returned function lets it go.
   */
  async function rereadHeld(store: ReturnType<typeof chatStore>): Promise<() => Promise<void>> {
    let release = () => undefined as void
    gate = new Promise((resolve) => (release = resolve))
    streamOf(store).skip()
    streamOf(store).emit('run_waiting', { sessionId: 's1' })
    await settle()
    return async () => {
      release()
      await settle()
    }
  }

  /**
   * The transcript and the stream travel on different connections, so a window reading the chat
   * mid-run gets deltas that are already in its transcript, deltas that arrive before it, and one
   * that straddles its end. Each piece of text is shown exactly once (#544).
   */
  it('joins the stream where the transcript ends, without a gap or an overlap', async () => {
    turnsJson = WRITING
    inFlight = { streamedChars: 15 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    const release = await rereadHeld(store)
    // Before the transcript is here: one delta it already holds, and one it does not.
    streams[0].emit('text_delta', { text: 'das ', end: 15, sessionId: 's1' })
    streams[0].emit('text_delta', { text: 'ge', end: 17, sessionId: 's1' })
    await release()
    // After it: one that overlaps what was placed, and one that is wholly new.
    streams[0].emit('text_delta', { text: 'gerade', end: 21, sessionId: 's1' })
    streams[0].emit('text_delta', { text: '!', end: 22, sessionId: 's1' })

    const answers = store.getState().messages.filter((m) => m.type === 'assistant_text')
    expect(answers).toHaveLength(1)
    expect(answers[0]).toMatchObject({ text: 'Ich pruefe das gerade!', isStreaming: true })
    // Still working, not "worked for 100 ms" as the snapshot's last part would have it.
    const meta = store.getState().messages.find((m) => m.type === 'run_meta')
    expect(meta).toMatchObject({ type: 'run_meta' })
    expect(meta?.type === 'run_meta' && meta.durationMs).toBeUndefined()

    unsubscribe()
  })

  /** A turn as it is recorded when the message is sent, before its run has started. */
  const sent = (turnId: string, text: string) => ({
    id: turnId,
    turnNumber: 1,
    timestamp: 1000,
    userParts: [{ id: `${turnId}-part`, type: 'text', timestamp: 1000, textData: { text } }],
    assistantParts: [],
  })

  /** The same turn, answered. */
  const answered = (turnId: string, text: string, answer: string) => ({
    ...sent(turnId, text),
    assistantParts: [{ id: `${turnId}-answer`, type: 'text', timestamp: 1100, textData: { text: answer } }],
  })

  /** What the user sees of the conversation: who says what, in order. */
  const said = (store: ReturnType<typeof chatStore>) =>
    store
      .getState()
      .messages.flatMap((m) => (m.type === 'user' || m.type === 'assistant_text' ? [`${m.type}: ${m.text}`] : []))

  /** The frames of a run that answers the given turn, as far as the first words. */
  const startRun = (turnId: string, userText: string) => {
    const turnNumber = Number(turnId.slice(1))
    streams[0].emit('run_started', { runId: `run-${turnId}`, turnId, turnNumber, userText, fromUser: userText !== '' })
    streams[0].emit('turn_started', {})
  }

  /** The turn is in the transcript before its run starts: the start must not bring it a second time. */
  it('shows the message once when the run starts after the chat was opened with its turn', async () => {
    turnsJson = JSON.stringify([sent('t1', 'Ein Überblick, bitte')])
    inFlight = { streamedChars: 0 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    expect(said(store)).toEqual(['user: Ein Überblick, bitte'])

    startRun('t1', 'Ein Überblick, bitte')
    streams[0].emit('text_delta', { text: 'Gern.', end: 5 })

    expect(said(store)).toEqual(['user: Ein Überblick, bitte', 'assistant_text: Gern.'])
    expect(store.getState().messages.filter((m) => m.type === 'run_meta')).toHaveLength(1)

    // The joined run ends: the turn is read back, and is still there once.
    turnsJson = JSON.stringify([answered('t1', 'Ein Überblick, bitte', 'Gern.')])
    streams[0].emit('run_completed', { reason: 'COMPLETE' })
    streams[0].emit('message_complete', { contentText: 'Gern.' })
    await settle()
    expect(said(store)).toEqual(['user: Ein Überblick, bitte', 'assistant_text: Gern.'])

    unsubscribe()
  })

  /** The start and the first words come while the transcript is on its way. */
  it('shows the message once when the run starts while the chat is read again', async () => {
    turnsJson = JSON.stringify([sent('t1', 'Ein Überblick, bitte')])
    inFlight = { streamedChars: 0 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    const release = await rereadHeld(store)
    startRun('t1', 'Ein Überblick, bitte')
    streams[0].emit('text_delta', { text: 'Ge', end: 2 })
    await release()
    streams[0].emit('text_delta', { text: 'rn.', end: 5 })

    expect(said(store)).toEqual(['user: Ein Überblick, bitte', 'assistant_text: Gern.'])

    unsubscribe()
  })

  /** The start is late: the transcript has the first words already, and the stream brings them again. */
  it('repeats neither the message nor the text when the start arrives after the snapshot', async () => {
    turnsJson = WRITING
    inFlight = { streamedChars: 15 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    streams[0].emit('run_started', { runId: 'run-t1', turnId: 't1', turnNumber: 1, userText: 'Bitte pruefen', fromUser: true })
    streams[0].emit('text_delta', { text: 'Ich pruefe das ', end: 15 })
    streams[0].emit('text_delta', { text: 'gerade.', end: 22 })

    expect(said(store)).toEqual(['user: Bitte pruefen', 'assistant_text: Ich pruefe das gerade.'])
    expect(store.getState().messages.filter((m) => m.type === 'run_meta')).toHaveLength(1)

    unsubscribe()
  })

  /** Turns are told apart by their id: the same words said again are another message. */
  it('keeps two equal messages of two turns', async () => {
    turnsJson = JSON.stringify([answered('t1', 'Weiter', 'Eins.')])
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    // Another window sends the same words again, after the transcript was read.
    startRun('t2', 'Weiter')
    streams[0].emit('text_delta', { text: 'Zwei.', end: 5 })

    expect(said(store)).toEqual(['user: Weiter', 'assistant_text: Eins.', 'user: Weiter', 'assistant_text: Zwei.'])

    unsubscribe()
  })

  it('keeps two equal messages when the second was recorded before its run started', async () => {
    turnsJson = JSON.stringify([answered('t1', 'Weiter', 'Eins.'), sent('t2', 'Weiter')])
    inFlight = { streamedChars: 0 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    startRun('t2', 'Weiter')
    streams[0].emit('text_delta', { text: 'Zwei.', end: 5 })

    expect(said(store)).toEqual(['user: Weiter', 'assistant_text: Eins.', 'user: Weiter', 'assistant_text: Zwei.'])

    unsubscribe()
  })

  /** A turn subagents' news started opens with a line instead of a message: it comes once, too. */
  it('shows the line of a woken turn once when its frames arrive after the snapshot', async () => {
    turnsJson = JSON.stringify([
      answered('t1', 'Frag die anderen', 'Läuft.'),
      {
        ...sent('t2', ''),
        userParts: [],
        assistantParts: [{ id: 'n1', type: 'system', timestamp: 1100, systemData: { eventType: 'SUBAGENT_RESULT' } }],
      },
    ])
    inFlight = { streamedChars: 0 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    const wakes = () => store.getState().messages.filter((m) => m.type === 'notice' && m.kind === 'lead_woken')
    streams[0].emit('lead_woken', { subagents: [], turnId: 't2' })
    startRun('t2', '')
    expect(wakes()).toHaveLength(1)

    // The next turn the subagents start has a line of its own.
    streams[0].emit('lead_woken', { subagents: [], turnId: 't3' })
    startRun('t3', '')
    expect(wakes()).toHaveLength(2)

    unsubscribe()
  })

  /** The text of another chat is not written into the chat on screen. */
  it('drops a delta of another chat that arrives while this one is read again', async () => {
    turnsJson = WRITING
    inFlight = { streamedChars: 15 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    const release = await rereadHeld(store)
    streams[0].emit('text_delta', { text: 'aus dem alten Chat', end: 40, sessionId: 's0' })
    await release()

    const answers = store.getState().messages.filter((m) => m.type === 'assistant_text')
    expect(answers[0]).toMatchObject({ text: 'Ich pruefe das ' })

    unsubscribe()
  })

  /** A snapshot that ends on a step: the next text is a paragraph of its own, after the step. */
  it('opens a new paragraph for text after a step', async () => {
    turnsJson = JSON.stringify([
      {
        id: 't1',
        turnNumber: 1,
        timestamp: 1000,
        userParts: [{ id: 'u1', type: 'text', timestamp: 1000, textData: { text: 'Bitte pruefen' } }],
        assistantParts: [
          { id: 'a1', type: 'text', timestamp: 1100, textData: { text: 'Ich sehe nach.' } },
          {
            id: 'c1',
            type: 'tool_call',
            timestamp: 1200,
            toolCallData: { toolCallId: 'tc1', toolName: 'search', argsJson: '{}' },
          },
        ],
      },
    ])
    inFlight = { streamedChars: 14 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    streams[0].emit('text_delta', { text: 'Gefunden.', end: 23, sessionId: 's1' })

    const messages = store.getState().messages
    const answers = messages.filter((m) => m.type === 'assistant_text')
    expect(answers.map((m) => m.type === 'assistant_text' && m.text)).toEqual(['Ich sehe nach.', 'Gefunden.'])
    expect(messages[messages.length - 1]).toMatchObject({ type: 'assistant_text', text: 'Gefunden.' })

    unsubscribe()
  })

  /**
   * A window that joined mid-run ends with the recorded turn: the answer at once, and the turn read
   * back, so that its steps are the recorded ones too.
   */
  it('reads the turn back when a run it joined mid-way completes', async () => {
    turnsJson = WRITING
    inFlight = { streamedChars: 15 }
    const store = chatStore('alpha', BOOT)
    const unsubscribe = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    const loadsAfterSelect = loads
    streams[0].emit('text_delta', { text: 'gerade', end: 21, sessionId: 's1' })
    streams[0].emit('message_complete', { contentText: 'Ich pruefe das gerade.' })
    await settle()

    expect(loads).toBe(loadsAfterSelect + 1)
    expect(store.getState().busy).toBe(false)

    unsubscribe()
  })

  /**
   * The completion of a run this window did not start: there is no message of ours to write the
   * answer into, so the conversation is read back and the finished turn replaces the snapshot.
   */
  it('reads the conversation back when a completion arrives with no run of its own', async () => {
    turnsJson = IN_FLIGHT
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')
    const loadsAfterSelect = loads

    turnsJson = JSON.stringify([
      {
        id: 't1',
        turnNumber: 1,
        timestamp: 1000,
        userParts: [{ id: 'u1', type: 'text', timestamp: 1000, textData: { text: 'Bitte ändern' } }],
        assistantParts: [
          { id: 'a2', type: 'text', timestamp: 1400, textData: { text: 'Erledigt.' } },
        ],
      },
    ])
    streams[0].emit('message_complete', { contentText: 'Erledigt.' })
    await settle()

    expect(loads).toBe(loadsAfterSelect + 1)
    expect(store.getState().busy).toBe(false)
    const answers = store.getState().messages.filter((m) => m.type === 'assistant_text')
    expect(answers).toHaveLength(1)
    expect(answers[0]).toMatchObject({ text: 'Erledigt.' })

    release()
  })

  /**
   * A card of a run that is gone takes no answer: the open of the chat closes it, whatever the
   * transcript still says about it.
   */
  it('closes the card of a run that is gone', async () => {
    turnsJson = IN_FLIGHT
    runState = { processing: false, tasksJson: '' }
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const approval = store.getState().messages.find((m) => m.type === 'approval_request')
    expect(approval).toMatchObject({ approvalRequestId: 'r1', outcome: 'INTERRUPTED' })

    release()
  })

  /**
   * The state the open answers with is read before the transcript. A run that started in between
   * and asked has its card in the transcript but not in that state, and the card must stay open.
   */
  it('keeps a card the run asked after the state was read', async () => {
    turnsJson = IN_FLIGHT
    runState = { processing: false, tasksJson: '' }
    inFlight = { streamedChars: 0 }
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    const approval = store.getState().messages.find((m) => m.type === 'approval_request')
    expect(approval).toMatchObject({ approvalRequestId: 'r1', outcome: 'pending' })

    release()
  })

  /** A card the run state no longer lists is closed when the state arrives on the stream. */
  it('closes a card the run state on the stream no longer lists', async () => {
    turnsJson = IN_FLIGHT
    waiting = [{ requestId: 'r1', type: 'approval', header: 'editText', sessionId: 's1', remainingMs: 40_000 }]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    expect(store.getState().messages.find((m) => m.type === 'approval_request')).toMatchObject({ outcome: 'pending' })

    // The stream was lost while the run ended; the state the attach brings lists nothing.
    runState = { processing: false, tasksJson: '' }
    waiting = []
    await store.actions.refreshSubagents()

    expect(store.getState().messages.find((m) => m.type === 'approval_request')).toMatchObject({
      outcome: 'INTERRUPTED',
    })

    release()
  })

  /**
   * The window closed a card - its run seemed to end - but the run state on the stream, built after
   * every frame before it, lists it as waiting: the card is open again, and a question too.
   */
  it('opens a closed card again when the run state on the stream lists it as waiting', async () => {
    turnsJson = IN_FLIGHT
    waiting = [{ requestId: 'r1', type: 'approval', header: 'editText', sessionId: 's1', remainingMs: 40_000 }]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    streams[0].emit('user_interaction', { requestId: 'q1', question: 'Welche?', type: 'text', remainingMs: 40_000 })
    streams[0].emit('run_completed', { reason: 'ERROR' })
    expect(store.getState().messages.find((m) => m.id === 'r1')).toMatchObject({ outcome: 'INTERRUPTED' })

    waiting = [
      { requestId: 'r1', type: 'approval', header: 'editText', sessionId: 's1', remainingMs: 30_000 },
      { requestId: 'q1', type: 'question', header: '', prompt: 'Welche?', sessionId: 's1', remainingMs: 30_000, options: [] },
    ]
    await store.actions.refreshSubagents()

    const messages = store.getState().messages
    expect(messages.find((m) => m.id === 'r1')).toMatchObject({ outcome: 'pending' })
    expect(messages.find((m) => m.id === 'q1')).toMatchObject({ end: undefined })

    release()
  })

  /** A card the user answered stays answered, whatever an older run state still lists. */
  it('keeps an answered card answered when the run state still lists it', async () => {
    turnsJson = IN_FLIGHT
    waiting = [{ requestId: 'r1', type: 'approval', header: 'editText', sessionId: 's1', remainingMs: 40_000 }]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    streams[0].emit('approval_resolved', { approvalRequestId: 'r1', outcome: 'REJECTED' })
    await store.actions.refreshSubagents()

    expect(store.getState().messages.find((m) => m.id === 'r1')).toMatchObject({ outcome: 'REJECTED' })

    release()
  })

  /**
   * The state the open of a chat answers with is read before the transcript: a card the transcript
   * shows as closed stays closed, even where that older state still listed it as waiting.
   */
  it('does not open a card again from the state the open answered with', async () => {
    turnsJson = IN_FLIGHT.replace('"decision":""', '"decision":"INTERRUPTED"')
    runState = { processing: false, tasksJson: '' }
    waiting = [{ requestId: 'r1', type: 'approval', header: 'editText', sessionId: 's1', remainingMs: 40_000 }]
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await show(store, 's1')

    expect(store.getState().messages.find((m) => m.id === 'r1')).toMatchObject({ outcome: 'INTERRUPTED' })

    release()
  })
})

/**
 * A run that ends leaves no card open that waits for it (the cards of its subagents, which may still
 * work, stay).
 */
describe('the end of a run', () => {
  it('closes the cards of the run and keeps those of a subagent', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    const stream = streams[0]
    stream.emit('subagent_started', { subagentId: 'sa-2', targetAgentName: 'researcher' })
    stream.emit('approval_required', { approvalRequestId: 'ap-lead', toolName: 'editText', argsJson: '{}' })
    stream.emit('user_interaction', { requestId: 'q-lead', question: 'Welche?', type: 'text' })
    stream.emit('delegation_event', {
      subagentId: 'sa-2',
      eventType: 'approval_required',
      eventData: JSON.stringify({ approvalRequestId: 'ap-sub', toolName: 'createObject', argsJson: '{}' }),
    })

    stream.emit('run_completed', { reason: 'ERROR' })

    const messages = store.getState().messages
    expect(messages.find((m) => m.id === 'ap-lead')).toMatchObject({ outcome: 'INTERRUPTED' })
    expect(messages.find((m) => m.id === 'q-lead')).toMatchObject({ end: 'INTERRUPTED' })
    expect(messages.find((m) => m.id === 'ap-sub')).toMatchObject({ outcome: 'pending' })

    await settle()
    release()
  })
})

/**
 * A page whose window the server no longer knows (issue #574).
 *
 * A login or logout in another tab of the same browser, or an application restart, replaces the
 * session behind an open page. Its commands then reach a session that never rendered the window, and
 * the bridge's command channel loads the page again, which renders the window in the session the
 * browser holds now; the command is never answered here. These pin that the chat keeps the user's
 * text across that reload and does not ask for a refused stream again and again.
 */
describe('a window the server no longer knows', () => {
  let storage: Map<string, string>

  beforeEach(() => {
    storage = new Map()
    const win = (globalThis as unknown as { window: Record<string, unknown> }).window
    win.sessionStorage = {
      getItem: (key: string) => storage.get(key) ?? null,
      setItem: (key: string, value: string) => storage.set(key, value),
      removeItem: (key: string) => storage.delete(key),
    }
    vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    vi.spyOn(console, 'error').mockImplementation(() => undefined)
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  /**
   * The bridge answers a command of a window the server no longer knows by loading the page again;
   * the send's command is then never answered here, and the text waits for the reloaded page.
   */
  it('keeps the text of a send the page is reloaded over, for the reloaded composer', async () => {
    turnAnswer = async () => {
      setPageLeaving(true)
      return undefined
    }
    const NEW = { key: 't:abc', sessionId: '', seq: 0 }
    const store = chatStore('alpha', BOOT, NEW)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    const staleDrafts: string[] = []
    const staleComposer = {
      insertReference: () => undefined,
      setDraft: (text: string) => staleDrafts.push(text),
      restoreDraft: () => undefined,
      focus: () => undefined,
    }
    store.actions.bindComposer(staleComposer)
    store.actions.dispatch({ type: 'ADD_USER', id: 'u0', text: 'erste Frage' })

    const sent = await store.actions.send('Hallo nach dem Kontowechsel')
    // The refusing page renders once more before the reload takes it away, and binds its composer
    // again as it does on every render: the text is for the reloaded page, not for this one.
    store.actions.bindComposer(null)
    store.actions.bindComposer(staleComposer)
    expect(staleDrafts).toEqual([])

    expect(sent).toBe(false)
    expect(store.getState().busy).toBe(false)
    expect(store.getState().messages).toHaveLength(1)

    await settle()
    release()
    setPageLeaving(false)

    // The reloaded page: a fresh store for the same conversation, and its composer mounts.
    const reloaded = chatStore('alpha', BOOT, NEW)
    const releaseReloaded = reloaded.subscribe(() => undefined, control(), DATA_URL)
    const drafts: string[] = []
    reloaded.actions.bindComposer({
      insertReference: () => undefined,
      setDraft: (text) => drafts.push(text),
      restoreDraft: () => undefined,
      focus: () => undefined,
    })
    expect(drafts).toEqual(['Hallo nach dem Kontowechsel'])

    // Once: a composer that mounts again later does not get it a second time.
    reloaded.actions.bindComposer({
      insertReference: () => undefined,
      setDraft: (text) => drafts.push(text),
      restoreDraft: () => undefined,
      focus: () => undefined,
    })
    expect(drafts).toHaveLength(1)

    await settle()
    releaseReloaded()
  })

  it('gives the text to the composer of the conversation it was sent in, not to another one', async () => {
    turnAnswer = async () => {
      setPageLeaving(true)
      return undefined
    }
    const store = chatStore('alpha', BOOT, { key: 's1', sessionId: 's1', seq: 0, transcript: { id: 's1', turnsJson: '' } })
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    expect(await store.actions.send('Für s1')).toBe(false)
    release()
    setPageLeaving(false)

    const drafts: string[] = []
    const composer = {
      insertReference: () => undefined,
      setDraft: (text: string) => drafts.push(text),
      restoreDraft: () => undefined,
      focus: () => undefined,
    }
    // The reloaded page shows another conversation: its composer stays empty.
    const other = chatStore('alpha', BOOT, { key: 't:anders', sessionId: '', seq: 0 })
    const releaseOther = other.subscribe(() => undefined, control(), DATA_URL)
    other.actions.bindComposer(composer)
    expect(drafts).toEqual([])
    releaseOther()

    // The page that shows s1 again gets it.
    const again = chatStore('alpha', BOOT, { key: 's1', sessionId: 's1', seq: 0, transcript: { id: 's1', turnsJson: '' } })
    const releaseAgain = again.subscribe(() => undefined, control(), DATA_URL)
    again.actions.bindComposer(composer)
    expect(drafts).toEqual(['Für s1'])

    await settle()
    releaseAgain()
  })

  it('keeps nothing for a reload when a send fails on a page that stays', async () => {
    turnAnswer = async () => undefined
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    const sent = await store.actions.send('noch einmal')

    expect(sent).toBe(false)
    expect(store.getState().notice).toBe(bundle('de').sendFailed)
    expect([...storage.keys()].filter((key) => key.startsWith('tl-chat-unsent'))).toEqual([])

    await settle()
    release()
  })

  it('keeps nothing for a reload once the message went', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)

    expect(await store.actions.send('Hallo')).toBe(true)
    expect([...storage.keys()].filter((key) => key.startsWith('tl-chat-unsent'))).toEqual([])

    await settle()
    release()
  })

})

/**
 * The auto-approve switch: the server stores it with the chat the switch names (#658), and the
 * switch shows what the server runs the opened chat with. A new chat starts with the person's last
 * choice, and a send names the position the switch shows.
 */
describe('the auto-approve switch', () => {
  /** The arguments of every switch (`setApprovalMode`), in order. */
  const modeBodies = () => commands.filter((item) => item.name === CMD_SET_APPROVAL_MODE).map((item) => item.args)
  /** What the transcript of the chat says about its mode. */
  let storedMode: string

  beforeEach(() => {
    storedMode = 'AUTO_APPROVE'
    const globals = globalThis as unknown as Record<string, unknown>
    const inner = globals.fetch as (url: string, init?: unknown) => Promise<unknown>
    globals.fetch = vi.fn(async (url: string, init?: { method?: string; body?: string }) => {
      if (url.includes(SESSION_DATA)) {
        return { ok: true, status: 200, json: async () => ({ id: 's1', turnsJson: '', approvalMode: storedMode }) }
      }
      return inner(url, init)
    })
  })

  it('shows the mode the opened chat is run with, not the one the page loaded with', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    expect(store.getState().autoApprove).toBe(false)

    await show(store, 's1')

    expect(store.getState().autoApprove).toBe(true)
    release()
  })

  it('names the open chat, so the server stores the mode with it', async () => {
    storedMode = 'MANUAL'
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')

    await store.actions.toggleAutoApprove()

    expect(modeBodies()).toEqual([{ [ARG_MODE]: 'AUTO_APPROVE', [ARG_SESSION_ID]: 's1' }])
    release()
  })

  const responses = () => commands.filter((item) => item.name === CMD_RESPOND).map((item) => item.args)
  const openApprovals = (store: ReturnType<typeof chatStore>) =>
    store
      .getState()
      .messages.filter((m) => m.type === 'approval_request' && m.outcome === 'pending')
      .map((m) => m.id)

  /** The switch answers for the person, except for a tool that wants the person at every call. */
  it('shows the card of a tool that asks at every call while auto-approve is on', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    expect(store.getState().autoApprove).toBe(true)

    const preview = { title: 'File an issue', fields: [{ label: 'Title', text: 'Broken' }], files: [] }
    const own = { toolName: 'fileIssue', argsJson: '{}', confirmEveryCall: true, preview }
    streams[0].emit('approval_required', { approvalRequestId: 'every-1', ...own })
    streams[0].emit('delegation_event', {
      subagentId: 'sa-1',
      eventType: 'approval_required',
      eventData: JSON.stringify({ approvalRequestId: 'every-2', ...own }),
    })
    streams[0].emit('approval_required', { approvalRequestId: 'other', toolName: 'editText', argsJson: '{}' })
    await settle()

    expect(openApprovals(store)).toEqual(['every-1', 'every-2'])
    expect(responses().map((args) => args.requestId)).toEqual(['other'])
    for (const id of ['every-1', 'every-2']) {
      expect(store.getState().messages.find((m) => m.id === id)).toMatchObject({ confirmEveryCall: true, preview })
    }
    release()
  })

  it('leaves the card of a tool that asks at every call open when auto-approve is switched on', async () => {
    storedMode = 'MANUAL'
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    streams[0].emit('approval_required', {
      approvalRequestId: 'every', toolName: 'fileIssue', argsJson: '{}', confirmEveryCall: true,
    })
    streams[0].emit('approval_required', { approvalRequestId: 'other', toolName: 'editText', argsJson: '{}' })
    expect(openApprovals(store)).toEqual(['every', 'other'])

    await store.actions.toggleAutoApprove()
    await settle()

    expect(openApprovals(store)).toEqual(['every'])
    expect(responses().map((args) => args.requestId)).toEqual(['other'])
    release()
  })

  /** A control answering the given status to an answer of a card. */
  const answering = (status: string): ChatCommand => {
    const plain = control()
    return async (name, args, options) => {
      const reply = await plain(name, args, options)
      return name === CMD_RESPOND || name === CMD_SIGN_IN || name === CMD_START_SIGN_IN
        ? { success: true, [FIELD_STATUS]: status }
        : reply
    }
  }

  /** Shows a chat whose run waits for a card, which has been answered elsewhere since. */
  const staleCard = async (status: string) => {
    storedMode = 'MANUAL'
    runStateFrame = () => ({ sessionId: 's1', processing: true })
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, answering(status), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    streams[0].emit('approval_required', { approvalRequestId: 'late', toolName: 'editText', argsJson: '{}' })
    expect(openApprovals(store)).toEqual(['late'])
    expect(store.getState().busy).toBe(true)
    runStateFrame = () => ({ sessionId: 's1', processing: false })
    return { store, release }
  }

  it('reads the conversation again when nothing waits for the answer of a card any more', async () => {
    const { store, release } = await staleCard(STATUS_IGNORED)

    await store.actions.respond({ requestId: 'late', response: 'APPROVED' })
    await settle()

    expect(openApprovals(store)).toEqual([])
    expect(store.getState().busy).toBe(false)
    release()
  })

  it('reads the conversation again when nothing waits for a sign-in any more', async () => {
    for (const ask of [
      (store: ReturnType<typeof chatStore>) => store.actions.signIn('late', 'token'),
      (store: ReturnType<typeof chatStore>) => store.actions.startSignIn('late'),
    ]) {
      const { store, release } = await staleCard(STATUS_IGNORED)
      await ask(store)
      await settle()
      expect(store.getState().busy).toBe(false)
      release()
      streams = []
    }
  })

  it('leaves the conversation as it is when the run took the answer', async () => {
    const { store, release } = await staleCard(STATUS_OK)
    const before = requested.length

    await store.actions.respond({ requestId: 'late', response: 'APPROVED' })
    await settle()

    expect(requested.length).toBe(before)
    expect(store.getState().busy).toBe(true)
    release()
  })

  /**
   * A person who switched auto-approve on is not asked again because they started another chat:
   * the switch did not survive "new chat", and a turn then asked while the person believed it on.
   */
  it('starts a new chat with the position the person chose last', async () => {
    storedMode = 'MANUAL'
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    await store.actions.toggleAutoApprove()

    await showNew(store)
    expect(store.getState().autoApprove).toBe(true)

    await store.actions.send('Erste Frage')
    // The send that creates the chat names the mode the chat is created with.
    expect(sentBodies).toHaveLength(1)
    expect(sentBodies[0][ARG_SESSION_ID]).toBe('')
    expect(sentBodies[0].approvalMode).toBe('AUTO_APPROVE')
    await settle()
    release()
  })

  /** Opening a chat shows its own mode; it is no choice of the person's. */
  it('starts a new chat off after opening a chat that is on', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    expect(store.getState().autoApprove).toBe(true)

    await showNew(store)

    expect(store.getState().autoApprove).toBe(false)
    release()
  })

  /** The choice is the person's, stored on the server: a reload or a new login keeps it. */
  it('starts with the choice the page boots with', async () => {
    const boot = { ...BOOT, autoApprove: true }
    const store = chatStore('alpha', boot)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(boot)
    await settle()

    expect(store.getState().autoApprove).toBe(true)
    release()
  })

  /** The turn runs with what the person sees, even when a switch request has not arrived. */
  it('names the position of the switch with every send', async () => {
    storedMode = 'MANUAL'
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    await store.actions.send('Erste Frage')
    await settle()
    await store.actions.toggleAutoApprove()
    await store.actions.send('Zweite Frage')
    await settle()

    expect(sentBodies.map((body) => body.approvalMode)).toEqual(['MANUAL', 'AUTO_APPROVE'])
    release()
  })

  it('shows a chat that stores no mode as manual', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    await show(store, 's1')
    expect(store.getState().autoApprove).toBe(true)

    storedMode = ''
    await show(store, 's2')

    expect(store.getState().autoApprove).toBe(false)
    release()
  })

  /**
   * A conversation that has no chat yet stores the switch only as the person's choice, and the send
   * that creates the chat names it.
   */
  it('stores a mode set before the first send with the chat that send creates', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()

    await store.actions.toggleAutoApprove()
    expect(modeBodies()).toEqual([{ [ARG_MODE]: 'AUTO_APPROVE' }])
    expect(store.getState().autoApprove).toBe(true)

    await store.actions.send('Erste Frage')

    // The send that creates the chat names the mode the chat is created with.
    expect(sentBodies).toHaveLength(1)
    expect(sentBodies[0][ARG_SESSION_ID]).toBe('')
    expect(sentBodies[0].approvalMode).toBe('AUTO_APPROVE')
    await settle()
    release()
  })
})

/**
 * The chats of the account, opening and deleting one: the list comes with the control state of the
 * conversation, opening and deleting are commands of a chat control, and a transcript is the data of
 * one.
 */
describe('the chats of the account', () => {
  const LISTED = [
    { id: 'a', title: 'Erster', lastUpdated: '2026-11-03T10:00:00Z' },
    { id: 'b', title: 'Zweiter' },
  ]

  it('takes the list the element state carries, and shows the open chat by its title', async () => {
    const boot = { ...BOOT, sessions: LISTED }
    const store = chatStore('alpha', boot)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(boot)
    await settle()

    expect(store.getState().sessionsLoading).toBe(false)
    expect(store.getState().sessions.map((session) => session.id)).toEqual(['a', 'b'])
    expect(requested.filter((url) => url.includes('/chat/sessions'))).toEqual([])

    store.takeLists(undefined, [{ id: 'b', title: 'Umbenannt' }])
    await show(store, 'b')
    expect(store.getState().sessionTitle).toBe('Umbenannt')

    release()
  })

  it('is still loading while no element brought a list', () => {
    const store = chatStore('alpha', BOOT)

    expect(store.getState().sessionsLoading).toBe(true)
  })

  it('deletes through the command and leaves the chat out of the list at once', async () => {
    const boot = { ...BOOT, sessions: LISTED }
    const store = chatStore('alpha', boot)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(boot)
    await settle()

    await store.actions.deleteSession('a')

    expect(deleted).toEqual(['a'])
    expect(store.getState().sessions.map((session) => session.id)).toEqual(['b'])
    expect(requested.filter((url) => url.includes('/chat/sessions'))).toEqual([])

    release()
  })
})

/**
 * What an empty chat offers is what a conversation about the element's subject offers, as the
 * server states it (`subjectFeatures`); an opened conversation offers what it offers itself.
 */
describe('the features of a new conversation', () => {
  const ATTACHMENTS_ONLY: ConversationFeatures = {
    regenerate: false,
    editMessages: false,
    agentPicker: false,
    modelPicker: false,
    effortPicker: false,
    mcpPicker: false,
    attachments: { accept: 'text/csv', types: ['text/csv'], typeNames: ['CSV'], maxFiles: 2, maxFileSize: 1024, maxMessageSize: 2048 },
    approvals: false,
  }

  /** The composer controls the store's features leave of what the element configured. */
  function composer(features: ConversationFeatures) {
    return gateComposerControls(readComposerControls({}), features)
  }

  function expectAttachmentsOnly(features: ConversationFeatures): void {
    const controls = composer(features)
    expect(controls.agentPicker).toBe(false)
    expect(controls.modelPicker).toBe(false)
    expect(controls.thinking).toBe(false)
    expect(controls.mcp).toBe(false)
    expect(controls.autoApproveSwitch).toBe(false)
    expect(controls.attachmentsEnabled).toBe(true)
  }

  function expectEverything(features: ConversationFeatures): void {
    expect(composer(features)).toEqual(readComposerControls({}))
  }

  it('reads the features of the subject from the control state', () => {
    expect(readBootstrap({ [STATE_SUBJECT_FEATURES]: ATTACHMENTS_ONLY }).subjectFeatures).toEqual(ATTACHMENTS_ONLY)
  })

  it('offers what the subject offers before the first message, and after a new chat again', async () => {
    const boot = { ...BOOT, subjectFeatures: ATTACHMENTS_ONLY }
    const store = chatStore('alpha', boot)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(boot)
    await settle()

    expectAttachmentsOnly(store.getState().features)

    // A conversation of the framework's own agent: its transcript states no restriction.
    await show(store, 's1')
    expectEverything(store.getState().features)

    await showNew(store)
    expectAttachmentsOnly(store.getState().features)

    release()
  })

  it('offers what the subject offers after the open conversation is deleted', async () => {
    const boot = { ...BOOT, subjectFeatures: ATTACHMENTS_ONLY }
    const store = chatStore('alpha', boot)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(boot)
    await settle()
    await show(store, 's1')
    expectEverything(store.getState().features)

    // The server shows a new conversation in place of the deleted one.
    await store.actions.deleteSession('s1')
    await showNew(store)
    expectAttachmentsOnly(store.getState().features)

    release()
  })

  it('follows a change of the subject while no conversation is open, and only then', async () => {
    const store = chatStore('alpha', BOOT)
    const release = store.subscribe(() => undefined, control(), DATA_URL)
    store.attach(BOOT)
    await settle()
    expectEverything(store.getState().features)

    store.takeSubjectFeatures(ATTACHMENTS_ONLY)
    expectAttachmentsOnly(store.getState().features)

    // An element that states nothing - a rail on the same chat - changes nothing.
    store.takeSubjectFeatures(undefined)
    expectAttachmentsOnly(store.getState().features)

    await show(store, 's1')
    store.takeSubjectFeatures({ ...ATTACHMENTS_ONLY, agentPicker: true })
    expectEverything(store.getState().features)

    await showNew(store)
    expect(composer(store.getState().features).agentPicker).toBe(true)
    expect(composer(store.getState().features).modelPicker).toBe(false)

    release()
  })
})
