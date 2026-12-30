import { React, VisibleText, isCompositionKey, usePart, useScrollArea } from 'tl-react-bridge'
import { SIGN_IN_CANCELLED, type InteractionAnswer, type SignInOutcome, type SignInStart } from './api'
import type { bundle } from './i18n'
import { deadlineOf, type ChatAction } from './reducer'
import { DisclosureHead } from './disclosure-head'
import { isPicture, MessageFiles } from './message-files'
import { sizeLabel } from './attachments'
import { ToolId } from './tool-id'
import {
  SIGN_IN_METHOD_OAUTH,
  SIGN_IN_METHOD_TOKEN,
  type ApprovalOutcome,
  type ApprovalPreview,
  type ApprovalRequest,
  type Asker,
  type InteractionEnd,
  type InteractionRequest,
  type SignInPrompt,
} from './types'

const { useEffect, useId, useRef, useState } = React

type Labels = ReturnType<typeof bundle>

const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'

export function PromptStack({
  approvals,
  questions,
  onRespond,
  onSignIn,
  onStartSignIn,
  onAnswered,
  labels,
  dispatch: dispatchAction,
}: {
  approvals: ApprovalRequest[]
  questions: InteractionRequest[]
  /** Answers a card; throws when the answer did not reach the server. */
  onRespond: (answer: InteractionAnswer) => Promise<void>
  /** Signs in for a sign-in card with the token entered; throws when the command did not reach the server. */
  onSignIn: (requestId: string, token: string) => Promise<SignInOutcome>
  /** Starts the sign-in at the page of the service for a sign-in card; throws when the command did not reach the server. */
  onStartSignIn: (requestId: string) => Promise<SignInStart>
  /** The user has answered a card, which goes: the host moves the focus on. */
  onAnswered?: () => void
  labels: Labels
  dispatch: React.Dispatch<ChatAction>
}) {
  const scrollArea = useScrollArea()
  // The only action of a card is that it was answered here.
  const dispatch = (action: ChatAction) => {
    onAnswered?.()
    dispatchAction(action)
  }
  if (approvals.length === 0 && questions.length === 0) return null
  return (
    <div ref={scrollArea} className="prompt-stack tl-scroll-area">
      {approvals.map((item) => (
        <ApprovalCard key={item.id} item={item} onRespond={onRespond} labels={labels} dispatch={dispatch} />
      ))}
      {questions.map((item) =>
        item.interactionType === 'sign_in' && item.signIn ? (
          <SignInCard
            key={item.id}
            item={item}
            signIn={item.signIn}
            onRespond={onRespond}
            onSignIn={onSignIn}
            onStartSignIn={onStartSignIn}
            labels={labels}
            dispatch={dispatch}
          />
        ) : (
          <QuestionCard key={item.id} item={item} onRespond={onRespond} labels={labels} dispatch={dispatch} />
        ),
      )}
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

/**
 * A card over the composer: its head, its content and its buttons. A card taller than the chat
 * scrolls its content only, so its buttons and the line saying what went wrong with one of them
 * always stay in view. Where the content goes on, it fades out towards the edge (`tl-scroll-area`): the
 * user must see that there is more before answering.
 */
function OverlayCard({
  kind,
  title,
  countdown,
  labels,
  children,
  problem,
  footer,
}: {
  kind: string
  title: React.ReactNode
  countdown: React.ReactNode
  labels: Labels
  children: React.ReactNode
  /** What went wrong with the user's last answer, beside the buttons. */
  problem?: React.ReactNode
  footer: React.ReactNode
}) {
  const [open, setOpen] = useState(true)
  const bodyId = React.useId()
  const scrollArea = useScrollArea()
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
        <div id={bodyId} className="prompt-card-panel">
          <div ref={scrollArea} className="prompt-card-content tl-scroll-area">
            <h3 className="prompt-card-title">{title}</h3>
            {children}
          </div>
          {problem}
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
 * it does have. A tool that sends data out says so only if its configured target is outside of the
 * application.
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
      return item.preview?.staysInside ? labels.approvalDataWrite : labels.approvalExternal
    default:
      return item.displayReason || labels.approvalGeneric
  }
}

/**
 * What the call changes, for the state its approval is in; `undefined` when the call describes itself only
 * by its tool.
 *
 * The summary is the message the change is committed with, so it words the change as done ("Invoice
 * created"). It stands alone only once the call was approved.
 */
export function approvalChange(item: ApprovalRequest, labels: Labels): string | undefined {
  if (!item.summary) return undefined
  switch (item.outcome) {
    case 'pending':
      return labels.approvalPlanned(item.summary)
    case 'APPROVED':
    case 'APPROVED_FOR_SESSION':
      return item.summary
    default:
      return labels.approvalNotDone(item.summary)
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
    case 'CANCELLED':
      return labels.approvalOutcomeCancelled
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
 * one job of this block is to show what it really says. In the trace the block is bounded in rendered
 * rows and scrolls (#551). On a card it has its full height, and the content of the card is what
 * scrolls: a second box that scrolls inside of it would look complete where it is not. A long payload
 * is cut to a head that ends in "…", and the expander puts the rest into the same block.
 *
 * With `whole` nothing is cut off: a call that needs a confirmation each time is judged on its
 * complete payload.
 *
 * The same block, from the same component, in the detailed trace: the trace entry for the call and
 * the card that asked about it stand one above the other, and printing the raw JSON in one of them
 * meant the reader was shown `\n` escapes where the card had shown lines.
 */
export function ToolArguments({ args, labels, whole }: { args: unknown; labels: Labels; whole?: boolean }) {
  const [open, setOpen] = useState(false)
  const Button = usePart('Button')
  const text = argumentsText(args)
  if (!text) return null
  const head = whole ? text : clampArguments(text)
  const long = head.length < text.length
  return (
    <div className="tool-args">
      <div className="tool-args-label">{labels.argumentsLabel}</div>
      <pre className="tool-args-text">
        <VisibleText text={!long || open ? text : `${head}\n…`} />
      </pre>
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

/**
 * What the call will send, as the server states it: each text complete and as plain text in the
 * block of the arguments, and each file by name and size, a picture with its thumbnail.
 */
function ApprovalPreviewBlock({ preview, labels }: { preview: ApprovalPreview; labels: Labels }) {
  return (
    <>
      {preview.fields.map((field, index) => (
        <div className="tool-args" key={index}>
          <div className="tool-args-label">
            <VisibleText text={field.label} />
          </div>
          <pre className="tool-args-text">
            <VisibleText text={field.text} />
          </pre>
        </div>
      ))}
      {preview.files.length > 0 ? (
        <div className="tool-args">
          <div className="tool-args-label">{labels.approvalFiles}</div>
          <ul className="prompt-card-files">
            {preview.files.map(({ file, note }, index) => (
              <li key={index}>
                {isPicture(file) ? <MessageFiles files={[file]} labels={labels} /> : null}
                <span className="prompt-card-file-name">
                  <VisibleText text={file.name || labels.unnamedFile} /> ({sizeLabel(file.size, labels.locale)})
                </span>
                {note ? (
                  <p className="prompt-card-reason">
                    <VisibleText text={note} />
                  </p>
                ) : null}
              </li>
            ))}
          </ul>
        </div>
      ) : null}
    </>
  )
}

/**
 * The question whether a call may run.
 *
 * Its heading says what the call does: the title the tool gives it, otherwise the change it announces,
 * otherwise the kind of its effect. The name of the tool is an identifier made for the model, so it
 * stands beside the arguments, as code, and never in the heading.
 */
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
  const title = item.preview?.title
  const change = approvalChange(item, labels)
  const reason = approvalReason(item, labels)
  /* What the heading says is not said again below it. */
  const changeLine = title && change ? (
    <p className="prompt-card-body">
      <VisibleText text={change} />
    </p>
  ) : null
  const reasonLine = title || change ? (
    <p className={change ? 'prompt-card-reason' : 'prompt-card-body'}>{reason}</p>
  ) : null
  const toolLine = item.toolName ? (
    <p className="prompt-card-reason">
      {labels.tool}: <ToolId id={item.toolName} />
    </p>
  ) : null
  const send = (response: 'APPROVED' | 'APPROVED_FOR_SESSION' | 'REJECTED') =>
    void answer({ requestId: item.approvalRequestId, response }, () =>
      dispatch({ type: 'RESOLVE_APPROVAL', approvalRequestId: item.approvalRequestId, outcome: response }),
    )
  return (
    <OverlayCard
      kind={labels.approval}
      title={<VisibleText text={title || change || reason} />}
      labels={labels}
      countdown={<Countdown left={left} labels={labels} />}
      problem={<NotDelivered failed={failed} labels={labels} />}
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
          {/* A tool that asks at every call takes no answer for the calls to come. */}
          {item.confirmEveryCall ? null : (
            <Button
              label={labels.allowThisChat}
              display="label-only"
              appearance="ghost"
              disabled={expired}
              onClick={() => send('APPROVED_FOR_SESSION')}
            />
          )}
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
      <AskedBy asker={item.askedBy} labels={labels} />
      {item.confirmEveryCall ? (
        <>
          {changeLine}
          {reasonLine}
          {item.preview ? (
            <>
              <ApprovalPreviewBlock preview={item.preview} labels={labels} />
              {/* The preview says what is sent; the arguments are what the model wrote for it. */}
              <details className="prompt-card-details">
                <summary>{labels.approvalDetails}</summary>
                {toolLine}
                <ToolArguments args={item.argsJson} labels={labels} whole />
              </details>
            </>
          ) : (
            <>
              {toolLine}
              <ToolArguments args={item.argsJson} labels={labels} whole />
            </>
          )}
        </>
      ) : item.summary ? (
        <>
          {changeLine}
          {item.preview ? <ApprovalPreviewBlock preview={item.preview} labels={labels} /> : null}
          {/* The arguments name objects by their ids, which the summary has already named. */}
          <details className="prompt-card-details">
            <summary>{labels.approvalDetails}</summary>
            {reasonLine}
            {toolLine}
            <ToolArguments args={item.argsJson} labels={labels} />
          </details>
        </>
      ) : (
        <>
          {reasonLine}
          {toolLine}
          {item.preview ? <ApprovalPreviewBlock preview={item.preview} labels={labels} /> : null}
          <ToolArguments args={item.argsJson} labels={labels} />
        </>
      )}
      {item.toolName && !item.confirmEveryCall ? (
        <p className="prompt-card-note">{labels.allowThisChatHint}</p>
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
  return (
    <p className="prompt-card-asker">
      <VisibleText text={labels.askedBySubagent(asker.subagentId, asker.agent)} />
    </p>
  )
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
        <VisibleText text={text} />
        {description ? (
          <em>
            <VisibleText text={description} />
          </em>
        ) : null}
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
  const choice = item.interactionType === 'choice' && item.options?.length ? item.options : null
  const left = useTimeLeft(item)
  const expired = left !== null && left <= 0
  const { failed, answer } = useAnswer(onRespond)
  const submit = (response: string, ownWords?: string) =>
    void answer({ requestId: item.requestId, response, ...(ownWords ? { ownWords } : {}) }, () =>
      dispatch({ type: 'RESOLVE_INTERACTION', requestId: item.requestId, end: 'RESOLVED' }),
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
      title={<VisibleText text={item.header || item.question} />}
      labels={labels}
      countdown={<Countdown left={left} labels={labels} />}
      problem={<NotDelivered failed={failed} labels={labels} />}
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
      <AskedBy asker={item.askedBy} labels={labels} />
      {item.header && item.question !== item.header ? (
        <p className="prompt-card-body">
          <VisibleText text={item.question} />
        </p>
      ) : null}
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

/**
 * Asks the user to sign in at a service an agent wants to use for them.
 *
 * The server answers the card (`interaction_resolved`) once the sign-in is stored, with a token
 * from the dialog or after the return from the page of the service. The token goes to the server
 * in one command and nowhere else. Cancelling answers the card like a question.
 */
function SignInCard({
  item,
  signIn,
  onRespond,
  onSignIn,
  onStartSignIn,
  labels,
  dispatch,
}: {
  item: InteractionRequest
  signIn: SignInPrompt
  onRespond: (answer: InteractionAnswer) => Promise<void>
  onSignIn: (requestId: string, token: string) => Promise<SignInOutcome>
  onStartSignIn: (requestId: string) => Promise<SignInStart>
  labels: Labels
  dispatch: React.Dispatch<ChatAction>
}) {
  const [entering, setEntering] = useState(false)
  const Button = usePart('Button')
  const [starting, setStarting] = useState(false)
  const [opened, setOpened] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const left = useTimeLeft(item)
  const resolve = (end: InteractionEnd) => dispatch({ type: 'RESOLVE_INTERACTION', requestId: item.requestId, end })
  const cancel = async () => {
    setEntering(false)
    await onRespond({ requestId: item.requestId, response: SIGN_IN_CANCELLED })
    resolve('CANCELLED')
  }

  /**
   * Opens the page of the service in a window of its own.
   *
   * A browser opens a window only in answer to the user's click, and the address comes from the
   * server later. So the window is opened blank inside the click and gets the address once the
   * server answered. The address holds the state of the login: it goes into that window only, not
   * into this page.
   */
  const openServicePage = async () => {
    if (starting) return
    const page = window.open('', '_blank')
    if (!page) {
      setOpened(false)
      setProblem(labels.signInPopupBlocked)
      return
    }
    setStarting(true)
    setProblem(null)
    let start: SignInStart
    try {
      start = await onStartSignIn(item.requestId)
    } catch {
      start = { kind: 'failed', reason: '' }
    }
    setStarting(false)
    if (start.kind === 'started' && isWebAddress(start.url)) {
      // The page of the service must not reach back into this window.
      page.opener = null
      page.location.href = start.url
      // The person signs in there: put it in front of this page.
      page.focus()
      setOpened(true)
      return
    }
    page.close()
    if (start.kind === 'gone') {
      resolve('CANCELLED')
      return
    }
    setOpened(false)
    setProblem((start.kind === 'failed' && start.reason) || labels.signInStartFailed)
  }
  return (
    <>
      <OverlayCard
        kind={labels.signInKind}
        title={<VisibleText text={labels.signInRequest(signIn.agent, signIn.label)} />}
        labels={labels}
        countdown={<Countdown left={left} labels={labels} />}
        problem={
          problem ? (
            <p className="sign-in-problem" role="alert">
              {problem}
            </p>
          ) : null
        }
        footer={
          <>
            <Button label={labels.cancel} display="label-only" appearance="ghost" onClick={() => void cancel()} />
            {/* One button per way of signing in; a card for a way this page does not know offers none. */}
            {signIn.method === SIGN_IN_METHOD_TOKEN ? (
              <Button
                label={labels.signInAction}
                display="label-only"
                appearance="primary"
                onClick={() => setEntering(true)}
              />
            ) : signIn.method === SIGN_IN_METHOD_OAUTH ? (
              <Button
                label={labels.signInAction}
                display="label-only"
                appearance="primary"
                disabled={starting}
                onClick={() => void openServicePage()}
              />
            ) : null}
          </>
        }
      >
        <AskedBy asker={item.askedBy} labels={labels} />
        {signIn.hint ? (
          <p className="prompt-card-body">
            <VisibleText text={signIn.hint} />
          </p>
        ) : null}
        {opened ? (
          <p className="prompt-card-body" role="status">
            {labels.signInOpened(signIn.label)}
          </p>
        ) : null}
      </OverlayCard>
      {entering ? (
        <TokenDialog
          signIn={signIn}
          labels={labels}
          onSubmit={(token) => onSignIn(item.requestId, token)}
          onDone={(end) => {
            setEntering(false)
            resolve(end)
          }}
          onClose={() => setEntering(false)}
        />
      ) : null}
    </>
  )
}

/**
 * Whether the address is one of a web page. Only such an address is opened: another scheme, e.g.
 * `javascript:`, would run in the blank window, which belongs to this page until it navigates.
 */
function isWebAddress(url: string): boolean {
  try {
    const { protocol } = new URL(url)
    return protocol === 'https:' || protocol === 'http:'
  } catch {
    return false
  }
}

/**
 * The dialog in which the user enters the token for a service, in the browser's modal dialog.
 *
 * A refused token, and a request that ended before the token arrived, keep the dialog open with
 * the reason: nothing was stored. The field is not controlled, so the token is neither in a state
 * of the component nor written into the page as a `value` attribute.
 */
function TokenDialog({
  signIn,
  labels,
  onSubmit,
  onDone,
  onClose,
}: {
  signIn: SignInPrompt
  labels: Labels
  onSubmit: (token: string) => Promise<SignInOutcome>
  /** The card has ended: the user signed in, or closed the dialog of a request that has ended. */
  onDone: (end: InteractionEnd) => void
  onClose: () => void
}) {
  const Button = usePart('Button')
  const dialog = useRef<HTMLDialogElement>(null)
  const field = useRef<HTMLInputElement>(null)
  const titleId = useId()
  const [filled, setFilled] = useState(false)
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<'rejected' | 'failed' | 'gone' | null>(null)
  const ended = problem === 'gone'
  // No run waits for a request that has ended, so closing the dialog answers its card too.
  const close = ended ? () => onDone('CANCELLED') : onClose

  useEffect(() => {
    const el = dialog.current
    if (!el) return undefined
    if (typeof el.showModal === 'function') {
      if (!el.open) el.showModal()
    } else {
      el.setAttribute('open', '')
    }
    return () => {
      if (typeof el.close === 'function' && el.open) el.close()
    }
  }, [])

  const submit = async () => {
    const value = field.current?.value.trim() ?? ''
    if (!value || busy) return
    setBusy(true)
    setProblem(null)
    let outcome: SignInOutcome
    try {
      outcome = await onSubmit(value)
    } catch {
      outcome = 'failed'
    }
    setBusy(false)
    if (outcome === 'rejected' || outcome === 'failed') {
      setProblem(outcome)
      return
    }
    if (field.current) field.current.value = ''
    if (outcome === 'gone') {
      setFilled(false)
      setProblem(outcome)
      return
    }
    onDone('RESOLVED')
  }

  return (
    <dialog
      ref={dialog}
      className="sign-in-dialog"
      aria-labelledby={titleId}
      onCancel={(event) => {
        // Escape: closed by the component, not by the browser, so the state follows.
        event.preventDefault()
        close()
      }}
    >
      <form
        onSubmit={(event) => {
          event.preventDefault()
          void submit()
        }}
      >
        <h3 id={titleId} className="sign-in-title">
          {labels.signInDialogTitle(signIn.label)}
        </h3>
        {signIn.hint ? (
          <p className="prompt-card-body">
            <VisibleText text={signIn.hint} />
          </p>
        ) : null}
        <label className="sign-in-field">
          <span>{labels.signInToken}</span>
          <input
            className="prompt-input"
            type="password"
            autoComplete="off"
            spellCheck={false}
            ref={field}
            disabled={ended}
            aria-invalid={problem === 'rejected'}
            onChange={(event) => setFilled(event.target.value.trim() !== '')}
            autoFocus
          />
        </label>
        {problem ? (
          <p className="sign-in-problem" role="alert">
            {problem === 'rejected'
              ? labels.signInRejected
              : problem === 'gone'
                ? labels.signInGone
                : labels.signInFailed}
          </p>
        ) : null}
        <footer className="prompt-card-footer">
          <Button label={ended ? labels.dismiss : labels.cancel} display="label-only" appearance="ghost" onClick={close} />
          <Button
            label={labels.signInAction}
            display="label-only"
            appearance="primary"
            disabled={!filled || busy || ended}
            onClick={() => void submit()}
          />
        </footer>
      </form>
    </dialog>
  )
}
