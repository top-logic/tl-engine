import type {
  ApprovalOutcome,
  ApprovalPreview,
  ApprovalRequest,
  Asker,
  AssistantText,
  ChatMessage,
  Citation,
  ErrorMessage,
  InteractionEnd,
  InteractionOption,
  InteractionRequest,
  MessageFile,
  NoticeKind,
  NoticeMessage,
  RunMeta,
  SignInPrompt,
  ElicitationPrompt,
  InteractionKind,
  TokenUsage,
  ThinkingBlock,
  ToolCall,
  ToolCallStatus,
  ToolResult,
  UserMessage,
  WokenSubagent,
} from './types'

function genId(): string {
  return `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
}

/** Tool arguments arrive as a JSON string; a tool that sends something else keeps it as text. */
export function parseToolInput(argsJson: string | undefined): unknown {
  if (argsJson == null) return ''
  try {
    return JSON.parse(argsJson)
  } catch {
    return argsJson
  }
}

export type ChatAction =
  | { type: 'ADD_USER'; id: string; text: string; edited?: boolean; files?: MessageFile[] }
  /** The files of a message as the server stored them; one known as missing stays so. */
  | { type: 'SET_FILES'; id: string; files: MessageFile[] }
  | { type: 'REMOVE_MESSAGE'; id: string }
  | { type: 'REMOVE_FROM_USER'; id: string }
  | { type: 'ADD_ASSISTANT'; id: string; text: string; isStreaming: boolean }
  | { type: 'APPEND_TEXT'; id: string; delta: string }
  | { type: 'SET_TEXT'; id: string; text: string; citations?: Citation[]; timestamp?: number }
  | { type: 'FINALIZE_TEXT'; id: string }
  | { type: 'RESUME_TEXT'; id: string }
  | { type: 'ADD_TOOL'; toolUseId: string; name: string; input: unknown; depth?: number }
  /**
   * How a call went. `name` is the tool's: with it, a call that ended without having started - refused,
   * or stopped before its turn - is added, as the recorded turn holds it.
   */
  | { type: 'UPDATE_TOOL'; toolUseId: string; status: ToolCallStatus; durationMs?: number; name?: string }
  /** What a run reported at its end: the tokens it consumed, and its cost when it was priced. */
  | { type: 'SET_RUN_TOTALS'; runId: string; usage?: TokenUsage; cost?: number; currency?: string }
  | { type: 'ADD_TOOL_RESULT'; toolUseId: string; output: string; isError?: boolean }
  | { type: 'APPEND_THINKING'; delta: string }
  | { type: 'ADD_ERROR'; message: string; code?: string }
  | { type: 'ADD_NOTICE'; id?: string; kind: NoticeKind; detail: string; woken?: WokenSubagent[] }
  | {
      type: 'ADD_APPROVAL'
      approvalRequestId: string
      toolCallId: string
      toolName: string
      argsJson: string
      displayReason: string
      toolMode?: string
      summary?: string
      remainingMs?: number
      askedBy?: Asker
      /** See {@link ApprovalRequest.forAnother}. */
      forAnother?: boolean
      /** See {@link ApprovalRequest.confirmEveryCall}. */
      confirmEveryCall?: boolean
      /** See {@link ApprovalRequest.preview}. */
      preview?: ApprovalPreview
      /** See {@link reopened}. */
      keepEnded?: boolean
    }
  | { type: 'RESOLVE_APPROVAL'; approvalRequestId: string; outcome: ApprovalOutcome }
  | {
      type: 'ADD_INTERACTION'
      requestId: string
      question: string
      header?: string
      interactionType?: InteractionKind
      signIn?: SignInPrompt
      elicitation?: ElicitationPrompt
      options?: InteractionOption[]
      multiSelect?: boolean
      remainingMs?: number
      askedBy?: Asker
      /** See {@link reopened}. */
      keepEnded?: boolean
    }
  | { type: 'RESOLVE_INTERACTION'; requestId: string; end: InteractionEnd }
  /** Closes approvals and questions nobody can answer any more, by request id. */
  | { type: 'END_PROMPTS'; ended: Record<string, 'TIMED_OUT' | 'INTERRUPTED'> }
  | { type: 'START_RUN'; runId: string }
  | { type: 'END_RUN'; runId: string }
  | { type: 'RESUME_RUN'; runId: string }
  | { type: 'REPLACE'; messages: ChatMessage[] }
  | { type: 'RESET' }

/**
 * When the answer to a card is due, by the local clock; zero for a card that carries no deadline.
 *
 * The deadline is the server's: the event says how much was left when it was written, and the local
 * clock only measures the time since.
 */
export function deadlineOf(item: { remainingMs?: number; receivedAt?: number }): number {
  return item.remainingMs && item.receivedAt ? item.receivedAt + item.remainingMs : 0
}

/** A card the user answers: an approval or a question. */
export type Prompt = ApprovalRequest | InteractionRequest

/** Whether the message is a card that still waits for its answer. */
export function isOpenPrompt(message: ChatMessage): message is Prompt {
  if (message.type === 'approval_request') return message.outcome === 'pending'
  return message.type === 'interaction_request' && !message.end
}

/**
 * The outcome of an approval card that a run announces as waiting: a card closed on screen because
 * nobody seemed to wait for it any more (its run ended, its deadline passed by the local clock, a run
 * state did not list it) is open again, since the run says it waits. A card the user answered stays
 * answered. With `keepEnded` the news is older than what is on screen - the run state the open of a
 * chat answers with is read before its transcript - and a closed card stays closed.
 */
function reopened(outcome: ApprovalOutcome, keepEnded: boolean | undefined): ApprovalOutcome {
  return !keepEnded && (outcome === 'TIMED_OUT' || outcome === 'INTERRUPTED') ? 'pending' : outcome
}

/** How a question that a run announces as waiting ended, for the reason {@link reopened} gives. */
function reopenedEnd(end: InteractionEnd | undefined, keepEnded: boolean | undefined): InteractionEnd | undefined {
  return !keepEnded && (end === 'TIMED_OUT' || end === 'INTERRUPTED') ? undefined : end
}

/** Whether the message is an approval that waits for the decision of this account. */
export function isOwnOpenApproval(message: ChatMessage): message is ApprovalRequest {
  return message.type === 'approval_request' && message.outcome === 'pending' && !message.forAnother
}

/** The id a card is answered by. */
export function promptId(prompt: Prompt): string {
  return prompt.type === 'approval_request' ? prompt.approvalRequestId : prompt.requestId
}

/** The given files, those `known` says are missing marked so. */
export function keepMissing(files: MessageFile[], known: MessageFile[] | undefined): MessageFile[] {
  return files.map((file) =>
    known?.some((item) => item.missing && item.fileId === file.fileId) ? { ...file, missing: true } : file,
  )
}

export function chatReducer(messages: ChatMessage[], action: ChatAction): ChatMessage[] {
  switch (action.type) {
    case 'ADD_USER': {
      const msg: UserMessage = {
        type: 'user',
        id: action.id,
        text: action.text,
        timestamp: Date.now(),
        edited: action.edited,
        ...(action.files?.length ? { files: action.files } : {}),
      }
      return [...messages, msg]
    }
    case 'SET_FILES':
      return messages.map((m) =>
        m.type === 'user' && m.id === action.id ? { ...m, files: keepMissing(action.files, m.files) } : m,
      )
    case 'REMOVE_MESSAGE':
      return messages.filter((m) => m.id !== action.id)
    case 'REMOVE_FROM_USER': {
      // Everything after a user message was said in reply to it, so it goes too.
      const index = messages.findIndex((m) => m.type === 'user' && m.id === action.id)
      return index < 0 ? messages : messages.slice(0, index)
    }
    case 'ADD_ASSISTANT': {
      const msg: AssistantText = {
        type: 'assistant_text',
        id: action.id,
        text: action.text,
        isStreaming: action.isStreaming,
        timestamp: Date.now(),
      }
      return [...messages, msg]
    }
    case 'APPEND_TEXT':
      return messages.map((m) =>
        m.type === 'assistant_text' && m.id === action.id && !m.authoritative
          ? { ...m, text: m.text + action.delta }
          : m,
      )
    case 'SET_TEXT':
      // The authoritative answer, from message_complete. It replaces whatever the deltas built -
      // they are a preview of it - and closes the message to further deltas, so a fragment that
      // arrives late cannot append itself to the finished text. With it comes the time the server
      // recorded for the answer, the one a chat opened again shows; the time the message was opened
      // at stands in for it until then.
      return messages.map((m) =>
        m.type === 'assistant_text' && m.id === action.id
          ? {
              ...m,
              text: action.text,
              authoritative: true,
              citations: action.citations,
              timestamp: action.timestamp || m.timestamp,
            }
          : m,
      )
    case 'FINALIZE_TEXT':
      return messages.map((m) =>
        m.type === 'assistant_text' && m.id === action.id ? { ...m, isStreaming: false } : m,
      )
    case 'RESUME_TEXT':
      // The inverse, for a turn that is restored while it is still being written (#512): what came
      // out of the transcript is a finished answer as far as the reducer is concerned, and a
      // finished answer carries a copy/rate/regenerate row. Offering "regenerate" for a turn the
      // agent has not finished is the one thing that row must not do.
      return messages.map((m) =>
        m.type === 'assistant_text' && m.id === action.id ? { ...m, isStreaming: true } : m,
      )
    case 'ADD_TOOL': {
      const msg: ToolCall = {
        type: 'tool_call',
        id: genId(),
        toolUseId: action.toolUseId,
        name: action.name,
        input: action.input,
        status: 'running',
        depth: action.depth ?? 0,
        timestamp: Date.now(),
      }
      return [...messages, msg]
    }
    case 'UPDATE_TOOL': {
      const started = messages.some((m) => m.type === 'tool_call' && m.toolUseId === action.toolUseId)
      if (!started && action.name) {
        // What it was called with is known only when it was put to the user.
        const asked = messages.find(
          (m): m is ApprovalRequest => m.type === 'approval_request' && m.toolCallId === action.toolUseId,
        )
        const msg: ToolCall = {
          type: 'tool_call',
          id: genId(),
          toolUseId: action.toolUseId,
          name: action.name,
          input: parseToolInput(asked?.argsJson),
          status: action.status,
          durationMs: action.durationMs,
          depth: 0,
          timestamp: Date.now(),
        }
        return [...messages, msg]
      }
      return messages.map((m) =>
        m.type === 'tool_call' && m.toolUseId === action.toolUseId
          ? { ...m, status: action.status, durationMs: action.durationMs }
          : m,
      )
    }
    case 'ADD_TOOL_RESULT': {
      const msg: ToolResult = {
        type: 'tool_result',
        id: genId(),
        toolUseId: action.toolUseId,
        output: action.output,
        isError: action.isError ?? false,
        timestamp: Date.now(),
      }
      return [...messages, msg]
    }
    case 'APPEND_THINKING': {
      // A model request opens its answer message when it starts (`turn_started`) and thinks before
      // it writes, so while that message is still empty its thought belongs in front of it - or the
      // trace lists the text before the thinking that led to it.
      const last = messages[messages.length - 1]
      const opened = last?.type === 'assistant_text' && last.isStreaming && !last.text
      const head = opened ? messages.slice(0, -1) : messages
      const tail = opened ? [last] : []
      const before = head[head.length - 1]
      if (before?.type === 'thinking') {
        return [...head.slice(0, -1), { ...before, content: before.content + action.delta }, ...tail]
      }
      const msg: ThinkingBlock = {
        type: 'thinking',
        id: genId(),
        content: action.delta,
        timestamp: Date.now(),
      }
      return [...head, msg, ...tail]
    }
    case 'ADD_ERROR': {
      const msg: ErrorMessage = {
        type: 'error',
        id: genId(),
        message: action.message,
        code: action.code,
        timestamp: Date.now(),
      }
      return [...messages, msg]
    }
    case 'ADD_NOTICE': {
      const msg: NoticeMessage = {
        type: 'notice',
        id: action.id ?? genId(),
        kind: action.kind,
        detail: action.detail,
        timestamp: Date.now(),
        ...(action.woken?.length ? { woken: action.woken } : {}),
      }
      return [...messages, msg]
    }
    case 'ADD_APPROVAL': {
      // A card the transcript already carries is completed, not repeated. A restored conversation
      // brings the pending approval with it, in its place under the turn that asked for it, and
      // what only the waiting run knows - the tool's mode, how long is left to answer - arrives
      // afterwards in the `run_state` frame (#512). Appending it a second time would put the same
      // question twice on screen, at the bottom and out of its turn.
      const shown = messages.find(
        (m): m is ApprovalRequest =>
          m.type === 'approval_request' && m.approvalRequestId === action.approvalRequestId,
      )
      if (shown) {
        const completed: ApprovalRequest = {
          ...shown,
          toolCallId: shown.toolCallId || action.toolCallId,
          toolName: shown.toolName || action.toolName,
          argsJson: shown.argsJson || action.argsJson,
          displayReason: shown.displayReason || action.displayReason,
          toolMode: shown.toolMode ?? action.toolMode,
          summary: shown.summary ?? action.summary,
          remainingMs: action.remainingMs,
          receivedAt: Date.now(),
          askedBy: shown.askedBy ?? action.askedBy,
          forAnother: action.forAnother,
          confirmEveryCall: shown.confirmEveryCall ?? action.confirmEveryCall,
          preview: shown.preview ?? action.preview,
          outcome: reopened(shown.outcome, action.keepEnded),
        }
        return messages.map((m) => (m === shown ? completed : m))
      }
      return [
        ...messages,
        {
          type: 'approval_request',
          id: action.approvalRequestId,
          approvalRequestId: action.approvalRequestId,
          toolCallId: action.toolCallId,
          toolName: action.toolName,
          argsJson: action.argsJson,
          displayReason: action.displayReason,
          toolMode: action.toolMode,
          summary: action.summary,
          outcome: 'pending',
          timestamp: Date.now(),
          remainingMs: action.remainingMs,
          receivedAt: Date.now(),
          askedBy: action.askedBy,
          forAnother: action.forAnother,
          confirmEveryCall: action.confirmEveryCall,
          preview: action.preview,
        },
      ]
    }
    case 'RESOLVE_APPROVAL': {
      // The first end counts: the same end may arrive as `approval_resolved`, as
      // `interaction_resolved` and from the answering card itself; a closed card stays as it closed.
      const open = messages.find(
        (m): m is ApprovalRequest =>
          m.type === 'approval_request' && m.approvalRequestId === action.approvalRequestId && m.outcome === 'pending',
      )
      if (!open) return messages
      return messages.map((m) => (m === open ? { ...open, outcome: action.outcome } : m))
    }
    case 'ADD_INTERACTION': {
      // Completed rather than repeated, for the reason ADD_APPROVAL gives: a restored in-flight
      // turn already carries the question, and this is what fills in the shape it was asked in.
      const asked = messages.find(
        (m): m is InteractionRequest =>
          m.type === 'interaction_request' && m.requestId === action.requestId,
      )
      if (asked) {
        const completed: InteractionRequest = {
          ...asked,
          interactionType: action.interactionType ?? asked.interactionType,
          signIn: action.signIn ?? asked.signIn,
          elicitation: action.elicitation ?? asked.elicitation,
          options: action.options ?? asked.options,
          multiSelect: action.multiSelect ?? asked.multiSelect,
          remainingMs: action.remainingMs,
          receivedAt: Date.now(),
          askedBy: asked.askedBy ?? action.askedBy,
          // Open again for the reason reopened() gives; an answered question stays answered.
          end: reopenedEnd(asked.end, action.keepEnded),
        }
        return messages.map((m) => (m === asked ? completed : m))
      }
      const msg: InteractionRequest = {
        type: 'interaction_request',
        id: action.requestId,
        requestId: action.requestId,
        question: action.question,
        header: action.header,
        timestamp: Date.now(),
        interactionType: action.interactionType,
        signIn: action.signIn,
        elicitation: action.elicitation,
        options: action.options,
        multiSelect: action.multiSelect,
        remainingMs: action.remainingMs,
        receivedAt: Date.now(),
        askedBy: action.askedBy,
      }
      return [...messages, msg]
    }
    case 'RESOLVE_INTERACTION': {
      // The first end counts, as for RESOLVE_APPROVAL: the answering card and the server's
      // `interaction_resolved` report the same end.
      const open = messages.find(
        (m): m is InteractionRequest =>
          m.type === 'interaction_request' && m.requestId === action.requestId && !m.end,
      )
      if (!open) return messages
      return messages.map((m) => (m === open ? { ...open, end: action.end } : m))
    }
    case 'END_PROMPTS':
      return messages.map((m) => {
        const ended = isOpenPrompt(m) ? action.ended[promptId(m)] : undefined
        if (ended && m.type === 'approval_request') return { ...m, outcome: ended }
        if (ended && m.type === 'interaction_request') return { ...m, end: ended }
        return m
      })
    case 'START_RUN': {
      if (messages.some((m) => m.type === 'run_meta' && m.runId === action.runId)) {
        return messages
      }
      const now = Date.now()
      const msg: RunMeta = {
        type: 'run_meta',
        id: `run-meta-${action.runId}`,
        runId: action.runId,
        startedAt: now,
        timestamp: now,
      }
      return [...messages, msg]
    }
    case 'END_RUN':
      return messages.map((m) =>
        m.type === 'run_meta' && m.runId === action.runId && m.durationMs == null
          ? { ...m, durationMs: Date.now() - m.startedAt }
          : m,
      )
    case 'SET_RUN_TOTALS':
      return messages.map((m) =>
        m.type === 'run_meta' && m.runId === action.runId
          ? {
              ...m,
              ...(action.usage ? { usage: action.usage } : {}),
              ...(action.currency && action.cost !== undefined ? { cost: action.cost, currency: action.currency } : {}),
            }
          : m,
      )
    case 'RESUME_RUN':
      // The inverse, for a turn restored while its run is still going (#544): the transcript
      // measures a turn up to its last recorded part, which for a running turn is not an end.
      return messages.map((m) =>
        m.type === 'run_meta' && m.runId === action.runId ? { ...m, durationMs: undefined } : m,
      )
    case 'REPLACE':
      return action.messages
    case 'RESET':
      return []
  }
}
