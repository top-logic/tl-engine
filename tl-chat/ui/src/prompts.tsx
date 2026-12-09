import { React, isCompositionKey, usePart } from 'tl-react-bridge'
import type { InteractionAnswer } from './api'
import type { bundle } from './i18n'
import { deadlineOf, type ChatAction } from './reducer'
import { DisclosureHead } from './disclosure-head'
import { ToolId } from './tool-id'
import type { ApprovalOutcome, ApprovalRequest, Asker, InteractionRequest } from './types'

const { useEffect, useState } = React

type Labels = ReturnType<typeof bundle>

const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'

export function PromptStack({
  approvals,
  questions,
  onRespond,
  labels,
  dispatch,
}: {
  approvals: ApprovalRequest[]
  questions: InteractionRequest[]
  /** Answers a card; throws when the answer did not reach the server. */
  onRespond: (answer: InteractionAnswer) => Promise<void>
  labels: Labels
  dispatch: React.Dispatch<ChatAction>
}) {
  if (approvals.length === 0 && questions.length === 0) return null
  return (
    <div className="prompt-stack">
      {approvals.map((item) => (
        <ApprovalCard key={item.id} item={item} onRespond={onRespond} labels={labels} dispatch={dispatch} />
      ))}
      {questions.map((item) => (
        <QuestionCard key={item.id} item={item} onRespond={onRespond} labels={labels} dispatch={dispatch} />
      ))}
    </div>
  )
}

function formatCountdown(ms: number): string {
  const total = Math.max(0, Math.round(ms / 1000))
  const minutes = Math.floor(total / 60)
  const seconds = total % 60
  return minutes ? `${minutes}:${String(seconds).padStart(2, '0')}` : `${seconds}s`
}

/**
 * How long the user still has to answer, in milliseconds, kept current every second; `null` for a
 * card that carries no deadline.
 *
 * The deadline is the server's (see {@link deadlineOf}), so a card whose time has run out is one the
 * agent stopped waiting for, whether or not the server has said so yet.
 */
function useTimeLeft(item: ApprovalRequest | InteractionRequest): number | null {
  const deadline = deadlineOf(item)
  const [left, setLeft] = useState(() => (deadline ? deadline - Date.now() : 0))

  useEffect(() => {
    if (!deadline) return
    const tick = () => setLeft(deadline - Date.now())
    tick()
    const timer = window.setInterval(tick, 1000)
    return () => window.clearInterval(timer)
  }, [deadline])

  return deadline ? left : null
}

/**
 * The time left to answer. Nothing is shown for a request that carries no deadline, and a request
 * whose time has run out says so rather than counting into negative numbers.
 */
function Countdown({ left, labels }: { left: number | null; labels: Labels }) {
  if (left === null) return null
  if (left <= 0) {
    return <span className="prompt-countdown is-over">{labels.timeIsUp}</span>
  }
  const urgent = left < 30_000
  return (
    <span className={`prompt-countdown${urgent ? ' is-urgent' : ''}`}>
      <span className="prompt-clock" aria-hidden="true" />
      <time dateTime={`PT${Math.round(left / 1000)}S`}>{formatCountdown(left)}</time>
      <span className="sr-only">{labels.leftToAnswer}</span>
    </span>
  )
}

/**
 * Sends a card's answer and tells whether it failed.
 *
 * An answer that did not reach the server leaves the card open with a line saying so, instead of a
 * rejected promise nobody handles: the agent still waits, and the user can answer again.
 */
function useAnswer(onRespond: (answer: InteractionAnswer) => Promise<void>) {
  const [failed, setFailed] = useState(false)
  const answer = async (given: InteractionAnswer, done: () => void) => {
    setFailed(false)
    try {
      await onRespond(given)
    } catch {
      setFailed(true)
      return
    }
    done()
  }
  return { failed, answer }
}

/** The line in a card whose answer did not reach the server. */
function NotDelivered({ failed, labels }: { failed: boolean; labels: Labels }) {
  return failed ? (
    <p className="prompt-card-error" role="alert">
      {labels.answerNotDelivered}
    </p>
  ) : null
}

function OverlayCard({
  kind,
  title,
  titleTooltip,
  countdown,
  labels,
  children,
  footer,
}: {
  kind: string
  title: React.ReactNode
  titleTooltip?: string
  countdown: React.ReactNode
  labels: Labels
  children: React.ReactNode
  footer: React.ReactNode
}) {
  const [open, setOpen] = useState(true)
  const bodyId = React.useId()
  return (
    <section className={`prompt-card${open ? '' : ' is-collapsed'}`}>
      <DisclosureHead
        className="prompt-card-head"
        expanded={open}
        label={open ? labels.collapse(kind) : labels.expand(kind)}
        controls={bodyId}
        onToggle={() => setOpen((value) => !value)}
      >
        <strong>{kind}</strong>
        {open ? null : <span className="prompt-card-bar">{title}</span>}
        {countdown}
      </DisclosureHead>
      {open ? (
        <div id={bodyId}>
          <h3 className="prompt-card-title" title={titleTooltip}>
            {title}
          </h3>
          {children}
          <footer className="prompt-card-footer">{footer}</footer>
        </div>
      ) : null}
    </section>
  )
}

/**
 * Why the approval is being asked, in the reader's language.
 *
 * Phrased from the tool's mode rather than from the server's `displayReason`: the reason is written
 * once, in English, by the security context, and this is the one moment the user is asked to take
 * responsibility for something. An event from before the mode was carried falls back to the wording
 * it does have.
 */
export function approvalReason(item: ApprovalRequest, labels: Labels): string {
  switch (item.toolMode) {
    case 'USER_SCOPED':
      return labels.approvalUserScoped
    case 'DATA_WRITE':
      return labels.approvalDataWrite
    case 'STRUCTURAL':
      return labels.approvalStructural
    case 'EXTERNAL':
      return labels.approvalExternal
    default:
      return item.displayReason || labels.approvalGeneric
  }
}

/**
 * How a recorded approval ended, in the reader's language.
 *
 * The wire word is an enum constant, and printing it with its underscores rubbed out put
 * "approved for session" into a German transcript (#512). Everything a reader sees about an
 * approval - live card and history alike - is phrased from this file.
 */
export function approvalOutcomeText(outcome: ApprovalOutcome, labels: Labels): string {
  switch (outcome) {
    case 'APPROVED':
      return labels.approvalOutcomeApproved
    case 'APPROVED_FOR_SESSION':
      return labels.approvalOutcomeSession
    case 'REJECTED':
      return labels.approvalOutcomeRejected
    case 'TIMED_OUT':
      return labels.approvalOutcomeTimedOut
    case 'INTERRUPTED':
      return labels.approvalOutcomeInterrupted
    default:
      return labels.waiting
  }
}

/** Nothing worth a block: no arguments at all, or an empty object. */
function isEmptyArguments(value: unknown): boolean {
  if (value == null || value === '') return true
  return typeof value === 'object' && Object.keys(value as object).length === 0
}

/**
 * One argument's value: a string as the tool will really receive it, anything else as JSON.
 *
 * What cannot be written as JSON is printed as it prints itself. Decoded wire data never is such a
 * value, but this block is the last thing between a payload and the reader, and it must not be the
 * reason a transcript fails to render.
 */
export function valueText(value: unknown): string {
  if (typeof value === 'string') return value
  try {
    return JSON.stringify(value, null, 2) ?? String(value)
  } catch {
    return String(value)
  }
}

/**
 * A call's arguments as values: the JSON string the server sent decoded, a decoded input as it is.
 * What does not parse stays the (trimmed) string it arrived as.
 */
export function parseArguments(args: unknown): unknown {
  if (typeof args !== 'string') return args
  const raw = args.trim()
  if (!raw) return ''
  try {
    return JSON.parse(raw)
  } catch {
    return raw
  }
}

/**
 * The call's arguments as text.
 *
 * A named argument per line, and **not** the JSON as it came: `JSON.stringify` writes a newline
 * inside a string as the two characters `\n`, so the one payload the reader most needs to judge -
 * the body of a section the agent is about to write - arrived as a single run-on line of escapes.
 * A value that spans lines therefore starts under its name and keeps the lines it has.
 *
 * What does not parse is shown exactly as it arrived: a payload the card cannot read is still a
 * payload the reader may recognise, and silently dropping it would put the card back where #511
 * found it.
 *
 * The card is handed the JSON string the server sent, the detailed trace whatever the stream
 * decoded the call's input to. Both arrive here, because a call has to read the same in the card
 * and in the transcript the reader opens afterwards.
 */
export function argumentsText(args: unknown): string {
  const parsed = parseArguments(args)
  if (typeof parsed === 'string') return parsed
  if (isEmptyArguments(parsed)) return ''
  if (typeof parsed !== 'object' || Array.isArray(parsed)) return valueText(parsed)
  return Object.entries(parsed as Record<string, unknown>)
    .map(([name, value]) => {
      const text = valueText(value)
      return text.includes('\n') ? `${name}:\n${text}` : `${name}: ${text}`
    })
    .join('\n')
}

/** How much of the payload the card shows before the reader asks for the rest. */
const ARGS_LINES = 12

/** The same ceiling for a payload that is few lines but long ones. */
const ARGS_CHARS = 700

/** The head of the payload: whichever limit it reaches first, and the whole of it if neither. */
function clampArguments(text: string): string {
  const lines = text.split('\n')
  const head = lines.length > ARGS_LINES ? lines.slice(0, ARGS_LINES).join('\n') : text
  return head.length > ARGS_CHARS ? head.slice(0, ARGS_CHARS) : head
}

/**
 * What the tool will be given, so the call can be judged on the merits (#511).
 *
 * Plain text in a `<pre>`, never Markdown and never HTML: this is the model's own payload, and the
 * one job of this block is to show what it really says. The card sits over the composer and must not
 * grow into the page, so the block is bounded in rendered rows and scrolls (#551); a long payload is
 * in addition cut to a head, and the expander puts the rest into the same bounded block.
 *
 * The same block, from the same component, in the detailed trace: the trace entry for the call and
 * the card that asked about it stand one above the other, and printing the raw JSON in one of them
 * meant the reader was shown `\n` escapes where the card had shown lines.
 */
export function ToolArguments({ args, labels }: { args: unknown; labels: Labels }) {
  const [open, setOpen] = useState(false)
  const Button = usePart('Button')
  const text = argumentsText(args)
  if (!text) return null
  const head = clampArguments(text)
  const long = head.length < text.length
  return (
    <div className="tool-args">
      <div className="tool-args-label">{labels.argumentsLabel}</div>
      <pre className="tool-args-text">{!long || open ? text : `${head}\n…`}</pre>
      {long ? (
        <div className="tool-args-more">
          <Button
            label={open ? labels.showLess : labels.showMore(text.length - head.length)}
            display="label-only"
            appearance="link"
            aria-expanded={open}
            onClick={() => setOpen((value) => !value)}
          />
        </div>
      ) : null}
    </div>
  )
}

function ApprovalCard({
  item,
  onRespond,
  labels,
  dispatch,
}: {
  item: ApprovalRequest
  onRespond: (answer: InteractionAnswer) => Promise<void>
  labels: Labels
  dispatch: React.Dispatch<ChatAction>
}) {
  const Button = usePart('Button')
  const left = useTimeLeft(item)
  const expired = left !== null && left <= 0
  const { failed, answer } = useAnswer(onRespond)
  const send = (response: 'APPROVED' | 'APPROVED_FOR_SESSION' | 'REJECTED') =>
    void answer({ requestId: item.approvalRequestId, response, toolName: item.toolName }, () =>
      dispatch({ type: 'RESOLVE_APPROVAL', approvalRequestId: item.approvalRequestId, outcome: response }),
    )
  return (
    <OverlayCard
      kind={labels.approval}
      title={item.toolName ? <ToolId id={item.toolName} /> : null}
      titleTooltip={item.toolName}
      labels={labels}
      countdown={<Countdown left={left} labels={labels} />}
      footer={
        <>
          <Button
            label={labels.deny}
            display="label-only"
            appearance="ghost"
            danger
            disabled={expired}
            onClick={() => send('REJECTED')}
          />
          <Button
            label={labels.allowThisChat}
            display="label-only"
            appearance="ghost"
            disabled={expired}
            onClick={() => send('APPROVED_FOR_SESSION')}
          />
          {/*
           * Outlined, not the accented primary button the question card continues with: letting a
           * tool write is a decision, not the obvious way on, and an accented button is answered by
           * reflex (#511). The reader is meant to have read the payload above it.
           */}
          <Button
            label={labels.allowOnce}
            display="label-only"
            appearance="secondary"
            disabled={expired}
            onClick={() => send('APPROVED')}
          />
        </>
      }
    >
      <NotDelivered failed={failed} labels={labels} />
      <AskedBy asker={item.askedBy} labels={labels} />
      {item.summary ? (
        <>
          <p className="prompt-card-body">{item.summary}</p>
          {/* The arguments name objects by their ids, which the summary has already named. */}
          <details className="prompt-card-details">
            <summary>{labels.approvalDetails}</summary>
            <p className="prompt-card-reason">{approvalReason(item, labels)}</p>
            <ToolArguments args={item.argsJson} labels={labels} />
          </details>
        </>
      ) : (
        <>
          <p className="prompt-card-body">{approvalReason(item, labels)}</p>
          <ToolArguments args={item.argsJson} labels={labels} />
        </>
      )}
      {item.toolName ? (
        <p className="prompt-card-note">{labels.allowThisChatHint(<ToolId id={item.toolName} />)}</p>
      ) : null}
    </OverlayCard>
  )
}

/**
 * The line that names the background subagent asking, so that the user does not answer a worker
 * believing the agent they talk to asked. Nothing when that agent asks itself.
 */
function AskedBy({ asker, labels }: { asker?: Asker; labels: Labels }) {
  if (!asker) return null
  return <p className="prompt-card-asker">{labels.askedBySubagent(asker.subagentId, asker.agent)}</p>
}

/**
 * One answer a question offers, drawn the way the engine draws the options of a choice field: a
 * checkbox (the part `Checkbox`) where several answers may be chosen, a native radio button of the
 * question's group where one is chosen. The letter, the answer and its description are the label,
 * which names the input and is part of its hit area.
 */
function ChoiceOption({
  multiSelect,
  group,
  letter,
  text,
  description,
  checked,
  onChoose,
}: {
  multiSelect: boolean
  /** The name of the radio group of the question. */
  group: string
  letter: string
  text: string
  description?: string
  checked: boolean
  onChoose: () => void
}) {
  const Checkbox = usePart('Checkbox')
  const label = (
    <>
      <span className="prompt-letter">{letter}</span>
      <span>
        {text}
        {description ? <em>{description}</em> : null}
      </span>
    </>
  )
  if (multiSelect) {
    return <Checkbox checked={checked} label={label} onChange={onChoose} />
  }
  return (
    <label className="tl-choice tl-type-body">
      <input type="radio" className="tl-radio" name={group} checked={checked} onChange={onChoose} />
      {label}
    </label>
  )
}

function QuestionCard({
  item,
  onRespond,
  labels,
  dispatch,
}: {
  item: InteractionRequest
  onRespond: (answer: InteractionAnswer) => Promise<void>
  labels: Labels
  dispatch: React.Dispatch<ChatAction>
}) {
  const [text, setText] = useState('')
  const [picked, setPicked] = useState<string[]>([])
  // Whether the "own answer" row is chosen. Every choice has one (#679): options that do not fit
  // used to leave the user nothing but "skip", and the agent with nothing to go on.
  const [own, setOwn] = useState(false)
  const Button = usePart('Button')
  const optionGroup = React.useId()
  const choice = item.interactionType === 'choice' && item.options ? item.options : null
  const left = useTimeLeft(item)
  const expired = left !== null && left <= 0
  const { failed, answer } = useAnswer(onRespond)
  const submit = (response: string, ownWords?: string) =>
    void answer({ requestId: item.requestId, response, ...(ownWords ? { ownWords } : {}) }, () =>
      dispatch({ type: 'RESOLVE_INTERACTION', requestId: item.requestId }),
    )
  const toggle = (label: string) => {
    setPicked((prev) => {
      if (item.multiSelect) {
        return prev.includes(label) ? prev.filter((value) => value !== label) : [...prev, label]
      }
      return [label]
    })
    // One answer in a single select: picking an option takes the own answer back.
    if (!item.multiSelect) setOwn(false)
  }
  const toggleOwn = () => {
    if (item.multiSelect) {
      setOwn((value) => !value)
    } else {
      setOwn(true)
      setPicked([])
    }
  }
  const ownWords = own ? text.trim() : ''
  const canContinue = !expired && (choice ? picked.length > 0 || Boolean(ownWords) : Boolean(text.trim()))
  // The typed text travels beside the labels, never joined into them, so the server can tell the
  // agent which part the user wrote.
  const send = () => (choice ? submit(picked.join(', '), ownWords) : submit(text.trim()))
  return (
    <OverlayCard
      kind={labels.question}
      title={item.header || item.question}
      labels={labels}
      countdown={<Countdown left={left} labels={labels} />}
      footer={
        <>
          <Button
            label={labels.skip}
            display="label-only"
            appearance="ghost"
            disabled={expired}
            onClick={() => submit('skipped')}
          />
          <Button
            label={labels.continueLabel}
            display="label-only"
            appearance="primary"
            disabled={!canContinue}
            onClick={send}
          />
        </>
      }
    >
      <NotDelivered failed={failed} labels={labels} />
      <AskedBy asker={item.askedBy} labels={labels} />
      {item.header && item.question !== item.header ? <p className="prompt-card-body">{item.question}</p> : null}
      {choice ? (
        <>
          <div className="prompt-options" role={item.multiSelect ? 'group' : 'radiogroup'}>
            {choice.map((option, index) => (
              <ChoiceOption
                key={option.label}
                multiSelect={item.multiSelect === true}
                group={optionGroup}
                letter={LETTERS[index] || String(index + 1)}
                text={option.label}
                description={option.description}
                checked={picked.includes(option.label)}
                onChoose={() => toggle(option.label)}
              />
            ))}
            <ChoiceOption
              multiSelect={item.multiSelect === true}
              group={optionGroup}
              letter={LETTERS[choice.length] || String(choice.length + 1)}
              text={labels.ownAnswer}
              checked={own}
              onChoose={toggleOwn}
            />
          </div>
          {own ? (
            <input
              className="prompt-input"
              value={text}
              aria-label={labels.ownAnswer}
              onChange={(event) => setText(event.target.value)}
              onKeyDown={(event) => {
                // The Enter that ends a composition is the input method's: the answer is not finished.
                if (event.key === 'Enter' && !isCompositionKey(event.nativeEvent) && canContinue) {
                  event.preventDefault()
                  send()
                }
              }}
              placeholder={labels.yourAnswer}
              autoFocus
            />
          ) : null}
        </>
      ) : (
        <input
          className="prompt-input"
          value={text}
          onChange={(event) => setText(event.target.value)}
          onKeyDown={(event) => {
            // The Enter that ends a composition is the input method's: the answer is not finished.
            if (event.key === 'Enter' && !isCompositionKey(event.nativeEvent) && text.trim() && !expired) {
              event.preventDefault()
              submit(text.trim())
            }
          }}
          placeholder={labels.yourAnswer}
          autoFocus
        />
      )}
    </OverlayCard>
  )
}
