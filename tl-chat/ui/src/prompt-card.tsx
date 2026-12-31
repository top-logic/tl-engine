import { React, VisibleText, usePart, useScrollArea } from 'tl-react-bridge'
import type { bundle } from './i18n'
import { deadlineOf } from './reducer'
import { DisclosureHead } from './disclosure-head'
import type { ApprovalRequest, Asker, InteractionRequest } from './types'

const { useEffect, useState } = React

type Labels = ReturnType<typeof bundle>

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
export function useTimeLeft(item: ApprovalRequest | InteractionRequest): number | null {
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
export function Countdown({ left, labels }: { left: number | null; labels: Labels }) {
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

/** The line in a card whose answer did not reach the server. */
export function NotDelivered({ failed, labels }: { failed: boolean; labels: Labels }) {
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
export function OverlayCard({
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
 * The line that names the background subagent asking, so that the user does not answer a worker
 * believing the agent they talk to asked. Nothing when that agent asks itself.
 */
export function AskedBy({ asker, labels }: { asker?: Asker; labels: Labels }) {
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
export function ChoiceOption({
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
  /** A letter in front of the answer; absent for none. */
  letter?: string
  text: string
  description?: string
  checked: boolean
  onChoose: () => void
}) {
  const Checkbox = usePart('Checkbox')
  const label = (
    <>
      {letter ? <span className="prompt-letter">{letter}</span> : null}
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

/**
 * Opens a window of its own for a page outside of the application, blank, inside the click of the user:
 * a browser opens a window only then. {@link showPage} leads it to its page.
 *
 * @returns the window, `null` if the browser did not open one.
 */
export function openBlankWindow(): Window | null {
  return window.open('', '_blank')
}

/** Leads a window of {@link openBlankWindow} to the given address and puts it in front of this page. */
export function showPage(page: Window, url: string): void {
  // The page must not reach back into this window.
  page.opener = null
  page.location.href = url
  page.focus()
}
