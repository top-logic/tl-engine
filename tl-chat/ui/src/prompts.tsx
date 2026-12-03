import { React, isCompositionKey } from 'tl-react-bridge'
import { SIGN_IN_CANCELLED, type InteractionAnswer, type SignInOutcome, type SignInStart } from './api'
import type { bundle } from './i18n'
import type { ChatAction } from './reducer'
import { ToolId } from './tool-id'
import {
  SIGN_IN_METHOD_OAUTH,
  SIGN_IN_METHOD_TOKEN,
  type ApprovalOutcome,
  type ApprovalRequest,
  type Asker,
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
  labels,
  dispatch,
}: {
  approvals: ApprovalRequest[]
  questions: InteractionRequest[]
  /** Answers a card; throws when the answer did not reach the server. */
  onRespond: (answer: InteractionAnswer) => Promise<void>
  /** Signs in for a sign-in card with the token entered; throws when the command did not reach the server. */
  onSignIn: (requestId: string, token: string) => Promise<SignInOutcome>
  /** Starts the sign-in at the page of the service for a sign-in card; throws when the command did not reach the server. */
  onStartSignIn: (requestId: string) => Promise<SignInStart>
  labels: Labels
  dispatch: React.Dispatch<ChatAction>
}) {
  if (approvals.length === 0 && questions.length === 0) return null
  return (
    <div className="prompt-stack">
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
 * How long the user still has to answer.
 *
 * The deadline is the server's: the event says how much was left when it was written, and the local
 * clock only measures the time since. Nothing is shown for a request that carries no deadline, and
 * a request whose time has run out says so rather than counting into negative numbers.
 */
function Countdown({
  remainingMs,
  receivedAt,
  labels,
}: {
  remainingMs?: number
  receivedAt?: number
  labels: Labels
}) {
  const deadline = remainingMs && receivedAt ? receivedAt + remainingMs : 0
  const [left, setLeft] = useState(() => (deadline ? deadline - Date.now() : 0))

  useEffect(() => {
    if (!deadline) return
    const tick = () => setLeft(deadline - Date.now())
    tick()
    const timer = window.setInterval(tick, 1000)
    return () => window.clearInterval(timer)
  }, [deadline])

  if (!deadline) return null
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
  return (
    <section className={`prompt-card${open ? '' : ' is-collapsed'}`}>
      <header className="prompt-card-head">
        <strong>{kind}</strong>
        {countdown}
        <button
          type="button"
          className="icon-button tiny"
          aria-expanded={open}
          aria-label={open ? labels.collapse(kind) : labels.expand(kind)}
          onClick={() => setOpen((value) => !value)}
        >
          <svg viewBox="0 0 16 16" aria-hidden="true">
            <path d={open ? 'M4 9.5 8 5.5l4 4' : 'M4 6.5 8 10.5l4-4'} />
          </svg>
        </button>
      </header>
      {open ? (
        <>
          <h3 className="prompt-card-title" title={titleTooltip}>
            {title}
          </h3>
          {children}
          <footer className="prompt-card-footer">{footer}</footer>
        </>
      ) : (
        <button type="button" className="prompt-card-bar" onClick={() => setOpen(true)}>
          {title}
        </button>
      )}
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
  const text = argumentsText(args)
  if (!text) return null
  const head = clampArguments(text)
  const long = head.length < text.length
  return (
    <div className="tool-args">
      <div className="tool-args-label">{labels.argumentsLabel}</div>
      <pre className="tool-args-text">{!long || open ? text : `${head}\n…`}</pre>
      {long ? (
        <button
          type="button"
          className="tool-args-more"
          aria-expanded={open}
          onClick={() => setOpen((value) => !value)}
        >
          {open ? labels.showLess : labels.showMore(text.length - head.length)}
        </button>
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
  const send = async (response: 'APPROVED' | 'APPROVED_FOR_SESSION' | 'REJECTED') => {
    await onRespond({ requestId: item.approvalRequestId, response, toolName: item.toolName })
    dispatch({ type: 'RESOLVE_APPROVAL', approvalRequestId: item.approvalRequestId, outcome: response })
  }
  return (
    <OverlayCard
      kind={labels.approval}
      title={item.toolName ? <ToolId id={item.toolName} /> : null}
      titleTooltip={item.toolName}
      labels={labels}
      countdown={<Countdown remainingMs={item.remainingMs} receivedAt={item.receivedAt} labels={labels} />}
      footer={
        <>
          <button type="button" className="text-button is-danger" onClick={() => void send('REJECTED')}>
            {labels.deny}
          </button>
          <button type="button" className="text-button" onClick={() => void send('APPROVED_FOR_SESSION')}>
            {labels.allowThisChat}
          </button>
          {/*
           * Outlined, not the accented `prompt-continue` the question card uses: letting a tool
           * write is a decision, not the obvious way on, and an accented button is answered by
           * reflex (#511). The reader is meant to have read the payload above it.
           */}
          <button type="button" className="prompt-decide" onClick={() => void send('APPROVED')}>
            {labels.allowOnce}
          </button>
        </>
      }
    >
      <AskedBy asker={item.askedBy} labels={labels} />
      <p className="prompt-card-body">{approvalReason(item, labels)}</p>
      <ToolArguments args={item.argsJson} labels={labels} />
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
  const choice = item.interactionType === 'choice' && item.options ? item.options : null
  const submit = async (answer: string, ownWords?: string) => {
    await onRespond({ requestId: item.requestId, response: answer, ...(ownWords ? { ownWords } : {}) })
    dispatch({ type: 'RESOLVE_INTERACTION', requestId: item.requestId })
  }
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
  const canContinue = choice ? picked.length > 0 || Boolean(ownWords) : Boolean(text.trim())
  // The typed text travels beside the labels, never joined into them, so the server can tell the
  // agent which part the user wrote.
  const send = () => void (choice ? submit(picked.join(', '), ownWords) : submit(text.trim()))
  return (
    <OverlayCard
      kind={labels.question}
      title={item.header || item.question}
      labels={labels}
      countdown={<Countdown remainingMs={item.remainingMs} receivedAt={item.receivedAt} labels={labels} />}
      footer={
        <>
          <button type="button" className="text-button" onClick={() => void submit('skipped')}>
            {labels.skip}
          </button>
          <button type="button" className="prompt-continue" disabled={!canContinue} onClick={send}>
            {labels.continueLabel}
          </button>
        </>
      }
    >
      <AskedBy asker={item.askedBy} labels={labels} />
      {item.header && item.question !== item.header ? <p className="prompt-card-body">{item.question}</p> : null}
      {choice ? (
        <>
          <div className="prompt-options" role={item.multiSelect ? 'group' : 'radiogroup'}>
            {choice.map((option, index) => {
              const letter = LETTERS[index] || String(index + 1)
              const selected = picked.includes(option.label)
              return (
                <button
                  key={option.label}
                  type="button"
                  className={`prompt-option${selected ? ' is-on' : ''}`}
                  onClick={() => toggle(option.label)}
                >
                  <span className="prompt-letter">{letter}</span>
                  <span>
                    {option.label}
                    {option.description ? <em>{option.description}</em> : null}
                  </span>
                </button>
              )
            })}
            <button
              type="button"
              className={`prompt-option${own ? ' is-on' : ''}`}
              onClick={toggleOwn}
            >
              <span className="prompt-letter">{LETTERS[choice.length] || String(choice.length + 1)}</span>
              <span>{labels.ownAnswer}</span>
            </button>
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
            if (event.key === 'Enter' && !isCompositionKey(event.nativeEvent) && text.trim()) {
              event.preventDefault()
              void submit(text.trim())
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
 * The run waits until the service has accepted the sign-in. With a token, the token goes from the
 * dialog to the server in one command and nowhere else - not into the store, the transcript or an
 * answer - and the server answers the card once the token works. With OAuth, the page of the service
 * opens in a window of its own; the service sends that window back to the server, which answers the
 * card (`interaction_resolved`). Cancelling answers the card like a question.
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
  const [starting, setStarting] = useState(false)
  const [opened, setOpened] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)
  const resolve = () => dispatch({ type: 'RESOLVE_INTERACTION', requestId: item.requestId })
  const cancel = async () => {
    setEntering(false)
    await onRespond({ requestId: item.requestId, response: SIGN_IN_CANCELLED })
    resolve()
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
      setOpened(true)
      return
    }
    page.close()
    if (start.kind === 'gone') {
      resolve()
      return
    }
    setOpened(false)
    setProblem((start.kind === 'failed' && start.reason) || labels.signInStartFailed)
  }
  return (
    <>
      <OverlayCard
        kind={labels.signInKind}
        title={labels.signInRequest(signIn.agent, signIn.label)}
        labels={labels}
        countdown={<Countdown remainingMs={item.remainingMs} receivedAt={item.receivedAt} labels={labels} />}
        footer={
          <>
            <button type="button" className="text-button" onClick={() => void cancel()}>
              {labels.cancel}
            </button>
            {/* One button per way of signing in; a card for a way this page does not know offers none. */}
            {signIn.method === SIGN_IN_METHOD_TOKEN ? (
              <button type="button" className="prompt-continue" onClick={() => setEntering(true)}>
                {labels.signInAction}
              </button>
            ) : signIn.method === SIGN_IN_METHOD_OAUTH ? (
              <button
                type="button"
                className="prompt-continue"
                disabled={starting}
                onClick={() => void openServicePage()}
              >
                {labels.signInAction}
              </button>
            ) : null}
          </>
        }
      >
        <AskedBy asker={item.askedBy} labels={labels} />
        {signIn.method === SIGN_IN_METHOD_OAUTH && signIn.hint ? (
          <p className="prompt-card-body">{signIn.hint}</p>
        ) : null}
        {opened ? (
          <p className="prompt-card-body" role="status">
            {labels.signInOpened(signIn.label)}
          </p>
        ) : null}
        {problem ? (
          <p className="sign-in-problem" role="alert">
            {problem}
          </p>
        ) : null}
      </OverlayCard>
      {entering ? (
        <TokenDialog
          signIn={signIn}
          labels={labels}
          onSubmit={(token) => onSignIn(item.requestId, token)}
          onDone={() => {
            setEntering(false)
            resolve()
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
 * The dialog in which the user enters the token for a service, over the page in the browser's modal
 * dialog.
 *
 * A token the service refuses keeps the dialog open with the reason, so that the user can correct
 * it. A request that ended before the token arrived (the wait ran out, the run stopped) keeps it
 * open too: nothing was stored, and the dialog says where the sign-in still works, instead of
 * closing as if it had worked. The token is kept only in the field, and only until the dialog
 * closes: the field is not controlled, so the token is neither in a state of the component nor
 * written into the page as the `value` attribute a controlled field gets.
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
  /** The card is answered: the user signed in, or closed the dialog of a request that has ended. */
  onDone: () => void
  onClose: () => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const field = useRef<HTMLInputElement>(null)
  const titleId = useId()
  const [filled, setFilled] = useState(false)
  const [busy, setBusy] = useState(false)
  const [problem, setProblem] = useState<'rejected' | 'failed' | 'gone' | null>(null)
  const ended = problem === 'gone'
  // No run waits for a request that has ended, so closing the dialog answers its card too.
  const close = ended ? onDone : onClose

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
    onDone()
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
        {signIn.hint ? <p className="prompt-card-body">{signIn.hint}</p> : null}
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
          <button type="button" className="text-button" onClick={close}>
            {ended ? labels.dismiss : labels.cancel}
          </button>
          <button type="submit" className="prompt-continue" disabled={!filled || busy || ended}>
            {labels.signInAction}
          </button>
        </footer>
      </form>
    </dialog>
  )
}
