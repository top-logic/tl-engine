import type { CommandOptions, CommandResponse } from 'tl-react-bridge'
import type { ConversationFeatures } from './features'
import { argsSummary } from './plain-text'
import { hasTokens, keepLast, MAX_CHILD_STEPS, subagentStatus } from './types'
import type {
  ApprovalOutcome,
  ApprovalPreview,
  Capabilities,
  ChatMessage,
  ContextComposition,
  DraftAttachment,
  MessageFile,
  InteractionOption,
  SessionSummary,
  SignInAccount,
  SignInPrompt,
  ElicitationField,
  ElicitationKind,
  ElicitationPrompt,
  MessageFeedback,
  Rating,
  SubagentActivity,
  SubagentBudget,
  SubagentStatus,
  SubagentStep,
  TokenUsage,
  ToolCallStatus,
  WokenSubagent,
} from './types'

/**
 * A command sent to the chat control of the element a store belongs to (`useTLCommand`).
 */
export type ChatCommand = (
  command: string,
  args?: Record<string, unknown>,
  options?: CommandOptions,
) => Promise<CommandResponse | undefined>

/**
 * A command that did not do what was asked, naming the chat it nevertheless leaves open.
 *
 * A first message whose send created a chat and failed only afterwards leaves that chat behind, with
 * its subject (`ChatControl#sendTurn`): the answer names it, so that the message can be sent again
 * into it.
 */
export class TurnError extends Error {
  /**
   * @param sessionId The chat the command leaves open, `''` for none.
   */
  constructor(message: string, public readonly sessionId: string = '') {
    super(message)
    this.name = 'TurnError'
  }
}

/**
 * A request the account may not make, with the reason the server wrote for this user.
 *
 * An error of its own, because the caller has something to show rather than something to report: the
 * reason is a finished sentence in the user's language, not a status to translate.
 */
export class ForbiddenError extends TurnError {
  constructor(public readonly reason: string, sessionId: string = '') {
    super(reason || 'forbidden', sessionId)
    this.name = 'ForbiddenError'
  }
}

/**
 * A request this installation has no room for right now, with its own sentence.
 *
 * A `ForbiddenError`, so that every caller which already shows a refusal as information shows this
 * one the same way - what differs is only the cause, and the server's sentence says it. Its own
 * class so that a caller which wants to offer "try again" can tell the two apart.
 */
export class RefusedError extends ForbiddenError {
  constructor(reason: string, sessionId: string = '') {
    super(reason, sessionId)
    this.name = 'RefusedError'
  }
}

/**
 * The agents, models and MCP servers the account may choose from, as the `<chat-conversation>`
 * control states them (`ChatConversationControl#STATE_CAPABILITIES`); `undefined` when the state
 * carries none, which every other chat element's does.
 */
export function readCapabilities(data: unknown): Capabilities | undefined {
  if (data == null || typeof data !== 'object') return undefined
  const raw = data as {
    entryPointAgent?: string
    agents?: Capabilities['agents']
    models?: Capabilities['models']
    mcpServers?: Capabilities['mcpServers']
    promptImproverAvailable?: boolean
  }
  return {
    entryPointAgent: raw.entryPointAgent,
    agents: raw.agents ?? [],
    models: raw.models ?? [],
    mcpServers: raw.mcpServers ?? [],
    promptImproverAvailable: raw.promptImproverAvailable !== false,
  }
}

/**
 * The account's chats, as the `<chat-conversation>` control states them (`SessionListWatch#SESSIONS`)
 * with every render and whenever they change; `undefined` when the state carries none.
 */
export function readSessions(data: unknown): SessionSummary[] | undefined {
  if (!Array.isArray(data)) return undefined
  return data
    .filter((item): item is Partial<SessionSummary> => item != null && typeof item === 'object')
    .map((item) => ({
      id: item.id ?? '',
      title: item.title ?? '',
      ...(item.lastUpdated ? { lastUpdated: item.lastUpdated } : {}),
    }))
}

/** Command that deletes a chat of the account. Must match `ChatControl#CMD_DELETE_SESSION`. */
export const CMD_DELETE_SESSION = 'deleteSession'

/** Argument naming the chat. Must match `ChatControl#ARG_SESSION_ID`. */
export const ARG_SESSION_ID = 'sessionId'

/**
 * Field of the delete's answer: whether the chat was deleted. Must match
 * `SessionDeleteReply.deleted` (chat `messages.proto`).
 */
export const FIELD_DELETED = 'deleted'

/** First part of the data key of a chat's transcript. Must match `ChatControl#DATA_SESSION`. */
export const DATA_SESSION = 'session'

/** First part of the data key of the run state of a chat. Must match `ChatControl#DATA_RUN_STATE`. */
export const DATA_RUN_STATE = 'run-state'

/** First part of the data key of a subagent's transcript. Must match `ChatControl#DATA_SUBAGENT`. */
export const DATA_SUBAGENT = 'subagent'

/** First part of the data key of a screenshot. Must match `ChatControl#DATA_SCREENSHOT`. */
export const DATA_SCREENSHOT = 'screenshot'

/** First part of the data key of an archived web page. Must match `ChatControl#DATA_ARCHIVED_PAGE`. */
export const DATA_ARCHIVED_PAGE = 'archived-page'

/** First part of the data key of a file of a message. Must match `ChatControl#DATA_FILE`. */
export const DATA_FILE = 'file'

/** Separator of the parts of a data key. Must match `ChatControl#DATA_KEY_SEPARATOR`. */
export const DATA_KEY_SEPARATOR = '/'

/** The data key of the given kind for the given ids; every id is URL-encoded. */
export function dataKey(kind: string, ...ids: string[]): string {
  return [kind, ...ids.map((id) => encodeURIComponent(id))].join(DATA_KEY_SEPARATOR)
}

/** The address of one data item of a chat control, from the bridge's data URL of the element. */
export function dataHref(dataUrl: string, key: string): string {
  return `${dataUrl}&key=${encodeURIComponent(key)}`
}

/**
 * The reference of a screenshot a tool writes (`ScreenshotService#reference`): `/screenshot/<id>`.
 * Matched at the end of an image's address, so the absolute address an older answer carries counts
 * too.
 */
const SCREENSHOT_REFERENCE = /\/screenshot\/([A-Za-z0-9_-]+)$/

/**
 * Where the chat element reads the screenshot an image's address refers to, or `null` for an
 * address that is no screenshot reference, or no element to read from.
 */
export function screenshotHref(dataUrl: string, src: string): string | null {
  const id = SCREENSHOT_REFERENCE.exec(src)?.[1]
  return id && dataUrl ? dataHref(dataUrl, dataKey(DATA_SCREENSHOT, id)) : null
}

/** Where the chat element reads the file of a message with the given identifier. */
export function fileHref(dataUrl: string, fileId: string): string {
  return dataHref(dataUrl, dataKey(DATA_FILE, fileId))
}

/** The start of the reference of an archived copy (`PageArchive#reference`). */
const ARCHIVE_REFERENCE = '/archived-page/'

/**
 * Where the chat element reads the archived copy a citation refers to (`archiveUrl`), or `null` for
 * a citation without one, or no element to read from. An older citation carries the reference with
 * host and context path in front, which names the same handle.
 */
export function archivedPageHref(dataUrl: string, archiveUrl: string | undefined): string | null {
  const at = archiveUrl?.indexOf(ARCHIVE_REFERENCE) ?? -1
  if (!archiveUrl || at < 0 || !dataUrl) return null
  const handle = archiveUrl.slice(at + ARCHIVE_REFERENCE.length).split('?')[0]
  return handle ? dataHref(dataUrl, dataKey(DATA_ARCHIVED_PAGE, handle)) : null
}

/** Deletes a chat of the account, with everything recorded in it. */
export async function deleteSession(command: ChatCommand, id: string): Promise<void> {
  const answer = await command(CMD_DELETE_SESSION, { [ARG_SESSION_ID]: id })
  if (answer?.[FIELD_DELETED] !== true) throw new Error(`chat ${id} was not deleted`)
}

/**
 * Reads one data item of a chat control (`ChatControl#getDownloadData`) from the bridge's data URL
 * of the element (`useTLDataUrl`).
 */
async function readData<T>(dataUrl: string, key: string): Promise<T> {
  if (!dataUrl) throw new Error('no chat element to read from')
  const res = await fetch(dataHref(dataUrl, key), { credentials: 'include' })
  if (!res.ok) throw new Error(`${res.status} ${res.statusText}`)
  return (await res.json()) as T
}

export interface SessionDetail {
  id: string
  title: string
  turnsJson?: string
  /** Whether the run in flight asks another account: the approvals it waits for are not this account's. */
  asksAnother?: boolean
  /**
   * Provider usage of the last agent-loop iteration the session ran, so re-opening it restores a
   * measured context figure. Absent for a session that never ran a turn, and for one whose
   * transcript predates the field.
   */
  lastPromptUsage?: TokenUsage
  /**
   * Context window of `promptModel`, zero when that model is unknown here; in a chat of a backend,
   * the window the backend reports.
   */
  contextWindow?: number
  /** The model `lastPromptUsage` was measured with. */
  promptModel?: string
  /**
   * The agent the chat last ran with, by its identifier - whether or not the account may still
   * choose it. Empty for a chat that never ran, and for one a backend answers.
   */
  lastAgent?: string
  /**
   * The model chosen for the chat's last run, also when that run failed before it measured anything:
   * not necessarily `promptModel`. Empty like `lastAgent`.
   */
  lastModel?: string
  /** The recorded runs, by the last turn each of them wrote. */
  runs?: RecordedRun[]
  /** Answer ratings recorded in this session, so a reopened chat shows them again. */
  feedback?: MessageFeedback[]
  /** The effort the chat last ran with; empty for the default, and for a chat a backend answers. */
  lastEffort?: string
  /** The chat's approval mode as the server holds it; the auto-approve switch shows this. */
  approvalMode?: 'AUTO_APPROVE' | 'MANUAL' | ''
  /** What the last request's prompt was made of, so the popover keeps its breakdown after a reload. */
  lastComposition?: ContextComposition
  /**
   * The run this conversation was in the middle of when it was read, and how far that run's text
   * had got, in the count every `text_delta` carries as `end`. Absent when no run was in flight.
   */
  inFlight?: { streamedChars?: number }
  /** Which functions beyond sending this conversation supports; read with `readFeatures`. */
  features?: Partial<ConversationFeatures>
  /** The identifiers of the files named in `turnsJson` the account cannot read. */
  missingFiles?: string[]
}

/** Reads the transcript of a chat the element's control shows. */
export async function loadSession(dataUrl: string, id: string): Promise<SessionDetail> {
  return readData<SessionDetail>(dataUrl, dataKey(DATA_SESSION, id))
}

/**
 * Reads the run state of the chat the window shows, with the costs of its subagents, which their
 * frames do not carry.
 */
export async function loadRunState(dataUrl: string, id: string): Promise<RunState> {
  return readRunState(await readData<unknown>(dataUrl, dataKey(DATA_RUN_STATE, id)))
}

/**
 * Command that sends a message; one without a chat creates it. Must match `ChatControl#CMD_SEND`.
 */
export const CMD_SEND = 'send'

/**
 * Command that drops a turn and sends the edited message in its place. Must match
 * `ChatControl#CMD_EDIT_SEND`.
 */
export const CMD_EDIT_SEND = 'editSend'

/** Command that answers the last message again. Must match `ChatControl#CMD_REGENERATE`. */
export const CMD_REGENERATE = 'regenerate'

/** Command that takes a file off the message. Must match `ChatControl#CMD_REMOVE_ATTACHMENT`. */
export const CMD_REMOVE_ATTACHMENT = 'removeAttachment'

/** Argument: the message. Must match `ChatControl#ARG_TEXT`. */
export const ARG_TEXT = 'text'

/**
 * Argument: the identifiers of the files of an edited message that stay; without it, all stay. Must
 * match `ChatControl#ARG_KEEP_FILES`.
 */
export const ARG_KEEP_FILES = 'keepFiles'

/** Argument: the agent of the turn. Must match `ChatControl#ARG_AGENT`. */
export const ARG_AGENT = 'agent'

/** Argument: the model of the turn. Must match `ChatControl#ARG_MODEL`. */
export const ARG_MODEL = 'model'

/** Argument: whether the MCP servers replace the agent's own. Must match `ChatControl#ARG_MCP_OVERRIDE`. */
export const ARG_MCP_OVERRIDE = 'mcpOverride'

/** Argument: the MCP servers of the turn. Must match `ChatControl#ARG_MCP_SERVERS`. */
export const ARG_MCP_SERVERS = 'mcpServers'

/** Argument: how hard the model may think. Must match `ChatControl#ARG_EFFORT`. */
export const ARG_EFFORT = 'effort'

/** Argument: the auto-approve switch at the send. Must match `ChatControl#ARG_APPROVAL_MODE`. */
export const ARG_APPROVAL_MODE = 'approvalMode'

/** Argument: the first turn an edit drops. Must match `ChatControl#ARG_FROM_TURN`. */
export const ARG_FROM_TURN = 'fromTurn'

/** Argument: the id of an attached file. Must match `ChatControl#ARG_ATTACHMENT_ID`. */
export const ARG_ATTACHMENT_ID = 'attachmentId'

/**
 * Field of the answer: what became of the request. Must match `ChatSendReply.status` (chat
 * `messages.proto`).
 */
export const FIELD_STATUS = 'status'

/** Field of the answer: why it was refused. Must match `ChatSendReply.reason` (chat `messages.proto`). */
export const FIELD_REASON = 'reason'

/**
 * Field of the answer: the chat the message went to. Must match `ChatSendReply.sessionId` (chat
 * `messages.proto`).
 */
export const FIELD_SESSION_ID = 'sessionId'

/**
 * Field of the answer: the title of the chat the send created. Must match `ChatSendReply.title`
 * (chat `messages.proto`).
 */
export const FIELD_TITLE = 'title'

/**
 * Field of the answer: what that chat supports. Must match `ChatSendReply.features` (chat
 * `messages.proto`).
 */
export const FIELD_FEATURES = 'features'

/**
 * Field of the answer: how many turns went. Must match `ChatSendReply.removedTurns` (chat
 * `messages.proto`).
 */
export const FIELD_REMOVED_TURNS = 'removedTurns'

/** Field of a send's answer: the stored files of the message. Must match `ChatSendReply.files`. */
export const FIELD_FILES = 'files'

/** Field of the answer: the message sent again. Must match `ChatSendReply.text` (chat `messages.proto`). */
export const FIELD_TEXT = 'text'

/** Status: the message went. Must match `ChatControl#STATUS_PROCESSING`. */
export const STATUS_PROCESSING = 'processing'

/** Status: the chat is answering something else. Must match `ChatControl#STATUS_BUSY`. */
export const STATUS_BUSY = 'busy'

/** Status: the account may not make the request. Must match `ChatControl#STATUS_FORBIDDEN`. */
export const STATUS_FORBIDDEN = 'forbidden'

/**
 * Status: the request names something that does not exist - an agent or a model, with a sentence that
 * says so, or a chat, without one. Must match `ChatControl#STATUS_NOT_FOUND`.
 */
export const STATUS_NOT_FOUND = 'notFound'

/** Status: no room for the run right now. Must match `ChatControl#STATUS_REJECTED`. */
export const STATUS_REJECTED = 'rejected'

/** Name of the multipart part of an uploaded file. Must match `UploadSupport#FILE_PART`. */
const UPLOAD_FILE_PART = 'file'

/**
 * Name of the multipart part naming the chat an upload attaches its files in. Must match
 * `ChatControl#UPLOAD_SESSION_PART`.
 */
const UPLOAD_SESSION_PART = 'sessionId'

/**
 * The {@link ARG_SESSION_ID} of a conversation not stored yet, which has no id: the server reads a
 * blank id as none (`ChatControl#blankToNull`).
 */
export const NEW_CONVERSATION = ''

/**
 * Command that reports the whole text standing unsent in the composer. Must match
 * `ChatControl#CMD_SET_DRAFT`; takes {@link ARG_TEXT} and {@link ARG_KEY}.
 */
export const CMD_SET_DRAFT = 'setDraft'

/**
 * Argument of {@link CMD_SET_DRAFT}: the key of the conversation the text was written in, the `key`
 * of its snapshot. The server ignores a report for a conversation the control no longer shows. Must
 * match `ChatControl#ARG_KEY`.
 */
export const ARG_KEY = 'key'

/**
 * Name of the frame of the account's unsent text and files after the text changed in another place
 * showing the conversation. Must match `ConversationFrames#DRAFT`.
 */
export const FRAME_DRAFT = 'draft'

/**
 * Name of the frame of the account's unsent text and files after the files changed; its text is not
 * applied. Must match `ConversationFrames#DRAFT_FILES`.
 */
export const FRAME_DRAFT_FILES = 'draft_files'

/** The account's unsent text and files in a conversation (`DraftEvent` of chat `messages.proto`). */
export interface DraftEvent {
  text: string
  attachments: DraftAttachment[]
}

/** Reads the payload of a {@link FRAME_DRAFT} or {@link FRAME_DRAFT_FILES} frame. */
export function readDraftEvent(data: unknown): DraftEvent {
  const raw = data != null && typeof data === 'object' ? (data as Record<string, unknown>) : {}
  return {
    text: typeof raw.text === 'string' ? raw.text : '',
    attachments: readDraftAttachments(raw.attachments) ?? [],
  }
}

/** A send the chat refused because it is answering something else. */
export class BusyError extends TurnError {
  constructor(sessionId: string = '') {
    super(STATUS_BUSY, sessionId)
    this.name = 'BusyError'
  }
}

/** The settings of a turn, as the composer shows them at the send. */
export interface TurnSettings {
  agent?: string
  model?: string
  mcpOverride: boolean
  mcpServers: string[]
  /** How hard the model may think for this turn; omitted keeps the agent's assignment. */
  effort?: string
}

/** What a send names besides its settings. */
export interface SendRequest extends TurnSettings {
  text: string
  /** The chat to send into; empty creates one. */
  sessionId: string
  /** The position of the auto-approve switch at the send; the turn runs with it. */
  approvalMode?: 'AUTO_APPROVE' | 'MANUAL'
}

/** What a message that went answers. */
export interface TurnAnswer {
  /** The chat the message went to; for a send that created it, the new chat. */
  sessionId: string
  /** The title of the chat the send created; empty for a message that went to an existing chat. */
  title: string
  /** Which functions beyond sending that chat supports. */
  features?: Partial<ConversationFeatures>
  /** How many turns an edit or a regenerate dropped. */
  removedTurns: number
  /** The message a regenerate sent again. */
  text: string
  /** The stored files of the message. */
  files: MessageFile[]
}

function settingsArgs(settings: TurnSettings): Record<string, unknown> {
  return {
    [ARG_AGENT]: settings.agent,
    [ARG_MODEL]: settings.model,
    [ARG_MCP_OVERRIDE]: settings.mcpOverride,
    [ARG_MCP_SERVERS]: settings.mcpServers,
    [ARG_EFFORT]: settings.effort,
  }
}

/**
 * Sends a turn command and reads its answer.
 *
 * @throws ForbiddenError for a request the account may not make, or that names an agent or a model
 *         that does not exist, with the server's sentence;
 *         RefusedError when there is no room for the run right now; BusyError while the chat answers
 *         something else; a TurnError for anything else that did not send the message. Each names
 *         the chat the command leaves open, if any.
 */
async function turn(command: ChatCommand, name: string, args: Record<string, unknown>): Promise<TurnAnswer> {
  const answer = await command(name, args)
  const status = answer?.[FIELD_STATUS]
  const reason = typeof answer?.[FIELD_REASON] === 'string' ? (answer[FIELD_REASON] as string) : ''
  const sessionId = answer?.[FIELD_SESSION_ID]
  const kept = typeof sessionId === 'string' ? sessionId : ''
  if (status === STATUS_FORBIDDEN || (status === STATUS_NOT_FOUND && reason)) throw new ForbiddenError(reason, kept)
  if (status === STATUS_REJECTED) throw new RefusedError(reason, kept)
  if (status === STATUS_BUSY) throw new BusyError(kept)
  if (status !== STATUS_PROCESSING) throw new TurnError(typeof status === 'string' ? status : `${name} failed`, kept)
  const removed = answer?.[FIELD_REMOVED_TURNS]
  const text = answer?.[FIELD_TEXT]
  const title = answer?.[FIELD_TITLE]
  return {
    sessionId: kept,
    title: typeof title === 'string' ? title : '',
    features: (answer?.[FIELD_FEATURES] ?? undefined) as Partial<ConversationFeatures> | undefined,
    removedTurns: typeof removed === 'number' ? removed : 0,
    text: typeof text === 'string' ? text : '',
    files: readMessageFiles(answer?.[FIELD_FILES]),
  }
}

/** A list of `MessageFileDto` (chat `messages.proto`); empty for anything that is no list. */
export function readMessageFiles(data: unknown): MessageFile[] {
  return records(data)
    .map(readMessageFile)
    .filter((item) => item.fileId !== '')
}

function readMessageFile(item: Record<string, unknown>) {
  return {
    fileId: String(item.fileId ?? ''),
    name: String(item.name ?? ''),
    mediaType: String(item.mediaType ?? ''),
    size: Number(item.size ?? 0),
  }
}

/** The objects of a decoded list; empty for anything that is no list. */
function records(data: unknown): Record<string, unknown>[] {
  if (!Array.isArray(data)) return []
  return data.filter((item): item is Record<string, unknown> => item != null && typeof item === 'object')
}

/** An `ApprovalPreviewDto` (chat `messages.proto`); `undefined` when the server sent none. */
export function readApprovalPreview(data: unknown): ApprovalPreview | undefined {
  if (data == null || typeof data !== 'object') return undefined
  const raw = data as { title?: unknown; fields?: unknown; files?: unknown; staysInside?: unknown }
  return {
    title: String(raw.title ?? ''),
    fields: records(raw.fields).map((item) => ({ label: String(item.label ?? ''), text: String(item.text ?? '') })),
    files: records(raw.files).map((item) => {
      const { fileId, ...file } = readMessageFile((item.file ?? {}) as Record<string, unknown>)
      // A file that is not stored in the conversation has no id, and nothing to open.
      return { file: fileId ? { ...file, fileId } : file, note: String(item.note ?? '') }
    }),
    ...(raw.staysInside === true ? { staysInside: true } : {}),
  }
}

/**
 * Sends a message, with the files attached to it on the server; a request without a chat creates
 * one and answers with its id and its title.
 */
export function sendMessage(command: ChatCommand, request: SendRequest): Promise<TurnAnswer> {
  return turn(command, CMD_SEND, {
    [ARG_TEXT]: request.text,
    [ARG_SESSION_ID]: request.sessionId,
    [ARG_APPROVAL_MODE]: request.approvalMode,
    ...settingsArgs(request),
  })
}

/**
 * Drops turn `fromTurn` and everything after it and sends the edited message in its place, in one
 * command: nothing is dropped from an edit that is refused.
 *
 * @param keepFiles The identifiers of the files of the message that stay; `undefined` keeps all.
 */
export function editSend(
  command: ChatCommand,
  fromTurn: number,
  request: SendRequest,
  keepFiles?: string[],
): Promise<TurnAnswer> {
  return turn(command, CMD_EDIT_SEND, {
    [ARG_TEXT]: request.text,
    ...(keepFiles ? { [ARG_KEEP_FILES]: keepFiles } : {}),
    [ARG_SESSION_ID]: request.sessionId,
    [ARG_FROM_TURN]: fromTurn,
    [ARG_APPROVAL_MODE]: request.approvalMode,
    ...settingsArgs(request),
  })
}

/**
 * Asks for the last answer again.
 *
 * The previous turn is removed server side before the same message is sent once more, so the new
 * answer takes the old one's place instead of following it.
 */
export function regenerate(command: ChatCommand, sessionId: string, settings: TurnSettings): Promise<TurnAnswer> {
  return turn(command, CMD_REGENERATE, { [ARG_SESSION_ID]: sessionId, ...settingsArgs(settings) })
}

/** Takes a file off the message being written in the given chat (`null` for a chat not yet created). */
export async function removeAttachment(command: ChatCommand, id: string, sessionId: string | null): Promise<void> {
  await command(CMD_REMOVE_ATTACHMENT, { [ARG_ATTACHMENT_ID]: id, [ARG_SESSION_ID]: sessionId ?? NEW_CONVERSATION })
}

/** An upload to a chat control (`useTLUpload`). */
export type ChatUpload = (formData: FormData) => Promise<CommandResponse | undefined>

/**
 * Uploads files to be attached to the message being written in the given chat (`null` for a chat
 * not yet created); every place of the account showing the conversation hears of them as a
 * {@link FRAME_DRAFT_FILES} frame.
 *
 * @returns why files were not attached, one sentence each; empty when all of them were.
 * @throws when the upload did not reach the server.
 */
export async function uploadAttachments(
  upload: ChatUpload,
  files: File[],
  sessionId: string | null,
): Promise<string[]> {
  if (files.length === 0) return []
  const form = new FormData()
  form.append(UPLOAD_SESSION_PART, sessionId ?? NEW_CONVERSATION)
  for (const file of files) form.append(UPLOAD_FILE_PART, file, file.name)
  const answer = await upload(form)
  if (!answer) throw new Error('upload failed')
  const reasons = answer[FIELD_REASON]
  return Array.isArray(reasons) ? reasons.filter((reason): reason is string => typeof reason === 'string') : []
}

/** A list of `DraftAttachmentDto` (chat `messages.proto`); `undefined` for anything that is no list. */
export function readDraftAttachments(data: unknown): DraftAttachment[] | undefined {
  if (!Array.isArray(data)) return undefined
  return data
    .filter((item): item is Record<string, unknown> => item != null && typeof item === 'object')
    .map((item) => ({
      id: String(item.id ?? ''),
      fileName: String(item.fileName ?? ''),
      mimeType: String(item.mimeType ?? ''),
      size: Number(item.size ?? 0),
    }))
    .filter((item) => item.id !== '')
}

/** One human-in-the-loop request waiting for this user, as the `run_state` frame lists it. */
export interface PendingInteraction {
  requestId: string
  /** `approval`, `question`, `choice`, `sign_in` or `elicitation`. */
  type: string
  /** Short label; for an approval the tool's name. */
  header: string
  /** For an approval the display reason. */
  prompt: string
  /** For an approval the tool call's argument JSON. */
  payload: string
  /**
   * For an approval still being waited on, the tool's mode - what the card's sentence is phrased
   * from, so a recovered card reads in the user's language as the live one does. Empty otherwise.
   */
  toolMode: string
  /**
   * For an approval still being waited on, what the call changes, in the user's language and
   * naming objects by their labels. Empty when the tool's commit message is the same for every call.
   */
  summary: string
  /**
   * For an approval still being waited on, whether its tool asks at every call: a recovered card then
   * offers no approval for the whole chat, as the live one.
   */
  confirmEveryCall: boolean
  /** For an approval still being waited on, what the call will send; unset without such a statement. */
  preview?: ApprovalPreview
  /**
   * For a question of type `choice`, whether it takes more than one answer. Read off the waiting
   * run, like `toolMode`: a rebuilt card that turned a multi-select question into a single-select
   * one would ask something the agent did not (#466).
   */
  multiSelect: boolean
  /** For a question of type `choice`, the options to offer, in the order the agent gave them. */
  options: InteractionOption[]
  /** For a request of type `sign_in`, what its card shows. */
  signIn?: SignInPrompt
  /** For a request of type `elicitation`, what the service asks. */
  elicitation?: ElicitationPrompt
  sessionId: string
  /** How long the requester is still waiting; zero or less means nobody is listening any more. */
  remainingMs: number
  /** The background subagent that asks, read off the store it waits in; absent or empty otherwise. */
  askedBySubagentId?: string
  /** The agent the asking subagent runs. */
  askedByAgent?: string
}

/**
 * The run of the open chat as the server sees it now: the `run_state` frame, which the server sends
 * when the stream is attached and again on `refreshRunState` (`RunStateFrame` on the server).
 *
 * The stream replays nothing, so this is what lets a reloaded page say that the agent is still
 * working, show the progress it has made, put a waiting approval or question back in front of the
 * user instead of a composer that is locked for no visible reason, and list the background
 * subagents with what they spend from.
 */
export interface RunState {
  /** The chat this state is about; empty while the window shows no saved chat. */
  sessionId: string
  /** Whether the chat's agent is still working, in this window or another one of the account. */
  processing: boolean
  /** The run's task list, in the format the `task_update` frame carries; empty when there is none. */
  tasksJson: string
  /** The approvals and questions of this chat waiting for this user. */
  interactions: PendingInteraction[]
  subagents: SubagentActivity[]
  /** The budget the subagents share; absent when no subagent's run is bounded. */
  budget?: SubagentBudget
  /** Where the chat's run waits for a free worker; absent when it does not wait. */
  waiting?: RunWaiting
}

/**
 * Name of the frame that says where a send's run waits for a free worker, or that it no longer
 * does. Must match `ConversationFrames#RUN_WAITING`.
 */
export const FRAME_RUN_WAITING = 'run_waiting'

/**
 * The frame that brings a message that was sent, ahead of its run. Must match
 * `ConversationFrames#MESSAGE_SENT`.
 */
export const FRAME_MESSAGE_SENT = 'message_sent'

/** Where a send's run waits for a free worker, as its {@link FRAME_RUN_WAITING} frame states it. */
export interface RunWaiting {
  /** The chat whose run waits. */
  sessionId: string
  /** The run's place in the queue, counted from 1; 0 once it no longer waits. */
  position: number
  /** The notice line the server worded for the user; empty when the run no longer waits. */
  text: string
}

/** Reads a {@link FRAME_RUN_WAITING} frame, or the `waiting` part of a `run_state` frame. */
export function readRunWaiting(data: unknown): RunWaiting {
  const raw = (data ?? {}) as Partial<RunWaiting>
  return {
    sessionId: raw.sessionId ?? '',
    position: typeof raw.position === 'number' ? raw.position : 0,
    text: raw.text ?? '',
  }
}

/** The payload of a `run_state` frame, with a default for every field the server left out. */
export function readRunState(data: unknown): RunState {
  const raw = (data ?? {}) as {
    sessionId?: string
    processing?: boolean
    tasksJson?: string
    interactions?: Partial<PendingInteraction>[]
    subagents?: SubagentActivity[]
    budget?: SubagentBudget
    waiting?: Partial<RunWaiting>
  }
  return {
    sessionId: raw.sessionId ?? '',
    processing: raw.processing === true,
    tasksJson: raw.tasksJson ?? '',
    interactions: (raw.interactions ?? []).map((item) => ({
      requestId: item.requestId ?? '',
      type: item.type ?? '',
      header: item.header ?? '',
      prompt: item.prompt ?? '',
      payload: item.payload ?? '',
      toolMode: item.toolMode ?? '',
      summary: item.summary ?? '',
      confirmEveryCall: item.confirmEveryCall === true,
      preview: readApprovalPreview(item.preview),
      multiSelect: item.multiSelect === true,
      options: item.options ?? [],
      signIn: readSignIn(item.signIn),
      elicitation: readElicitation(item.elicitation),
      sessionId: item.sessionId ?? '',
      remainingMs: typeof item.remainingMs === 'number' ? item.remainingMs : 0,
      askedBySubagentId: item.askedBySubagentId ?? '',
      askedByAgent: item.askedByAgent ?? '',
    })),
    // The job ends DONE whatever stopped its run; a stop at a limit reads as such (#786).
    subagents: (raw.subagents ?? []).map((item) =>
      item.status === 'DONE' ? { ...item, status: completedStatus(item.stopReason) } : item,
    ),
    budget: raw.budget ?? undefined,
    waiting: raw.waiting ? readRunWaiting(raw.waiting) : undefined,
  }
}

/** Command that stops the run of a chat. Must match `ChatControl#CMD_CANCEL`. */
export const CMD_CANCEL = 'cancel'

/** Command that answers an approval or a question. Must match `ChatControl#CMD_RESPOND`. */
export const CMD_RESPOND = 'respond'

/** Command that signs in at a service with a token or a password. Must match `ChatControl#CMD_SIGN_IN`. */
export const CMD_SIGN_IN = 'signIn'

/**
 * Command that starts a sign-in at the page of a service (OAuth). Must match
 * `ChatControl#CMD_START_SIGN_IN`.
 */
export const CMD_START_SIGN_IN = 'startSignIn'

/** Command that answers a question of a service. Must match `ChatControl#CMD_ANSWER_ELICITATION`. */
export const CMD_ANSWER_ELICITATION = 'answerElicitation'

/** Command that switches auto-approve. Must match `ChatControl#CMD_SET_APPROVAL_MODE`. */
export const CMD_SET_APPROVAL_MODE = 'setApprovalMode'

/** Command that rates an answer. Must match `ChatControl#CMD_RATE`. */
export const CMD_RATE = 'rate'

/** Command that starts improving a draft. Must match `ChatControl#CMD_IMPROVE_PROMPT`. */
export const CMD_IMPROVE_PROMPT = 'improvePrompt'

/** Command that cancels an improvement. Must match `ChatControl#CMD_CANCEL_PROMPT_IMPROVEMENT`. */
export const CMD_CANCEL_PROMPT_IMPROVEMENT = 'cancelPromptImprovement'

/** Command that writes to a subagent. Must match `ChatControl#CMD_MESSAGE_SUBAGENT`. */
export const CMD_MESSAGE_SUBAGENT = 'messageSubagent'

/** Command that stops a subagent. Must match `ChatControl#CMD_CANCEL_SUBAGENT`. */
export const CMD_CANCEL_SUBAGENT = 'cancelSubagent'

/** Argument: the id of an approval, a question or an improvement. Must match `ChatControl#ARG_REQUEST_ID`. */
export const ARG_REQUEST_ID = 'requestId'

/** Argument: the decision or the answer. Must match `ChatControl#ARG_RESPONSE`. */
export const ARG_RESPONSE = 'response'

/** Argument: what the user entered, by the names of the fields. Must match `ChatControl#ARG_VALUES`. */
export const ARG_VALUES = 'values'

/** Argument: the account at the service of a sign-in. Must match `ChatControl#ARG_ACCOUNT`. */
export const ARG_ACCOUNT = 'account'

/** Argument: the shared account of a sign-in. Must match `ChatControl#ARG_SHARED_ACCOUNT`. */
export const ARG_SHARED_ACCOUNT = 'sharedAccount'

/** Argument: the token or the password of a sign-in. Must match `ChatControl#ARG_SECRET`. */
export const ARG_SECRET = 'secret'

/** Argument: why a tool call was denied. Must match `ChatControl#ARG_COMMENT`. */
export const ARG_COMMENT = 'comment'

/** Argument: what the user typed for a choice question. Must match `ChatControl#ARG_OWN_WORDS`. */
export const ARG_OWN_WORDS = 'ownWords'

/** Argument: an approval mode. Must match `ChatControl#ARG_MODE`. */
export const ARG_MODE = 'mode'

/** Argument: the turn whose answer is rated. Must match `ChatControl#ARG_TURN_INDEX`. */
export const ARG_TURN_INDEX = 'turnIndex'

/** Argument: the rating. Must match `ChatControl#ARG_RATING`. */
export const ARG_RATING = 'rating'

/** Argument: the note of a rating. Must match `ChatControl#ARG_NOTE`. */
export const ARG_NOTE = 'note'

/** Argument: the draft to improve. Must match `ChatControl#ARG_DRAFT`. */
export const ARG_DRAFT = 'draft'

/** Argument: the subagent's id. Must match `ChatControl#ARG_SUBAGENT_ID`. */
export const ARG_SUBAGENT_ID = 'subagentId'

/** Argument: the lead's call that started a subagent. Must match `ChatControl#ARG_PARENT_TOOL_CALL_ID`. */
export const ARG_PARENT_TOOL_CALL_ID = 'parentToolCallId'

/**
 * Field of the answer: whether something was stopped. Must match `CancelReply.cancelled` (chat
 * `messages.proto`).
 */
export const FIELD_CANCELLED = 'cancelled'

/**
 * Field of the answer: the id of a message to a subagent. Must match
 * `SubagentMessageReply.messageId` (chat `messages.proto`).
 */
export const FIELD_MESSAGE_ID = 'messageId'

/** Status: done. Must match `ChatControl#STATUS_OK`. */
export const STATUS_OK = 'ok'

/** Status: no run of the account waits for the request. Must match `ChatControl#STATUS_IGNORED`. */
export const STATUS_IGNORED = 'ignored'

/** Status: the improvement runs. Must match `ChatControl#STATUS_STARTED`. */
export const STATUS_STARTED = 'started'

/** Status: the request could not be carried out; trying again later may work. Must match `ChatControl#STATUS_ERROR`. */
export const STATUS_ERROR = 'error'

/** The position of the auto-approve switch. Must match the `ApprovalMode` names. */
export type ApprovalModeName = 'AUTO_APPROVE' | 'MANUAL'

/** The status of an answer, or `undefined` when the command did not reach the server. */
function statusOf(answer: CommandResponse | undefined): unknown {
  return answer?.[FIELD_STATUS]
}

/**
 * Stops the run of the given chat.
 *
 * The chat is named rather than left to the server, so the stop reaches the run wherever it is:
 * the run's state hangs on the window that started it, and a second tab or a reloaded page is a
 * different window (issue #465). A stop without a chat stops whatever this conversation is running.
 */
export async function cancelRun(command: ChatCommand, sessionId?: string | null): Promise<void> {
  await command(CMD_CANCEL, { [ARG_SESSION_ID]: sessionId ?? '' })
}

/** The user's answer to an approval or a question. */
export interface InteractionAnswer {
  requestId: string
  /** `APPROVED`, `APPROVED_FOR_SESSION`, `REJECTED`, or the answer to a question. */
  response: string
  /** Why a tool call was denied. */
  comment?: string
  /** What the user typed for a choice question, beside the options picked. */
  ownWords?: string
}

/**
 * Answers an approval or a question a run of the account waits for, whichever window started it.
 * An answer nothing waits for any more is no failure: the request was answered in another place, or
 * its run has ended.
 *
 * @returns whether a run took the answer.
 * @throws when the answer did not reach the server.
 */
export async function respond(command: ChatCommand, answer: InteractionAnswer): Promise<boolean> {
  const reply = await command(CMD_RESPOND, {
    [ARG_REQUEST_ID]: answer.requestId,
    [ARG_RESPONSE]: answer.response,
    [ARG_COMMENT]: answer.comment,
    [ARG_OWN_WORDS]: answer.ownWords,
  })
  const status = statusOf(reply)
  if (status !== STATUS_OK && status !== STATUS_IGNORED) throw new Error('respond failed')
  return status === STATUS_OK
}

/**
 * The answer that cancels a sign-in. The server cancels a sign-in whatever the answer says; this
 * one says what the user meant.
 */
export const SIGN_IN_CANCELLED = 'cancelled'

/**
 * How a sign-in with a token or a password ended: `signed_in` once the service accepted it and the
 * run goes on, `rejected` when the service refused it, `failed` when the service could not be
 * asked, and `gone` when no run waits for the sign-in any more.
 */
export type SignInOutcome = 'signed_in' | 'rejected' | 'failed' | 'gone'

/** The arguments that name the account, for a service that takes several accounts of the user. */
function ofAccount(account: SignInAccount | undefined): Record<string, string> {
  if (account === undefined) return {}
  return { [ARG_ACCOUNT]: account.user, ...(account.shared ? { [ARG_SHARED_ACCOUNT]: account.shared } : {}) }
}

/**
 * Signs in at the service a waiting run asked for, with the token or the password the user
 * entered. It goes to the server in this one command and nowhere else.
 *
 * @param account the account at the service, for a service that takes several.
 * @throws when the command did not reach the server.
 */
export async function signIn(
  command: ChatCommand,
  requestId: string,
  secret: string,
  account?: SignInAccount,
): Promise<SignInOutcome> {
  const reply = await command(CMD_SIGN_IN, { [ARG_REQUEST_ID]: requestId, [ARG_SECRET]: secret, ...ofAccount(account) })
  switch (statusOf(reply)) {
    case STATUS_OK:
      return 'signed_in'
    case STATUS_REJECTED:
      return 'rejected'
    case STATUS_ERROR:
      return 'failed'
    case STATUS_IGNORED:
      return 'gone'
    default:
      throw new Error('sign-in failed')
  }
}

/** Reply field: the address of the page of a service. Must match `SignInStartReply#url`. */
export const FIELD_URL = 'url'

/**
 * How the start of a sign-in at the page of a service ended: `started` with the address of that
 * page, `failed` with the sentence that says why (empty when the server gave none), and `gone` when
 * no run waits for the sign-in any more.
 */
export type SignInStart = { kind: 'started'; url: string } | { kind: 'failed'; reason: string } | { kind: 'gone' }

/**
 * Starts the sign-in at the page of the service a waiting run asked for. The address holds the
 * state of the login: the caller opens it and keeps it nowhere else, not in the store and not in
 * the page.
 *
 * @param account the account at the service, for a service that takes several.
 * @throws when the command did not reach the server.
 */
export async function startSignIn(command: ChatCommand, requestId: string, account?: SignInAccount): Promise<SignInStart> {
  const reply = await command(CMD_START_SIGN_IN, { [ARG_REQUEST_ID]: requestId, ...ofAccount(account) })
  const text = (key: string) => (typeof reply?.[key] === 'string' ? (reply[key] as string) : '')
  switch (statusOf(reply)) {
    case STATUS_OK: {
      const url = text(FIELD_URL)
      if (!url) throw new Error('sign-in page missing')
      return { kind: 'started', url }
    }
    case STATUS_ERROR:
      return { kind: 'failed', reason: text(FIELD_REASON) }
    case STATUS_IGNORED:
      return { kind: 'gone' }
    default:
      throw new Error('sign-in start failed')
  }
}

/** The user answered a question of a service. Must match `ElicitationRequest#ACCEPTED`. */
export const ELICITATION_ACCEPTED = 'accepted'

/** The user does not want what a service asks for. Must match `ElicitationRequest#DECLINED`. */
export const ELICITATION_DECLINED = 'declined'

/** The user closed a question of a service. Must match `AccountRuns#ELICITATION_CANCELLED`. */
export const ELICITATION_CANCELLED = 'cancelled'

/** How the user decides about a question of a service. */
export type ElicitationResponse =
  | typeof ELICITATION_ACCEPTED
  | typeof ELICITATION_DECLINED
  | typeof ELICITATION_CANCELLED

/** What the user entered, by the names of the fields. */
export type ElicitationValues = Record<string, string | boolean | string[]>

/** Reply field: what is wrong with the values. Must match `ElicitationReply#problems`. */
export const FIELD_PROBLEMS = 'problems'

/**
 * What came of the answer to a question of a service: `answered` when the run took it, `rejected`
 * with a sentence for each field whose value is no answer, and `gone` when no run waits for it any
 * more.
 */
export type ElicitationOutcome =
  | { kind: 'answered' }
  | { kind: 'rejected'; problems: Record<string, string> }
  | { kind: 'gone' }

/**
 * Answers a question of a service. What the user entered goes to the server in this one command and
 * nowhere else.
 *
 * @throws when the command did not reach the server.
 */
export async function answerElicitation(
  command: ChatCommand,
  requestId: string,
  response: ElicitationResponse,
  values?: ElicitationValues,
): Promise<ElicitationOutcome> {
  const reply = await command(CMD_ANSWER_ELICITATION, {
    [ARG_REQUEST_ID]: requestId,
    [ARG_RESPONSE]: response,
    ...(values ? { [ARG_VALUES]: values } : {}),
  })
  switch (statusOf(reply)) {
    case STATUS_OK:
      return { kind: 'answered' }
    case STATUS_REJECTED: {
      const problems = Object.entries((reply?.[FIELD_PROBLEMS] ?? {}) as Record<string, unknown>)
      return { kind: 'rejected', problems: Object.fromEntries(problems.map(([name, text]) => [name, String(text)])) }
    }
    case STATUS_IGNORED:
      return { kind: 'gone' }
    default:
      throw new Error('answer failed')
  }
}

const ELICITATION_KINDS: readonly string[] = [
  'text', 'number', 'integer', 'boolean', 'choice', 'choices',
] satisfies ElicitationKind[]

/** Reads the `elicitation` part of an interaction, `undefined` for an interaction that has none. */
export function readElicitation(data: unknown): ElicitationPrompt | undefined {
  if (data == null || typeof data !== 'object') return undefined
  const raw = data as Partial<Record<keyof ElicitationPrompt, unknown>>
  const text = (value: unknown) => (typeof value === 'string' ? value : '')
  return {
    server: text(raw.server),
    label: text(raw.label) || text(raw.server),
    url: text(raw.url),
    fields: records(raw.fields).map((field): ElicitationField => {
      const kind = text(field.kind)
      return {
        name: text(field.name),
        title: text(field.title) || text(field.name),
        description: text(field.description),
        kind: ELICITATION_KINDS.includes(kind) ? (kind as ElicitationKind) : 'text',
        required: field.required === true,
        format: text(field.format),
        min: text(field.min),
        max: text(field.max),
        options: records(field.options).map((option) => ({ value: text(option.value), label: text(option.label) })),
        defaults: Array.isArray(field.defaults) ? field.defaults.map(String) : [],
      }
    }),
  }
}

/** Reads the `signIn` part of an interaction, `undefined` for an interaction that has none. */
export function readSignIn(data: unknown): SignInPrompt | undefined {
  if (data == null || typeof data !== 'object') return undefined
  const raw = data as Partial<Record<keyof SignInPrompt, unknown>>
  const text = (value: unknown) => (typeof value === 'string' ? value : '')
  return {
    service: text(raw.service),
    label: text(raw.label) || text(raw.service),
    method: text(raw.method),
    hint: text(raw.hint),
    agent: text(raw.agent),
    multipleAccounts: raw.multipleAccounts === true,
    sharedAccounts: raw.sharedAccounts === true,
    account: text(raw.account),
  }
}

/**
 * Starts improving a draft; the result arrives as transient state of the element's control
 * (`STATE_PROMPT_IMPROVED` of `conversation-frames.ts`) naming `requestId`.
 *
 * @throws RefusedError when there is no room for the run right now, with the server's sentence;
 *         an Error when the improvement was not started.
 */
export async function startPromptImprovement(command: ChatCommand, draft: string, requestId: string): Promise<void> {
  const answer = await command(CMD_IMPROVE_PROMPT, { [ARG_DRAFT]: draft, [ARG_REQUEST_ID]: requestId })
  const status = statusOf(answer)
  if (status === STATUS_STARTED) return
  const reason = typeof answer?.[FIELD_REASON] === 'string' ? (answer[FIELD_REASON] as string) : ''
  if (status === STATUS_REJECTED) throw new RefusedError(reason)
  if (status === STATUS_FORBIDDEN) throw new ForbiddenError(reason)
  throw new Error('improve prompt failed')
}

/** Cancels the improvement `requestId` names. */
export async function cancelPromptImprovement(command: ChatCommand, requestId: string): Promise<void> {
  await command(CMD_CANCEL_PROMPT_IMPROVEMENT, { [ARG_REQUEST_ID]: requestId })
}

/** The result of an improvement, as the control states it. */
export interface PromptImproved {
  requestId: string
  /** `completed`, `cancelled`, `stale`, `error` or `forbidden`. */
  status: string
  /** The improved draft; empty unless `completed`. */
  improvedText: string
  /** Why the improvement was refused, a sentence for the user; empty unless it was. */
  reason: string
}

/** Reads the result of an improvement. */
export function readPromptImproved(data: unknown): PromptImproved | undefined {
  if (data == null || typeof data !== 'object') return undefined
  const raw = data as Record<string, unknown>
  if (typeof raw.requestId !== 'string' || !raw.requestId) return undefined
  return {
    requestId: raw.requestId,
    status: typeof raw.status === 'string' ? raw.status : '',
    improvedText: typeof raw.improvedText === 'string' ? raw.improvedText : '',
    reason: typeof raw.reason === 'string' ? raw.reason : '',
  }
}

/**
 * Turns "auto-approve" on or off. The server stores the mode as the person's last choice, which a
 * new chat starts with, and with the chat `sessionId` names; it tells the account's other windows
 * showing that chat (#658). A conversation that has no chat yet passes `null` and names the mode with
 * the send that creates the chat (`sendMessage`).
 *
 * @throws when the switch was not stored.
 */
export async function setApprovalMode(
  command: ChatCommand,
  mode: ApprovalModeName,
  sessionId: string | null,
): Promise<void> {
  const answer = await command(
    CMD_SET_APPROVAL_MODE,
    sessionId ? { [ARG_MODE]: mode, [ARG_SESSION_ID]: sessionId } : { [ARG_MODE]: mode },
  )
  if (statusOf(answer) !== STATUS_OK) throw new Error('approval mode not stored')
}

/**
 * Records, changes or withdraws what the user thought of one answer.
 *
 * @throws when the rating was not stored.
 */
export async function rateAnswer(
  command: ChatCommand,
  sessionId: string,
  turnIndex: number,
  rating: Rating,
  note?: string,
): Promise<void> {
  const answer = await command(CMD_RATE, {
    [ARG_SESSION_ID]: sessionId,
    [ARG_TURN_INDEX]: turnIndex,
    [ARG_RATING]: rating ?? '',
    [ARG_NOTE]: note ?? '',
  })
  if (statusOf(answer) !== STATUS_OK) throw new Error('rating not stored')
}

/**
 * Stops one background subagent of the given chat, whichever window of the account started it.
 *
 * @param parentToolCallId The lead's call that started it, which tells it from a namesake.
 * @throws when the stop did not reach the server.
 */
export async function cancelSubagent(
  command: ChatCommand,
  id: string,
  sessionId: string | null,
  parentToolCallId?: string,
): Promise<void> {
  const answer = await command(CMD_CANCEL_SUBAGENT, {
    [ARG_SUBAGENT_ID]: id,
    [ARG_SESSION_ID]: sessionId ?? '',
    [ARG_PARENT_TOOL_CALL_ID]: parentToolCallId ?? '',
  })
  if (!answer) throw new Error('cancel subagent failed')
}

/**
 * What the server answered a message the user wrote to a subagent: `sent` - it reads it at the start
 * of its next turn; `ended` - it has ended and reads no more; `unknown` - no such subagent in this
 * account's chat; `empty` - there was no text. Must match `AccountRuns.SubagentMessageStatus`.
 */
export type SubagentMessageStatus = 'sent' | 'ended' | 'unknown' | 'empty'

const SUBAGENT_MESSAGE_STATUSES: SubagentMessageStatus[] = ['sent', 'ended', 'unknown', 'empty']

/**
 * Writes to one running background subagent, from its card.
 *
 * @param sessionId The chat whose lead started it.
 * @param parentToolCallId The lead's call that started it, which tells it from a namesake.
 * @throws when the message did not reach the server.
 */
export async function sendSubagentMessage(
  command: ChatCommand,
  id: string,
  sessionId: string | null,
  parentToolCallId: string,
  text: string,
): Promise<{ status: SubagentMessageStatus; messageId: string }> {
  const answer = await command(CMD_MESSAGE_SUBAGENT, {
    [ARG_SUBAGENT_ID]: id,
    [ARG_SESSION_ID]: sessionId ?? '',
    [ARG_PARENT_TOOL_CALL_ID]: parentToolCallId,
    [ARG_TEXT]: text,
  })
  const status = SUBAGENT_MESSAGE_STATUSES.find((item) => item === statusOf(answer))
  if (!status) throw new Error('message to subagent failed')
  const messageId = answer?.[FIELD_MESSAGE_ID]
  return { status, messageId: typeof messageId === 'string' ? messageId : '' }
}

/**
 * The transcript of one subagent: its live log while it runs, its recorded run afterwards.
 *
 * @param runId The run its recorded part names, for a subagent the server holds no job for any
 *   more - an earlier server life, a chat this window no longer holds.
 */
export async function loadSubagentTranscript(dataUrl: string, id: string, runId?: string): Promise<ChatMessage[]> {
  const key = runId ? dataKey(DATA_SUBAGENT, id, runId) : dataKey(DATA_SUBAGENT, id)
  const detail = await readData<SessionDetail>(dataUrl, key)
  return turnsJsonToMessages(detail.turnsJson, detail.runs)
}

interface PersistedPart {
  id: string
  type: string
  timestamp: number
  textData?: { text: string; citations?: import('./types').Citation[] }
  /** The file of a part of type `file` (`FilePartDto`), read with `readMessageFiles`. */
  fileData?: unknown
  thinkingData?: { text: string }
  toolCallData?: {
    toolName: string
    argsJson: string
    status: string
    result?: string
    errorMessage?: string
    denyReason?: string
    durationMs?: number
  }
  approvalData?: {
    toolCallId: string
    toolName: string
    argsJson: string
    displayReason: string
    /** The `ToolMode` the approval was asked for; empty for a turn recorded before #512. */
    mode?: string
    /** What the call changes, in the language of the user who was asked; empty for none. */
    summary?: string
    decision: string
  }
  interactionData?: {
    interactionType?: 'text' | 'choice'
    question: string
    header?: string
    options?: string[]
    multiSelect?: boolean
    userResponse?: string
  }
  errorData?: { kind?: string; errorMessage: string }
  transactionData?: { type?: string; revisionNumber?: number; reason?: string }
  systemData?: { eventType?: string; details?: string }
  delegationData?: {
    toAgent?: string
    inputSummary?: string
    resultSummary?: string
    childSessionId?: string
    durationMs?: number
    childParts?: PersistedPart[]
    turnsUsed?: number
    totalUsage?: { inputTokens?: number; outputTokens?: number }
    stopReason?: string
    parentToolCallId?: string
  }
  subagentData?: {
    subagentId?: string
    agentName?: string
    task?: string
    parentToolCallId?: string
    childRunId?: string
    status?: string
    summary?: string
  }
}

interface PersistedTurn {
  id: string
  turnNumber: number
  timestamp: number
  userParts: PersistedPart[]
  /** Whether the user sent the message in place of an earlier one they changed. */
  edited?: boolean
  assistantParts: PersistedPart[]
}

function mapApprovalDecision(decision: string | undefined): ApprovalOutcome {
  switch (decision) {
    case 'APPROVED':
      return 'APPROVED'
    case 'APPROVED_FOR_SESSION':
      return 'APPROVED_FOR_SESSION'
    case 'DENIED':
      return 'REJECTED'
    case 'TIMED_OUT':
      return 'TIMED_OUT'
    case 'CANCELLED':
      return 'CANCELLED'
    case 'INTERRUPTED':
      return 'INTERRUPTED'
    default:
      return 'pending'
  }
}

function mapToolStatus(status: string | undefined): { status: ToolCallStatus; isError: boolean } {
  switch (status) {
    case 'RUNNING':
      return { status: 'running', isError: false }
    case 'FAILED':
    case 'DENIED':
      return { status: 'error', isError: true }
    default:
      return { status: 'done', isError: false }
  }
}

/**
 * Whether a run with the given stop reason stopped in order at one of its limits (`StopReason.isLimit`
 * on the server): it has an answer, but maybe not the whole one (#786).
 */
export function isLimitStop(reason: string | undefined): boolean {
  return reason === 'MAX_TURNS' || reason === 'BUDGET_EXHAUSTED' || reason === 'OUTPUT_LIMIT'
}

/** How a subagent whose job completed ended, from its run's stop reason: with its answer, or at a limit. */
export function completedStatus(reason: string | undefined): SubagentStatus {
  return isLimitStop(reason) ? 'LIMIT' : 'DONE'
}

/** How a synchronous delegation ended, from its run's stop reason. */
export function delegationEnd(reason: string | undefined): SubagentStatus {
  if (isLimitStop(reason)) return 'LIMIT'
  switch (reason) {
    case 'COMPLETE':
      return 'DONE'
    case 'ABORTED':
      return 'CANCELLED'
    default:
      return 'FAILED'
  }
}

/** The recorded state of a synchronous delegation. */
function delegationStatus(d: NonNullable<PersistedPart['delegationData']>): SubagentStatus {
  if (d.stopReason) return delegationEnd(d.stopReason)
  // Ended by an exception, which records no stop reason - only the error as its summary.
  if (d.resultSummary) return d.resultSummary.startsWith('ERROR') ? 'FAILED' : 'DONE'
  return 'RUNNING'
}

/** The steps of a synchronous delegation, from the child parts its recorded part holds. */
function delegationSteps(parts: PersistedPart[] | undefined): SubagentStep[] {
  const steps: SubagentStep[] = []
  for (const part of parts ?? []) {
    const d = part.toolCallData
    if (part.type !== 'tool_call' || !d) continue
    steps.push({
      toolUseId: part.id,
      name: d.toolName,
      summary: argsSummary(d.argsJson),
      status: mapToolStatus(d.status).status,
    })
  }
  return keepLast(steps, MAX_CHILD_STEPS)
}

/**
 * The subagents a wake names, from the server's frame or the recorded part, keeping only well-formed
 * entries: the text is the server's, but a log of another version must not break the transcript.
 */
export function wokenList(value: unknown): WokenSubagent[] {
  if (!Array.isArray(value)) return []
  const reasons = ['FINISHED', 'LIMIT', 'FAILED', 'CANCELLED', 'ASKS']
  return value
    .filter((item): item is Record<string, unknown> => typeof item === 'object' && item !== null)
    .filter((item) => typeof item.subagentId === 'string' && item.subagentId !== '')
    .map((item) => ({
      subagentId: String(item.subagentId),
      agentName: typeof item.agentName === 'string' ? item.agentName : '',
      reason: (reasons.includes(String(item.reason)) ? item.reason : 'FINISHED') as WokenSubagent['reason'],
      parentToolCallId: typeof item.parentToolCallId === 'string' ? item.parentToolCallId : '',
      question: typeof item.question === 'string' ? item.question : '',
    }))
}

function parseJsonArray(text: string | undefined): unknown {
  if (!text) return []
  try {
    return JSON.parse(text)
  } catch {
    return []
  }
}

/** The cost and token fields of a recorded run, none of what it did not report. */
function totalsOf(run: RecordedRun | undefined): { cost?: number; currency?: string; usage?: TokenUsage } {
  if (!run) return {}
  return {
    ...(run.currency ? { cost: run.cost, currency: run.currency } : {}),
    ...(hasTokens(run.usage) ? { usage: run.usage } : {}),
  }
}

/** What the history knows about one recorded run, by the last turn it wrote. */
export interface RecordedRun {
  turnId: string
  /** When the run reported its start, in milliseconds since the epoch; zero if not recorded. */
  startedAt?: number
  /** When the run ended, in milliseconds since the epoch; zero while it has not ended. */
  endedAt?: number
  /** The cost in `currency`; absent or zero without a currency. */
  cost?: number
  /** Empty or absent when the run reported no cost. */
  currency?: string
  /** The tokens the run consumed; absent when it reported no consumption. */
  usage?: TokenUsage
}

/**
 * Start and duration of the run meta line of a restored turn, `null` for none.
 *
 * Measured the way a live run is: from when the run reported its start to its end, both as
 * recorded with the run that ended with this turn - a turn starts with the user's message, which may
 * be well before the process answering it is running. A turn without such a run (one the run did
 * not end with, a transcript older than the recorded times) is measured from its own start to its
 * last recorded part; one whose parts carry no later stamp shows no duration rather than a
 * fabricated one.
 */
function restoredRunSpan(
  turn: PersistedTurn,
  run: RecordedRun | undefined,
): { startedAt: number; durationMs: number } | null {
  if (run && run.startedAt && run.endedAt && run.startedAt >= turn.timestamp && run.endedAt >= run.startedAt) {
    return { startedAt: run.startedAt, durationMs: run.endedAt - run.startedAt }
  }
  const lastPartAt = (turn.assistantParts ?? []).reduce(
    (latest, part) => Math.max(latest, part.timestamp ?? 0),
    0,
  )
  return lastPartAt > turn.timestamp ? { startedAt: turn.timestamp, durationMs: lastPartAt - turn.timestamp } : null
}

/** The id of the message a turn of the transcript opens with, when the user wrote it. */
export function userMessageId(turnId: string): string {
  return `${turnId}-u`
}

/** The id of the line a turn of the transcript opens with, when subagents' news started it. */
export function wokenNoticeId(turnId: string): string {
  return `${turnId}-w`
}

/**
 * The messages of a recorded conversation.
 *
 * Each recorded turn opens with a message that opens a turn in `groupTurns` - the user's bubble or
 * the line of a woken lead -, whatever else there is to show of it: the position of a turn on screen
 * is how an edit or a rating names it to the server, so a turn without one would shift all after it.
 *
 * @param attachmentOnly What stands in the bubble of a message without text of which no file is
 *   recorded.
 * @param missingFiles The identifiers of the files the reader cannot read.
 */
export function turnsJsonToMessages(
  turnsJson: string | undefined,
  runs?: RecordedRun[],
  attachmentOnly = '',
  missingFiles: string[] = [],
): ChatMessage[] {
  if (!turnsJson) return []
  let turns: PersistedTurn[]
  try {
    turns = JSON.parse(turnsJson) as PersistedTurn[]
  } catch {
    return []
  }
  const msgs: ChatMessage[] = []
  for (const turn of turns ?? []) {
    const userText = (turn.userParts ?? [])
      .filter((p) => p.type === 'text' && p.textData)
      .map((p) => p.textData!.text)
      .join('\n')
    if (turn.userParts?.length) {
      const files = readMessageFiles(turn.userParts.map((p) => p.fileData)).map((file) =>
        missingFiles.includes(file.fileId!) ? { ...file, missing: true } : file,
      )
      msgs.push({
        type: 'user',
        id: userMessageId(turn.id),
        text: userText || (files.length ? '' : attachmentOnly),
        timestamp: turn.timestamp,
        ...(turn.edited ? { edited: true } : {}),
        ...(files.length ? { files } : {}),
      })
    } else {
      // Started by subagents reporting back, not by the user: drawn as the live wake line is, also
      // while their news is not recorded yet, or when the run ended before it was.
      const recorded = (turn.assistantParts ?? []).find(
        (part) => part.type === 'system' && part.systemData?.eventType === 'LEAD_WOKEN',
      )
      const woken = wokenList(parseJsonArray(recorded?.systemData?.details))
      msgs.push({
        type: 'notice',
        id: wokenNoticeId(turn.id),
        kind: 'lead_woken',
        detail: '',
        timestamp: turn.timestamp,
        ...(woken.length ? { woken } : {}),
      })
    }
    const run = runs?.find((item) => item.turnId === turn.id)
    const span = restoredRunSpan(turn, run)
    if (span) {
      msgs.push({
        type: 'run_meta',
        id: `${turn.id}-run`,
        runId: turn.id,
        startedAt: span.startedAt,
        durationMs: span.durationMs,
        ...totalsOf(run),
        timestamp: turn.timestamp,
      })
    }
    for (const part of turn.assistantParts ?? []) {
      switch (part.type) {
        case 'text':
          if (part.textData?.text) {
            msgs.push({
              type: 'assistant_text',
              id: part.id,
              text: part.textData.text,
              isStreaming: false,
              timestamp: part.timestamp,
              citations: part.textData.citations,
            })
          }
          break
        case 'thinking':
          if (part.thinkingData?.text) {
            msgs.push({
              type: 'thinking',
              id: part.id,
              content: part.thinkingData.text,
              timestamp: part.timestamp,
            })
          }
          break
        case 'tool_call': {
          const d = part.toolCallData
          if (!d) break
          let input: unknown = d.argsJson
          try {
            input = JSON.parse(d.argsJson)
          } catch {
            /* keep string */
          }
          const { status, isError } = mapToolStatus(d.status)
          msgs.push({
            type: 'tool_call',
            id: `${part.id}-call`,
            toolUseId: part.id,
            name: d.toolName,
            input,
            status,
            durationMs: d.durationMs,
            depth: 0,
            timestamp: part.timestamp,
          })
          if (status !== 'running') {
            msgs.push({
              type: 'tool_result',
              id: `${part.id}-result`,
              toolUseId: part.id,
              // `||`, not `??`: the server writes an absent field as "" (never null), so a failed
              // call has `result: ""` and its error behind it would never be reached.
              output: d.result || d.errorMessage || d.denyReason || '',
              isError,
              timestamp: part.timestamp,
            })
          }
          break
        }
        case 'approval': {
          const d = part.approvalData
          if (!d) break
          msgs.push({
            type: 'approval_request',
            id: part.id,
            approvalRequestId: part.id,
            toolCallId: d.toolCallId,
            toolName: d.toolName,
            argsJson: d.argsJson,
            displayReason: d.displayReason,
            // What lets the recorded entry be phrased in the reader's language, the way the live
            // card is: the reason the security context wrote is English for everyone (#512).
            toolMode: d.mode ? d.mode : undefined,
            summary: d.summary ? d.summary : undefined,
            outcome: mapApprovalDecision(d.decision),
            timestamp: part.timestamp,
          })
          break
        }
        case 'interaction': {
          const d = part.interactionData
          if (!d) break
          msgs.push({
            type: 'interaction_request',
            id: part.id,
            requestId: part.id,
            question: d.question,
            header: d.header,
            end: d.userResponse ? 'RESOLVED' : undefined,
            timestamp: part.timestamp,
            interactionType: d.interactionType,
            options: d.options?.map((label): InteractionOption => ({ label })),
            multiSelect: d.multiSelect,
          })
          break
        }
        case 'error':
          if (part.errorData) {
            msgs.push({
              type: 'error',
              id: part.id,
              code: part.errorData.kind,
              message: part.errorData.errorMessage,
              timestamp: part.timestamp,
            })
          }
          break
        case 'transaction':
          // Only the rollback. `BEGAN` and `COMMITTED` are the normal course of a turn that wrote
          // something, and the chat has never drawn them; a rollback is the one that changes what
          // the reader may believe about the answer above it, so the restored turn says it too -
          // the live notice would otherwise be gone the moment the page is reloaded (#512).
          if (part.transactionData?.type === 'ROLLED_BACK') {
            msgs.push({
              type: 'notice',
              id: part.id,
              kind: 'transaction_rolled_back',
              detail: part.transactionData.reason ?? '',
              timestamp: part.timestamp,
            })
          }
          break
        case 'subagent': {
          // A background subagent the turn started: its card is drawn from this after a reload. Its
          // steps are not here - they are in its own transcript, found by its run id.
          const d = part.subagentData
          if (!d?.subagentId) break
          msgs.push({
            type: 'subagent_ref',
            id: part.id,
            subagentId: d.subagentId,
            agentName: d.agentName ?? '',
            task: d.task ?? '',
            parentToolCallId: d.parentToolCallId ?? '',
            childRunId: d.childRunId ?? '',
            status: subagentStatus(d.status),
            summary: d.summary ?? '',
            timestamp: part.timestamp,
          })
          break
        }
        case 'delegation': {
          // A synchronous delegation the turn made: its card is drawn from this after a reload, with
          // the steps the part recorded - the lead waited for it, so they are all here.
          const d = part.delegationData
          if (!d) break
          msgs.push({
            type: 'delegation_ref',
            id: part.id,
            agentName: d.toAgent ?? '',
            task: d.inputSummary ?? '',
            parentToolCallId: d.parentToolCallId ?? '',
            childRunId: d.childSessionId ?? '',
            status: delegationStatus(d),
            summary: d.resultSummary ?? '',
            steps: delegationSteps(d.childParts),
            durationMs: d.durationMs ?? 0,
            totalTokens: (d.totalUsage?.inputTokens ?? 0) + (d.totalUsage?.outputTokens ?? 0),
            turns: d.turnsUsed && d.turnsUsed > 0 ? d.turnsUsed : 0,
            timestamp: part.timestamp,
          })
          break
        }
        case 'system':
          // Only the system events the thread draws. The others - an approval mode change, the text
          // a finished subagent was handed - are not the user's business, and an unknown one is
          // silently skipped rather than rendered as a nameless line.
          if (part.systemData?.eventType === 'MODEL_CHANGED' && part.systemData.details) {
            msgs.push({
              type: 'notice',
              id: part.id,
              kind: 'model_switched',
              detail: part.systemData.details,
              timestamp: part.timestamp,
            })
          } else if (part.systemData?.eventType === 'CANCELLED') {
            // The server's details are an English line for the operator; the reader gets the
            // renderer's sentence in their language, exactly as the live cancel draws it (#549).
            msgs.push({ type: 'notice', id: part.id, kind: 'cancelled', detail: '', timestamp: part.timestamp })
          } else if (part.systemData?.eventType === 'USER_MESSAGE' && part.systemData.details) {
            // In a subagent's own transcript: what the user wrote to it from its card. The details are
            // what its model was shown - an opening line, then the messages - and the user wrote the
            // messages only.
            msgs.push({ type: 'user', id: part.id, text: userMessageText(part.systemData.details), timestamp: part.timestamp })
          } else if (part.systemData?.eventType === 'INTERRUPTED') {
            // Written by the server's startup sweep onto a run the restart cut off (#598). There is
            // no live counterpart: the window that watched the run lost its stream with the server.
            msgs.push({ type: 'notice', id: part.id, kind: 'interrupted', detail: '', timestamp: part.timestamp })
          }
          break
      }
    }
  }
  return msgs
}

/** The user's own words of a `USER_MESSAGE` part: everything after the opening line. */
export function userMessageText(details: string): string {
  const start = details.indexOf('\n\n')
  return start < 0 ? details : details.slice(start + 2)
}
