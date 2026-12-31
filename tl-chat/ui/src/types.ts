export type TraceMode = 'none' | 'summary' | 'detailed'

export type ToolCallStatus = 'pending' | 'running' | 'done' | 'error'

export type ApprovalOutcome =
  | 'pending'
  | 'APPROVED'
  | 'APPROVED_FOR_SESSION'
  | 'REJECTED'
  | 'TIMED_OUT'
  /** The run was stopped while the approval was open. */
  | 'CANCELLED'
  /**
   * No run waits for the answer any more: the server restarted (#598), or the run ended without
   * it. Nobody can answer it.
   */
  | 'INTERRUPTED'

export interface UserMessage {
  type: 'user'
  id: string
  text: string
  timestamp: number
  /** Whether this message replaced an earlier wording of itself, shown as a marker on the bubble. */
  edited?: boolean
  /** The files sent with the message; absent for a message without files. */
  files?: MessageFile[]
}

/** A file of a message of the user. */
export interface MessageFile {
  /** The identifier the server knows the stored file by; absent until the server answered the send. */
  fileId?: string
  /** The file name; empty when it is not known. */
  name: string
  mediaType: string
  /** The number of bytes. */
  size: number
  /** Whether the reader cannot read the file, mostly because it was deleted or has expired. */
  missing?: boolean
}

export interface AssistantText {
  type: 'assistant_text'
  id: string
  text: string
  isStreaming: boolean
  timestamp: number
  /**
   * Set once the server has sent the finished answer. The deltas are a live preview of that text,
   * so one that arrives afterwards - the stream and the completion travel the same queue but a
   * consumer may still be behind - must not be appended to it.
   */
  authoritative?: boolean
  /** Structured citations the server kept for this answer; absent when the turn cited nothing. */
  citations?: Citation[]
}

/**
 * One source a `[n]` marker in an answer points to.
 *
 * Mirrors {@code CitationDto} on the wire. The server keeps a citation only when a tool of the run
 * read the source it points at.
 */
export interface Citation {
  index: number
  toolName: string
  toolCallId: string
  /** What kind of source this is, as the application declared it, e.g. `web` or `invoice`. */
  kind: string
  /**
   * What to call that kind in front of a reader, in the reader's language.
   *
   * Empty when the host declared no label for the kind; {@link kind} is shown instead.
   */
  kindLabel?: string
  id: string
  label: string
  url: string
  /** The sentence of the source the fact rests on; empty when the model named none. */
  passage?: string
  /** A window of the source around {@link passage}, shown in the marker's popover. */
  excerpt?: string
  /** Where the copy of a web page kept when it was read can be opened; empty without one. */
  archiveUrl?: string
  /** When that copy was taken, ISO-8601. */
  archivedAt?: string
}

export interface ToolCall {
  type: 'tool_call'
  id: string
  toolUseId: string
  name: string
  input: unknown
  status: ToolCallStatus
  durationMs?: number
  depth: number
  timestamp: number
}

export interface ToolResult {
  type: 'tool_result'
  id: string
  toolUseId: string
  output: string
  isError: boolean
  timestamp: number
}

export interface ThinkingBlock {
  type: 'thinking'
  id: string
  content: string
  timestamp: number
}

export interface ErrorMessage {
  type: 'error'
  id: string
  code?: string
  message: string
  timestamp: number
}

/**
 * What a notice is about.
 *
 * `model_switched` - the run lost the model it was configured with and continued on another one.
 * `transaction_rolled_back` - the data changes this turn made were discarded instead of saved.
 * `cancelled` - the user stopped the run.
 * `interrupted` - the server restarted before the run finished, and nobody can continue it (#598).
 */
export type NoticeKind =
  | 'model_switched'
  | 'transaction_rolled_back'
  | 'cancelled'
  | 'interrupted'
  /** A turn of the agent that no message of the user started: its subagents reported back. */
  | 'lead_woken'

/**
 * Something that happened around the conversation rather than in it.
 *
 * Not an {@link ErrorMessage} - the run itself did not fail - and not an assistant message either,
 * because the agent did not say it. A rolled-back turn is the sharper case: the model may well write
 * "done" over writes that were thrown away, so the thread has to say what really happened.
 *
 * The sentence the user reads is the renderer's, from `kind`, so that a notice reads the same live
 * as after a reload (#429) and in the reader's language (#549).
 */
export interface NoticeMessage {
  type: 'notice'
  id: string
  /** What the notice is about. */
  kind: NoticeKind
  /**
   * The server's line under the sentence: `from -> to: reason` for a model switch, the rollback
   * reason for a rollback, empty for a cancel, which has nothing to add to "stopped".
   */
  detail: string
  timestamp: number
  /** For `lead_woken`: which subagents reported back and why; absent in a log written before #721. */
  woken?: WokenSubagent[]
}

/** One subagent whose news a lead turn opens with (`SubagentNews` on the server). */
export interface WokenSubagent {
  subagentId: string
  agentName: string
  reason: 'FINISHED' | 'LIMIT' | 'FAILED' | 'CANCELLED' | 'ASKS'
  /** The lead's call that started it, where its card stands; empty if unknown. */
  parentToolCallId: string
  /** For `ASKS`, the start of the question; plain text. */
  question: string
}

/**
 * The background subagent that asks, when it is not the agent the user talks to.
 *
 * A subagent works on after its lead's turn has ended, so its question can arrive while the chat
 * looks idle; the card names it, or the user answers a worker believing the main agent asked.
 */
export interface Asker {
  /** The subagent's id within the chat, e.g. `sa-2`. */
  subagentId: string
  /** The agent the subagent runs; may be empty when only the id is known. */
  agent: string
}

/** What a call will send, as the server states it for the card; every text is plain text. */
export interface ApprovalPreview {
  /** What the call does, in the reader's language; empty where only the name of the tool says it. */
  title: string
  /** The texts with what they are, each complete and exactly as it is sent. */
  fields: { label: string; text: string }[]
  /** The files the call sends along; a note says what the reader has to know about the content. */
  files: { file: MessageFile; note: string }[]
  /** Whether what the call sends stays in this application, although its tool is one that sends data out. */
  staysInside?: boolean
}

export interface ApprovalRequest {
  type: 'approval_request'
  id: string
  approvalRequestId: string
  toolCallId: string
  toolName: string
  argsJson: string
  displayReason: string
  /**
   * What kind of change the tool makes (`DATA_WRITE`, `STRUCTURAL`, …). Why approval is being
   * asked, in a form the UI can phrase in the user's language; `displayReason` is the server's
   * English wording of the same thing.
   */
  toolMode?: string
  /**
   * What the call changes, in the user's language and naming objects by their labels; the card
   * shows it in place of `argsJson`, whose object ids say nothing to a person. Unset when
   * the tool's commit message is the same for every call.
   */
  summary?: string
  outcome: ApprovalOutcome
  timestamp: number
  /**
   * Milliseconds the user had left when the event arrived, and the local clock reading at that
   * moment. Both are needed: the deadline is the server's, the countdown is the browser's.
   */
  remainingMs?: number
  receivedAt?: number
  askedBy?: Asker
  /** Whether another account decides: the transcript shows the entry, and no card offers a decision. */
  forAnother?: boolean
  /** Whether the tool asks at every call: the card then offers no approval for the whole chat. */
  confirmEveryCall?: boolean
  /** What the call will send; unset when the arguments say it all. */
  preview?: ApprovalPreview
}

export interface InteractionOption {
  label: string
  description?: string
}

/**
 * What a card shows that asks the user to sign in at a service an agent wants to use for them.
 *
 * Holds no token, no password and nothing that leads to one: what the user enters goes from the
 * dialog to the server and nowhere else. The server answers the card by its request id, never by the service named here.
 */
export interface SignInPrompt {
  /** The configured name of the service. */
  service: string
  /** What the user calls the service. */
  label: string
  /**
   * How the user signs in: {@link SIGN_IN_METHOD_TOKEN}, {@link SIGN_IN_METHOD_PASSWORD} or
   * {@link SIGN_IN_METHOD_OAUTH}.
   */
  method: string
  /** Where the user gets a token; empty for none. */
  hint: string
  /** What the user calls the agent that needs the sign-in; empty when unknown. */
  agent: string
  /** Whether the user can have several accounts at the service, and therefore enters the account. */
  multipleAccounts: boolean
  /**
   * Whether the user may use an account other than the one they sign in with, e.g. the mailbox of a
   * team, and can therefore name it.
   */
  sharedAccounts: boolean
  /** The account the agent needs, proposed in the dialog; empty when any account will do. */
  account: string
}

/** The account a user names when signing in at a service that takes several. */
export interface SignInAccount {
  /** The account the user signs in with. */
  user: string
  /** The other account to use with this sign-in; absent to use the own one. */
  shared?: string
}

/** The sign-in with a token the user enters. Must match `SignInRequest#METHOD_TOKEN`. */
export const SIGN_IN_METHOD_TOKEN = 'token'

/** The sign-in with the account and its password. Must match `SignInRequest#METHOD_PASSWORD`. */
export const SIGN_IN_METHOD_PASSWORD = 'password'

/** The sign-in at the page of the service itself (OAuth). Must match `SignInRequest#METHOD_OAUTH`. */
export const SIGN_IN_METHOD_OAUTH = 'oauth'

/** What the user enters into a field of a question of a service. Must match `ElicitationField.Kind`. */
export type ElicitationKind = 'text' | 'number' | 'integer' | 'boolean' | 'choice' | 'choices'

/** One field of the form with which a service asks the user. All its texts are the service's. */
export interface ElicitationField {
  /** The key of the value in the answer. */
  name: string
  title: string
  /** Empty for none. */
  description: string
  kind: ElicitationKind
  required: boolean
  /** For a text: `email`, `uri`, `date`, `date-time`, or empty. */
  format: string
  /** The lowest number, the smallest length or the smallest number of options; empty for none. */
  min: string
  /** The highest number, the greatest length or the greatest number of options; empty for none. */
  max: string
  options: { value: string; label: string }[]
  /** What the field starts with: nothing, one value, or for `choices` any number of them. */
  defaults: string[]
}

/**
 * What a card shows with which a service (an MCP server) asks the user something while an agent uses
 * it. All texts but the label come from the service and are untrusted, the question as well.
 */
export interface ElicitationPrompt {
  /** The configured name of the service. */
  server: string
  /** What the user calls the service. */
  label: string
  /** The page the user shall visit; empty for a question with a form. */
  url: string
  /** What the user enters; empty for a page, and for a question that only asks for consent. */
  fields: ElicitationField[]
}

/** What a card asks for. */
export type InteractionKind = 'text' | 'choice' | 'sign_in' | 'elicitation'

/**
 * How a question ended: answered (in any window or on another way of the application), timed out,
 * stopped, or no run waits for its answer any more (see the approval outcome `INTERRUPTED`).
 */
export type InteractionEnd = 'RESOLVED' | 'TIMED_OUT' | 'CANCELLED' | 'INTERRUPTED'

export interface InteractionRequest {
  type: 'interaction_request'
  id: string
  requestId: string
  question: string
  header?: string
  /** How the question ended; absent while it waits for an answer. */
  end?: InteractionEnd
  timestamp: number
  interactionType?: InteractionKind
  /** For a request of type `sign_in`, what its card shows. */
  signIn?: SignInPrompt
  /** For a request of type `elicitation`, what the service asks. */
  elicitation?: ElicitationPrompt
  options?: InteractionOption[]
  multiSelect?: boolean
  /** @see ApprovalRequest.remainingMs */
  remainingMs?: number
  receivedAt?: number
  askedBy?: Asker
}

/**
 * How long one run took, carried in the transcript so the meta line above an answer can say it.
 *
 * A marker rather than a field on the answer: a run can produce several answers, or none, and it
 * has a start before it has any.
 */
export interface RunMeta {
  type: 'run_meta'
  id: string
  runId: string
  startedAt: number
  durationMs?: number
  /** What the run cost, in `currency`, once it has reported it; absent while unknown. */
  cost?: number
  currency?: string
  /** The tokens the run consumed, once it has reported them; absent while unknown. */
  usage?: TokenUsage
  timestamp: number
}

export type ChatMessage =
  | UserMessage
  | AssistantText
  | ToolCall
  | ToolResult
  | ThinkingBlock
  | ErrorMessage
  | NoticeMessage
  | ApprovalRequest
  | InteractionRequest
  | RunMeta
  | SubagentRef
  | DelegationRef

export interface AgentOption {
  /** The identifier: what a request names and what a persisted session holds. */
  name: string
  /**
   * What to call this agent in front of the user, in their language.
   *
   * Absent for an agent that has no display name; it is then shown by its identifier.
   */
  label?: string
  /**
   * One localised line saying what this agent is for.
   *
   * Absent for an agent that has none - its delegation description is written for a model and is
   * never shown to a person, so the picker then offers the name alone.
   */
  summary?: string
  mcpServers?: string[]
  model?: string
  /** The effort set for this agent, which a turn without a chosen one runs with; empty for none. */
  reasoningEffort?: string
}

/** Whether a notice above the composer reports a failure or merely says what happened. */
export type NoticeTone = 'warn' | 'info'

export interface ModelOption {
  id: string
  /**
   * Whether the account may choose this model whatever agent it runs.
   *
   * False for a model that is listed only because an agent the account may run is assigned it - that
   * one is accepted with *that* agent and refused with another, so a menu has to narrow by the agent
   * the user has selected.
   */
  grantedToRole?: boolean
  provider?: string
  contextWindow?: number
  maxOutput?: number
  /**
   * The efforts to offer for this model, in increasing order; empty when its reasoning cannot be
   * controlled.
   */
  effortLevels?: string[]
}

/** What the user thought of an answer; `null` means they said nothing. */
export type Rating = 'up' | 'down' | null

/** One rating, addressed by the turn whose answer it belongs to. */
export interface MessageFeedback {
  turnIndex: number
  rating: 'up' | 'down'
  note?: string
  recordedAt?: string
}

export interface McpServerOption {
  name: string
  status?: string
}

export interface Capabilities {
  entryPointAgent?: string
  agents: AgentOption[]
  models: ModelOption[]
  mcpServers: McpServerOption[]
  /**
   * Whether the prompt improver would run for this account.
   *
   * False when a role forbids the model it runs on: it is outside the agent allowlist, but what it
   * runs on is still decided, so its button would offer a refusal. Absent means yes, so a host that
   * does not send the field keeps the button.
   */
  promptImproverAvailable?: boolean
}

/**
 * The states of a background subagent, as the server names them (`Part.SubagentStatus`): in a
 * recorded part, in the job list and in the frames. `LIMIT`: it stopped in order at a limit - turns,
 * budget, output - with an answer that may be incomplete.
 */
export const SUBAGENT_STATUSES = ['QUEUED', 'RUNNING', 'DONE', 'LIMIT', 'FAILED', 'CANCELLED'] as const

export type SubagentStatus = (typeof SUBAGENT_STATUSES)[number]

const ENDED_STATUSES: ReadonlySet<string> = new Set<SubagentStatus>(['DONE', 'LIMIT', 'FAILED', 'CANCELLED'])

/**
 * Whether a subagent has stopped for good - the one set every check goes by, as
 * `Part.SubagentStatus.hasEnded` does on the server. Every other state - queued, running, and on a
 * card waiting for the user or for its lead - is one it can still move on from.
 */
export function isEnded(status: string): boolean {
  return ENDED_STATUSES.has(status)
}

/**
 * The state of a name the server sent. One this version does not know - written by another one - is
 * read as `RUNNING`, as the server reads it: a subagent not known to have ended is shown at work.
 */
export function subagentStatus(name: string | undefined): SubagentStatus {
  return (SUBAGENT_STATUSES as readonly string[]).includes(name ?? '') ? (name as SubagentStatus) : 'RUNNING'
}

export interface SubagentActivity {
  subagentId: string
  targetAgentName: string
  status: SubagentStatus
  detail: string
  totalTokens: number
  durationMs: number
  hasTranscript: boolean
  /** The id of the lead's tool call that started it - where its card is drawn. */
  parentToolCallId?: string
  /** The task brief it was given. */
  task?: string
  /** Its own run id, by which its transcript is found once it has ended; absent while unknown. */
  childRunId?: string
  /** Why its run stopped, a `StopReason` name, once it has ended; absent while unknown. */
  stopReason?: string
  /** What its run cost, in `currency`, once it has ended; absent while unknown. */
  cost?: number
  currency?: string
}

/**
 * The budget a turn's subagents spend from - the run's that started them, which they share - as its
 * headroom when that run started; -1 for a kind it does not bound.
 */
export interface SubagentBudget {
  tokens: number
  money: number
  currency: string
}

/** One tool call of a running subagent, as its card lists it. */
export interface SubagentStep {
  toolUseId: string
  name: string
  /** The start of the call's arguments. */
  summary: string
  status: ToolCallStatus
}

/**
 * What a running subagent has done so far, kept from its live events.
 *
 * Kept apart from {@link SubagentActivity}, which the server's list replaces wholesale: a refresh of
 * the list must not wipe the steps a card is showing.
 */
export interface SubagentLive {
  steps: SubagentStep[]
  /** The end of the text the child is writing or wrote last. */
  text: string
  turns: number
  /** Tokens of its finished turns. */
  tokens: number
  /** Local clock reading when the first event arrived, for the elapsed time. */
  startedAt: number
  /** What the user wrote to it from its card, oldest first; absent while nothing. */
  notes?: SubagentNote[]
  /** For a synchronous delegation: how its run ended, once it has; its own end frame says so. */
  ended?: SubagentStatus
  /** What its run cost, once its end frame said so, in `currency`. */
  cost?: number
  currency?: string
}

/**
 * How many steps a card keeps of a subagent; the rest is in its transcript.
 *
 * Lives here rather than in the store because the recorded transcript (`api.ts`) caps a delegation's
 * steps the same way, and a card must not show more after a reload than it showed live.
 */
export const MAX_CHILD_STEPS = 20

/** A subagent card before its first event has told it anything. */
export function emptyLive(startedAt: number = Date.now()): SubagentLive {
  return { steps: [], text: '', turns: 0, tokens: 0, startedAt }
}

/** The newest `max` entries of a list that grows at its end. */
export function keepLast<T>(items: T[], max: number): T[] {
  return items.length > max ? items.slice(items.length - max) : items
}

/** One message the user wrote to a subagent from its card, with its receipt. */
export interface SubagentNote {
  /** The server's id of the message, by which the read receipt names it. */
  id: string
  text: string
  /** Whether the subagent has read it: it reads its messages at the start of a turn. */
  read: boolean
}

/**
 * A background subagent a turn started, as the lead's recorded log keeps it (`Part.SubagentPart`).
 *
 * What rebuilds the subagent's card after a reload, when the server no longer holds the job.
 */
export interface SubagentRef {
  type: 'subagent_ref'
  id: string
  subagentId: string
  agentName: string
  task: string
  parentToolCallId: string
  /** Its run id, by which its recorded transcript is found; empty while unknown. */
  childRunId: string
  status: SubagentStatus
  summary: string
  timestamp: number
}

/**
 * A synchronous delegation a turn made (`delegate_to_*`), as the lead's recorded log keeps it
 * (`Part.DelegationPart`): the lead waited for it, so its steps are in the part itself.
 *
 * What draws the delegation's card at its call after a reload.
 */
export interface DelegationRef {
  type: 'delegation_ref'
  id: string
  agentName: string
  task: string
  /** The lead's `delegate_to_*` call; empty for a log written before the card was drawn. */
  parentToolCallId: string
  /** Its run id, by which its recorded transcript is found; empty while unknown. */
  childRunId: string
  status: SubagentStatus
  summary: string
  steps: SubagentStep[]
  durationMs: number
  totalTokens: number
  turns: number
  timestamp: number
}

export interface SubagentStatusEvent {
  subagentId: string
  targetAgentName?: string
  detail?: string
  totalTokens?: number
  durationMs?: number
  /** On start: the id of the lead's tool call that started it. */
  parentToolCallId?: string
  /** On start: it waits in the queue for a free slot; a `subagent_running` frame says when it has started. */
  queued?: boolean
  /** On the end: its own run id, its transcript's key. */
  childRunId?: string
  /** On completion: why its run stopped, a `StopReason` name. */
  stopReason?: string
}

export interface SessionSummary {
  id: string
  title: string
  lastUpdated?: string
}

/**
 * A file attached to the message being written, as the chat control states it: the file itself
 * waits on the server until the message is sent, and `id` is what takes it off again.
 */
export interface DraftAttachment {
  id: string
  fileName: string
  mimeType: string
  size: number
}

/**
 * One fact about the situation a message is sent in, as the Kontext section lists it.
 */
export interface ContextFact {
  name: string
  value: string
  /**
   * Whether the value holds for the whole conversation.
   *
   * Only a stable fact reaches the system prompt, which has to stay byte-identical across the turns
   * of one conversation or the provider's prompt cache misses on every one of them.
   */
  stable: boolean
}

export interface TokenUsage {
  inputTokens?: number
  outputTokens?: number
  thinkingTokens?: number
  cacheReadTokens?: number
  cacheWriteTokens?: number
}

/**
 * The prompt size the provider actually billed: everything the model read.
 *
 * Cached input is still input - a cache hit changes the price, not the context - so it counts here.
 */
export function promptTokens(usage: TokenUsage | undefined): number {
  if (!usage) return 0
  return (usage.inputTokens ?? 0) + (usage.cacheReadTokens ?? 0) + (usage.cacheWriteTokens ?? 0)
}

/** Whether a usage reports any consumption at all. */
export function hasTokens(usage: TokenUsage | undefined): usage is TokenUsage {
  return promptTokens(usage) + (usage?.outputTokens ?? 0) + (usage?.thinkingTokens ?? 0) > 0
}

/** Two usages added count by count. */
export function addTokens(a: TokenUsage, b: TokenUsage): TokenUsage {
  return {
    inputTokens: (a.inputTokens ?? 0) + (b.inputTokens ?? 0),
    outputTokens: (a.outputTokens ?? 0) + (b.outputTokens ?? 0),
    thinkingTokens: (a.thinkingTokens ?? 0) + (b.thinkingTokens ?? 0),
    cacheReadTokens: (a.cacheReadTokens ?? 0) + (b.cacheReadTokens ?? 0),
    cacheWriteTokens: (a.cacheWriteTokens ?? 0) + (b.cacheWriteTokens ?? 0),
  }
}

/** Tokens the model wrote in the turn, thinking included: it is a share of the output tokens. */
export function answerTokens(usage: TokenUsage | undefined): number {
  return usage?.outputTokens ?? 0
}

/**
 * Estimated split of the prompt, from the agent loop's `context_composition` event.
 *
 * These are the loop's own estimates - the provider reports a single prompt total and never breaks
 * it down - so they are labelled as estimates and never replace the measured total.
 */
export interface ContextComposition {
  systemPromptTokens: number
  toolDefinitionTokens: number
  /** The whole conversation, tool results included. */
  messageTokens: number
  /** The part of `messageTokens` the agent read back from the tools it ran. */
  toolResultTokens: number
  toolCount: number
}

export interface RunSnapshot {
  busy: boolean
  /**
   * Provider-reported prompt size of the most recent request; zero until a turn has completed.
   * This is the exact context the model saw, and takes precedence over `estimatedTokens`.
   */
  measuredTokens: number
  /** The agent loop's estimate, used only until the session has a measurement. */
  estimatedTokens: number
  contextWindow: number
  model: string
  /** Effort level in force for this chat, empty when the model offers none or none was chosen. */
  effort: string
  lastUsage?: TokenUsage
  composition?: ContextComposition
}

