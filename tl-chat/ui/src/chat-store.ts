import {
  BACKGROUND_REPORT,
  isPageLeaving,
  React,
  subscribe as subscribePatches,
  unsubscribe as unsubscribePatches,
  useTLCommand,
  useTLDataUrl,
  useTLUpload,
} from 'tl-react-bridge'
import {
  ALL_FEATURES,
  readFeatures,
  sameFeatures,
  STATE_SUBJECT_FEATURES,
  type ConversationFeatures,
} from './features'
import {
  cancelPromptImprovement,
  cancelRun,
  cancelSubagent,
  completedStatus,
  delegationEnd,
  sendSubagentMessage,
  type SubagentMessageStatus,
  ARG_TEXT,
  AskedError,
  BusyError,
  CMD_SET_DRAFT,
  ARG_KEY,
  deleteSession,
  editSend as editSendTurn,
  ForbiddenError,
  FRAME_DRAFT,
  FRAME_DRAFT_FILES,
  RefusedError,
  TurnError,
  loadRunState,
  loadSession,
  loadSubagentTranscript,
  FRAME_MESSAGE_SENT,
  FRAME_RUN_WAITING,
  rateAnswer,
  readCapabilities,
  readDraftEvent,
  readPromptImproved,
  readSessions,
  regenerate as regenerateTurn,
  removeAttachment,
  respond,
  answerElicitation,
  readElicitation,
  readSignIn,
  sendMessage,
  setApprovalMode,
  signIn,
  startPromptImprovement,
  startSignIn,
  readRunWaiting,
  readApprovalPreview,
  readMessageFiles,
  turnsJsonToMessages,
  userMessageId,
  wokenNoticeId,
  wokenList,
  uploadAttachments,
  type ChatUpload,
  type InteractionAnswer,
  type PromptImproved,
  type RunState,
  type RunWaiting,
  type SendRequest,
  type SessionDetail,
  type ElicitationOutcome,
  type ElicitationResponse,
  type ElicitationValues,
  type SignInOutcome,
  type SignInStart,
  type TurnAnswer,
  type TurnSettings,
} from './api'
import { selectAttachments } from './attachments'
import type { ChatCommand } from './api'
import {
  FrameSequence,
  readBatch,
  readSnapshot,
  STATE_CONVERSATION,
  STATE_FRAMES,
  STATE_PROMPT_IMPROVED,
  type ConversationSnapshot,
  type Frame,
} from './conversation-frames'
import { createDraftReporter, type DraftReporter } from './draft'
import type { ComposerApi } from './extensions'
import type { ReferenceToken } from './reference'
import { bundle, toLanguage, type Language } from './i18n'
import { effortLevelsOf, modelsFor } from './models'
import { parseTasksJson, type AgentTask } from './progress-model'
import { argsSummary } from './plain-text'
import { chatReducer, deadlineOf, isOpenPrompt, isOwnOpenApproval, keepMissing, parseToolInput, promptId, type ChatAction, type Prompt } from './reducer'
import { composeOutboundText } from './send-prefix'
import { keepUnsent, takeUnsent } from './unsent'
import { citedSources, latestAnswerSources, type CitedSource } from './sources'
import {
  EMPTY_RUN,
  createRunStore,
  readEffort,
  readTraceMode,
  runStore,
  type RunStore,
  writeEffort,
  writeTraceMode,
} from './store'
import {
  emptyLive,
  hasTokens,
  isEnded,
  keepLast,
  MAX_CHILD_STEPS,
  promptTokens,
  type AgentOption,
  type ApprovalOutcome,
  type Asker,
  type Capabilities,
  type ChatMessage,
  type Citation,
  type ContextComposition,
  type DraftAttachment,
  type InteractionEnd,
  type MessageFeedback,
  type ModelOption,
  type MessageFile,
  type NoticeTone,
  type InteractionKind,
  type Rating,
  type RunSnapshot,
  type SessionSummary,
  type SubagentActivity,
  type SubagentBudget,
  type SubagentLive,
  type SubagentStatus,
  type SubagentStatusEvent,
  type TokenUsage,
  type ToolCallStatus,
  type TraceMode,
  type WokenSubagent,
} from './types'
import { groupTurns } from './turns'
import { randomId } from './ids'

const { useCallback, useEffect, useMemo, useSyncExternalStore } = React

function parseJson<T>(raw: string, fallback: T): T {
  try {
    return JSON.parse(raw) as T
  } catch {
    return fallback
  }
}

/** A frame's payload as the shape its handler reads, or `fallback` when the server sent no object. */
function frameData<T>(data: unknown, fallback: T): T {
  return data !== null && typeof data === 'object' ? (data as T) : fallback
}

/**
 * How an approval card ends for the outcome of an `interaction_resolved` frame, or `null` for the
 * end of a question (`RESOLVED`), which no approval card shows.
 */
function approvalOutcome(raw: string | undefined): ApprovalOutcome | null {
  switch (raw) {
    case 'APPROVED':
    case 'APPROVED_FOR_SESSION':
    case 'REJECTED':
    case 'TIMED_OUT':
    case 'CANCELLED':
      return raw
    default:
      return null
  }
}

/**
 * How a question ends for the outcome of an `interaction_resolved` frame. An outcome the client
 * does not know still ends the question, as answered: the frame says it is over, and "waiting"
 * would be wrong for good.
 */
function interactionEnd(raw: string | undefined): InteractionEnd {
  return raw === 'TIMED_OUT' || raw === 'CANCELLED' ? raw : 'RESOLVED'
}

function parseTraceMode(value: unknown): TraceMode {
  if (value === 'none' || value === 'summary' || value === 'detailed') return value
  // "overview" is the legacy name a stored preference may still carry - it maps to summary.
  if (value === 'overview') return 'summary'
  return 'summary'
}

/**
 * Who asks, when a background subagent does: the id the server sent, with the agent's name taken
 * from the server or, failing that, from the subagent list the chat already holds.
 */
/** Whether the time to answer the card has run out. */
function isPastDeadline(prompt: Prompt, now: number): boolean {
  const deadline = deadlineOf(prompt)
  return deadline > 0 && deadline <= now
}

/** Whether the background subagent that raised the card is still at work. */
function subagentWorks(prompt: Prompt, subagents: SubagentActivity[]): boolean {
  const asker = prompt.askedBy
  return !!asker && subagents.some((item) => item.subagentId === asker.subagentId && !isEnded(item.status))
}

export function asker(
  subagentId: string | undefined,
  agent: string | undefined,
  subagents: SubagentActivity[],
): Asker | undefined {
  if (!subagentId) return undefined
  const known = subagents.find((s) => s.subagentId === subagentId)
  return { subagentId, agent: agent || known?.targetAgentName || '' }
}

/** How much of a running subagent's text its card keeps - the end, the newest. */
const MAX_CHILD_TEXT = 400

/**
 * One live event of a background subagent, applied to what its card shows.
 *
 * Returns the same object when the event changes nothing the card shows, so the caller can skip the
 * update.
 */
export function applyChildEvent(
  current: SubagentLive | undefined,
  eventType: string,
  data: {
    toolCallId?: string
    toolName?: string
    argsJson?: string
    text?: string
    turnNumber?: number
    turnUsage?: { inputTokens?: number; outputTokens?: number }
    messages?: { id?: string; text?: string }[]
    totalCost?: number
    currency?: string
  },
): SubagentLive {
  const live: SubagentLive = current ?? emptyLive()
  const setStatus = (status: ToolCallStatus): SubagentLive =>
    data.toolCallId
      ? {
          ...live,
          steps: live.steps.map((step) => (step.toolUseId === data.toolCallId ? { ...step, status } : step)),
        }
      : live
  switch (eventType) {
    case 'turn_started':
      return { ...live, turns: Math.max(live.turns, data.turnNumber ?? live.turns + 1) }
    case 'run_completed':
      // What the run cost, when it was priced; the panel sums it (#783).
      return data.currency ? { ...live, cost: data.totalCost ?? 0, currency: data.currency } : live
    case 'turn_completed':
      return {
        ...live,
        tokens: live.tokens + (data.turnUsage?.inputTokens ?? 0) + (data.turnUsage?.outputTokens ?? 0),
      }
    case 'text_delta': {
      if (!data.text) return live
      const text = live.text + data.text
      return { ...live, text: text.length > MAX_CHILD_TEXT ? text.slice(text.length - MAX_CHILD_TEXT) : text }
    }
    case 'tool_started': {
      if (!data.toolCallId) return live
      const summary = argsSummary(data.argsJson)
      const steps = [
        ...live.steps,
        {
          toolUseId: data.toolCallId,
          name: data.toolName ?? 'tool',
          summary,
          status: 'running' as ToolCallStatus,
        },
      ]
      // A new step starts a new thought: the text the card shows is what the child wrote since.
      return { ...live, text: '', steps: keepLast(steps, MAX_CHILD_STEPS) }
    }
    case 'user_message_read':
      return readNotes(live, data.messages ?? [])
    case 'tool_completed':
      return setStatus('done')
    case 'tool_failed':
    case 'tool_denied':
      return setStatus('error')
    default:
      return live
  }
}

/** The most messages to one subagent a card keeps. */
const MAX_NOTES = 20

/** A message the user wrote to a subagent, added to what its card shows as sent and not yet read. */
export function addNote(current: SubagentLive | undefined, id: string, text: string): SubagentLive {
  const live: SubagentLive = current ?? emptyLive()
  const notes = [...(live.notes ?? []).filter((note) => note.id !== id), { id, text, read: false }]
  return { ...live, notes: keepLast(notes, MAX_NOTES) }
}

/**
 * The subagent has read these messages. One another window of the chat sent is added as read, so
 * every window shows what the user wrote to it.
 */
function readNotes(live: SubagentLive, read: { id?: string; text?: string }[]): SubagentLive {
  const notes = [...(live.notes ?? [])]
  for (const message of read) {
    if (!message.id) continue
    const index = notes.findIndex((note) => note.id === message.id)
    if (index >= 0) notes[index] = { ...notes[index], read: true }
    else notes.push({ id: message.id, text: message.text ?? '', read: true })
  }
  return { ...live, notes: keepLast(notes, MAX_NOTES) }
}

function mergeSubagent(
  current: SubagentActivity[],
  event: SubagentStatusEvent,
  status: SubagentStatus,
): SubagentActivity[] {
  const index = current.findIndex((item) => item.subagentId === event.subagentId)
  const previous = index >= 0 ? current[index] : undefined
  const next: SubagentActivity = {
    subagentId: event.subagentId,
    // `||`, not `??`: the end frames carry an empty name, which must not replace the known one.
    // Empty while unknown - an end frame names no agent - so that what a card knows from the
    // recorded part is not replaced by a placeholder.
    targetAgentName: event.targetAgentName || previous?.targetAgentName || '',
    status,
    detail: event.detail ?? previous?.detail ?? '',
    totalTokens: event.totalTokens ?? previous?.totalTokens ?? 0,
    durationMs: event.durationMs ?? previous?.durationMs ?? 0,
    // A running child's live log answers too, so its transcript opens from the start. A queued one
    // has no run yet, and a cancelled one may never have had one.
    hasTranscript: (status !== 'CANCELLED' && status !== 'QUEUED') || previous?.hasTranscript === true,
    parentToolCallId: event.parentToolCallId || previous?.parentToolCallId,
    // The detail of a start event is the task; later events carry the result there instead.
    task: previous?.task ?? (isEnded(status) ? undefined : event.detail),
    childRunId: event.childRunId || previous?.childRunId,
  }
  if (index < 0) return [...current, next]
  return current.map((item, itemIndex) => (itemIndex === index ? next : item))
}

/**
 * What a control knows about the chat before the browser has asked the server anything.
 *
 * It travels with the control state (every chat control's `putState`).
 */
export interface ChatBootstrap {
  /** False in a window nobody is signed in to; the chat controls refuse every command it sends. */
  authenticated: boolean
  userName: string
  welcomeName: string
  language: Language
  /** The element's configured default; the user's own stored pick wins over it. */
  traceMode: TraceMode
  /** The person's last position of the auto-approve switch; a new chat starts with it. */
  autoApprove: boolean
  /**
   * The agents, models and MCP servers the account may choose from, as the element's control state
   * carries them (read with `readCapabilities`); absent from every element but a conversation.
   */
  capabilities?: unknown
  /** The account's chats, as the element's control state carries them (read with `readSessions`). */
  sessions?: unknown
  /**
   * What a new conversation offers, as a conversation's control state carries it under
   * {@link STATE_SUBJECT_FEATURES} (read with `readFeatures`); absent from every other element.
   */
  subjectFeatures?: unknown
}

/** Reads the bootstrap a chat element pushed into its control state. */
export function readBootstrap(state: Record<string, unknown>): ChatBootstrap {
  return {
    authenticated: state.authenticated !== false,
    userName: (state.userName as string) || 'User',
    welcomeName: (state.welcomeName as string) || '',
    // The chat speaks the language the rest of the application speaks: the user's own locale.
    language: toLanguage(state.language),
    traceMode: parseTraceMode(state.traceMode),
    autoApprove: state.approvalMode === 'AUTO_APPROVE',
    // As the state holds them: the store reads them only when the server sent new ones.
    capabilities: state.capabilities,
    sessions: state.sessions,
    subjectFeatures: state[STATE_SUBJECT_FEATURES],
  }
}

/**
 * The frames that belong to one turn of one conversation.
 *
 * Everything else a control delivers - an approval or a question the *user* has to answer - is
 * addressed to the window rather than to a turn, and is delivered whatever conversation is open.
 */
const RUN_SCOPED_EVENTS = new Set([
  FRAME_MESSAGE_SENT,
  'run_started',
  'run_completed',
  'turn_started',
  'turn_completed',
  'context_composition',
  'text_delta',
  'thinking_delta',
  'tool_started',
  'tool_completed',
  'tool_failed',
  'tool_denied',
  'task_update',
  'compaction_started',
  'message_complete',
  'provider_error',
  'model_switched',
  'retry_scheduled',
  FRAME_RUN_WAITING,
  'tx_rollback',
  'delegation_event',
])

/**
 * Whether a frame belongs to the conversation this store is showing.
 *
 * The frames of a control are those of the conversation it shows. So a frame arriving here is
 * already this conversation's, and what is left for this guard is the frame that names a session
 * other than the one the store has open: one the control delivered before the snapshot of the
 * conversation it switched to reached the store.
 *
 * A frame that names no session at all is delivered: most of them name none, so this is a guard
 * that tightens by itself as the server learns to stamp them.
 */
export function eventBelongsToChat(name: string, raw: unknown, sessionId: string | null): boolean {
  if (!RUN_SCOPED_EVENTS.has(name)) return true
  const named = frameData<{ sessionId?: unknown }>(raw, {}).sessionId
  if (typeof named !== 'string' || !named) return true
  return named === sessionId
}

/** Everything one chat shows, as one immutable snapshot. */
export interface ChatState {
  // Bootstrap.
  authenticated: boolean
  userName: string
  welcomeName: string
  language: Language

  // Capabilities.
  caps: Capabilities
  /**
   * The models the picker may offer, narrowed to the selected agent.
   *
   * The payload lists what any agent this account may run accepts, and offering a model that only
   * another agent accepts is offering a refused turn.
   */
  offeredModels: ModelOption[]
  /** The thinking levels the selected model understands; empty when it understands none. */
  effortLevels: string[]

  // Sessions.
  sessions: SessionSummary[]
  sessionsLoading: boolean
  sessionsError: string
  sessionId: string | null
  sessionTitle: string

  // Turn settings.
  agent: string
  model: string
  mcp: string[]
  mcpDirty: boolean
  /**
   * Whether the agent, the model and the effort are what the chat on screen last ran with, taken over
   * when it was opened and not changed since.
   */
  settingsOfChat: boolean
  effort: string
  autoApprove: boolean
  traceMode: TraceMode

  /**
   * Which functions beyond sending the open conversation supports, as the server stated it with the
   * conversation or the last send; everything for a new chat.
   */
  features: ConversationFeatures

  // Transcript.
  messages: ChatMessage[]
  feedback: MessageFeedback[]
  /** Every source this chat has cited, newest run included. */
  sources: CitedSource[]
  /**
   * What the newest answer cited - the count the Quellen badge reports.
   *
   * A badge over {@link sources} could only grow, so it sat on the icon for the rest of the chat
   * and said nothing about the answer in front of the reader (#495).
   */
  latestSources: CitedSource[]

  // Run.
  busy: boolean
  regenerating: boolean
  subagents: SubagentActivity[]
  /** The budget the subagents spend from, as the last list said; absent while the run has none. */
  subagentBudget?: SubagentBudget
  /** What each running subagent has done so far, by subagent id - what its card shows live. */
  subagentLive: Record<string, SubagentLive>
  /**
   * What each synchronous delegation has done so far, by the lead's `delegate_to_*` call - what its
   * card shows live.
   */
  delegationLive: Record<string, SubagentLive>
  tasks: AgentTask[]
  notice: string
  /** What the provider itself said, kept out of the strip but reachable as its tooltip. */
  noticeDetail: string
  /**
   * Whether the strip reports a failure or merely says what happened.
   *
   * "Der Chat ist beschäftigt" is an outcome of what the user just did; wearing the same warning
   * accent as a provider failure made every line read as something going wrong.
   */
  noticeTone: NoticeTone

  /**
   * The files the account has attached to the message being written in the conversation on screen,
   * as the snapshot and the draft frames of the control state them: the files wait on the server,
   * which the send takes them from.
   */
  draftAttachments: DraftAttachment[]
}

/** The files of a conversation with none attached; one instance, so the state stays the same. */
const NO_ATTACHMENTS: DraftAttachment[] = Object.freeze([]) as unknown as DraftAttachment[]

/**
 * What belongs to one conversation and to no other: its subagents, its tasks, the user's feedback
 * on its answers and the notice strip about it. A switch to another conversation empties it at once.
 */
const EMPTY_CONVERSATION: Pick<
  ChatState,
  | 'subagents'
  | 'subagentBudget'
  | 'subagentLive'
  | 'delegationLive'
  | 'tasks'
  | 'feedback'
  | 'notice'
  | 'noticeDetail'
  | 'noticeTone'
  | 'features'
> = {
  subagents: [],
  subagentBudget: undefined,
  subagentLive: {},
  delegationLive: {},
  tasks: [],
  feedback: [],
  notice: '',
  noticeDetail: '',
  noticeTone: 'warn',
  features: ALL_FEATURES,
}

/** What a send needs from the element that triggered it. */
export interface SendOptions {
  /** Whether the text replaces a message the user changed. */
  edited?: boolean
  /** The identifiers of the files of the changed message that stay; all of them when absent. */
  keepFiles?: string[]
  /** The host's `<context>` prefix; a function of the transcript, so it is evaluated on send. */
  contextTag?: (arg: { messages: ChatMessage[] }) => string | undefined
}

/** What the card of a question asks for, by the type of the pending request; an approval is none. */
const QUESTION_KINDS: Record<string, InteractionKind | undefined> = {
  question: 'text',
  choice: 'choice',
  sign_in: 'sign_in',
  elicitation: 'elicitation',
}

/** What the pickers of the composer show; an empty name for a setting that is not made. */
export type ComposerSettings = {
  agent: string
  model: string
  effort: string
  mcpServers: string[]
}

/** Everything a chat element may do to the chat it joined. */
export interface ChatActions {
  dispatch(action: ChatAction): void
  /**
   * Shows one line above the composer, and what stands behind it.
   *
   * Text and detail are set together so a later notice never inherits the tooltip of an earlier
   * one.
   */
  showNotice(text: string, detail?: string, options?: { tone?: NoticeTone; sticky?: boolean }): void
  /**
   * Deletes a chat of the account. When it is the one on screen, the server shows a new
   * conversation in its place, which reaches the store as a snapshot.
   */
  deleteSession(id: string): Promise<void>
  /** Sends a turn, with the files attached to it ({@link ChatState.draftAttachments}). */
  send(text: string, options?: SendOptions): Promise<boolean>
  editSend(messageId: string, turnIndex: number, text: string, options?: SendOptions): Promise<boolean>
  regenerate(messageId: string, turnIndex: number): Promise<void>
  rate(turnIndex: number, rating: Rating, note?: string): Promise<void>
  stop(): void
  /**
   * Attaches files to the message being written: those the server would refuse are left out, the
   * others are uploaded.
   *
   * @returns why files were not attached, ready to show; empty when all of them were.
   */
  attach(files: File[]): Promise<string>
  /** Takes a file off the message being written. */
  removeAttachment(id: string): void
  selectAgent(name: string): void
  selectModel(id: string): void
  toggleMcp(name: string): void
  /**
   * Attaches exactly these MCP servers, as a whole set rather than one toggle at a time.
   *
   * What a host writes onto the `mcp-servers` channel: it states the attachment, so it counts as an
   * override of the agent's own declaration the same way a toggle does.
   */
  selectMcpServers(names: string[]): void
  selectEffort(level: string): void
  /**
   * Shows exactly these settings of the next turn, whatever the agent brings along: what is in force
   * where the server did not take what the user picked.
   *
   * @returns what the composer shows now; an effort the model does not offer is left out.
   */
  showTurnSettings(settings: ComposerSettings): ComposerSettings
  selectTraceMode(mode: TraceMode): void
  toggleAutoApprove(): Promise<void>
  /**
   * Answers an approval or a question a run of the account waits for.
   *
   * @throws when the answer did not reach the server.
   */
  respond(answer: InteractionAnswer): Promise<void>
  /** See `signIn` in `api.ts`. */
  signIn(requestId: string, token: string): Promise<SignInOutcome>
  /** See `startSignIn` in `api.ts`. The store keeps the address nowhere. */
  startSignIn(requestId: string): Promise<SignInStart>
  /** See `answerElicitation` in `api.ts`. The store keeps the values nowhere. */
  answerElicitation(
    requestId: string,
    response: ElicitationResponse,
    values?: ElicitationValues,
  ): Promise<ElicitationOutcome>
  /**
   * Improves the draft with the conversation's prompt improver: starts the improvement and settles
   * with its result, which the element's control states when the model is done.
   *
   * @throws when the improvement was not started; a `RefusedError` carries the server's sentence.
   */
  improvePrompt(draft: string, requestId: string): Promise<PromptImproved>
  /** Cancels an improvement; its promise settles at once as `cancelled`. */
  cancelPromptImprovement(requestId: string): void
  /** Stops one background subagent; the starting call tells it from a namesake of another window. */
  cancelSubagent(id: string, parentToolCallId?: string): Promise<void>
  /**
   * Writes to one running background subagent from its card; on `sent` the card shows the message
   * as sent until the subagent reads it.
   */
  messageSubagent(id: string, parentToolCallId: string, text: string): Promise<SubagentMessageStatus>
  stopSubagents(): Promise<void>
  /** Reads the subagents of the chat anew - their costs, and the budget they spend from. */
  refreshSubagents(): Promise<void>
  loadSubagentTranscript(id: string, runId?: string): Promise<ChatMessage[]>
  bindComposer(api: ComposerApi | null): void
  /**
   * What the composer reports of its text, told to the server as the account's unsent text in the
   * conversation on screen ({@link CMD_SET_DRAFT}): after a typing pause, or at once when `settled` -
   * on blur, and before and after a send.
   */
  reportDraft(text: string, settled: boolean): void
  insertReference(token: ReferenceToken): void
  /** Replaces the draft of the conversation on screen, focuses the composer and puts the caret at the end. */
  setDraft(text: string): void
}

/** What the pickers show in the given state. */
export function composerSettings(state: Pick<ChatState, 'agent' | 'model' | 'effort' | 'mcp'>): ComposerSettings {
  return { agent: state.agent, model: state.model, effort: state.effort, mcpServers: state.mcp }
}

/**
 * One `useEffect` of the component this store replaces.
 *
 * Keeping them as declared dependency lists rather than as calls scattered through the actions is
 * what makes "the same thing happens, at the same moments" reviewable: each entry below is the
 * effect it was lifted from, deps included.
 */
interface StoreEffect {
  deps(state: ChatState): unknown[]
  run(): (() => void) | void
  last?: unknown[]
  cleanup?: () => void
}

function sameDeps(a: unknown[] | undefined, b: unknown[]): boolean {
  if (!a || a.length !== b.length) return false
  return a.every((value, index) => Object.is(value, b[index]))
}

function sameList<T>(a: readonly T[], b: readonly T[]): boolean {
  return a.length === b.length && a.every((value, index) => Object.is(value, b[index]))
}

/**
 * The chat list with `id` titled as the server just answered for it.
 *
 * Opening a chat reads its transcript, and that answer carries the title as the server has it now.
 * The header reads the title from the list, so a list read before a rename would otherwise go on
 * naming the chat by its old title every time it is opened (#596). The same list comes back when
 * nothing differs, so an unchanged title costs no render.
 */
export function withTitle(sessions: SessionSummary[], id: string, title: string | undefined): SessionSummary[] {
  if (!title) return sessions
  const index = sessions.findIndex((session) => session.id === id)
  if (index < 0 || sessions[index].title === title) return sessions
  const next = sessions.slice()
  next[index] = { ...sessions[index], title }
  return next
}

/** The list without the given chat. */
function withoutSession(sessions: SessionSummary[], id: string): SessionSummary[] {
  return sessions.some((session) => session.id === id) ? sessions.filter((session) => session.id !== id) : sessions
}

/** The list with the given chat first, unless it is in it already. */
function withSession(sessions: SessionSummary[], created: SessionSummary): SessionSummary[] {
  return sessions.some((session) => session.id === created.id) ? sessions : [created, ...sessions]
}

/** Keeps the previous result while the inputs are unchanged, as `useMemo` does. */
function memo<A extends unknown[], T>(compute: (...deps: A) => T): (...deps: A) => T {
  let last: unknown[] | undefined
  let value: T
  return (...deps: A) => {
    if (!sameDeps(last, deps)) {
      last = deps
      value = compute(...deps)
    }
    return value
  }
}

/** How the store reaches the server through one of its elements: the element's control's command and data URL. */
interface ElementLink {
  command: ChatCommand
  dataUrl: string
  upload?: ChatUpload
}

/** The agent a conversation starts with when none is chosen: the entry point, else the first offered; empty for none. */
function defaultAgent(caps: Capabilities): string {
  return (caps.agents.find((item) => item.name === caps.entryPointAgent) ?? caps.agents[0])?.name ?? ''
}

/**
 * The state of the conversation one chat element shows, and the only thing that changes it.
 *
 * One store per element, fed by the element's control: the snapshot of the conversation its full
 * state carries, and the batches of frames the control delivers while it is displayed. A store of
 * its own, outside the component, so that its effects run once per change rather than once per
 * render. Nothing here renders.
 */
export class ChatStore {
  private listeners = new Set<() => void>()

  private refs = 0

  /**
   * How the store reaches the server through its element: the command function, the data URL and
   * the upload of each subscription now, the latest last - React may subscribe the element again
   * before it releases the subscription before.
   */
  private readonly links: ElementLink[] = []

  /** The link of the subscription released last, for what still answers after it. */
  private lastLink: ElementLink | null = null

  /** How many files are on their way to the server now. */
  private attaching = 0

  /** The sizes of the files on their way to the server now, together. */
  private attachingSize = 0

  /** Settles once the files on their way to the server have arrived. */
  private uploads: Promise<void> = Promise.resolve()

  /** The improvements started and not yet answered, by request id: what settles each one's promise. */
  private readonly improvements = new Map<string, (result: PromptImproved) => void>()

  /** Whether the server's capabilities have arrived, which is when the first agent is chosen. */
  private capsTaken = false

  /**
   * What a conversation not yet created offers: what the element states about its subject
   * ({@link STATE_SUBJECT_FEATURES}), everything while no element states it.
   */
  private newFeatures: ConversationFeatures = ALL_FEATURES

  /** Whether any element is watching. The effects run only while one is. */
  private live = false

  private snapshot: ChatState

  private effects: StoreEffect[]

  private flushing = false

  /** The assistant message the current turn streams into, cleared when the run ends. */
  private assistantId: string | null = null

  /**
   * The assistant message this run streamed into, still reachable after the run has ended.
   *
   * The frames arrive as `text_delta …, turn_completed, run_completed, message_complete`, so by the
   * time the authoritative text lands, `assistantId` has already been cleared by the run's end.
   * Applying it needs an id that outlives that.
   */
  private lastAssistantId: string | null = null

  private runId: string | null = null

  /**
   * How far into the running run's text this window's transcript reaches, in the count the
   * server's `text_delta` frames carry as `end`; `null` when this window has seen the run from its
   * start and every delta is new to it.
   *
   * A window that opens a conversation mid-run is shown a snapshot of the turn, and receives the
   * deltas as frames, on another way - the first of them may already be in the snapshot, and some
   * may arrive before it. The position is what tells them apart (#544).
   */
  private streamMark: number | null = null

  /**
   * Whether this window joined the running run mid-way, from a snapshot, rather than starting it
   * or seeing it start. Such a window reads the finished turn back when the run ends: its steps
   * came partly from the snapshot and partly from the frames, and the recorded turn is the one
   * version of them that is whole.
   */
  private watching = false

  /**
   * Whether this window sent a message whose run has not started yet. Such a window shows the
   * message already; a run it did not send for - one another window of the conversation sent, or
   * one the server started - brings its message along in `run_started`.
   */
  private sentAwaitingRun = false

  /**
   * The user's message of the send whose run has not started yet ({@link sentAwaitingRun}), as it
   * stands on screen; `null` for an edit, which replaces a turn rather than adding one.
   *
   * A snapshot that arrives meanwhile replaces the transcript; while the turn of the send is not
   * recorded in it yet, the message stays after it.
   */
  private pendingMessage: ChatMessage | null = null

  /**
   * The first send of a conversation not stored yet, until the store shows the chat it created:
   * the key of the conversation it was sent from, and the id of the chat once the answer named it.
   *
   * The server writes the chat it created onto the element's channel before the run starts, and the
   * snapshot of that chat and the answer to the send arrive in either order. A switch to that chat
   * goes on with what this store shows of the send - its message, the run, the composer's text -
   * rather than starting over.
   */
  private firstSend: { fromKey: string | null; sessionId: string | null } | null = null

  /**
   * The conversation being read again while its transcript is on its way, with the deltas that
   * arrive before it: they cannot be placed until the snapshot says where it ends.
   */
  private opening: { sessionId: string; held: { text: string; end: number }[] } | null = null

  /** Whether the line now on screen must survive the next run start. */
  private noticeSticky = false
  /** Whether the strip says that the run is waiting for a busy model, see `retry_scheduled`. */
  private retryNotice = false

  /** Whether the strip says that the send waits for a free worker, see {@link FRAME_RUN_WAITING}. */
  private waitingNotice = false

  /** Whether the strip says that a send was refused because the chat's run is still working. */
  private busyNotice = false

  /**
   * Counts the switches to another conversation. Reading a conversation again waits for its
   * transcript, which must not land on the conversation switched to meanwhile.
   */
  private choice = 0

  /**
   * The key of the conversation on screen (`ConversationSnapshot#key`); `null` before the first
   * snapshot. A snapshot of another key switches the store to that conversation.
   */
  private key: string | null = null

  /**
   * The person's last position of the auto-approve switch, in whichever chat they set it.
   *
   * A new chat starts with it. A chat that exists shows the mode stored with it instead, so opening
   * one does not change this.
   */
  private approvalChoice: boolean

  /**
   * This chat's run snapshot: what the context ring reads.
   *
   * One per chat rather than the module-level {@link runStore}, which a window holding two
   * conversations would have both of them writing - and the ring beside either composer would then
   * show whichever ran last. The module store is still mirrored for the single-chat host seam.
   */
  readonly runs: RunStore = createRunStore()

  /**
   * Writes this chat's run snapshot, and mirrors it onto the module-level {@link runStore}.
   *
   * The mirror is the host seam (`index.ts` exports `runStore`) and nothing in this bundle renders
   * from it; a window with two chats leaves the last writer standing there, which is what that
   * seam has always meant.
   */
  private setRun = (next: RunSnapshot | ((prev: RunSnapshot) => RunSnapshot)): void => {
    this.runs.set(next)
    runStore.set(this.runs.get())
  }

  /**
   * The agent and the model of the last chat opened before the capabilities arrived, empty where it
   * named none: they are what the capabilities must not replace.
   */
  private restored = { agent: '', model: '' }

  /**
   * Whether the context figures are the ones the opened chat was measured with. They belong to the
   * model of that request, so the catalogue's window of the selected model does not replace them
   * until another model is selected.
   */
  private measuredFigures = false

  private composerApi: ComposerApi | null = null

  /**
   * The text standing unsent in the conversation on screen, as far as this store knows it: what the
   * snapshot and the draft frames said, and what the composer reported since.
   *
   * The server holds the unsent text, one per account and conversation; this is what a composer that
   * mounts again is given.
   */
  private draftText = ''

  /** Tells the server the composer's text, see {@link ChatActions.reportDraft}. */
  private readonly draftReporter: DraftReporter = createDraftReporter((text) => {
    const args: Record<string, unknown> = { [ARG_TEXT]: text }
    if (this.key !== null) args[ARG_KEY] = this.key
    void this.command(CMD_SET_DRAFT, args, BACKGROUND_REPORT)
  })

  /** The composer the draft was last given to; a composer that mounts anew gets it. */
  private draftComposer: ComposerApi | null = null

  /**
   * Whether a composer has been bound to this store yet.
   *
   * A message the page was reloaded over before it went is given back to the first composer of the reloaded
   * page, and to no later one: the element binds its composer on every render, and the page that
   * refused the send renders again before the reload takes it away - it would take the message back
   * out of storage and lose it with itself.
   */
  private composerBound = false

  private readonly offeredModelsOf = memo(
    (models: ModelOption[], agents: AgentOption[], agent: string): ModelOption[] =>
      modelsFor(models, agents.find((item) => item.name === agent)?.model),
  )

  private readonly effortLevelsOf = memo((models: ModelOption[], model: string): string[] =>
    effortLevelsOf(models, model),
  )

  private readonly sourcesOf = memo((messages: ChatMessage[]): CitedSource[] => citedSources(messages))

  private readonly latestSourcesOf = memo((messages: ChatMessage[]): CitedSource[] =>
    latestAnswerSources(messages),
  )

  readonly actions: ChatActions

  /** The control of the element, whose patches bring the frames. */
  private readonly controlId: string

  /** The numbers of the batches of frames this store has seen. */
  private readonly sequence = new FrameSequence()

  /**
   * @param controlId The control of the element.
   * @param boot What the element's control state says before anything is asked.
   * @param conversation The snapshot of the conversation the control state carries.
   */
  constructor(controlId: string, boot: ChatBootstrap, conversation?: unknown) {
    this.controlId = controlId
    if (boot.subjectFeatures != null) this.newFeatures = readFeatures(boot.subjectFeatures)
    this.approvalChoice = boot.autoApprove
    this.snapshot = this.derive({
      authenticated: boot.authenticated,
      userName: boot.userName,
      welcomeName: boot.welcomeName,
      language: boot.language,
      caps: { agents: [], models: [], mcpServers: [] },
      offeredModels: [],
      effortLevels: [],
      sessions: [],
      sessionsLoading: true,
      sessionsError: '',
      sessionId: null,
      sessionTitle: '',
      agent: '',
      model: '',
      mcp: [],
      mcpDirty: false,
      settingsOfChat: false,
      effort: readEffort() ?? '',
      autoApprove: boot.autoApprove,
      // The stored choice wins over the configured default: the element's trace-mode is what a new
      // user starts with, not a setting that overrules what this user picked.
      traceMode: readTraceMode() ?? boot.traceMode,
      messages: [],
      sources: [],
      latestSources: [],
      busy: false,
      regenerating: false,
      ...this.emptyConversation(),
      draftAttachments: NO_ATTACHMENTS,
    })
    this.effects = this.declareEffects()
    this.actions = this.declareActions()
    this.takeLists(boot.capabilities, boot.sessions)
    if (conversation !== undefined) this.takeSnapshot(conversation)
  }

  getState = (): ChatState => this.snapshot

  /**
   * Joins an element: `listener` hears every change, `command`, `dataUrl` and `upload` are how the
   * store may reach the server through that element's control.
   */
  subscribe = (listener: () => void, command?: ChatCommand, dataUrl = '', upload?: ChatUpload): (() => void) => {
    this.listeners.add(listener)
    const link: ElementLink | null = command ? { command, dataUrl, upload } : null
    if (link) this.links.push(link)
    this.refs += 1
    if (this.refs === 1) this.live = true
    let released = false
    return () => {
      if (released) return
      released = true
      this.listeners.delete(listener)
      if (link) {
        const index = this.links.lastIndexOf(link)
        if (index >= 0) this.links.splice(index, 1)
        this.lastLink = link
      }
      this.refs -= 1
      if (this.refs <= 0) this.quiesce()
    }
  }

  /**
   * Sends a command to a chat control of this conversation, through the element that joined last;
   * answered with `undefined` while no element has brought a command function.
   */
  private readonly command: ChatCommand = (name, args, options) => {
    const link = this.link()
    return link ? link.command(name, args, options) : Promise.resolve(undefined)
  }

  /**
   * Uploads to a chat control of this conversation, through the same element {@link command} uses;
   * answered with `undefined` while no element has brought an upload function.
   */
  private readonly upload: ChatUpload = (formData) => {
    const upload = this.link()?.upload
    return upload ? upload(formData) : Promise.resolve(undefined)
  }

  /** The data URL of a chat control of this conversation, of the same element {@link command} uses. */
  private dataUrl(): string {
    return this.link()?.dataUrl ?? ''
  }

  private link(): ElementLink | null {
    return this.links[this.links.length - 1] ?? this.lastLink
  }

  /**
   * Takes the capabilities and the chat list an element's control state carries, when it carries
   * them: the server writes them with every render of a `<chat-conversation>` and the list again
   * whenever the account's chats change.
   *
   * The first capabilities choose the agent: one already chosen wins over the entry point - the
   * `agent` channel may have named one before they arrived, and so may the user. Re-applying it
   * against the catalogue is what gives it its model and its servers, which it could not have had
   * until now. The agent and the model an opened chat brought are kept even when the catalogue does
   * not offer them; a new conversation takes only what it can be sent with ({@link selectOffered}).
   * Later ones - a render in another language - leave the turn settings alone.
   */
  takeLists = (capabilities: unknown, sessions: unknown): void => {
    const caps = readCapabilities(capabilities)
    if (caps && JSON.stringify(caps) !== JSON.stringify(this.state.caps)) {
      this.patch({ caps })
      if (!this.capsTaken) {
        this.capsTaken = true
        const { agent, model } = this.restored
        const chosen = agent || caps.agents.find((a) => a.name === this.state.agent)?.name
        const initial = chosen ?? defaultAgent(caps)
        if (initial) this.applyAgent(initial, caps.agents, model)
        else if (model) this.patch({ model })
        else if (caps.models[0]) this.patch({ model: caps.models[0].id })
        if (this.state.sessionId === null) this.selectOffered()
      }
    }
    const list = readSessions(sessions)
    if (list) this.patch({ sessions: list, sessionsLoading: false })
  }

  /**
   * Takes the snapshot of the conversation the control's full state carries: on mounting, and with
   * every full state the control sends afterwards - a re-render, the full state after a reconnect,
   * and every change of the conversation the control shows.
   *
   * A snapshot of another conversation than the one on screen ({@link ConversationSnapshot.key})
   * switches the store to it, whatever its number: that is how the element follows its channel - a
   * pick in a list, a command writing the channel, the chat a first send created, the new
   * conversation the server shows after the one on screen was deleted. A snapshot of the
   * conversation on screen is shown only when it is news: one taken after batches of frames this
   * store did not get. One taken before the batches the store has applied is what the store shows
   * already.
   */
  takeSnapshot = (raw: unknown): void => {
    const snapshot = readSnapshot(raw)
    if (!snapshot) return
    if (snapshot.key !== this.key) {
      const ahead = this.sequence.restart(snapshot.seq)
      this.switchTo(snapshot)
      if (ahead) void this.resync()
      return
    }
    if (!this.sequence.takeSnapshot(snapshot.seq)) return
    this.showSnapshot(snapshot)
  }

  /**
   * Whether the given snapshot shows the chat the pending first send of this store created
   * ({@link firstSend}).
   */
  private showsFirstSend(snapshot: ConversationSnapshot): boolean {
    const send = this.firstSend
    if (!send || !snapshot.sessionId) return false
    return send.sessionId !== null ? snapshot.sessionId === send.sessionId : this.key === send.fromKey
  }

  /**
   * Shows the conversation of the given snapshot in place of the one on screen: its transcript (none
   * for a conversation not stored yet), its run, the account's unsent text and files.
   *
   * The chat the pending first send of this store created is no new start: the message of the send,
   * the run, the notice of the send and the composer's text stay what this store shows of them, the transcript of the
   * snapshot recognizes the turn by its id.
   */
  private switchTo(snapshot: ConversationSnapshot): void {
    const adopted = this.showsFirstSend(snapshot)
    this.key = snapshot.key
    this.choice += 1
    this.opening = null
    this.assistantId = null
    this.lastAssistantId = null
    this.runId = null
    this.streamMark = null
    this.watching = false
    this.firstSend = null
    if (!adopted) {
      this.noticeSticky = false
      this.sentAwaitingRun = false
      this.pendingMessage = null
    }
    const id = snapshot.sessionId || null
    this.patch({
      sessionId: id,
      ...this.emptyConversation(),
      // What the send said - why a kept chat was not sent into, say - is about the send, not about
      // the conversation the server shows for it.
      ...(adopted ? { notice: this.state.notice, noticeDetail: this.state.noticeDetail, noticeTone: this.state.noticeTone } : {}),
      busy: adopted ? this.state.busy : false,
      regenerating: false,
      settingsOfChat: false,
      draftAttachments: snapshot.draftAttachments,
      // A conversation not stored yet starts with the person's last choice, never with a reset: a
      // person who has switched auto-approve on is not asked again because they started another one.
      ...(id === null ? { autoApprove: this.approvalChoice } : {}),
      messages:
        adopted && !snapshot.transcript ? this.state.messages : chatReducer(this.state.messages, { type: 'RESET' }),
    })
    // The window of the selected model survives; only what the previous conversation measured is
    // dropped. A chat that brings a model of its own brings the window with it.
    this.setRun((s) => ({ ...EMPTY_RUN, busy: adopted && s.busy, model: s.model, contextWindow: s.contextWindow }))
    if (id === null) this.selectOffered()
    if (this.measuredFigures) {
      this.measuredFigures = false
      this.resetWindow()
    }
    if (id !== null && snapshot.transcript) {
      if (!adopted) this.restoreSettings(snapshot.transcript)
      this.showOpened(id, snapshot.transcript, snapshot.runState)
    } else if (snapshot.runState) {
      // An element that shows no transcript - the dock's launcher - only follows the run.
      this.applyRunState(snapshot.runState)
    }
    if (!adopted) this.showDraft(snapshot.draft)
  }

  /**
   * Shows a snapshot of the conversation on screen that is newer than what the store holds: after a
   * reconnect, say. The composer keeps its text, which may be newer than what the server holds.
   */
  private showSnapshot(snapshot: ConversationSnapshot): void {
    this.patch({ draftAttachments: snapshot.draftAttachments })
    const id = snapshot.sessionId || null
    if (id === null || this.opening) return
    if (snapshot.transcript) {
      this.showOpened(id, snapshot.transcript, snapshot.runState)
      return
    }
    if (snapshot.runState) this.applyRunState(snapshot.runState)
  }

  /**
   * Puts the account's unsent text of the conversation on screen into the composer, without taking
   * the focus: a switch the user made in a list or a host made by a command, or a text written in
   * another place, must not pull the caret into the field. The server holds the text already.
   */
  private showDraft(text: string): void {
    this.draftText = text
    this.draftReporter.assume(text)
    this.composerApi?.restoreDraft(text)
  }

  /**
   * Reads the conversation on screen again, after a batch of frames went by that this store did not
   * get: the transcript, and the run's state.
   *
   * Like a switch to it, without a snapshot: frames arriving meanwhile are
   * held, and applied after the transcript from where it ends. Best effort - a failure leaves what
   * is on screen, and the next full state of the control brings the conversation along.
   */
  private async resync(): Promise<void> {
    const id = this.state.sessionId
    if (!id || this.opening) return
    const choice = this.choice
    this.opening = { sessionId: id, held: [] }
    try {
      const [detail, runState] = await Promise.all([
        loadSession(this.dataUrl(), id),
        loadRunState(this.dataUrl(), id).catch(() => undefined),
      ])
      if (choice !== this.choice || this.opening?.sessionId !== id) return
      this.showOpened(id, detail, runState)
    } catch {
      if (this.opening?.sessionId === id) this.joinRun(undefined)
    }
  }

  /**
   * Answers a request of the run. When nothing waits for the answer any more, the card on screen is
   * out of date - it was answered in another place, or its run ended - and so may be everything after
   * it, so the conversation is read again.
   */
  private async answer(answer: InteractionAnswer): Promise<void> {
    if (!(await respond(this.command, answer))) void this.resync()
  }

  /**
   * Takes what a new conversation offers, when an element's control state states it - the
   * `<chat-conversation>`, for the subject now in its channel. A chat that shows no conversation
   * offers it at once; an open one keeps what its own conversation offers.
   */
  takeSubjectFeatures = (raw: unknown): void => {
    if (raw == null) return
    const features = readFeatures(raw)
    if (sameFeatures(features, this.newFeatures)) return
    this.newFeatures = features
    if (this.state.sessionId === null && this.opening === null && !sameFeatures(features, this.state.features)) {
      this.patch({ features })
    }
  }

  /** The state of a conversation with nothing in it yet, offering what a new conversation offers. */
  private emptyConversation(): typeof EMPTY_CONVERSATION {
    return { ...EMPTY_CONVERSATION, features: this.newFeatures }
  }

  /** Takes the given files off the message being written, before the server's frame says so. */
  private dropAttachments(gone: Set<string>): void {
    const left = this.state.draftAttachments.filter((file) => !gone.has(file.id))
    if (left.length !== this.state.draftAttachments.length) {
      this.patch({ draftAttachments: left.length > 0 ? left : NO_ATTACHMENTS })
    }
  }

  /**
   * Takes the bootstrap a mounting element brought, and runs whatever that started.
   *
   * Idempotent: a render that brings the same values changes nothing, and no effect re-runs. Values that really differ - a sign-in, a language switch - are
   * what the effect dependencies below react to, exactly as the component's did.
   */
  attach = (boot: ChatBootstrap): void => {
    this.patch({
      authenticated: boot.authenticated,
      userName: boot.userName,
      welcomeName: boot.welcomeName,
      language: boot.language,
    })
    this.schedule()
  }

  // --- state plumbing ----------------------------------------------------------------------

  private derive(base: ChatState): ChatState {
    const offeredModels = this.offeredModelsOf(base.caps.models, base.caps.agents, base.agent)
    const effortLevels = this.effortLevelsOf(base.caps.models, base.model)
    const sources = this.sourcesOf(base.messages)
    const latestSources = this.latestSourcesOf(base.messages)
    const sessionTitle =
      base.sessions.find((session) => session.id === base.sessionId)?.title ||
      bundle(base.language).newChat
    return { ...base, offeredModels, effortLevels, sources, latestSources, sessionTitle }
  }

  private patch(next: Partial<ChatState>): void {
    const merged = this.derive({ ...this.snapshot, ...next })
    if (Object.keys(merged).every((key) => sameField(merged, this.snapshot, key as keyof ChatState))) {
      return
    }
    this.snapshot = merged
    this.listeners.forEach((listener) => listener())
    this.schedule()
  }

  private get state(): ChatState {
    return this.snapshot
  }

  private get labels() {
    return bundle(this.snapshot.language)
  }

  /**
   * Runs the effects once the synchronous work is over.
   *
   * A microtask rather than a call per setter, because a handler that changes several things must
   * run an effect once, as React's batching did, not once per change.
   */
  private schedule(): void {
    if (this.flushing || !this.live) return
    this.flushing = true
    queueMicrotask(() => {
      this.flushing = false
      if (this.live) this.runEffects()
    })
  }

  private runEffects(): void {
    for (const effect of this.effects) {
      const deps = effect.deps(this.snapshot)
      if (sameDeps(effect.last, deps)) continue
      effect.last = deps
      effect.cleanup?.()
      effect.cleanup = effect.run() ?? undefined
    }
  }

  /**
   * The element has left: the store stops listening to its control.
   *
   * Everything is put back as it was declared rather than marked dead, because the same instance
   * can be handed a new subscriber - React remounts an effect on the same component in development
   * - and a chat that came back mute would be worse than one that listens again.
   */
  private quiesce(): void {
    if (!this.live) return
    this.live = false
    // The composer is left to `bindComposer`: a composer that goes unbinds itself, and an element
    // built in the same commit as the one that left has bound its own before this runs.
    this.draftReporter.cancel()
    for (const effect of this.effects) {
      effect.cleanup?.()
      effect.cleanup = undefined
      effect.last = undefined
    }
    this.listeners.clear()
  }

  // --- effects -----------------------------------------------------------------------------

  private declareEffects(): StoreEffect[] {
    return [
      {
        deps: (s) => [s.authenticated],
        run: () => this.listen(),
      },
      // The ring must be readable before the first run, and must follow a model change at once, so
      // the window comes from the model catalogue until a run reports the one it really used.
      {
        deps: (s) => [s.caps.models, s.model],
        run: () => {
          if (!this.measuredFigures) this.showSelectedWindow()
        },
      },
      // The composer must not show a level the model does not offer, because the turn would run with
      // another one. Switching to such a model drops the choice; switching back leaves the user to
      // pick again. A model the catalogue does not list says nothing about its levels, so the choice
      // stays: the catalogue may not have arrived, or an opened chat selects a model it does not offer.
      {
        deps: (s) => [s.caps.models, s.model, s.effort],
        run: () => {
          const effort = this.offeredEffort(this.state.effort)
          if (effort !== this.state.effort) this.patch({ effort })
        },
      },
      {
        deps: (s) => [s.effort],
        run: () => this.setRun((snapshot) => ({ ...snapshot, effort: this.state.effort })),
      },
    ]
  }

  // --- the frames -------------------------------------------------------------------------

  /**
   * Listens to the patches of the element's control: the batches of frames it delivers while it is
   * displayed, the snapshot of the conversation its full state carries, and the result of a prompt
   * improvement it started.
   *
   * Read from the patches as they arrive, not from the element's state: the bridge merges the
   * patches of one message into the state, which would keep only the last batch of them. A session
   * that is not signed in gets none.
   */
  private listen(): (() => void) | void {
    if (!this.state.authenticated) return
    const handlers = new Map<string, (frame: Frame) => void>()

    const finish = () => {
      this.clearRetryNotice()
      this.clearBusyNotice()
      this.endPromptsOfEndedRun()
      if (this.assistantId) {
        this.dispatch({ type: 'FINALIZE_TEXT', id: this.assistantId })
        this.assistantId = null
      }
      if (this.runId) {
        this.dispatch({ type: 'END_RUN', runId: this.runId })
        this.runId = null
      }
      this.patch({ busy: false })
      this.setRun((s) => ({ ...s, busy: false }))
    }

    {
      const on = (name: string, fn: (e: Frame) => void) =>
        handlers.set(name, (frame: Frame) => {
          // A frame naming a session other than the open one belongs to a conversation this element
          // has since moved away from - see `eventBelongsToChat`. While the first send of a new
          // conversation waits for the chat it created, the frames of that chat are this one's.
          const awaitsChat = this.state.sessionId === null && this.firstSend !== null
          if (!awaitsChat && !eventBelongsToChat(name, frame.data, this.state.sessionId)) return
          fn(frame)
        })

      const setTokens = (windowSize?: number, modelName?: string, usage?: TokenUsage) => {
        this.setRun((s) => ({
          ...s,
          contextWindow: windowSize || s.contextWindow,
          model: modelName || s.model,
          lastUsage: usage ?? s.lastUsage,
          measuredTokens: usage ? promptTokens(usage) || s.measuredTokens : s.measuredTokens,
        }))
      }

      on(FRAME_MESSAGE_SENT, (e) => {
        // The window that sent the message shows it already.
        if (this.sentAwaitingRun) return
        const data = frameData<{
          turnId?: string
          userText?: string
          turnNumber?: number
          edited?: boolean
          files?: unknown
        }>(e.data, {})
        const files = readMessageFiles(data.files)
        const text = data.userText || (files.length === 0 ? this.labels.attachmentOnly : '')
        this.openTurn(data.turnId ?? '', text, files, data.turnNumber ?? 0, data.edited ?? false)
        // Its run can wait for a worker: the chat is at work from here on, not from the run's start.
        this.patch({ busy: true })
        this.setRun((s) => ({ ...s, busy: true }))
      })
      on('run_started', (e) => {
        const data = frameData<{
          runId?: string
          usedTokens?: number
          contextWindow?: number
          model?: string
          userText?: string
          turnNumber?: number
          edited?: boolean
          fromUser?: boolean
          turnId?: string
          files?: unknown
        }>(e.data, {})
        const turnId = data.turnId ?? ''
        // The turn is recorded before its run starts: a window that opened the chat in between has it
        // from the transcript, and has joined the run already.
        const joined = this.watching && this.openingOf(turnId) !== undefined
        const sentHere = this.sentAwaitingRun
        this.sentAwaitingRun = false
        this.pendingMessage = null
        this.patch({ busy: true })
        this.clearWaitingNotice()
        this.clearNoticeOnRunStart()
        if (!joined) {
          // A run this window sees start is one it sees whole.
          this.streamMark = null
          this.watching = false
          this.runId = null
        }
        this.runId ??= data.runId ?? randomId()
        // A joined run goes on in the turn the transcript brought, from where the snapshot ends.
        if (!sentHere && !joined) {
          const files = readMessageFiles(data.files)
          const text = data.userText || (data.fromUser && files.length === 0 ? this.labels.attachmentOnly : '')
          this.openTurn(turnId, text, files, data.turnNumber ?? 0, data.edited ?? false)
        }
        this.dispatch({ type: 'START_RUN', runId: this.runId })
        this.setRun((s) => ({
          ...s,
          busy: true,
          estimatedTokens: data.usedTokens ?? s.estimatedTokens,
          contextWindow: data.contextWindow || s.contextWindow,
          model: data.model || s.model,
        }))
      })
      on('turn_started', (e) => {
        const data = frameData<{ usedTokens?: number; contextWindow?: number }>(e.data, {})
        this.setRun((s) => ({
          ...s,
          estimatedTokens: data.usedTokens ?? s.estimatedTokens,
          contextWindow: data.contextWindow || s.contextWindow,
        }))
        if (this.assistantId) this.dispatch({ type: 'FINALIZE_TEXT', id: this.assistantId })
        this.assistantId = randomId()
        this.lastAssistantId = this.assistantId
        this.dispatch({ type: 'ADD_ASSISTANT', id: this.assistantId, text: '', isStreaming: true })
      })
      on('context_composition', (e) => {
        const data = frameData<Partial<ContextComposition>>(e.data, {})
        this.setRun((s) => ({
          ...s,
          composition: {
            systemPromptTokens: data.systemPromptTokens ?? 0,
            toolDefinitionTokens: data.toolDefinitionTokens ?? 0,
            messageTokens: data.messageTokens ?? 0,
            toolResultTokens: data.toolResultTokens ?? 0,
            toolCount: data.toolCount ?? 0,
          },
        }))
      })
      on(FRAME_RUN_WAITING, (e) => this.applyRunWaiting(readRunWaiting(e.data)))
      on('retry_scheduled', (e) => {
        // The model refused the call and the run waits before it asks again - for a busy key that
        // can be minutes (#678). Said in the strip, not in the transcript: it is a state of the
        // moment, gone as soon as the model answers, and a line per attempt would bury the turn.
        const data = frameData<{ kind?: string; waitMs?: number }>(e.data, {})
        const seconds = Math.max(1, Math.round((data.waitMs ?? 0) / 1000))
        const labels = this.labels
        this.showNotice(
          data.kind === 'OVERLOADED' ? labels.retryOverloaded(seconds) : labels.retryRateLimited(seconds),
          '',
          { tone: 'info' },
        )
        this.retryNotice = true
      })
      on('text_delta', (e) => {
        this.clearRetryNotice()
        const data = frameData<{ text?: string; end?: number }>(e.data, {})
        if (data.text) this.appendDelta(data.text, data.end ?? 0)
      })
      on('thinking_delta', (e) => {
        this.clearRetryNotice()
        const data = frameData<{ text?: string }>(e.data, {})
        if (data.text) this.dispatch({ type: 'APPEND_THINKING', delta: data.text })
      })
      on('tool_started', (e) => {
        this.clearRetryNotice()
        const data = frameData<{ toolCallId?: string; toolName?: string; argsJson?: string }>(e.data, {})
        if (!data.toolCallId) return
        this.dispatch({
          type: 'ADD_TOOL',
          toolUseId: data.toolCallId,
          name: data.toolName ?? 'tool',
          input: parseToolInput(data.argsJson),
        })
      })
      on('tool_completed', (e) => {
        const data = frameData<{ toolCallId?: string; result?: string; durationMs?: number }>(e.data, {})
        if (!data.toolCallId) return
        this.dispatch({ type: 'UPDATE_TOOL', toolUseId: data.toolCallId, status: 'done', durationMs: data.durationMs })
        this.dispatch({ type: 'ADD_TOOL_RESULT', toolUseId: data.toolCallId, output: data.result ?? '' })
      })
      on('tool_failed', (e) => {
        const data = frameData<{ toolCallId?: string; toolName?: string; errorMessage?: string; durationMs?: number }>(e.data, {})
        if (!data.toolCallId) return
        this.dispatch({
          type: 'UPDATE_TOOL',
          toolUseId: data.toolCallId,
          status: 'error',
          durationMs: data.durationMs,
          name: data.toolName,
        })
        this.dispatch({
          type: 'ADD_TOOL_RESULT',
          toolUseId: data.toolCallId,
          output: data.errorMessage ?? 'failed',
          isError: true,
        })
      })
      on('tool_denied', (e) => {
        const data = frameData<{ toolCallId?: string; toolName?: string; reason?: string }>(e.data, {})
        if (!data.toolCallId) return
        this.dispatch({ type: 'UPDATE_TOOL', toolUseId: data.toolCallId, status: 'error', name: data.toolName })
        this.dispatch({
          type: 'ADD_TOOL_RESULT',
          toolUseId: data.toolCallId,
          output: data.reason ?? 'denied',
          isError: true,
        })
      })
      on('task_update', (e) => {
        const data = frameData<{ tasksJson?: string }>(e.data, {})
        this.patch({ tasks: parseTasksJson(data.tasksJson) })
      })
      on(FRAME_DRAFT, (e) => {
        // The account changed its unsent text in another place showing the conversation.
        const draft = readDraftEvent(e.data)
        this.showDraft(draft.text)
        this.patch({ draftAttachments: draft.attachments })
      })
      on(FRAME_DRAFT_FILES, (e) => {
        // The files changed - here or in another place. The text stays: the composer may hold text
        // newer than what the server holds.
        this.patch({ draftAttachments: readDraftEvent(e.data).attachments })
      })
      on('approval_mode', (e) => {
        // The frame names the mode of the chat the server holds open for this window. A new chat
        // that has no chat on the server yet is not that chat: it keeps the person's choice.
        if (!this.state.sessionId) return
        const data = frameData<{ mode?: string }>(e.data, {})
        this.patch({ autoApprove: data.mode === 'AUTO_APPROVE' })
      })
      on('approval_required', (e) => {
        const data = frameData<{
          approvalRequestId?: string
          toolCallId?: string
          toolName?: string
          argsJson?: string
          displayReason?: string
          toolMode?: string
          summary?: string
          remainingMs?: number
          forAnother?: boolean
          confirmEveryCall?: boolean
          preview?: unknown
        }>(e.data, {})
        if (!data.approvalRequestId) return
        if (this.state.autoApprove && !data.forAnother && !data.confirmEveryCall) {
          void respond(this.command, { requestId: data.approvalRequestId, response: 'APPROVED' }).catch(
            () => undefined,
          )
          return
        }
        this.dispatch({
          type: 'ADD_APPROVAL',
          approvalRequestId: data.approvalRequestId,
          toolCallId: data.toolCallId ?? '',
          toolName: data.toolName ?? 'tool',
          argsJson: data.argsJson ?? '',
          displayReason: data.displayReason ?? '',
          toolMode: data.toolMode,
          summary: data.summary || undefined,
          remainingMs: data.remainingMs,
          forAnother: data.forAnother || undefined,
          confirmEveryCall: data.confirmEveryCall || undefined,
          preview: readApprovalPreview(data.preview),
        })
      })
      on('approval_resolved', (e) => {
        const data = frameData<{ approvalRequestId?: string; outcome?: string }>(e.data, {})
        if (!data.approvalRequestId) return
        this.dispatch({
          type: 'RESOLVE_APPROVAL',
          approvalRequestId: data.approvalRequestId,
          outcome: (data.outcome as ApprovalOutcome) ?? 'APPROVED',
        })
      })
      on('interaction_resolved', (e) => {
        // An approval or question of a run of this account ended: answered in any window or on
        // another way, timed out or stopped. Every window of the account hears it, the run's own
        // too, which may also hear `approval_resolved` from the run; the first report closes the
        // card. Both message kinds are addressed by the same id, so one of the two takes effect.
        const data = frameData<{ requestId?: string; outcome?: string }>(e.data, {})
        if (!data.requestId) return
        const outcome = approvalOutcome(data.outcome)
        if (outcome) {
          this.dispatch({ type: 'RESOLVE_APPROVAL', approvalRequestId: data.requestId, outcome })
        }
        this.dispatch({
          type: 'RESOLVE_INTERACTION',
          requestId: data.requestId,
          end: interactionEnd(data.outcome),
        })
      })
      on('user_interaction', (e) => {
        const data = frameData<{
          requestId?: string
          question?: string
          header?: string
          type?: InteractionKind
          signIn?: unknown
          elicitation?: unknown
          options?: { label: string; description?: string }[]
          multiSelect?: boolean
          remainingMs?: number
          askedBySubagentId?: string
          askedByAgent?: string
        }>(e.data, {})
        if (!data.requestId) return
        this.dispatch({
          type: 'ADD_INTERACTION',
          requestId: data.requestId,
          question: data.question ?? '',
          header: data.header,
          interactionType: data.type,
          signIn: readSignIn(data.signIn),
          elicitation: readElicitation(data.elicitation),
          options: data.options,
          multiSelect: data.multiSelect,
          remainingMs: data.remainingMs,
          askedBy: asker(data.askedBySubagentId, data.askedByAgent, this.state.subagents),
        })
      })
      on('delegation_event', (e) => {
        const wrap = frameData<{
          eventType?: string
          eventData?: string
          subagentId?: string
          delegationToolCallId?: string
        }>(e.data, {})
        // A background subagent's own steps go to its card, never into the lead's transcript: mixed
        // into it they were drawn flat, nameless, and among the steps of every other child.
        // Its approvals still reach the prompt stack below, where the user answers them.
        if (wrap.subagentId && wrap.eventType !== 'approval_required' && wrap.eventType !== 'approval_resolved') {
          const id = wrap.subagentId
          const live = applyChildEvent(this.state.subagentLive[id], wrap.eventType ?? '', parseJson(wrap.eventData ?? '', {}))
          if (live !== this.state.subagentLive[id]) {
            this.patch({ subagentLive: { ...this.state.subagentLive, [id]: live } })
          }
          return
        }
        // A synchronous delegation's steps go to its card at the lead's delegate_to_* call, never into
        // the lead's transcript: drawn there they were counted as the lead's own steps (#703).
        const prompt = wrap.eventType === 'approval_required' || wrap.eventType === 'approval_resolved'
        if (!wrap.subagentId && wrap.delegationToolCallId && !prompt) {
          const call = wrap.delegationToolCallId
          const eventData = parseJson<Parameters<typeof applyChildEvent>[2] & { reason?: string }>(
            wrap.eventData ?? '',
            {},
          )
          let live = applyChildEvent(this.state.delegationLive[call], wrap.eventType ?? '', eventData)
          if (wrap.eventType === 'run_completed') live = { ...live, ended: delegationEnd(eventData.reason) }
          if (live !== this.state.delegationLive[call]) {
            this.patch({ delegationLive: { ...this.state.delegationLive, [call]: live } })
          }
          return
        }
        const data = parseJson<{
          toolCallId?: string
          toolName?: string
          argsJson?: string
          approvalRequestId?: string
          displayReason?: string
          toolMode?: string
          summary?: string
          remainingMs?: number
          forAnother?: boolean
          confirmEveryCall?: boolean
          preview?: unknown
        }>(wrap.eventData ?? '', {})
        switch (wrap.eventType) {
          case 'approval_required':
            if (!data.approvalRequestId) break
            if (this.state.autoApprove && !data.forAnother && !data.confirmEveryCall) {
              void respond(this.command, { requestId: data.approvalRequestId, response: 'APPROVED' }).catch(
                () => undefined,
              )
              break
            }
            this.dispatch({
              type: 'ADD_APPROVAL',
              approvalRequestId: data.approvalRequestId,
              toolCallId: data.toolCallId ?? '',
              toolName: data.toolName ?? 'tool',
              argsJson: data.argsJson ?? '',
              displayReason: data.displayReason ?? '',
              toolMode: data.toolMode,
              summary: data.summary || undefined,
              remainingMs: data.remainingMs,
              forAnother: data.forAnother || undefined,
              confirmEveryCall: data.confirmEveryCall || undefined,
              preview: readApprovalPreview(data.preview),
              // A background subagent asks for this approval, not the agent the user talks to.
              askedBy: asker(wrap.subagentId, undefined, this.state.subagents),
            })
            break
          default:
            break
        }
      })
      on('subagent_started', (e) => {
        const data = frameData<SubagentStatusEvent>(e.data, { subagentId: '' })
        if (data.subagentId) {
          this.patch({ subagents: mergeSubagent(this.state.subagents, data, data.queued ? 'QUEUED' : 'RUNNING') })
        }
      })
      on('subagent_running', (e) => {
        // A queued subagent got its slot. Told by the server, not read off its first step: that may be
        // an approval prompt, which never reaches the card, and a window may receive no step at all.
        const data = frameData<SubagentStatusEvent>(e.data, { subagentId: '' })
        const known = this.state.subagents.find((item) => item.subagentId === data.subagentId)
        // An end that arrived first stays: the frames of one flush are not ordered across subagents.
        if (data.subagentId && !(known && isEnded(known.status))) {
          this.patch({ subagents: mergeSubagent(this.state.subagents, data, 'RUNNING') })
        }
      })
      on('lead_woken', (e) => {
        // Ahead of the turn's run_started: the line opens the turn in place of the user's bubble.
        const data = frameData<{ subagents?: WokenSubagent[]; turnId?: string }>(e.data, {})
        // A window that opened the chat after the turn was recorded has the line from the transcript.
        const turnId = data.turnId ?? ''
        if (this.openingOf(turnId)) return
        this.dispatch({
          type: 'ADD_NOTICE',
          ...(turnId ? { id: wokenNoticeId(turnId) } : {}),
          kind: 'lead_woken',
          detail: '',
          woken: wokenList(data.subagents),
        })
      })
      on('lead_wakes_exhausted', () => {
        this.showNotice(this.labels.leadWakesExhausted, '', { tone: 'info' })
      })
      on('subagent_completed', (e) => {
        const data = frameData<SubagentStatusEvent>(e.data, { subagentId: '' })
        if (data.subagentId) {
          this.patch({ subagents: mergeSubagent(this.state.subagents, data, completedStatus(data.stopReason)) })
        }
      })
      on('subagent_failed', (e) => {
        const data = frameData<SubagentStatusEvent>(e.data, { subagentId: '' })
        if (data.subagentId) this.patch({ subagents: mergeSubagent(this.state.subagents, data, 'FAILED') })
      })
      on('subagent_cancelled', (e) => {
        const data = frameData<SubagentStatusEvent>(e.data, { subagentId: '' })
        if (data.subagentId) this.patch({ subagents: mergeSubagent(this.state.subagents, data, 'CANCELLED') })
      })
      on('compaction_started', (e) => {
        const data = frameData<{ contextWindow?: number }>(e.data, {})
        // The measured figure describes a conversation that no longer exists; the next turn
        // reports the compacted one, and until then the ring falls back to the estimate.
        this.setRun((s) => ({ ...s, measuredTokens: 0, contextWindow: data.contextWindow || s.contextWindow }))
      })
      on('turn_completed', (e) => {
        const data = frameData<{ turnUsage?: TokenUsage; contextWindow?: number }>(e.data, {})
        if (data.turnUsage) setTokens(data.contextWindow, undefined, data.turnUsage)
      })
      on('run_completed', (e) => {
        const data = frameData<{ reason?: string; totalUsage?: TokenUsage; totalCost?: number; currency?: string }>(
          e.data,
          {},
        )
        // What the run consumed, and what it cost when it was priced - whoever answered: the
        // framework's agent or a backend.
        const usage = hasTokens(data.totalUsage) ? data.totalUsage : undefined
        const priced = Boolean(data.currency) && data.totalCost !== undefined
        if (this.runId && (usage || priced)) {
          this.dispatch({
            type: 'SET_RUN_TOTALS',
            runId: this.runId,
            usage,
            ...(priced ? { cost: data.totalCost, currency: data.currency } : {}),
          })
        }
        // A run the user stopped is not a failure, and the server does not report it as one
        // (#549). It says so once, in the transcript where the answer stops - the same line the
        // server records for a reload or another window - and not a second time in the strip.
        if (data.reason === 'ABORTED') {
          this.dispatch({ type: 'ADD_NOTICE', kind: 'cancelled', detail: '' })
        }
        finish()
      })
      on('message_complete', (e) => {
        // The authoritative answer. The deltas were a live preview of it; applying it here is what
        // keeps the last fragment from being lost when it arrives after this event.
        const data = frameData<{ contentText?: string; citations?: Citation[]; timestamp?: number }>(e.data, {})
        const target = this.assistantId ?? this.lastAssistantId
        if (target && data.contentText) {
          this.dispatch({
            type: 'SET_TEXT',
            id: target,
            text: data.contentText,
            citations: data.citations,
            timestamp: data.timestamp,
          })
        }
        if (this.watching) {
          // This window joined the run mid-way (#544): the answer is right already, and reading the
          // turn back makes its steps the recorded ones too.
          this.watching = false
          this.streamMark = null
          void this.reloadTranscript()
        } else if (!target || !data.contentText) {
          // No message of ours to write it into: this window did not start the run, it only has the
          // conversation open, and what it is showing is the snapshot it was restored with (#512).
          // The turn is recorded before this frame is sent, so reading the conversation back is what
          // puts the finished turn on screen - answer, steps and the approval under it - rather than
          // leaving a run that has ended still looking like it is working.
          void this.reloadTranscript()
        }
        finish()
      })
      on('provider_error', (e) => {
        const data = frameData<{ errorMessage?: string; kind?: string }>(e.data, {})
        // Into the transcript, where the answer would have been, and nowhere else: the card is part
        // of the turn and stays with it, while the composer's notice strip would only repeat the
        // same sentence until the next send clears it.
        //
        // Recorded exactly as a re-opened session records it - the provider's own words as the
        // message, its kind as the code - so the card reads the same live as after a reload. The
        // sentence the user reads is the renderer's, from the kind.
        this.dispatch({ type: 'ADD_ERROR', message: data.errorMessage ?? '', code: data.kind })
        finish()
      })

      on('tx_rollback', (e) => {
        // The turn wrote something and none of it was kept. Nobody else says so: the model is told
        // in a tool result and may still answer "done", and the answer is all the user sees. So a
        // notice in this turn, under its steps - not an error card, because the run itself went on,
        // and not the composer's strip, because the next send wipes that and this is part of what
        // happened here (#429).
        //
        // The reason is the server's own line, verbatim, which is what the recorded transaction
        // part carries too - so the notice reads the same live as after a reload.
        const data = frameData<{ reason?: string }>(e.data, {})
        this.dispatch({
          type: 'ADD_NOTICE',
          kind: 'transaction_rolled_back',
          detail: data.reason ?? '',
        })
      })

      on('model_switched', (e) => {
        // A notice, not an error: the run did not fail, it continued on another model, and the
        // answer under this line comes from that one. Written into the transcript for the same
        // reason the provider error is (#429) - it is part of what happened in this turn, and the
        // composer's strip is wiped by the next send. Composed in exactly the wording the server
        // persists, so the line reads the same live as after a reload.
        const data = frameData<{ fromModel?: string; toModel?: string; reason?: string }>(e.data, {})
        this.dispatch({
          type: 'ADD_NOTICE',
          kind: 'model_switched',
          detail: `${data.fromModel ?? ''} -> ${data.toModel ?? ''}: ${data.reason ?? ''}`,
        })
      })

    }

    const receive = (patch: Record<string, unknown>) => {
      if (STATE_CONVERSATION in patch) this.takeSnapshot(patch[STATE_CONVERSATION])
      const improved = readPromptImproved(patch[STATE_PROMPT_IMPROVED])
      if (improved) {
        const done = this.improvements.get(improved.requestId)
        if (done) {
          this.improvements.delete(improved.requestId)
          done(improved)
        }
      }
      const batch = readBatch(patch[STATE_FRAMES])
      if (!batch) return
      const verdict = this.sequence.accept(batch.seq)
      if (verdict === 'held') return
      if (verdict === 'gap') {
        // A batch went by while this element could not hear it - it was mounting, say. What it
        // told is in the conversation as the server holds it now.
        void this.resync()
        return
      }
      for (const frame of batch.frames) handlers.get(frame.event)?.(frame)
    }

    subscribePatches(this.controlId, receive)
    return () => unsubscribePatches(this.controlId, receive)
  }

  // --- actions -----------------------------------------------------------------------------

  private dispatch = (action: ChatAction): void => {
    this.patch({ messages: chatReducer(this.snapshot.messages, action) })
  }

  private showNotice = (
    text: string,
    detail = '',
    options: { tone?: NoticeTone; sticky?: boolean } = {},
  ): void => {
    this.patch({ notice: text, noticeDetail: detail, noticeTone: options.tone ?? 'warn' })
    this.noticeSticky = text !== '' && options.sticky === true
    // Whatever the strip says now, it is no longer the waiting line; applyRunWaiting marks it again.
    this.waitingNotice = false
    this.busyNotice = false
  }

  /** Says that the chat's run still works, until that run ends. */
  private showBusyNotice(): void {
    this.showNotice(this.labels.busyHint, '', { tone: 'info' })
    this.busyNotice = true
  }

  /** Takes the hint to wait for the end of the run down: the run has ended. */
  private clearBusyNotice(): void {
    if (this.busyNotice) this.showNotice('')
  }

  /** Takes the waiting line down: the model answered, or the run is over. */
  private clearRetryNotice(): void {
    if (!this.retryNotice) return
    this.retryNotice = false
    this.showNotice('')
  }

  /**
   * Says in the strip that the send waits for a free worker, at which place, or takes that line down
   * once it no longer waits.
   *
   * A line of the strip, not of the transcript: it is a state of the moment, and the run that ends
   * the wait starts its turn right after.
   */
  private applyRunWaiting(waiting: RunWaiting): void {
    if (waiting.position > 0 && waiting.text) {
      this.showNotice(waiting.text, '', { tone: 'info' })
      this.waitingNotice = true
    } else {
      this.clearWaitingNotice()
    }
  }

  /** Takes the waiting line down: the run started, or it was stopped while it waited. */
  private clearWaitingNotice(): void {
    if (!this.waitingNotice) return
    this.waitingNotice = false
    this.showNotice('')
  }

  /**
   * Takes the strip down as a run begins, unless what it says has not been readable yet.
   *
   * A run start used to clear it unconditionally, which is how "3 spätere Antworten entfernt" was
   * wiped in the same instant it was written: the send that follows an edit is what starts the run
   * the line was meant to survive. It survives exactly that one start, and then stays until the
   * user dismisses it, sends again, or a further run begins.
   */
  private clearNoticeOnRunStart(): void {
    if (this.noticeSticky) {
      this.noticeSticky = false
      return
    }
    this.showNotice('')
  }

  /**
   * Selects an agent with its own MCP servers and its own model.
   *
   * @param chosenModel The model to select instead of the agent's own; empty for none.
   */
  private applyAgent(name: string, agents: AgentOption[], chosenModel = ''): void {
    const found = agents.find((a) => a.name === name)
    const model = chosenModel || found?.model
    this.patch({
      agent: name,
      mcp: found?.mcpServers ?? [],
      mcpDirty: false,
      ...(model ? { model } : {}),
    })
  }

  /**
   * Selects the agent, the model and the effort an opened chat last ran with, as the server names
   * them: also an agent or a model the catalogue does not offer, which the next send is refused for
   * until the user picks another. The agent brings its own MCP servers.
   *
   * A chat that names none of the three - it never ran, or a backend answers it - leaves the
   * selection alone.
   *
   * Called for the opening of a chat only: a chat that is read again must not overwrite what the user
   * picked in the meantime.
   */
  private restoreSettings(detail: SessionDetail): void {
    const { lastAgent = '', lastModel = '', lastEffort = '' } = detail
    if (!lastAgent && !lastModel && !lastEffort) return
    if (lastAgent) this.applyAgent(lastAgent, this.state.caps.agents, lastModel)
    else if (lastModel) this.patch({ model: lastModel })
    this.patch({ effort: lastEffort, settingsOfChat: true })
    if (!this.capsTaken) {
      if (lastAgent) this.restored = { agent: lastAgent, model: lastModel }
      else if (lastModel) this.restored = { ...this.restored, model: lastModel }
    }
    this.resetWindow()
  }

  /**
   * Replaces a selection a new conversation could not be sent with: the default agent takes the place
   * of an agent that is not offered, the agent's own model that of a model that is not offered.
   *
   * An opened chat may have selected such an agent or model ({@link restoreSettings}). There it says
   * what the chat ran with; a new conversation has run with nothing, and where the page hides the
   * pickers the user could not get rid of it. Without a catalogue nothing can be said yet:
   * {@link takeLists} asks again.
   */
  private selectOffered(): void {
    if (!this.capsTaken) return
    const { caps, agent, model, offeredModels } = this.state
    const selected = caps.agents.find((item) => item.name === agent)
    if (!selected) {
      const initial = defaultAgent(caps)
      if (initial) this.applyAgent(initial, caps.agents)
    } else if (selected.model && !offeredModels.some((item) => item.id === model)) {
      this.patch({ model: selected.model })
    }
  }

  /** The given effort level, none when the selected model is known not to offer it. */
  private offeredEffort(effort: string): string {
    const { caps, model, effortLevels } = this.state
    return caps.models.some((item) => item.id === model) && !effortLevels.includes(effort) ? '' : effort
  }

  /** Shows the window of the selected model in the context ring, none when the catalogue does not know it. */
  private resetWindow(): void {
    this.setRun((snapshot) => ({ ...snapshot, model: this.state.model, contextWindow: 0 }))
    this.showSelectedWindow()
  }

  /** Shows the window of the selected model in the context ring, when the catalogue knows it. */
  private showSelectedWindow(): void {
    const { caps, model } = this.state
    const contextWindow = caps.models.find((item) => item.id === model)?.contextWindow
    if (!contextWindow) return
    this.setRun((snapshot) => ({ ...snapshot, model, contextWindow }))
  }

  /**
   * Adds a piece of the answer to the message being written.
   *
   * `end` is where the piece ends in the run's text; zero when the server does not say. A piece
   * that ends inside what this window already shows is cut to what is new, and dropped when nothing
   * is (#544).
   */
  private appendDelta(text: string, end: number): void {
    if (this.opening) {
      this.opening.held.push({ text, end })
      return
    }
    let piece = text
    if (this.streamMark !== null && end > 0) {
      if (end <= this.streamMark) return
      const start = end - text.length
      if (start < this.streamMark) piece = text.slice(this.streamMark - start)
      this.streamMark = end
    }
    if (!this.assistantId) {
      // A window that saw the run start has a message from `turn_started`. One that joined it from
      // a snapshot taken between a step and the next piece of text has none to write into yet.
      if (!this.watching) return
      this.assistantId = randomId()
      this.lastAssistantId = this.assistantId
      this.dispatch({ type: 'ADD_ASSISTANT', id: this.assistantId, text: '', isStreaming: true })
    }
    this.dispatch({ type: 'APPEND_TEXT', id: this.assistantId, delta: piece })
  }

  /** The message on screen that opens the turn of the given id - the user's bubble or the line of a woken lead. */
  private openingOf(turnId: string): ChatMessage | undefined {
    if (!turnId) return undefined
    const opens = [userMessageId(turnId), wokenNoticeId(turnId)]
    return this.state.messages.find((m) => opens.includes(m.id))
  }

  /**
   * Opens the turn of a message another window sent, when it is sent or when its run starts: without
   * its message, the answer would read as more of the turn before.
   *
   * A turn of that number this window shows already, and every turn after it, is gone: its message
   * was sent in another wording or is answered again - or it is the turn of this very run, read with
   * the transcript, whose frames all follow. The message that opens the turn of this run stays if it
   * is on screen: from the transcript, or as the line of a woken lead, which arrives ahead of the run.
   *
   * @param turnId The id of the turn, which the message opening it is named by; empty where the server
   *   does not know the turn.
   * @param userText What the bubble of the message says; empty for a message with files only and for a
   *   turn no message opens.
   * @param files The files of the message.
   * @param turnNumber The number of the turn, from one; zero where the server does not know it, and
   *   then nothing is removed.
   */
  private openTurn(turnId: string, userText: string, files: MessageFile[], turnNumber: number, edited: boolean): void {
    const messages = this.state.messages
    const opening = this.openingOf(turnId)
    // While the conversation is read again, the messages are still those of the snapshot before.
    const replaced =
      turnNumber > 0 && !this.opening ? groupTurns(messages).find((turn) => turn.index === turnNumber - 1) : undefined
    if (replaced) {
      const kept = messages.slice(0, messages.indexOf(replaced.user ?? replaced.events[0]))
      this.dispatch({ type: 'REPLACE', messages: opening ? [...kept, opening] : kept })
      this.patch({ feedback: this.state.feedback.filter((entry) => entry.turnIndex < replaced.index) })
      this.setRun((snapshot) => ({ ...snapshot, measuredTokens: 0 }))
    }
    if (opening) return
    if (userText || files.length > 0) {
      const id = turnId ? userMessageId(turnId) : randomId()
      this.dispatch({ type: 'ADD_USER', id, text: userText, edited: edited || undefined, files })
    } else if (turnId) {
      this.dispatch({ type: 'ADD_NOTICE', id: wokenNoticeId(turnId), kind: 'lead_woken', detail: '' })
    }
  }

  /**
   * Continues the run a snapshot was taken of, from where the snapshot ends (#544).
   *
   * The snapshot's last paragraph is the one the agent is still writing, so the stream goes on in it
   * - unless the turn's last entry is a step, in which case the next text is a new paragraph. The
   * deltas that arrived while the snapshot was on its way are placed now that its end is known.
   */
  private joinRun(inFlight: SessionDetail['inFlight']): void {
    const held = this.opening?.held ?? []
    this.opening = null
    // A step that started while the snapshot was on its way opened its message in the transcript the
    // snapshot has replaced.
    this.assistantId = null
    this.lastAssistantId = null
    if (!inFlight) return
    this.watching = true
    this.streamMark = inFlight.streamedChars ?? 0
    // The running turn is everything after the last user message. Its "worked for" is not known
    // yet, so it says it is working, as it does in the window that started it.
    const messages = this.state.messages
    const question = messages.map((m) => m.type).lastIndexOf('user')
    const meta = messages.slice(question + 1).find((m) => m.type === 'run_meta')
    if (meta?.type === 'run_meta') {
      this.runId = meta.runId
      this.dispatch({ type: 'RESUME_RUN', runId: meta.runId })
    }
    const last = messages[messages.length - 1]
    if (last?.type === 'assistant_text') {
      this.assistantId = last.id
      this.lastAssistantId = last.id
      this.dispatch({ type: 'RESUME_TEXT', id: last.id })
    }
    for (const delta of held) this.appendDelta(delta.text, delta.end)
  }

  /**
   * Puts the run this chat may still be in back on screen.
   *
   * The transcript travels with the session, but the frames replay nothing: after a reload the
   * progress list is empty, the composer is idle and the open card - an approval, or a question the
   * agent asked - is gone, while the agent is still parked on it. The run state says whether the run
   * is working, what it has got through, what is waiting for this user and which subagents the run
   * has; the snapshot in the control's full state carries it, and the control's data route answers
   * it again ({@link refreshSubagents}). A state of another chat than the one on screen - the element
   * has moved on, or is reading it again - is not this chat's.
   *
   * A state read on its own is newer than every card on screen: a card it lists as waiting is open
   * again, also one the window had closed. The state that comes with a transcript is read before the
   * transcript, and is older than the cards that transcript shows.
   *
   * @param opened Given for the state that comes with a transcript: whether the transcript on
   *   screen was read while a run was in flight, so that the state does not list what the run asked
   *   in between; and whether both were read before the message this window has just sent was
   *   recorded, so that the state does not know its run.
   */
  private applyRunState(run: RunState, opened?: { inFlight: boolean; beforeSend: boolean }): void {
    const sessionId = this.state.sessionId
    if (!run.sessionId || run.sessionId !== sessionId || this.opening) return
    // First, so that a request a subagent asks names the subagent the list knows.
    this.patch({ subagents: run.subagents, subagentBudget: run.budget })
    // The chat a first send creates is shown before the run of the message is known to the server. A
    // run that waits for a worker sends no start that would make up for it.
    this.patch({ busy: run.processing || Boolean(opened?.beforeSend), tasks: parseTasksJson(run.tasksJson) })
    if (!this.state.busy) this.clearBusyNotice()
    if (run.waiting) this.applyRunWaiting(run.waiting)
    if (run.processing) {
      // The last answer of a restored transcript is the paragraph the agent is still writing, not
      // a finished one, so it is shown as streaming and carries no answer actions (#512).
      const open = [...this.state.messages].reverse().find((m) => m.type === 'assistant_text')
      if (open) this.dispatch({ type: 'RESUME_TEXT', id: open.id })
    }
    for (const item of run.interactions) {
      // A request past its deadline can no longer be answered: the agent has stopped waiting for
      // it, and a card nobody is listening to would lock the composer behind a decision that leads
      // nowhere.
      if (item.remainingMs <= 0) continue
      if (item.type === 'approval') {
        // Dispatched even when the restored transcript already carries the card: the reducer
        // completes that one in its place under the turn that asked for it, rather than appending
        // a second (#512). What it adds is what only the waiting run knows - the tool's mode, and
        // how long is left to answer.
        this.dispatch({
          type: 'ADD_APPROVAL',
          approvalRequestId: item.requestId,
          toolCallId: '',
          toolName: item.header,
          argsJson: item.payload,
          displayReason: item.prompt,
          toolMode: item.toolMode,
          summary: item.summary || undefined,
          confirmEveryCall: item.confirmEveryCall || undefined,
          preview: item.preview,
          remainingMs: item.remainingMs,
          askedBy: asker(item.askedBySubagentId, item.askedByAgent, this.state.subagents),
          keepEnded: Boolean(opened),
        })
        continue
      }
      const kind = QUESTION_KINDS[item.type]
      if (!kind) continue
      // The card is rebuilt with the shape the agent asked in, not with a default: a multi-select
      // question drawn as a radio group would take a different answer from the one it asked for
      // (#466). The shape comes off the waiting run, so an item that reaches here has one.
      this.dispatch({
        type: 'ADD_INTERACTION',
        requestId: item.requestId,
        question: item.prompt,
        header: item.header,
        interactionType: kind,
        signIn: item.signIn,
        elicitation: item.elicitation,
        options: item.options.length > 0 ? item.options : undefined,
        multiSelect: item.multiSelect,
        remainingMs: item.remainingMs,
        askedBy: asker(item.askedBySubagentId, item.askedByAgent, this.state.subagents),
        keepEnded: Boolean(opened),
      })
    }
    this.endUnlistedPrompts(run, run.processing || Boolean(opened?.inFlight))
  }

  /**
   * Closes the cards the run state does not list as waiting: nobody waits for their answers.
   *
   * A run that works may have asked a moment ago: its card can be on screen before its request is
   * recorded, and so listed. While it works - or the subagent that raised the card works - a card it
   * does not list is therefore closed only once its deadline has passed.
   */
  private endUnlistedPrompts(run: RunState, working: boolean): void {
    const now = Date.now()
    const listed = new Map(run.interactions.map((item) => [item.requestId, item.remainingMs]))
    const ended: Record<string, 'TIMED_OUT' | 'INTERRUPTED'> = {}
    for (const prompt of this.state.messages.filter(isOpenPrompt)) {
      const id = promptId(prompt)
      const left = listed.get(id)
      if (left !== undefined && left > 0) continue
      if (left !== undefined || isPastDeadline(prompt, now)) {
        ended[id] = 'TIMED_OUT'
      } else if (!working && !subagentWorks(prompt, run.subagents)) {
        ended[id] = 'INTERRUPTED'
      }
    }
    if (Object.keys(ended).length > 0) this.dispatch({ type: 'END_PROMPTS', ended })
  }

  /**
   * Closes the cards of the run that has just ended: nobody waits for their answers any more. A card
   * a background subagent raised stays, because the subagent may still be at work.
   */
  private endPromptsOfEndedRun(): void {
    const now = Date.now()
    const ended: Record<string, 'TIMED_OUT' | 'INTERRUPTED'> = {}
    for (const prompt of this.state.messages.filter(isOpenPrompt)) {
      if (prompt.askedBy) continue
      ended[promptId(prompt)] = isPastDeadline(prompt, now) ? 'TIMED_OUT' : 'INTERRUPTED'
    }
    if (Object.keys(ended).length > 0) this.dispatch({ type: 'END_PROMPTS', ended })
  }

  /**
   * Reads the open conversation back from the server, keeping everything else as it is.
   *
   * A window that joined a run mid-way built its turn partly from a snapshot and partly from the
   * frames that followed it. When such a run ends, the recorded turn is
   * the whole of what this window knows, so it is fetched once rather than left as the snapshot the
   * window was restored with. Best effort - a failure leaves the transcript standing, which is what
   * a window that never asked would have shown.
   */
  private async reloadTranscript(): Promise<void> {
    const sessionId = this.state.sessionId
    if (!sessionId) return
    try {
      const detail = await loadSession(this.dataUrl(), sessionId)
      // The user may have moved to another chat while this was in flight.
      if (this.state.sessionId !== sessionId) return
      this.dispatch({ type: 'REPLACE', messages: this.transcriptOf(detail) })
    } catch {
      // Best effort: what is on screen is a turn of this conversation either way.
    }
  }

  /**
   * Reads the run state of the chat on screen again, which brings the subagents with their costs
   * and budget: the live `subagent_*` frames keep their status current, but not what they cost.
   */
  async refreshSubagents(): Promise<void> {
    const id = this.state.sessionId
    if (!id) return
    try {
      const run = await loadRunState(this.dataUrl(), id)
      this.applyRunState(run)
    } catch {
      // Best effort: the panel keeps what it shows.
    }
  }

  /** The settings of a turn, as the composer shows them now. */
  private get turnSettings(): TurnSettings {
    return {
      agent: this.state.agent,
      model: this.state.model,
      mcpOverride: this.state.mcpDirty,
      mcpServers: this.state.mcp,
      effort: this.state.effort || undefined,
    }
  }

  /**
   * Sends a turn: a new message, or with `edit` the edited message in place of the turn the user
   * changed.
   *
   * A send in a conversation that has no chat yet is what brings the chat into being; the
   * server creates it with the send, answers with its id and its title, and takes it back
   * again when the message could not be sent. A new message carries the files attached to it,
   * once those on their way have arrived; an edited one keeps those of the message it replaces that
   * `options.keepFiles` names.
   *
   * @returns whether the text left the composer.
   */
  private async startTurn(
    text: string,
    options: SendOptions,
    edit: { messageId: string; turnIndex: number } | null,
  ): Promise<boolean> {
    const labels = this.labels
    const active = this.state.sessionId
    if (edit && !active) return false
    if (!edit) await this.uploads
    this.showNotice('')
    // Composed before the dispatch below, because the host's prefix describes the conversation
    // this message is being added to, not the one it is already in. This store's dispatch updates
    // its state at once, so reading it afterwards would hand the host the outgoing message - and a
    // host that counts turns would put the wrong number into every prompt.
    const outbound = composeOutboundText(text, options.contextTag?.({ messages: this.state.messages }))
    const sent = edit ? [] : this.state.draftAttachments
    const original = edit ? this.state.messages.find((m) => m.id === edit.messageId) : undefined
    const keepFiles = options.keepFiles
    const files: MessageFile[] = edit
      ? ((original?.type === 'user' && original.files) || []).filter(
          (file) => !keepFiles || (file.fileId !== undefined && keepFiles.includes(file.fileId)),
        )
      : sent.map((file) => ({ name: file.fileName, mediaType: file.mimeType, size: file.size }))
    // What an edit takes away, to put back when the server refuses it; and whether a run was
    // already going, which a refused send must not end in the composer.
    const before = this.state.messages
    const wasBusy = this.state.busy
    const feedback = this.state.feedback
    if (edit) {
      this.dispatch({ type: 'REMOVE_FROM_USER', id: edit.messageId })
      this.patch({ feedback: feedback.filter((entry) => entry.turnIndex < edit.turnIndex) })
      this.setRun((snapshot) => ({ ...snapshot, measuredTokens: 0 }))
    }
    // Appended before the request, not after it: the server starts streaming the answer the
    // moment it accepts the message, and an await here would let the first assistant event
    // reach the reducer first - on a new chat the answer then appeared above the question.
    // A refused send takes the message back out again.
    const messageId = randomId()
    this.dispatch({
      type: 'ADD_USER',
      id: messageId,
      text: text || (files.length ? '' : labels.attachmentOnly),
      edited: options.edited,
      files,
    })
    this.patch({ busy: true })
    this.setRun((s) => ({ ...s, busy: true }))
    const request: SendRequest = {
      text: outbound,
      sessionId: active ?? '',
      // The turn runs with what the switch shows now, not with what reached the server; a chat the
      // send creates stores it.
      approvalMode: this.state.autoApprove ? 'AUTO_APPROVE' : 'MANUAL',
      ...this.turnSettings,
    }
    // Kept for the reloaded page, should the page be reloaded under the user's hands because the
    // server no longer knows it: the command then never answers here.
    const unsentKey = this.key ?? ''
    keepUnsent(unsentKey, text)
    this.sentAwaitingRun = true
    this.pendingMessage = edit ? null : this.state.messages.find((m) => m.id === messageId) ?? null
    if (!edit && !active) this.firstSend = { fromKey: this.key, sessionId: null }
    let answer: TurnAnswer
    try {
      answer = edit
        ? await editSendTurn(this.command, edit.turnIndex, request, keepFiles)
        : await sendMessage(this.command, request)
    } catch (err) {
      this.sentAwaitingRun = false
      this.pendingMessage = null
      if (!isPageLeaving()) takeUnsent(unsentKey)
      if (edit) {
        this.dispatch({ type: 'REPLACE', messages: before })
        this.patch({ feedback })
      } else {
        this.dispatch({ type: 'REMOVE_MESSAGE', id: messageId })
      }
      this.patch({ busy: wasBusy })
      this.setRun((s) => ({ ...s, busy: wasBusy }))
      // A first message whose send created a chat and failed only afterwards leaves that chat open,
      // with its subject: the server shows it on the element's channel, and the message stays in the
      // composer to be sent again into it.
      const kept = !edit && !active && err instanceof TurnError ? err.sessionId : ''
      if (kept) {
        this.patch({ sessions: withSession(this.state.sessions, { id: kept, title: '' }) })
        if (this.state.sessionId === kept) this.firstSend = null
        else if (this.firstSend) this.firstSend = { ...this.firstSend, sessionId: kept }
      } else {
        this.firstSend = null
      }
      // A refusal is not a failure: the server wrote a sentence for this user saying what they
      // may not use, and it reads as information rather than as something that went wrong.
      // A RefusedError says the same thing about a ceiling that will pass, so it is not sticky -
      // the answer is to send again in a moment, and a strip the user has to dismiss first is in
      // the way of exactly that.
      if (err instanceof ForbiddenError) {
        this.showNotice(err.reason || labels.notAllowed, '', {
          tone: 'info',
          sticky: !(err instanceof RefusedError),
        })
      } else if (err instanceof BusyError) {
        this.showBusyNotice()
      } else if (!(err instanceof AskedError)) {
        this.showNotice(labels.sendFailed, '', { tone: 'warn' })
      }
      return false
    }
    takeUnsent(unsentKey)
    if (answer.files.length > 0) {
      this.dispatch({ type: 'SET_FILES', id: messageId, files: answer.files })
      if (this.pendingMessage?.type === 'user') this.pendingMessage = { ...this.pendingMessage, files: answer.files }
    }
    const sessionId = answer.sessionId || active
    if (!active && sessionId) {
      // The chat this send created: in the list at once, with the title the server gave it; the
      // server's list follows with the command's model events. Shown at once when its snapshot is
      // still on its way; that snapshot then is one of the conversation on screen.
      if (this.firstSend && this.state.sessionId === null && this.key === this.firstSend.fromKey) {
        this.key = sessionId
        this.patch({ sessionId })
      }
      this.firstSend = null
      this.patch({ sessions: withSession(this.state.sessions, { id: sessionId, title: answer.title }) })
    }
    // The send is where a new chat learns who answers it.
    if (answer.features && this.state.sessionId === sessionId) {
      const features = readFeatures(answer.features)
      if (!sameFeatures(features, this.state.features)) this.patch({ features })
    }
    if (sent.length > 0) {
      // The server took them off with the send; until its frame says so, the composer must not
      // show them either.
      this.dropAttachments(new Set(sent.map((file) => file.id)))
    }
    // Dropping the edited turn is what editing always does; saying so only helps when answers
    // the user could still see went with it. Sticky: the run start that follows used to clear the
    // strip in the same instant this line was written into it.
    if (edit && answer.removedTurns > 1) {
      this.showNotice(labels.laterTurnsRemoved(answer.removedTurns - 1), '', { tone: 'info', sticky: true })
    }
    return true
  }

  /**
   * Shows a chat that was opened, or read again: its transcript and the run it may still be in.
   *
   * @param runState The run of the chat, as it stood before the transcript was read.
   */
  private showOpened(id: string, detail: SessionDetail, runState: RunState | undefined): void {
    const recorded = this.transcriptOf(detail)
    const messages = this.withPendingMessage(recorded, Boolean(detail.inFlight))
    this.patch({
      sessionId: id,
      sessions: withTitle(this.state.sessions, id, detail.title),
      messages,
      feedback: detail.feedback ?? [],
      features: readFeatures(detail.features),
      // The switch shows the mode the server now runs this chat with, not the one the
      // previous chat or the page load left behind (#658); a chat that stores none is
      // manual (#808).
      autoApprove: detail.approvalMode === 'AUTO_APPROVE',
    })
    this.joinRun(detail.inFlight)
    // A re-opened session shows what its last request really cost, not a fresh estimate. A measured
    // model without a window has none here; the window of another model would not be its own.
    this.measuredFigures = Boolean(detail.promptModel || detail.contextWindow)
    this.setRun((snapshot) => ({
      ...snapshot,
      model: detail.promptModel || snapshot.model,
      contextWindow: detail.contextWindow || (detail.promptModel ? 0 : snapshot.contextWindow),
      lastUsage: detail.lastPromptUsage ?? snapshot.lastUsage,
      measuredTokens: promptTokens(detail.lastPromptUsage),
      composition: detail.lastComposition ?? undefined,
    }))
    // The run of the chat now open, applied now that the transcript it belongs to is on screen.
    if (runState) {
      this.applyRunState(runState, { inFlight: Boolean(detail.inFlight), beforeSend: messages !== recorded })
    }
  }

  /** The messages of a chat that was read. */
  private transcriptOf(detail: SessionDetail): ChatMessage[] {
    const messages = turnsJsonToMessages(detail.turnsJson, detail.runs, this.labels.attachmentOnly, detail.missingFiles)
    if (!detail.asksAnother) return messages
    return messages.map((message) => (isOwnOpenApproval(message) ? { ...message, forAnother: true } : message))
  }

  /**
   * The given transcript with the message of this store's send whose run has not started yet
   * ({@link pendingMessage}) after it, while the transcript has not recorded the turn of the send:
   * its last message is not a user's, and no run is in flight. A recorded turn is the user's message
   * the transcript ends with, named by the turn's id; the texts are never compared.
   */
  private withPendingMessage(messages: ChatMessage[], inFlight: boolean): ChatMessage[] {
    const pending = this.pendingMessage
    if (!pending || !this.sentAwaitingRun || inFlight) return messages
    if (messages[messages.length - 1]?.type === 'user') return messages
    return [...messages, pending]
  }

  private declareActions(): ChatActions {
    return {
      dispatch: this.dispatch,
      showNotice: this.showNotice,

      deleteSession: async (id: string) => {
        await deleteSession(this.command, id)
        // The server sends the list without it; until then the list must not show it either.
        this.patch({ sessions: withoutSession(this.state.sessions, id) })
      },

      /**
       * Sends a turn.
       *
       * @returns whether the text left the composer. A refused send keeps the draft where the user
       *          can still see and re-send it, which is why this is not fire-and-forget.
       */
      send: (text: string, options: SendOptions = {}) => this.startTurn(text, options, null),

      /**
       * Sends an edited message in place of the one the user changed.
       *
       * Nothing happens until this point: the bubble is edited in the thread, and only a send drops
       * the turn and everything after it - here and on the server, in the one command that sends the
       * new wording, so nothing can come between the two. A cancelled edit leaves the conversation
       * exactly as it was, and so does an edit the server refuses.
       */
      editSend: (messageId: string, turnIndex: number, text: string, options: SendOptions = {}) =>
        this.startTurn(text, { ...options, edited: true }, { messageId, turnIndex }),

      /**
       * Answers the last message again.
       *
       * The old answer is not kept beside the new one: the user asked for that turn to be done
       * differently. The server drops it and re-sends the same message; what streams in takes its
       * place.
       */
      regenerate: async (messageId: string, turnIndex: number) => {
        const labels = this.labels
        const active = this.state.sessionId
        if (!active || this.state.regenerating) return
        this.showNotice('')
        this.patch({ regenerating: true })
        this.sentAwaitingRun = true
        try {
          const result = await regenerateTurn(this.command, active, this.turnSettings)
          // The turn is gone server side; drop it here too and let the run rebuild it. The message is
          // the same one, so it keeps its mark of having been edited.
          const message = this.state.messages.find((m) => m.id === messageId)
          const before = message?.type === 'user' ? message : undefined
          const files = keepMissing(result.files, before?.files)
          this.dispatch({ type: 'REMOVE_FROM_USER', id: messageId })
          this.patch({ feedback: this.state.feedback.filter((entry) => entry.turnIndex !== turnIndex) })
          this.dispatch({
            type: 'ADD_USER',
            id: randomId(),
            text: result.text || (files.length ? '' : labels.attachmentOnly),
            edited: before?.edited,
            files,
          })
          this.patch({ busy: true })
          this.setRun((snapshot) => ({ ...snapshot, busy: true, measuredTokens: 0 }))
        } catch (err) {
          this.sentAwaitingRun = false
          if (err instanceof BusyError) {
            this.showBusyNotice()
          } else if (err instanceof ForbiddenError) {
            this.showNotice(err.reason || labels.notAllowed, '', { tone: 'info', sticky: true })
          } else {
            this.showNotice(labels.sendFailed)
          }
        } finally {
          this.patch({ regenerating: false })
        }
      },

      /** Records what the user thought of an answer, or withdraws an earlier rating. */
      rate: async (turnIndex: number, rating: Rating, note?: string) => {
        const active = this.state.sessionId
        if (!active) return
        const others = this.state.feedback.filter((entry) => entry.turnIndex !== turnIndex)
        this.patch({ feedback: rating ? [...others, { turnIndex, rating, note }] : others })
        try {
          await rateAnswer(this.command, active, turnIndex, rating, note)
        } catch {
          // The rating is a convenience, not the conversation: a failed write is not worth an error
          // banner, but it must not look recorded either.
          this.patch({ feedback: this.state.feedback.filter((entry) => entry.turnIndex !== turnIndex) })
        }
      },

      stop: () => {
        // Named, so that the stop reaches the run even when this is not the window that started it.
        void cancelRun(this.command, this.state.sessionId)
      },

      selectAgent: (name: string) => {
        const { model } = this.state
        // The choice takes the place of what an opened chat brought.
        this.restored = { agent: '', model: '' }
        this.applyAgent(name, this.state.caps.agents)
        if (this.state.model !== model) this.measuredFigures = false
        this.patch({ settingsOfChat: false })
      },

      selectModel: (id: string) => {
        if (this.restored.agent || this.restored.model) this.restored = { ...this.restored, model: id }
        if (this.state.model !== id) this.measuredFigures = false
        this.patch({ model: id, settingsOfChat: false })
      },

      selectMcpServers: (names: string[]) => {
        this.patch({ mcpDirty: true, mcp: [...names] })
      },

      toggleMcp: (name: string) => {
        const mcp = this.state.mcp
        this.patch({
          mcpDirty: true,
          mcp: mcp.includes(name) ? mcp.filter((x) => x !== name) : [...mcp, name],
        })
      },

      selectEffort: (level: string) => {
        this.patch({ effort: level, settingsOfChat: false })
        writeEffort(level || null)
      },

      showTurnSettings: ({ agent, model, effort, mcpServers }: ComposerSettings) => {
        const { actions } = this
        if (this.state.agent !== agent) actions.selectAgent(agent)
        if (this.state.model !== model) actions.selectModel(model)
        const offered = this.offeredEffort(effort)
        if (this.state.effort !== offered) actions.selectEffort(offered)
        if (!sameList(this.state.mcp, mcpServers)) actions.selectMcpServers(mcpServers)
        return composerSettings(this.state)
      },

      attach: async (files: File[]) => {
        const labels = this.labels
        const attached = this.state.draftAttachments
        const { usable, problems } = selectAttachments(
          files,
          {
            count: attached.length + this.attaching,
            size: attached.reduce((sum, file) => sum + file.size, 0) + this.attachingSize,
          },
          this.state.features.attachments,
          labels,
        )
        if (usable.length > 0) {
          const size = usable.reduce((sum, file) => sum + file.size, 0)
          this.attaching += usable.length
          this.attachingSize += size
          const upload = uploadAttachments(this.upload, usable, this.state.sessionId)
            .catch(() => [labels.attachFailed])
            .finally(() => {
              this.attaching -= usable.length
              this.attachingSize -= size
            })
          // A send waits for what is on its way, so the file goes with the message it was meant for.
          const before = this.uploads
          this.uploads = Promise.all([before, upload]).then(() => undefined)
          problems.push(...(await upload))
        }
        return problems.join(' · ')
      },

      removeAttachment: (id: string) => {
        this.dropAttachments(new Set([id]))
        void removeAttachment(this.command, id, this.state.sessionId)
      },

      selectTraceMode: (mode: TraceMode) => {
        this.patch({ traceMode: mode })
        writeTraceMode(mode)
      },

      toggleAutoApprove: async () => {
        const next = !this.state.autoApprove
        const previous = this.approvalChoice
        this.patch({ autoApprove: next })
        this.approvalChoice = next
        // The server stores the switch as the person's choice, and with the open chat. A
        // conversation that has no chat yet names the mode with the send that creates the chat.
        try {
          await setApprovalMode(this.command, next ? 'AUTO_APPROVE' : 'MANUAL', this.state.sessionId)
        } catch {
          this.patch({ autoApprove: !next })
          this.approvalChoice = previous
          return
        }
        if (!next) return
        for (const message of this.state.messages) {
          // A tool that asks at every call is answered by the person, not by the switch.
          if (!isOwnOpenApproval(message) || message.confirmEveryCall) continue
          void this.answer({ requestId: message.approvalRequestId, response: 'APPROVED' }).catch(() => undefined)
          this.dispatch({
            type: 'RESOLVE_APPROVAL',
            approvalRequestId: message.approvalRequestId,
            outcome: 'APPROVED',
          })
        }
      },

      respond: (answer: InteractionAnswer) => this.answer(answer),

      signIn: async (requestId: string, token: string) => {
        const outcome = await signIn(this.command, requestId, token)
        if (outcome === 'gone') void this.resync()
        return outcome
      },

      startSignIn: async (requestId: string) => {
        const start = await startSignIn(this.command, requestId)
        if (start.kind === 'gone') void this.resync()
        return start
      },

      answerElicitation: async (requestId: string, response: ElicitationResponse, values?: ElicitationValues) => {
        const outcome = await answerElicitation(this.command, requestId, response, values)
        if (outcome.kind === 'gone') void this.resync()
        return outcome
      },

      improvePrompt: (draft: string, requestId: string) =>
        new Promise<PromptImproved>((resolve, reject) => {
          // Before the command goes: its result may come on the stream before the answer does.
          this.improvements.set(requestId, resolve)
          startPromptImprovement(this.command, draft, requestId).catch((err: unknown) => {
            this.improvements.delete(requestId)
            reject(err)
          })
        }),

      cancelPromptImprovement: (requestId: string) => {
        const done = this.improvements.get(requestId)
        this.improvements.delete(requestId)
        done?.({ requestId, status: 'cancelled', improvedText: '', reason: '' })
        void cancelPromptImprovement(this.command, requestId)
      },

      cancelSubagent: async (id: string, parentToolCallId?: string) => {
        await cancelSubagent(this.command, id, this.state.sessionId, parentToolCallId)
        this.patch({
          subagents: this.state.subagents.map((item) =>
            item.subagentId === id ? { ...item, status: 'CANCELLED' } : item,
          ),
        })
      },

      messageSubagent: async (id: string, parentToolCallId: string, text: string) => {
        const answer = await sendSubagentMessage(this.command, id, this.state.sessionId, parentToolCallId, text)
        if (answer.status === 'sent') {
          this.patch({
            subagentLive: { ...this.state.subagentLive, [id]: addNote(this.state.subagentLive[id], answer.messageId, text) },
          })
        }
        return answer.status
      },

      refreshSubagents: () => this.refreshSubagents(),

      stopSubagents: async () => {
        const active = this.state.subagents.filter(
          (item) => !isEnded(item.status),
        )
        const sessionId = this.state.sessionId
        await Promise.all(active.map((item) => cancelSubagent(this.command, item.subagentId, sessionId, item.parentToolCallId)))
        this.patch({
          subagents: this.state.subagents.map((item) =>
            isEnded(item.status) ? item : { ...item, status: 'CANCELLED' },
          ),
        })
      },

      loadSubagentTranscript: (id: string, runId?: string) => loadSubagentTranscript(this.dataUrl(), id, runId),

      bindComposer: (api) => {
        this.composerApi = api
        // The element binds its composer on every render; only a composer that is new - one that
        // mounted again, e.g. a dock's - is given the draft of the conversation on screen.
        if (!api || api === this.draftComposer) return
        this.draftComposer = api
        if (!this.composerBound) {
          this.composerBound = true
          // A message the last page could not send because its window was gone: the reload is what
          // brought this composer, and the user's text goes back where they left it.
          const unsent = takeUnsent(this.key ?? '')
          if (unsent) {
            api.setDraft(unsent)
            return
          }
        }
        if (this.draftText) api.restoreDraft(this.draftText)
      },

      reportDraft: (text, settled) => {
        this.draftText = text
        if (settled) this.draftReporter.flush(text)
        else this.draftReporter.report(text)
      },

      insertReference: (token) => {
        this.composerApi?.insertReference(token)
      },

      setDraft: (text) => {
        // The composer reports what it shows now; while none is mounted, the server is told here.
        if (this.composerApi) {
          this.composerApi.setDraft(text)
        } else {
          this.draftText = text
          this.draftReporter.flush(text)
        }
      },
    }
  }
}

function sameField(next: ChatState, previous: ChatState, key: keyof ChatState): boolean {
  const a: unknown = next[key]
  const b: unknown = previous[key]
  if (Array.isArray(a) && Array.isArray(b)) return sameList(a, b)
  return Object.is(a, b)
}

/**
 * A store for the element of the given control. Exported for tests; components use {@link useChat}.
 */
export function chatStore(controlId: string, boot: ChatBootstrap, conversation?: unknown): ChatStore {
  return new ChatStore(controlId, boot, conversation)
}

/** What a chat element sees and may do. */
export interface ChatHandle {
  chat: ChatState
  actions: ChatActions
  /** This chat's run snapshot - what the context ring beside its composer reads. */
  runs: RunStore
}

/**
 * The store of a chat element.
 *
 * Must be called by a component the bridge mounted for a chat control (`ChatControl` on the server):
 * the store listens to the patches of that control and sends its commands through it.
 *
 * @param controlId The control the bridge mounted the component for.
 * @param boot What the element's control state says.
 * @param conversation The snapshot of the conversation the control state carries.
 */
export function useChat(controlId: string, boot: ChatBootstrap, conversation?: unknown): ChatHandle {
  // The bootstrap and the snapshot seed the store; later ones arrive as patches of the control.
  const store = useMemo(() => chatStore(controlId, boot, conversation), [controlId])
  // The element's own control is how the store reaches the server through this element.
  const command = useTLCommand()
  const dataUrl = useTLDataUrl()
  const upload = useTLUpload()
  const subscribe = useCallback(
    (listener: () => void) => store.subscribe(listener, command, dataUrl, upload),
    [store, command, dataUrl, upload],
  )
  const chat = useSyncExternalStore(subscribe, store.getState, store.getState)
  useEffect(
    () => store.attach(boot),
    // The fields, not the object: a host that rebuilds the bootstrap on every render must not
    // re-run what only a sign-in or a language switch really changes.
    [store, boot.authenticated, boot.userName, boot.welcomeName, boot.language],
  )
  // The state's own values: they change only when the server sends new ones.
  useEffect(() => store.takeLists(boot.capabilities, boot.sessions), [store, boot.capabilities, boot.sessions])
  useEffect(() => store.takeSubjectFeatures(boot.subjectFeatures), [store, boot.subjectFeatures])
  return { chat, actions: store.actions, runs: store.runs }
}
