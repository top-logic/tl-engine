import {
  ICON_EDIT,
  ICON_RATE_BAD,
  ICON_RATE_GOOD,
  ICON_REGENERATE,
  ICON_SCROLL_TO_END,
  React,
  VisibleText,
  visibleString,
  isCompositionKey,
  tooltipProps,
  useElementHeight,
  usePart,
} from 'tl-react-bridge'
import { ConversationHead } from './conversation-head'
import {
  cardsForTurn,
  REVEAL_CARD_EVENT,
  subagentDisplayName,
  SubagentCards,
  subagentsWaitingForUser,
  type SendToSubagent,
  type SubagentCardModel,
} from './subagent-card'
import type { CitationRender, MessageAction } from './extensions'
import { tokensBreakdown, tokensText } from './context-usage'
import { DisclosureHead } from './disclosure-head'
import { Markdown } from './markdown'
import { MessageFiles } from './message-files'
import { keepReadingPosition, takeReadingPosition } from './reading-position'
import { formatMoney } from './money'
import { sameFields, sameItems, sameMembers, useStable } from './use-stable'
import { AnswerSources, citedSources } from './sources'
import { parseDraft, referenceSummary, withoutContextPrefix, type ReferenceToken } from './reference'
import { TokenInput, type TokenInputHandle } from './token-input'
import { groupTurns, type RunTurn } from './turns'
import { bundle, formatTimestamp, providerErrorText, useUtcOffsets, type Language } from './i18n'
import { effortLabel } from './models'
import { approvalChange, approvalOutcomeText, approvalReason, parseArguments, ToolArguments, valueText } from './prompts'
import { WorkingIndicator, type WorkingIndicatorForm } from './working-indicator'
import type {
  ApprovalRequest,
  AssistantText,
  ChatMessage,
  Citation,
  ErrorMessage,
  InteractionEnd,
  InteractionRequest,
  MessageFeedback,
  MessageFile,
  NoticeKind,
  NoticeMessage,
  Rating,
  RunMeta,
  SubagentActivity,
  SubagentLive,
  ToolCall,
  ToolResult,
  TraceMode,
  WokenSubagent,
} from './types'

const { useEffect, useLayoutEffect, useMemo, useRef, useState } = React

function formatDuration(ms?: number): string {
  if (ms == null) return ''
  if (ms < 1000) return `${ms}ms`
  if (ms < 60_000) return `${Math.round(ms / 100) / 10}s`
  const m = Math.floor(ms / 60_000)
  const s = Math.round((ms % 60_000) / 1000)
  return s ? `${m}m ${s}s` : `${m}m`
}

function skillIdFrom(call: ToolCall): string | null {
  if (!/^load[_-]?skill$/i.test(call.name)) return null
  let input: unknown = call.input
  if (typeof input === 'string') {
    const raw: string = input
    try {
      input = JSON.parse(raw)
    } catch {
      return raw.trim() || null
    }
  }
  if (input && typeof input === 'object') {
    const record = input as Record<string, unknown>
    const value = record.skillId ?? record.skill_id ?? record.skill ?? record.id
    return typeof value === 'string' && value.trim() ? value.trim() : null
  }
  return null
}

type Labels = ReturnType<typeof bundle>

/**
 * The turns of `messages`, each the very object of the previous render while its messages are the
 * same - a streamed word changes the last turn, and a memoised turn above it must not see a change.
 */
function useStableTurns(messages: ChatMessage[]): RunTurn[] {
  const kept = useRef(new Map<string, RunTurn>())
  return useMemo(() => {
    const turns = groupTurns(messages).map((turn) => {
      const before = kept.current.get(turn.id)
      return before && sameTurn(before, turn) ? before : turn
    })
    kept.current = new Map(turns.map((turn) => [turn.id, turn]))
    return turns
  }, [messages])
}

/**
 * The text that stands as the turn's answer.
 *
 * Every model request of a run opens a fresh, empty streaming message (`turn_started`). While the
 * run is going, such an empty message is not an answer yet: the newest text that has content stays
 * the answer until a newer one has some, so a run that thinks and calls tools for minutes keeps
 * showing what the agent last said instead of the waiting dots. A finished run answers with its
 * last message.
 */
function lastAnswer(events: ChatMessage[], busy: boolean): AssistantText | null {
  let empty: AssistantText | null = null
  for (let i = events.length - 1; i >= 0; i -= 1) {
    const item = events[i]
    if (item.type !== 'assistant_text') continue
    if (!busy || item.text) return item
    empty ??= item
  }
  return empty
}

function toolsOf(events: ChatMessage[]): ToolCall[] {
  return events.filter((item): item is ToolCall => item.type === 'tool_call')
}

function runMetaOf(events: ChatMessage[]): RunMeta | null {
  for (const item of events) {
    if (item.type === 'run_meta') return item
  }
  return null
}

/**
 * The turn's notices of one kind.
 *
 * A model switch explains the answer that follows it, and a rollback corrects it - the answer may
 * well say "done" over writes that were thrown away - so both stand above the answer, under the
 * turn's steps; a cancel or a restart says why the answer stops where it does, so it stands under it.
 */
function notices(events: ChatMessage[], kind: NoticeKind): NoticeMessage[] {
  return events.filter((item): item is NoticeMessage => item.type === 'notice' && item.kind === kind)
}

function traceEvents(events: ChatMessage[], answer: AssistantText | null): ChatMessage[] {
  return events.filter((item) => {
    if (item.type === 'run_meta') return false
    // A notice is not a step the agent took. It has its own line beside the answer, and counted as
    // a step it would make a turn that only switched models claim to have "done" something.
    if (item.type === 'notice') return false
    // Neither is a recorded subagent or synchronous delegation: each has its own card.
    if (item.type === 'subagent_ref' || item.type === 'delegation_ref') return false
    if (answer && item === answer) return false
    if (item.type === 'assistant_text' && !item.text.trim()) return false
    return true
  })
}

/**
 * One line naming what the run actually did.
 *
 * The tool names are the ones the agent really called - no invented categories such as "edited" or
 * "searched", which would need a mapping that is wrong the moment a tool is added. Sorted by how
 * often each was used, so the line opens with the work that dominated the run.
 */
function overviewLine(tools: ToolCall[], labels: Labels): string {
  if (tools.length === 0) return ''
  const counts = new Map<string, number>()
  for (const tool of tools) {
    counts.set(tool.name, (counts.get(tool.name) ?? 0) + 1)
  }
  const MAX_NAMED = 4
  const ordered = [...counts.entries()].sort((left, right) => right[1] - left[1])
  const named = ordered
    .slice(0, MAX_NAMED)
    .map(([name, count]) => (count > 1 ? `${name} ×${count}` : name))
  const rest = ordered.length - named.length
  if (rest > 0) named.push(`${rest} more`)

  const skills = [...new Set(tools.map(skillIdFrom).filter((id): id is string => Boolean(id)))]
  const body = `${labels.toolCalls(tools.length)}: ${named.join(', ')}`
  return skills.length ? `${body} · ${labels.skillLabel} ${skills.join(', ')}` : body
}

/** A quiet, small button of a message showing its icon alone; `checked` makes it a toggle. */
function IconButton({
  label,
  image,
  checked,
  onClick,
}: {
  label: string
  image?: string
  checked?: boolean
  onClick: () => void
}) {
  const Button = usePart('Button')
  return (
    <Button
      label={label}
      image={image}
      display="icon-only"
      appearance="ghost"
      small
      checked={checked}
      onClick={onClick}
    />
  )
}

/**
 * What the user wrote: their words, with every reference they inserted rendered as the same token
 * the composer showed them.
 */
function UserText({ text }: { text: string }) {
  const parts = parseDraft(text)
  return (
    <>
      {parts.map((part, index) =>
        part.type === 'text' ? (
          <span key={index}>
            <VisibleText text={part.text} />
          </span>
        ) : (
          <ReferenceTokenView key={index} token={part.token} />
        ),
      )}
    </>
  )
}

/** One reference, read by a screen reader as a single named thing. */
export function ReferenceTokenView({ token }: { token: ReferenceToken }) {
  return (
    <span className="ref-token is-static" role="img" aria-label={referenceSummary(token)} title={visibleString(token.text)}>
      <svg viewBox="0 0 16 16" aria-hidden="true" className="ref-token-icon">
        <path d="M4 2.5h5.2L12 5.3v8.2H4zM9 2.6v3h3M6 8.4h4M6 10.8h4" />
      </svg>
      <span className="ref-token-label">
        <VisibleText text={token.label} />
      </span>
      {token.location?.trim() ? (
        <span className="ref-token-location">
          <VisibleText text={token.location.trim()} />
        </span>
      ) : null}
    </span>
  )
}

/**
 * A message the user sent, editable in place.
 *
 * Editing happens in the bubble itself and changes nothing until it is sent: the text is the
 * user's to try out, a cross takes one of its files off, and a cancelled edit leaves the
 * conversation - including every answer that came after it - exactly as it was. Only a send truncates
 * the conversation and asks again.
 */
function UserTurn({
  text,
  files = [],
  edited,
  labels,
  editing,
  onStartEdit,
  onCancelEdit,
  onSubmitEdit,
  onDownloadFailed,
}: {
  text: string
  files?: MessageFile[]
  edited?: boolean
  labels: Labels
  editing: boolean
  onStartEdit?: () => void
  onCancelEdit: () => void
  /** Sends the edited message with those of its files that stay. */
  onSubmitEdit: (text: string, files: MessageFile[]) => void
  onDownloadFailed?: (name: string) => void
}) {
  const own = withoutContextPrefix(text)
  const [draft, setDraft] = useState(own)
  /** The identifiers of the files taken off in the edit under way. */
  const [removed, setRemoved] = useState<string[]>([])
  const Button = usePart('Button')
  const area = useRef<TokenInputHandle>(null)

  useEffect(() => {
    if (editing) setRemoved([])
  }, [editing])

  useEffect(() => {
    if (!editing) return
    setDraft(own)
    area.current?.focus()
  }, [editing, own])

  if (editing) {
    const kept = files.filter((file) => file.fileId === undefined || !removed.includes(file.fileId))
    // The server refuses a message with neither text nor files.
    const empty = !draft.trim() && kept.length === 0
    const submit = () => {
      if (!empty) onSubmitEdit(draft.trim(), kept)
    }
    return (
      <div className="turn turn-user">
        <div className="bubble-user is-editing">
          {/* The same editor as the composer, so an edited message keeps its reference tokens
              instead of showing their markup. */}
          <TokenInput
            ref={area}
            className="bubble-user-edit"
            value={draft}
            ariaLabel={labels.editAndSendAgain}
            placeholder=""
            onChange={setDraft}
            onKeyDown={(event) => {
              if (event.key === 'Escape') {
                event.preventDefault()
                onCancelEdit()
              } else if (event.key === 'Enter' && (event.metaKey || event.ctrlKey)) {
                event.preventDefault()
                submit()
              }
            }}
          />
          <MessageFiles
            files={kept}
            labels={labels}
            onDownloadFailed={onDownloadFailed}
            onRemove={(file) => {
              if (file.fileId !== undefined) setRemoved([...removed, file.fileId])
              // The pressed cross is gone; the edit goes on in the text.
              area.current?.focus()
            }}
          />
          <div className="bubble-user-edit-actions">
            <Button label={labels.cancel} display="label-only" appearance="ghost" onClick={onCancelEdit} />
            <Button
              label={labels.send}
              display="label-only"
              appearance="primary"
              disabled={empty}
              onClick={submit}
            />
          </div>
        </div>
      </div>
    )
  }

  return (
    <div className="turn turn-user">
      <div className="bubble-user">
        <div className="bubble-user-text">
          <UserText text={own} />
          <MessageFiles files={files} labels={labels} onDownloadFailed={onDownloadFailed} />
        </div>
        {edited ? <span className="bubble-user-edited">{labels.editedMarker}</span> : null}
        {onStartEdit ? (
          <span className="bubble-user-actions">
            <IconButton label={labels.editAndSendAgain} image={ICON_EDIT} onClick={onStartEdit} />
          </span>
        ) : null}
      </div>
    </div>
  )
}

/**
 * Copy, a rating, a regenerate and the time, under a finished answer.
 *
 * The rating is written through to the server (the `rate` command) and comes back with the
 * session, so it survives a reload and can be read back for evaluation. A thumbs-down opens a small
 * note field: what was wrong is worth far more than that something was.
 */
function AnswerFooter({
  text,
  timestamp,
  labels,
  language,
  rating,
  note,
  regenerating,
  onRate,
  onRegenerate,
  extraActions,
  message,
  canCopy = true,
  canRate = true,
  showTime = true,
}: {
  text: string
  timestamp: number
  labels: Labels
  language: Language
  rating: Rating
  note?: string
  regenerating: boolean
  onRate?: (rating: Rating, note?: string) => void
  onRegenerate?: () => void
  extraActions?: MessageAction[]
  message?: ChatMessage
  canCopy?: boolean
  canRate?: boolean
  showTime?: boolean
}) {
  const [noteOpen, setNoteOpen] = useState(false)
  const [draft, setDraft] = useState(note ?? '')
  const offsets = useUtcOffsets()
  const Button = usePart('Button')
  const CopyButton = usePart('CopyButton')
  if (!text.trim()) return null
  const hasActions =
    canCopy || canRate || Boolean(onRegenerate) || Boolean(extraActions && extraActions.length && message)
  // Nothing to copy/rate/regenerate and no time to show: render no row rather than an empty strip.
  if (!hasActions && !showTime) return null

  const rate = (next: Rating) => {
    if (!onRate) return
    const value = rating === next ? null : next
    onRate(value, value === 'down' ? draft || undefined : undefined)
    setNoteOpen(value === 'down')
  }

  return (
    <div className="answer-footer-wrap">
      <div className="answer-footer">
        {canCopy ? (
          <CopyButton
            text={text}
            label={labels.copyAnswer}
            copiedLabel={labels.copied}
            failedLabel={labels.copyFailed}
          />
        ) : null}
        {canRate ? (
          <>
        <IconButton
          label={labels.goodAnswer}
          image={ICON_RATE_GOOD}
          checked={rating === 'up'}
          onClick={() => rate('up')}
        />
        <IconButton
          label={labels.badAnswer}
          image={ICON_RATE_BAD}
          checked={rating === 'down'}
          onClick={() => rate('down')}
        />
          </>
        ) : null}
        {onRegenerate ? (
          <IconButton
            label={regenerating ? labels.regenerating : labels.regenerate}
            image={ICON_REGENERATE}
            onClick={onRegenerate}
          />
        ) : null}
        {extraActions && message
          ? extraActions.map((action) => (
              <IconButton
                key={action.id}
                label={action.label}
                image={action.icon}
                onClick={() => action.action(message)}
              />
            ))
          : null}
        {showTime ? (
          <time className="answer-time" dateTime={new Date(timestamp).toISOString()}>
            {formatTimestamp(timestamp, language, offsets)}
          </time>
        ) : null}
      </div>
      {noteOpen && rating === 'down' ? (
        <div className="feedback-note">
          <input
            value={draft}
            onChange={(event) => setDraft(event.target.value)}
            placeholder={labels.feedbackNotePlaceholder}
            autoFocus
            onKeyDown={(event) => {
              // The Enter that ends a composition is the input method's: the note is not finished.
              if (event.key !== 'Enter' || isCompositionKey(event.nativeEvent)) return
              event.preventDefault()
              onRate?.('down', draft || undefined)
              setNoteOpen(false)
            }}
          />
          <Button
            label={labels.feedbackNoteSave}
            display="label-only"
            appearance="ghost"
            onClick={() => {
              onRate?.('down', draft || undefined)
              setNoteOpen(false)
            }}
          />
          <Button
            label={labels.feedbackNoteSkip}
            display="label-only"
            appearance="ghost"
            onClick={() => setNoteOpen(false)}
          />
        </div>
      ) : null}
    </div>
  )
}

function AssistantAnswer({
  text,
  streaming,
  timestamp,
  labels,
  language,
  rating,
  note,
  regenerating,
  onRate,
  onRegenerate,
  citations,
  message,
  renderAnnotation,
  extraActions,
  onOpenSource,
  canCopy = true,
  canRate = true,
  citationMarkers = true,
  showTime = true,
}: {
  text: string
  streaming: boolean
  timestamp: number
  labels: Labels
  language: Language
  rating: Rating
  note?: string
  regenerating: boolean
  onRate?: (rating: Rating, note?: string) => void
  onRegenerate?: () => void
  citations?: Citation[]
  message?: ChatMessage
  renderAnnotation?: CitationRender
  extraActions?: MessageAction[]
  onOpenSource?: (citation: Citation) => void
  canCopy?: boolean
  canRate?: boolean
  citationMarkers?: boolean
  showTime?: boolean
}) {
  if (!text && !streaming) return null
  // The pill reads the message's own citations, so it must honour the citations switch too - otherwise
  // turning citations off would hide the markers but leave the "Quellen" pill behind.
  const sources = citationMarkers && message ? citedSources([message]) : []
  return (
    <div className="turn turn-agent" data-message-id={message?.id}>
      <div className={`answer${streaming ? ' is-streaming' : ''}`}>
        <Markdown
          text={text}
          streaming={streaming}
          labels={labels}
          citations={citations}
          message={message}
          renderAnnotation={renderAnnotation}
          onOpenSource={onOpenSource}
        />
      </div>
      {streaming || sources.length === 0 ? null : (
        <AnswerSources
          sources={sources}
          labels={labels}
          onOpen={(source) => onOpenSource?.(source.citation)}
        />
      )}
      {streaming ? null : (
        <AnswerFooter
          text={text}
          timestamp={timestamp}
          labels={labels}
          language={language}
          rating={rating}
          note={note}
          regenerating={regenerating}
          onRate={onRate}
          onRegenerate={onRegenerate}
          extraActions={extraActions}
          message={message}
          canCopy={canCopy}
          canRate={canRate}
          showTime={showTime}
        />
      )}
    </div>
  )
}

function TraceEntry({
  title,
  meta,
  preview,
  children,
  danger,
  labels,
}: {
  title: string
  meta?: string
  preview?: string
  children?: React.ReactNode
  danger?: boolean
  labels: Labels
}) {
  const [open, setOpen] = useState(false)
  const bodyId = React.useId()
  return (
    <div className={`trace-entry${danger ? ' is-error' : ''}`}>
      <DisclosureHead
        className="trace-entry-head"
        expanded={open}
        label={open ? labels.collapse(title) : labels.expand(title)}
        controls={bodyId}
        onToggle={() => setOpen((value) => !value)}
      >
        <span className="trace-name">{title}</span>
        {preview && !open ? (
          <span className="trace-preview">
            <VisibleText text={preview} />
          </span>
        ) : null}
        {meta ? <span className="trace-meta">{meta}</span> : null}
      </DisclosureHead>
      {open ? <div id={bodyId} className="trace-entry-body">{children}</div> : null}
    </div>
  )
}

/** The opening tag of an untrusted-content block, on its own line; see {@link readableToolOutput}. */
const ENVELOPE_OPEN = /<untrusted_[a-z_]+ source="[^"\n]*">\n/g
/** Its closing tag, on its own line. */
const ENVELOPE_CLOSE = /\n<\/untrusted_[a-z_]+>/g

/**
 * A tool's answer as a person reads it: without the `<untrusted_…>` tags around its data (#552).
 *
 * Those tags tell the model that what stands between them is data rather than instructions; to a
 * reader of the trace they are XML plumbing around the text they came for. Only the tags go, never
 * the text between them. The match is exact because the wrapping is (`UntrustedEnvelope.wrap`): an
 * opening tag with its `source` on a line of its own, a closing tag on a line of its own, and any
 * tag-like text inside the block escaped when it was wrapped - so every tag this finds is one the
 * framework put there.
 */
export function readableToolOutput(output: string): string {
  return output.replace(ENVELOPE_OPEN, '').replace(ENVELOPE_CLOSE, '')
}

function TraceBlock({
  label,
  text,
  danger,
  labels,
}: {
  label: string
  text: string
  danger?: boolean
  labels: Labels
}) {
  const [more, setMore] = useState(false)
  const Button = usePart('Button')
  const limit = 2000
  const long = text.length > limit
  const shown = !long || more ? text : `${text.slice(0, limit)}\n…`
  if (!text) return null
  return (
    <div className={`trace-block${danger ? ' is-error' : ''}`}>
      <div className="trace-block-label">{label}</div>
      <pre>
        <VisibleText text={shown} />
      </pre>
      {long ? (
        <div className="trace-more">
          <Button
            label={more ? labels.showLess : labels.showMore(text.length - limit)}
            display="label-only"
            appearance="link"
            onClick={() => setMore((value) => !value)}
          />
        </div>
      ) : null}
    </div>
  )
}

/** How a question in the trace ended, or that it still waits. */
function interactionEndText(end: InteractionEnd | undefined, labels: Labels): string {
  switch (end) {
    case 'RESOLVED':
      return labels.answered
    case 'TIMED_OUT':
      return labels.timedOut
    case 'CANCELLED':
      return labels.stopped
    case 'INTERRUPTED':
      return labels.approvalOutcomeInterrupted
    default:
      return labels.waiting
  }
}

function interactionPreview(item: InteractionRequest): string {
  return (item.header || item.question).replace(/\s+/g, ' ').slice(0, 80)
}

/**
 * What the recorded approval was about, in the reader's language.
 *
 * The same sentence the live card showed, from the same function: the history used to print the
 * server's English `displayReason`, so a German chat recorded "Modifies shared application
 * data." under a card that had said "Ändert gemeinsame Anwendungsdaten." (#512).
 */
function approvalPreview(item: ApprovalRequest, labels: Labels): string {
  return (approvalChange(item, labels) || approvalReason(item, labels)).replace(/\s+/g, ' ').slice(0, 80)
}

function TraceEvent({
  item,
  results,
  labels,
}: {
  item: ChatMessage
  results: Map<string, ToolResult>
  labels: Labels
}) {
  switch (item.type) {
    case 'thinking':
      return (
        <TraceEntry labels={labels} title={labels.thinking} preview={item.content.replace(/\s+/g, ' ').slice(0, 80)}>
          <TraceBlock label={labels.thinking} text={item.content} labels={labels} />
        </TraceEntry>
      )
    case 'tool_call': {
      const result = results.get(item.toolUseId)
      return (
        <TraceEntry
          labels={labels}
          title={item.name}
          preview={toolPreview(item)}
          meta={item.status === 'running' ? labels.running : formatDuration(item.durationMs)}
          danger={item.status === 'error' || result?.isError}
        >
          <ToolArguments args={item.input} labels={labels} />
          {result ? (
            <TraceBlock
              label={result.isError ? labels.error : labels.result}
              text={readableToolOutput(result.output)}
              danger={result.isError}
              labels={labels}
            />
          ) : item.status === 'running' ? (
            <TraceBlock label={labels.result} text={`${labels.running}…`} labels={labels} />
          ) : null}
        </TraceEntry>
      )
    }
    case 'assistant_text':
      return (
        <TraceEntry labels={labels} title={labels.output} preview={item.text.replace(/\s+/g, ' ').slice(0, 80)}>
          <div className="trace-block">
            <div className="trace-block-label">{labels.output}</div>
            <div className="trace-block-md">
              <Markdown text={item.text} labels={labels} />
            </div>
          </div>
        </TraceEntry>
      )
    case 'interaction_request': {
      const kind =
        item.interactionType === 'sign_in'
          ? labels.signInKind
          : item.interactionType === 'elicitation'
            ? labels.elicitationKind
            : labels.question
      return (
        <TraceEntry
          labels={labels}
          title={kind}
          meta={interactionEndText(item.end, labels)}
          preview={interactionPreview(item)}
        >
          <TraceBlock label={kind} text={item.question} labels={labels} />
        </TraceEntry>
      )
    }
    case 'approval_request':
      return (
        <TraceEntry
          labels={labels}
          title={labels.approval}
          meta={approvalOutcomeText(item.outcome, labels)}
          preview={approvalPreview(item, labels)}
        >
          <TraceBlock label={labels.tool} text={item.toolName} labels={labels} />
          <TraceBlock label={labels.reason} text={approvalReason(item, labels)} labels={labels} />
        </TraceEntry>
      )
    case 'error':
      return (
        <TraceEntry labels={labels} title={labels.error} danger preview={item.message.replace(/\s+/g, ' ').slice(0, 80)}>
          <TraceBlock label={labels.error} text={item.message} danger labels={labels} />
        </TraceEntry>
      )
    default:
      return null
  }
}

function DetailedTrace({
  events,
  results,
  labels,
  effort,
  model,
}: {
  events: ChatMessage[]
  results: Map<string, ToolResult>
  labels: Labels
  effort: string
  model: string
}) {
  const [open, setOpen] = useState(false)
  const bodyId = React.useId()
  const toolCount = events.filter((item) => item.type === 'tool_call').length
  const label = toolCount ? labels.toolsUsed(toolCount) : labels.stepsUsed(events.length)

  return (
    <div className="trace-panel">
      <DisclosureHead
        className="trace-panel-head"
        expanded={open}
        label={open ? labels.collapse(labels.trace) : labels.expand(labels.trace)}
        controls={bodyId}
        onToggle={() => setOpen((value) => !value)}
      >
        <span>{labels.trace}</span>
        <span className="trace-panel-summary">{label}</span>
        {/* What the turn was actually run with, so a trace can be read without guessing. */}
        {effort ? <span className="trace-effort">{`${labels.effort}: ${effortLabel(effort, labels)}`}</span> : null}
        {model ? <span className="trace-effort">{model}</span> : null}
      </DisclosureHead>
      {open ? (
        <div id={bodyId} className="trace-panel-body">
          {events.map((item) => (
            <TraceEvent key={item.id} item={item} results={results} labels={labels} />
          ))}
        </div>
      ) : null}
    </div>
  )
}

/**
 * The run's own activity, collapsed to one line above the answer.
 *
 * A finished run says how many steps it took and nothing else; expanding shows them. The line is
 * quiet on purpose - what the agent did is available, not announced. A run that was stopped before
 * it finished - by the user, or by a server restart (#598) - does not claim to be done: the notice
 * under its answer says why it stopped, this line only that it did.
 */
function RunSummary({
  events,
  results,
  labels,
  busy,
  stopped = false,
  startOpen = false,
  cost = '',
  tokens = '',
  tokensTip = '',
  writing = false,
}: {
  events: ChatMessage[]
  results: Map<string, ToolResult>
  labels: Labels
  busy: boolean
  stopped?: boolean
  startOpen?: boolean
  /** What the run cost, formatted; empty while unknown. */
  cost?: string
  /** The tokens the run consumed, formatted; empty while unknown. */
  tokens?: string
  /** Every count of the run's tokens, for the tooltip of `tokens`. */
  tokensTip?: string
  /** Whether the answer of the model request in progress is streaming its text. */
  writing?: boolean
}) {
  const [open, setOpen] = useState(startOpen)
  const bodyId = React.useId()
  if (events.length === 0) return null
  const steps = events.filter((item) => item.type === 'tool_call').length || events.length
  const step = busy ? currentStep(events, writing, labels) : ''
  const line = busy ? step || labels.working : stopped ? labels.runStepsStopped(steps) : labels.runSteps(steps)
  return (
    <div className={`run-summary${open ? ' is-open' : ''}`}>
      <DisclosureHead
        className="run-summary-head"
        expanded={open}
        label={open ? labels.collapse(labels.trace) : labels.expand(labels.trace)}
        controls={bodyId}
        onToggle={() => setOpen((v) => !v)}
      >
        <span className={busy ? 'run-summary-label is-live' : 'run-summary-label'}>
          <VisibleText text={line} />
        </span>
        {tokens && !busy ? (
          <span className="run-summary-tokens" {...tooltipProps(tokensTip)}>
            {tokens}
          </span>
        ) : null}
        {cost && !busy ? <span className="run-summary-cost">{cost}</span> : null}
      </DisclosureHead>
      {open ? (
        <div id={bodyId} className="run-summary-body">
          {events.map((item) => (
            <TraceEvent key={item.id} item={item} results={results} labels={labels} />
          ))}
        </div>
      ) : null}
    </div>
  )
}

/**
 * What the run is doing right now, for the collapsed line of a running run.
 *
 * A model can think for minutes before its next step (TopLogic/tl-ai#602 measured almost four on
 * Claude Opus 5.5), and a tool such as a build can run as long; a line that only says "working" for
 * that long reads as a hang. While the latest step is thinking, the line shows the start of its
 * newest paragraph; the summary arrives paragraph by paragraph, so the line moves on as the model
 * does. While the latest step is a running tool call, it names the tool and what the call is about
 * (see {@link toolPreview}). Empty when the latest step is neither, when a thought has no text yet,
 * or when the request that thought is already {@code writing} its answer.
 */
function currentStep(events: ChatMessage[], writing: boolean, labels: Labels): string {
  const last = events[events.length - 1]
  if (last?.type === 'tool_call') {
    if (last.status === 'done' || last.status === 'error') return ''
    const preview = toolPreview(last)
    return preview ? `${last.name}: ${preview}` : last.name
  }
  // A model request thinks before it writes, so once its text streams the thought is over.
  if (last?.type !== 'thinking' || writing) return ''
  const paragraphs = last.content.split(/\n\s*\n/).map((p) => p.replace(/\*\*/g, '').replace(/\s+/g, ' ').trim())
  const newest = paragraphs.filter((p) => p.length > 0).pop() ?? ''
  return newest ? `${labels.thinking}: ${oneLine(newest)}` : ''
}

/** A text cut to one short line of the collapsed run line. */
function oneLine(text: string): string {
  return text.length > THOUGHT_CHARS ? `${text.slice(0, THOUGHT_CHARS).trimEnd()}…` : text
}

/** The argument in which a tool call says, for a person, what it does (Claude Code's Bash sends one). */
const TOOL_DESCRIPTION_ARG = 'description'

/**
 * What a tool call is about, in one line: its {@link TOOL_DESCRIPTION_ARG} argument when it has
 * one, else its first argument - a string as it is, any other value as JSON. Empty for a call
 * without arguments.
 */
export function toolPreview(call: ToolCall): string {
  const input = parseArguments(call.input)
  let value: unknown
  if (input && typeof input === 'object' && !Array.isArray(input)) {
    const args = input as Record<string, unknown>
    const description = args[TOOL_DESCRIPTION_ARG]
    value = typeof description === 'string' && description.trim() ? description : Object.values(args)[0]
  } else {
    value = input
  }
  if (value == null) return ''
  // A list of plain values - the ids getInstance is given - reads as the values, not as JSON.
  const plain = Array.isArray(value) && value.every((entry) => entry == null || typeof entry !== 'object')
  const text = plain ? (value as unknown[]).map(String).join(', ') : valueText(value)
  return oneLine(text.replace(/\s+/g, ' ').trim())
}

/**
 * The height in pixels the transcript needs to show the button to its end. A card over the composer may
 * leave less.
 */
const JUMP_ROOM = 64

/** How much of the newest thought, or of a tool call's preview, the collapsed line shows. */
const THOUGHT_CHARS = 80

/**
 * What a failed run leaves in the thread, in the place the answer would have taken.
 *
 * The sentence is derived from the failure's kind rather than stored with the message, because the
 * same run is read back from the server after a reload and both have to say the same thing - the
 * server keeps the provider's own words and the kind, not a translated sentence. Those words follow
 * underneath: they are what a bug report needs. Where the message is the application's own sentence
 * in the reader's language - a provider without credentials, an exhausted usage limit - it is shown
 * once.
 */
function ErrorCard({ item, language }: { item: ErrorMessage; language: Language }) {
  const detail = item.message.trim()
  const text = providerErrorText(item.code, language, detail)
  return (
    <div className="error-card">
      <div>
        <VisibleText text={text} />
      </div>
      {detail && detail !== text ? (
        <div className="error-card-detail">
          <VisibleText text={detail} />
        </div>
      ) : null}
    </div>
  )
}

/** How much of a notice's detail is shown before the reader asks for the rest. */
const NOTICE_DETAIL_CHARS = 300

/**
 * Something that happened around the turn rather than in it: a model switch, a rollback, a cancel.
 *
 * Quieter than an {@link ErrorCard} on purpose: the run itself did not fail, so this is a line of
 * context under the turn's steps, not a card demanding attention. The sentence is translated and
 * comes from the notice's kind; the server's own line sits under it, exactly as the error card
 * keeps the provider's words (#429).
 *
 * A rollback wears the warning accent, because there the answer above it may well say the work is
 * done while none of it was saved - a model switch changes nothing the reader has to act on. Still
 * an accent and not a red wall: what happened is that a change did not happen.
 *
 * The detail is the server's plain text, never markdown, and a long one is cut to a readable head
 * with an expander, the way a tool's arguments are: a commit failure can report a reason of any
 * length, and a notice must not push the answer off the screen.
 */
function NoticeLine({ item, language }: { item: NoticeMessage; language: Language }) {
  const labels = bundle(language)
  const [open, setOpen] = useState(false)
  const Button = usePart('Button')
  if (item.kind === 'lead_woken' && item.woken?.length) {
    return <WokenLine woken={item.woken} labels={labels} />
  }
  const warning = item.kind === 'transaction_rolled_back'
  const detail = item.detail.trim()
  const long = detail.length > NOTICE_DETAIL_CHARS
  const shown = !long || open ? detail : `${detail.slice(0, NOTICE_DETAIL_CHARS)}…`
  return (
    <div className={`notice-line${warning ? ' is-warning' : ''}`} role={warning ? 'status' : undefined}>
      <div>
        {noticeText(item.kind, labels)}
      </div>
      {detail ? (
        <div className="notice-line-detail">{warning ? `${labels.reason}: ${shown}` : shown}</div>
      ) : null}
      {long ? (
        <div className="notice-line-more">
          <Button
            label={open ? labels.showLess : labels.showMore(detail.length - NOTICE_DETAIL_CHARS)}
            display="label-only"
            appearance="link"
            onClick={() => setOpen((value) => !value)}
          />
        </div>
      ) : null}
    </div>
  )
}

/**
 * The line in place of the user's bubble of a turn subagents started: who reported back, and why.
 *
 * Each name is a link to that subagent's card, which may stand turns further up: with three
 * subagents and three such turns, "subagents reported back" alone does not say which card to look
 * at. A question is the subagent's own text, so it is shown as plain text, cut where the server cut it.
 */
function WokenLine({ woken, labels }: { woken: WokenSubagent[]; labels: Labels }) {
  const Button = usePart('Button')
  return (
    <div className="notice-line is-woken">
      <ul className="woken-list">
        {woken.map((item) => {
          const name = subagentDisplayName(item)
          return (
            <li key={`${item.parentToolCallId}|${item.subagentId}`} className={`woken-${item.reason.toLowerCase()}`}>
              <Button
                label={name}
                display="label-only"
                appearance="link"
                aria-label={labels.wokenShowCard(name)}
                onClick={(event) => showSubagentCard(event.currentTarget, item)}
              />{' '}
              {wokenReason(item, labels)}
              {item.reason === 'ASKS' && item.question ? (
                <span className="woken-question">
                  {' '}
                  <VisibleText text={item.question} />
                </span>
              ) : null}
            </li>
          )
        })}
      </ul>
      <div>{labels.leadWokenContinues}</div>
    </div>
  )
}

function wokenReason(item: WokenSubagent, labels: Labels): string {
  switch (item.reason) {
    case 'LIMIT':
      return labels.wokenLimit
    case 'FAILED':
      return labels.wokenFailed
    case 'CANCELLED':
      return labels.wokenCancelled
    case 'ASKS':
      return labels.wokenAsks
    default:
      return labels.wokenFinished
  }
}

/** How long a card a woken line pointed at stays marked. */
const CARD_HIGHLIGHT_MS = 2000

/**
 * Scrolls the card of the given subagent into view and marks it for a moment.
 *
 * Looked up within the transcript the link stands in, never in the whole page: a page may show two
 * chats, and subagent ids are unique only within a chat. The card is keyed by its starting call as
 * well, so that a link finds the card of exactly the subagent it names.
 */
export function showSubagentCard(from: Element, item: Pick<WokenSubagent, 'subagentId' | 'parentToolCallId'>): boolean {
  const scope = from.closest('.thread') ?? from.ownerDocument
  const cards = Array.from(scope.querySelectorAll<HTMLElement>('[data-subagent-id]'))
  const card =
    cards.find((el) => el.dataset.subagentId === item.subagentId && el.dataset.parentCall === item.parentToolCallId) ??
    cards.find((el) => el.dataset.subagentId === item.subagentId)
  if (!card) return false
  // An ended card may be folded behind its turn's summary row; its list unfolds first.
  card.dispatchEvent(new Event(REVEAL_CARD_EVENT, { bubbles: true }))
  card.scrollIntoView({ block: 'center' })
  card.classList.add('is-highlighted')
  card.ownerDocument.defaultView?.setTimeout(() => card.classList.remove('is-highlighted'), CARD_HIGHLIGHT_MS)
  // The toggle of the card's head is its first tab stop and names the card.
  card.querySelector<HTMLElement>('.subagent-card-top button[aria-expanded]')?.focus({ preventScroll: true })
  return true
}

/** The sentence a notice of the given kind reads, in the reader's language. */
function noticeText(kind: NoticeKind, labels: Labels): string {
  switch (kind) {
    case 'transaction_rolled_back':
      return labels.transactionRolledBack
    case 'cancelled':
      return labels.cancelled
    case 'interrupted':
      return labels.interrupted
    case 'model_switched':
      return labels.modelSwitched
    case 'lead_woken':
      return labels.leadWoken
  }
}

/** The chat's own dots, for a transcript whose element configures no `working-indicator`. */
const DOTS: WorkingIndicatorForm = { kind: 'dots' }

/**
 * The answer's place, held while the run has produced no text yet.
 *
 * Three pulsing dots, or what the element's `working-indicator` names in their place - an
 * application's own animation (see `working-indicator.tsx`).
 *
 * A turn that calls no tool has nothing else to show: without this the thread is the question and
 * then an empty column for as long as the model takes, which reads as a chat that swallowed the
 * message rather than as one that is working (#429). The dots sit where the answer will be, so the
 * text grows out of them instead of appearing somewhere new.
 *
 * Decorative: the thread's own live region already announces that an answer is being generated, and
 * a second announcement of the same fact is noise.
 */
function PendingAnswer({ indicator }: { indicator: WorkingIndicatorForm }) {
  return (
    <div className="turn turn-agent">
      <div className="answer is-pending">
        <WorkingIndicator form={indicator} />
      </div>
    </div>
  )
}

/**
 * The quiet line between the question and the answer.
 *
 * Reserved even while the run is still going, so the answer does not jump down the moment the
 * duration becomes known. It says "working" from the send on - before `run_started` there is no
 * run to read a duration from, and that gap is exactly when the user is waiting for a sign.
 */
function RunMetaLine({
  meta,
  summary,
  busy,
  cost,
  tokens,
  tokensTip,
  labels,
}: {
  meta: RunMeta | null
  summary: string
  busy: boolean
  /** What the run cost, formatted; empty while unknown. */
  cost: string
  /** The tokens the run consumed, formatted; empty while unknown. */
  tokens: string
  /** Every count of the run's tokens, for the tooltip of `tokens`. */
  tokensTip: string
  labels: Labels
}) {
  const worked = meta?.durationMs != null ? labels.workedFor(formatDuration(meta.durationMs)) : ''
  const label = worked || (busy ? labels.working : '')
  if (!label && !summary && !cost && !tokens) return null
  return (
    <div className="run-meta">
      {label ? <span className={busy && !worked ? 'is-live' : undefined}>{label}</span> : null}
      {label && summary ? <span className="run-meta-dot" aria-hidden="true" /> : null}
      {summary ? <span className="run-meta-summary">{summary}</span> : null}
      {tokens && (label || summary) ? <span className="run-meta-dot" aria-hidden="true" /> : null}
      {tokens ? (
        <span className="run-meta-tokens" {...tooltipProps(tokensTip)}>
          {tokens}
        </span>
      ) : null}
      {cost && (label || summary || tokens) ? <span className="run-meta-dot" aria-hidden="true" /> : null}
      {cost ? <span className="run-meta-cost">{cost}</span> : null}
    </div>
  )
}

/** What a run cost, in the user's language; empty while it has not reported a cost. */
function runCostText(meta: RunMeta | null, language: string): string {
  if (!meta || meta.cost === undefined || !meta.currency || meta.cost <= 0) return ''
  return formatMoney(meta.cost, meta.currency, language)
}

interface AgentRunProps {
  turn: RunTurn
  results: Map<string, ToolResult>
  traceMode: TraceMode
  /** Whether *this* turn is the one being run - never a finished turn above it. */
  busy: boolean
  labels: Labels
  language: Language
  effort: string
  rating: Rating
  note?: string
  regenerating: boolean
  onRate?: (rating: Rating, note?: string) => void
  onRegenerate?: () => void
  renderAnnotation?: CitationRender
  extraActions?: MessageAction[]
  onOpenSource?: (citation: Citation) => void
  canCopy?: boolean
  canRate?: boolean
  citationMarkers?: boolean
  showTimestamp?: boolean
  workingIndicator?: WorkingIndicatorForm
  /** The background subagents this turn started, drawn under its steps. */
  subagentCards?: SubagentCardModel[]
  onLoadSubagentTranscript?: (id: string, runId?: string) => Promise<ChatMessage[]>
  /** Writes to a running subagent from its card; without it the cards offer no field. */
  onSendSubagentMessage?: SendToSubagent
  /** Stops a subagent from its card; without it the cards offer no stop. */
  onCancelSubagent?: (id: string, parentToolCallId?: string) => Promise<void>
  /** What the agent the user talks to is called, for a card whose subagent waits for it. */
  leadName?: string
}

const AgentRun = React.memo(function AgentRun({
  turn,
  results,
  traceMode,
  busy,
  labels,
  language,
  effort,
  rating,
  note,
  regenerating,
  onRate,
  onRegenerate,
  renderAnnotation,
  extraActions,
  onOpenSource,
  canCopy = true,
  canRate = true,
  citationMarkers = true,
  showTimestamp = true,
  workingIndicator = DOTS,
  subagentCards = [],
  onLoadSubagentTranscript,
  onSendSubagentMessage,
  onCancelSubagent,
  leadName,
}: AgentRunProps) {
  const answer = lastAnswer(turn.events, busy)
  const events = traceEvents(turn.events, answer)
  const tools = toolsOf(turn.events)
  const meta = runMetaOf(turn.events)
  const cost = runCostText(meta, language)
  const tokens = tokensText(meta?.usage, labels)
  const tokensTip = tokensBreakdown(meta?.usage, labels)
  const summaryLine = traceMode === 'summary' ? overviewLine(tools, labels) : ''
  // The summary line counts what the agent *did*. An error is not a step it took, and it has its
  // own card below in this mode - counted, a failed turn would claim to be "done in 1 step".
  const steps = events.filter((item) => item.type !== 'error')
  // `turn_started` opens an empty streaming message; rendering it draws nothing at all, because the
  // streaming caret hangs off the last markdown element and there is none yet. An earlier text of
  // the run stands in its place (`lastAnswer`); a run that has written nothing yet shows the
  // placeholder until the first delta gives the bubble something to show.
  const pending = busy && !answer?.text

  return (
    <div className="agent-run">
      {notices(turn.events, 'lead_woken').map((item) => (
        <NoticeLine key={item.id} item={item} language={language} />
      ))}
      {traceMode === 'summary' && steps.length > 0 ? (
        <RunSummary
          events={steps}
          results={results}
          labels={labels}
          busy={busy}
          stopped={notices(turn.events, 'cancelled').length + notices(turn.events, 'interrupted').length > 0}
          cost={cost}
          tokens={tokens}
          tokensTip={tokensTip}
          writing={Boolean(answer?.isStreaming && answer.text)}
        />
      ) : (
        <RunMetaLine
          meta={meta}
          summary={summaryLine}
          busy={busy}
          cost={cost}
          tokens={tokens}
          tokensTip={tokensTip}
          labels={labels}
        />
      )}
      {traceMode === 'detailed' && events.length > 0 ? (
        <DetailedTrace events={events} results={results} labels={labels} effort={effort} model={''} />
      ) : null}
      {notices(turn.events, 'model_switched').map((item) => (
        <NoticeLine key={item.id} item={item} language={language} />
      ))}
      {notices(turn.events, 'transaction_rolled_back').map((item) => (
        <NoticeLine key={item.id} item={item} language={language} />
      ))}
      {subagentCards.length > 0 && onLoadSubagentTranscript ? (
        // Under the turn's steps and above its answer: the subagents were started on the way to it,
        // and each card shows only what its own subagent does.
        <SubagentCards
          cards={subagentCards}
          labels={labels}
          onLoadTranscript={onLoadSubagentTranscript}
          onSendMessage={onSendSubagentMessage}
          onCancel={onCancelSubagent}
          leadName={leadName}
        />
      ) : null}
      {pending ? <PendingAnswer indicator={workingIndicator} /> : null}
      {answer && !pending ? (
        <AssistantAnswer
          text={answer.text}
          streaming={answer.isStreaming}
          timestamp={answer.timestamp}
          labels={labels}
          language={language}
          rating={rating}
          note={note}
          regenerating={regenerating}
          onRate={onRate}
          onRegenerate={onRegenerate}
          citations={citationMarkers ? answer.citations : []}
          message={answer}
          renderAnnotation={renderAnnotation}
          extraActions={extraActions}
          onOpenSource={onOpenSource}
          canCopy={canCopy}
          canRate={canRate}
          citationMarkers={citationMarkers}
          showTime={showTimestamp}
        />
      ) : null}
      {notices(turn.events, 'cancelled').map((item) => (
        <NoticeLine key={item.id} item={item} language={language} />
      ))}
      {notices(turn.events, 'interrupted').map((item) => (
        <NoticeLine key={item.id} item={item} language={language} />
      ))}
      {traceMode !== 'detailed'
        ? turn.events
            .filter((item) => item.type === 'error')
            .map((item) =>
              item.type === 'error' ? <ErrorCard key={item.id} item={item} language={language} /> : null,
            )
        : null}
    </div>
  )
})

/**
 * One turn's answer, with what only this turn needs worked out here rather than in the thread.
 *
 * The thread re-renders on every streamed word. Handed fresh closures and a fresh card list, every
 * finished turn above the running one re-rendered with it and worked out its subagent cards again;
 * here each turn keeps them, so `AgentRun`'s memo holds for every turn the word did not land in.
 */
const TurnRun = React.memo(function TurnRun({
  turn,
  subagents,
  subagentLive,
  delegationLive,
  waitingSubagents,
  rateTurn,
  regenerateTurn,
  ...run
}: Omit<AgentRunProps, 'subagentCards' | 'onRate' | 'onRegenerate'> & {
  subagents?: SubagentActivity[]
  subagentLive?: Record<string, SubagentLive>
  delegationLive?: Record<string, SubagentLive>
  waitingSubagents: Set<string>
  /** Rates a turn; absent where this turn cannot be rated. */
  rateTurn?: (turnIndex: number, rating: Rating, note?: string) => void
  /** Produces a turn's answer again; absent where this turn's cannot be. */
  regenerateTurn?: (messageId: string, turnIndex: number) => void
}) {
  const { onLoadSubagentTranscript } = run
  const computed = useMemo(
    () =>
      subagents && onLoadSubagentTranscript
        ? cardsForTurn(turn.events, subagents, subagentLive ?? {}, waitingSubagents, delegationLive ?? {})
        : undefined,
    [turn.events, subagents, subagentLive, waitingSubagents, delegationLive, onLoadSubagentTranscript],
  )
  // Any subagent's step changes the live state every turn reads; only the turn whose cards it
  // changes has to draw them again.
  const subagentCards = useStable(computed, sameCards)
  const index = turn.index
  const onRate = useMemo(
    () => (rateTurn ? (rating: Rating, note?: string) => rateTurn(index, rating, note) : undefined),
    [rateTurn, index],
  )
  const userId = turn.user?.id
  const onRegenerate = useMemo(
    () => (regenerateTurn && userId ? () => regenerateTurn(userId, index) : undefined),
    [regenerateTurn, userId, index],
  )
  return <AgentRun {...run} turn={turn} subagentCards={subagentCards} onRate={onRate} onRegenerate={onRegenerate} />
})

function sameCards(a: SubagentCardModel[] | undefined, b: SubagentCardModel[] | undefined): boolean {
  if (!a || !b) return a === b
  return a.length === b.length && a.every((card, index) => sameFields(card, b[index]))
}

/** The identifiers of the files that stay on an edited message; `undefined` for one that had none. */
function keepFiles(all: MessageFile[] | undefined, kept: MessageFile[]): string[] | undefined {
  return all?.length ? kept.flatMap((file) => (file.fileId === undefined ? [] : [file.fileId])) : undefined
}

/** A turn the messages still group into as before, so that its memo holds. */
function sameTurn(a: RunTurn, b: RunTurn): boolean {
  return a.id === b.id && a.index === b.index && a.user === b.user && sameItems(a.events, b.events)
}

/** How far above its end, in pixels, a transcript still counts as showing it. */
const END_TOLERANCE = 80

function showsEnd(scroller: HTMLElement): boolean {
  return scroller.scrollHeight - scroller.scrollTop - scroller.clientHeight < END_TOLERANCE
}

export const Thread = React.memo(function Thread({
  controlId = '',
  conversationId,
  messages,
  traceMode,
  welcomeName,
  busy,
  regenerating,
  feedback,
  labels,
  language,
  effort,
  onEditSend,
  onRegenerate,
  onRate,
  title,
  headerEnd,
  headerCaption,
  renderAnnotation,
  extraActions,
  onOpenSource,
  onDownloadFailed,
  canCopy = true,
  canRate = true,
  canRegenerate = true,
  canEdit = true,
  citationMarkers = true,
  showTimestamp = true,
  workingIndicator = DOTS,
  subagents,
  subagentLive,
  delegationLive,
  onLoadSubagentTranscript,
  onSendSubagentMessage,
  onCancelSubagent,
  leadName,
}: {
  /** The control of the conversation, see {@link ConversationHead}; absent: the head stands above the transcript. */
  controlId?: string
  /** The conversation shown, empty for a new one. */
  conversationId?: string | null
  messages: ChatMessage[]
  traceMode: TraceMode
  welcomeName: string
  busy?: boolean
  regenerating: boolean
  feedback: MessageFeedback[]
  labels: Labels
  language: Language
  effort: string
  /** Sends an edited message; `keepFiles` names those of its files that stay, for a message that has any. */
  onEditSend: (messageId: string, turnIndex: number, text: string, keepFiles?: string[]) => Promise<boolean>
  onRegenerate: (messageId: string, turnIndex: number) => void
  onRate: (turnIndex: number, rating: Rating, note?: string) => void
  title: string
  headerEnd?: React.ReactNode
  headerCaption?: React.ReactNode
  renderAnnotation?: CitationRender
  extraActions?: MessageAction[]
  onOpenSource?: (citation: Citation) => void
  /** Tells the user that the file of the given name could not be fetched. */
  onDownloadFailed?: (name: string) => void
  canCopy?: boolean
  canRate?: boolean
  canRegenerate?: boolean
  /** Whether a sent message offers to be edited and sent again. */
  canEdit?: boolean
  citationMarkers?: boolean
  showTimestamp?: boolean
  /** What stands in the answer's place until its first word; the dots unless configured. */
  workingIndicator?: WorkingIndicatorForm
  /** The background subagents of the conversation; without them no subagent card is drawn. */
  subagents?: SubagentActivity[]
  /** What each running subagent has done so far, by subagent id. */
  subagentLive?: Record<string, SubagentLive>
  /** What each synchronous delegation did live, by its `delegate_to_*` call. */
  delegationLive?: Record<string, SubagentLive>
  onLoadSubagentTranscript?: (id: string, runId?: string) => Promise<ChatMessage[]>
  /** Writes to a running subagent from its card; without it the cards offer no field. */
  onSendSubagentMessage?: SendToSubagent
  /** Stops a subagent from its card; without it the cards offer no stop. */
  onCancelSubagent?: (id: string, parentToolCallId?: string) => Promise<void>
  /** What the agent the user talks to is called, for a card whose subagent waits for it. */
  leadName?: string
}) {
  const scroller = useRef<HTMLDivElement>(null)
  const stick = useRef(true)
  const column = useRef<HTMLDivElement>(null)
  const [showJump, setShowJump] = useState(false)
  const Button = usePart('Button')
  // Kept while no result changed, so a streamed word does not hand every turn a new map.
  const toolResults = useStable(
    useMemo(() => messages.filter((message): message is ToolResult => message.type === 'tool_result'), [messages]),
    sameItems,
  )
  const results = useMemo(() => {
    const map = new Map<string, ToolResult>()
    for (const result of toolResults) map.set(result.toolUseId, result)
    return map
  }, [toolResults])
  const turns = useStableTurns(messages)
  // A subagent is waiting while a question or an approval it asked is open; its card says so.
  const waitingSubagents = useStable(
    useMemo(() => subagentsWaitingForUser(messages), [messages]),
    sameMembers,
  )
  const ratings = useMemo(() => {
    const map = new Map<number, MessageFeedback>()
    for (const entry of feedback) map.set(entry.turnIndex, entry)
    return map
  }, [feedback])
  const lastIndex = turns.length - 1
  /** The message being edited in place, if any; editing one closes an edit open on another. */
  const [editingId, setEditingId] = useState<string | null>(null)

  /** Whether the conversation was scrolled to where it opens, which takes a displayed thread. */
  const placed = useRef(false)
  /** Where the user stands in the conversation, as far as it was displayed; a hidden thread tells nothing. */
  const position = useRef(0)
  /**
   * Whether the conversation shows its end since it opened, and the user did not touch it yet. What comes in
   * after the messages then (the line below an answer, a picture) belongs to the opening.
   */
  const opening = useRef(false)
  const endOpening = () => {
    opening.current = false
  }
  const shownConversation = useRef(conversationId)
  shownConversation.current = conversationId
  useEffect(
    () =>
      keepReadingPosition(() => {
        const id = shownConversation.current
        return id && placed.current && !stick.current ? { conversationId: id, top: position.current } : null
      }),
    [],
  )

  // Another conversation opens at its end, wherever the former one was scrolled to.
  useLayoutEffect(() => {
    placed.current = false
    opening.current = false
    stick.current = true
    setShowJump(false)
    setEditingId(null)
  }, [conversationId])

  // Before the end is measured below: what the answer added, or its end shows with it, is followed.
  useLayoutEffect(() => {
    const el = scroller.current
    if (el && stick.current) el.scrollTop = el.scrollHeight
  }, [messages, busy])

  // The end can come into view, or go out of it, without a scroll event: the content becomes shorter
  // or longer, e.g. with the edit form, or the room does. Both heights render the thread again.
  const contentHeight = useElementHeight(column)
  const roomHeight = useElementHeight(scroller)
  const lastRoomHeight = useRef(roomHeight)
  // The conversation opens where the page before left it, else at its end - once it is displayed: the
  // dock of a page loaded with a closed panel shows it later.
  useLayoutEffect(() => {
    const el = scroller.current
    if (!el || placed.current || el.clientHeight === 0 || messages.length === 0) return
    placed.current = true
    const top = takeReadingPosition(conversationId)
    el.scrollTop = top ?? el.scrollHeight
    stick.current = showsEnd(el)
    opening.current = stick.current
    position.current = el.scrollTop
  })
  useLayoutEffect(() => {
    const el = scroller.current
    if (el && el.clientHeight > 0 && showsEnd(el)) {
      stick.current = true
      setShowJump(false)
    }
  })
  useLayoutEffect(() => {
    const el = scroller.current
    const lastRoom = lastRoomHeight.current
    lastRoomHeight.current = roomHeight
    if (!el) return
    // The end keeps in view while an answer grows, and in a smaller room if nothing was below it before.
    const wasAtEnd = lastRoom !== roomHeight && el.scrollHeight - el.scrollTop - lastRoom <= 1
    if (stick.current && (busy || wasAtEnd || (opening.current && el.clientHeight > 0))) {
      el.scrollTop = el.scrollHeight
    } else if (!showsEnd(el)) {
      setShowJump(true)
    }
  }, [contentHeight, roomHeight])

  const jumpToLatest = () => {
    const el = scroller.current
    if (!el) return
    stick.current = true
    setShowJump(false)
    el.scrollTop = el.scrollHeight
  }

  return (
    <div className="thread-shell">
      <ConversationHead
        controlId={controlId}
        title={title || labels.newChat}
        caption={headerCaption}
        end={headerEnd}
      />
      <div className="thread-room">
        <div
          className="thread"
          ref={scroller}
          onPointerDownCapture={endOpening}
          onKeyDownCapture={endOpening}
          onScroll={(event) => {
            // A thread taken out of the display stands nowhere.
            if (event.currentTarget.clientHeight === 0) return
            const { scrollTop, scrollHeight, clientHeight } = event.currentTarget
            // Not a position that only became smaller because the end came closer.
            if (scrollTop < position.current && scrollHeight - scrollTop - clientHeight > 1) endOpening()
            position.current = scrollTop
            const atBottom = showsEnd(event.currentTarget)
            // The event of the scroll to the end may arrive after the content became longer.
            if (opening.current && !atBottom) return
            stick.current = atBottom
            setShowJump(!atBottom)
          }}
        >
          <div className="thread-column" ref={column}>
            {messages.length === 0 ? (
              <div className="welcome">
                <h2>{labels.greeting(welcomeName)}</h2>
                <p>{labels.howCanIHelp}</p>
              </div>
            ) : (
              turns.map((turn, position) => {
                const user = turn.user
                const entry = ratings.get(turn.index)
                return (
                  <div key={turn.id} className="run-block">
                    {user ? (
                      <UserTurn
                        text={user.text}
                        files={user.files}
                        edited={user.edited}
                        labels={labels}
                        editing={editingId === user.id}
                        onStartEdit={busy || !canEdit ? undefined : () => setEditingId(user.id)}
                        onCancelEdit={() => setEditingId(null)}
                        onSubmitEdit={(text, files) => {
                          setEditingId(null)
                          void onEditSend(user.id, turn.index, text, keepFiles(user.files, files))
                        }}
                        onDownloadFailed={onDownloadFailed}
                      />
                    ) : null}
                    <TurnRun
                      turn={turn}
                      results={results}
                      subagents={subagents}
                      subagentLive={subagentLive}
                      delegationLive={delegationLive}
                      waitingSubagents={waitingSubagents}
                      onLoadSubagentTranscript={onLoadSubagentTranscript}
                      onSendSubagentMessage={onSendSubagentMessage}
                      onCancelSubagent={onCancelSubagent}
                      leadName={leadName}
                      traceMode={traceMode}
                      // Only the turn at the bottom can be the running one. Handing `busy` to every
                      // turn made each finished run above it say "Working…" again.
                      busy={busy === true && position === lastIndex}
                      workingIndicator={workingIndicator}
                      labels={labels}
                      language={language}
                      effort={effort}
                      rating={entry?.rating ?? null}
                      note={entry?.note}
                      regenerating={regenerating}
                      rateTurn={canRate && turn.index >= 0 ? onRate : undefined}
                      // Only the last answer can be produced again: regenerating an earlier one would
                      // silently discard everything said after it, which is what editing is for.
                      regenerateTurn={
                        canRegenerate && user && position === lastIndex && !busy ? onRegenerate : undefined
                      }
                      renderAnnotation={renderAnnotation}
                      extraActions={extraActions}
                      onOpenSource={onOpenSource}
                      canCopy={canCopy}
                      canRate={canRate}
                      citationMarkers={citationMarkers}
                      showTimestamp={showTimestamp}
                    />
                  </div>
                )
              })
            )}
          </div>
        </div>
        {showJump && roomHeight >= JUMP_ROOM ? (
          <div className="jump-latest tl-fab__action">
            <Button
              label={labels.jumpToLatest}
              image={ICON_SCROLL_TO_END}
              display="icon-only"
              appearance="secondary"
              onClick={jumpToLatest}
            />
          </div>
        ) : null}
      </div>
      <span className="sr-only" aria-live="polite">
        {busy ? labels.generating : ''}
      </span>
    </div>
  )
})
