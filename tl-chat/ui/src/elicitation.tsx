import { React, VisibleText, isCompositionKey, usePart, visibleString } from 'tl-react-bridge'
import {
  ELICITATION_ACCEPTED,
  ELICITATION_CANCELLED,
  ELICITATION_DECLINED,
  type ElicitationOutcome,
  type ElicitationResponse,
  type ElicitationValues,
} from './api'
import type { bundle } from './i18n'
import { isServiceAddress, renderServiceText } from './markdown'
import {
  AskedBy,
  ChoiceOption,
  Countdown,
  NotDelivered,
  openBlankWindow,
  OverlayCard,
  showPage,
  useTimeLeft,
} from './prompt-card'
import type { ChatAction } from './reducer'
import type { ElicitationField, ElicitationPrompt, InteractionRequest } from './types'

const { useId, useMemo, useRef, useState } = React

type Labels = ReturnType<typeof bundle>

type Value = ElicitationValues[string]

/** Up to this many options a field shows as radio buttons, more of them as a list to open. */
const RADIO_OPTIONS = 7

/** The input of the browser for the formats of a text; any other text is a plain one. */
const INPUT_TYPES: Record<string, string> = {
  email: 'email',
  uri: 'url',
  date: 'date',
  'date-time': 'datetime-local',
}

/**
 * Shows a question of a service (an MCP server) that an agent uses, while the call waits.
 *
 * All texts but the name of the service come from the service, so the card says so and shows them as
 * {@link renderServiceText} and plain text. A page of the service opens only when the user clicks.
 * What the user enters stays in this card and goes to the server in one command; it checks the values
 * and names what is wrong with them.
 */
export function ElicitationCard({
  item,
  elicitation,
  onAnswer,
  labels,
  dispatch,
}: {
  item: InteractionRequest
  elicitation: ElicitationPrompt
  /** Sends the decision; throws when it did not reach the server. */
  onAnswer: (
    requestId: string,
    response: ElicitationResponse,
    values?: ElicitationValues,
  ) => Promise<ElicitationOutcome>
  labels: Labels
  dispatch: React.Dispatch<ChatAction>
}) {
  const Button = usePart('Button')
  const { fields, label: service, url } = elicitation
  const form = useRef<HTMLDivElement>(null)
  const [values, setValues] = useState<ElicitationValues>(() => initialValues(fields))
  // The browser hands out no text of a number it cannot read; the server must not take it for an empty one.
  const [unreadable, setUnreadable] = useState<Record<string, boolean>>({})
  const [problems, setProblems] = useState<Record<string, string>>({})
  const [busy, setBusy] = useState(false)
  const [failed, setFailed] = useState(false)
  const [blocked, setBlocked] = useState(false)
  const left = useTimeLeft(item)
  const expired = left !== null && left <= 0
  const question = useMemo(() => renderServiceText(item.question), [item.question])
  const single = !url && fields.length === 1 && fields[0].kind === 'choice' && fields[0].required ? fields[0] : null
  const page = isServiceAddress(url) ? url : null

  const send = async (response: ElicitationResponse, entered?: ElicitationValues) => {
    if (busy) return
    setBusy(true)
    setFailed(false)
    let outcome: ElicitationOutcome
    try {
      outcome = await onAnswer(item.requestId, response, entered)
    } catch {
      setBusy(false)
      setFailed(true)
      return
    }
    setBusy(false)
    if (outcome.kind === 'rejected') {
      setProblems(outcome.problems)
      const wrong = outcome.problems
      const first = fields.findIndex((field) => field.name in wrong)
      form.current?.querySelector<HTMLElement>(`[data-field="${first}"] :is(input, select)`)?.focus()
      return
    }
    dispatch({
      type: 'RESOLVE_INTERACTION',
      requestId: item.requestId,
      end: outcome.kind === 'gone' || response === ELICITATION_CANCELLED ? 'CANCELLED' : 'RESOLVED',
    })
  }

  const sendForm = () => {
    if (expired) return
    void send(
      ELICITATION_ACCEPTED,
      Object.fromEntries(fields.map((field) => [field.name, unreadable[field.name] ? '?' : wireValue(field, values[field.name])])),
    )
  }

  const visitPage = () => {
    if (!page || busy) return
    const target = openBlankWindow()
    setBlocked(!target)
    if (!target) return
    showPage(target, page)
    void send(ELICITATION_ACCEPTED)
  }

  const change = (name: string, value: Value, unread = false) => {
    setValues((all) => ({ ...all, [name]: value }))
    setUnreadable((all) => ({ ...all, [name]: unread }))
    setProblems(({ [name]: _solved, ...others }) => others)
  }

  const accept = url ? (
    page ? (
      <Button
        label={labels.elicitationOpenPage}
        display="label-only"
        appearance="primary"
        disabled={busy || expired}
        onClick={visitPage}
      />
    ) : null
  ) : single ? null : (
    <Button
      label={fields.length > 0 ? labels.elicitationSend : labels.elicitationAgree}
      display="label-only"
      appearance="primary"
      disabled={busy || expired}
      onClick={sendForm}
    />
  )

  return (
    <OverlayCard
      kind={labels.elicitationKind}
      title={<VisibleText text={labels.elicitationTitle(service)} />}
      labels={labels}
      countdown={<Countdown left={left} labels={labels} />}
      problem={
        blocked ? (
          <p className="prompt-card-error" role="alert">
            {labels.elicitationPopupBlocked}
          </p>
        ) : (
          <NotDelivered failed={failed} labels={labels} />
        )
      }
      footer={
        <>
          <Button
            label={labels.cancel}
            display="label-only"
            appearance="ghost"
            disabled={busy}
            onClick={() => void send(ELICITATION_CANCELLED)}
          />
          <Button
            label={labels.elicitationDecline}
            display="label-only"
            appearance="secondary"
            disabled={busy || expired}
            onClick={() => void send(ELICITATION_DECLINED)}
          />
          {accept}
        </>
      }
    >
      <AskedBy asker={item.askedBy} labels={labels} />
      <blockquote className="elicitation-text md" dangerouslySetInnerHTML={{ __html: question }} />
      <p className="prompt-card-note">
        <VisibleText text={labels.elicitationOrigin(service)} />
      </p>
      {url ? (
        <div className="elicitation-page">
          <p className="prompt-card-body">{labels.elicitationPage}</p>
          <Address url={url} />
          <p className="prompt-card-note">{page ? labels.elicitationPageHint : labels.elicitationPageRefused}</p>
        </div>
      ) : null}
      {single ? (
        <div className="prompt-options" role="group" aria-label={visibleString(single.title)}>
          <FieldTexts field={single} labels={labels} />
          {single.options.map((option) => (
            <Button
              key={option.value}
              label={visibleString(option.label)}
              display="label-only"
              appearance="secondary"
              disabled={busy || expired}
              onClick={() => void send(ELICITATION_ACCEPTED, { [single.name]: option.value })}
            />
          ))}
          <Problem text={problems[single.name]} />
        </div>
      ) : (
        <div ref={form} className="elicitation-form">
          {fields.map((field, index) => (
            <Field
              key={field.name}
              index={index}
              field={field}
              value={values[field.name]}
              problem={problems[field.name]}
              onChange={(value, unread) => change(field.name, value, unread)}
              onEnter={sendForm}
              labels={labels}
            />
          ))}
        </div>
      )}
    </OverlayCard>
  )
}

/** The address of a page in full, with its host emphasized: the host says whose page it is. */
function Address({ url }: { url: string }) {
  let parts = ['', '', url]
  try {
    const { href, host, protocol, username, password } = new URL(url)
    // What stands between the scheme and the host may look like a host itself.
    const login = username || password ? `${username}${password ? `:${password}` : ''}@` : ''
    const before = `${protocol}//${login}`
    if (href.startsWith(before + host)) parts = [before, host, href.slice(before.length + host.length)]
  } catch {
    // No address: shown as it came.
  }
  return (
    <p className="elicitation-address" dir="ltr">
      <VisibleText text={parts[0]} />
      {parts[1] ? (
        <strong>
          <VisibleText text={parts[1]} />
        </strong>
      ) : null}
      <VisibleText text={parts[2]} />
    </p>
  )
}

function Problem({ text, id }: { text?: string; id?: string }) {
  return text ? (
    <p id={id} className="prompt-card-error" role="alert">
      {text}
    </p>
  ) : null
}

/** The title of a field and its explanation. */
function FieldTexts({ field, labels, descriptionId }: { field: ElicitationField; labels: Labels; descriptionId?: string }) {
  return (
    <>
      <span className="elicitation-title">
        <VisibleText text={field.title} />
        {isRequired(field) ? <span className="elicitation-required"> ({labels.elicitationRequired})</span> : null}
      </span>
      {field.description ? (
        <span id={descriptionId} className="prompt-card-note">
          <VisibleText text={field.description} />
        </span>
      ) : null}
    </>
  )
}

/** One field of the form, as the browser's own input for its kind. */
function Field({
  index,
  field,
  value,
  problem,
  onChange,
  onEnter,
  labels,
}: {
  index: number
  field: ElicitationField
  value: Value
  problem?: string
  /** Takes the value; `unread` for an entry that the browser cannot read as a number or date. */
  onChange: (value: Value, unread?: boolean) => void
  onEnter: () => void
  labels: Labels
}) {
  const Checkbox = usePart('Checkbox')
  const id = useId()
  const describedBy =
    [field.description ? `${id}-description` : '', problem ? `${id}-problem` : ''].filter(Boolean).join(' ') || undefined
  const texts = <FieldTexts field={field} labels={labels} descriptionId={`${id}-description`} />
  const wrong = <Problem id={`${id}-problem`} text={problem} />

  if (field.kind === 'boolean') {
    return (
      <div className="elicitation-field" data-field={index}>
        <Checkbox checked={value === true} label={<span>{texts}</span>} onChange={() => onChange(value !== true)} />
        {wrong}
      </div>
    )
  }

  const several = field.kind === 'choices'
  if (several || (field.kind === 'choice' && field.options.length <= RADIO_OPTIONS)) {
    const chosen = Array.isArray(value) ? value : [value]
    return (
      <div
        className="elicitation-field"
        data-field={index}
        role={several ? 'group' : 'radiogroup'}
        aria-label={visibleString(field.title)}
        aria-describedby={describedBy}
      >
        {texts}
        {field.options.map((option) => (
          <ChoiceOption
            key={option.value}
            multiSelect={several}
            group={id}
            text={option.label}
            checked={chosen.includes(option.value)}
            onChoose={() =>
              onChange(
                !several
                  ? option.value
                  : chosen.includes(option.value)
                    ? (chosen as string[]).filter((other) => other !== option.value)
                    : [...(chosen as string[]), option.value],
              )
            }
          />
        ))}
        {wrong}
      </div>
    )
  }

  const text = typeof value === 'string' ? value : ''
  const common = {
    id,
    className: 'prompt-input',
    value: text,
    'aria-required': isRequired(field),
    'aria-invalid': Boolean(problem),
    'aria-describedby': describedBy,
  }
  const numeric = field.kind === 'number' || field.kind === 'integer'
  return (
    <div className="elicitation-field" data-field={index}>
      <label htmlFor={id}>
        <FieldTexts field={{ ...field, description: '' }} labels={labels} />
      </label>
      {field.description ? (
        <span id={`${id}-description`} className="prompt-card-note">
          <VisibleText text={field.description} />
        </span>
      ) : null}
      {field.kind === 'choice' ? (
        <select {...common} onChange={(event) => onChange(event.target.value)}>
          <option value="">{labels.elicitationChoose}</option>
          {field.options.map((option) => (
            <option key={option.value} value={option.value}>
              {visibleString(option.label)}
            </option>
          ))}
        </select>
      ) : (
        <input
          {...common}
          type={numeric ? 'number' : (INPUT_TYPES[field.format] ?? 'text')}
          step={field.kind === 'integer' ? 1 : numeric ? 'any' : undefined}
          min={numeric && field.min ? field.min : undefined}
          max={numeric && field.max ? field.max : undefined}
          autoComplete="off"
          onChange={(event) => onChange(event.target.value, event.target.validity?.badInput === true)}
          onKeyDown={(event) => {
            // The Enter that ends a composition is the input method's: the entry is not finished.
            if (event.key === 'Enter' && !isCompositionKey(event.nativeEvent)) {
              event.preventDefault()
              onEnter()
            }
          }}
        />
      )}
      {wrong}
    </div>
  )
}

/** Whether the user has to enter something; an empty choice of several options may be an answer too. */
function isRequired(field: ElicitationField): boolean {
  if (field.kind === 'boolean') return false
  return field.required && (field.kind !== 'choices' || Number(field.min) > 0)
}

function initialValues(fields: ElicitationField[]): ElicitationValues {
  return Object.fromEntries(fields.map((field) => [field.name, initialValue(field)]))
}

function initialValue(field: ElicitationField): Value {
  const [first = ''] = field.defaults
  switch (field.kind) {
    case 'choices':
      return field.defaults
    case 'boolean':
      return first === 'true'
    default:
      return field.format === 'date-time' ? localDateTime(first) : first
  }
}

/** A point in time as the browser's input for a local date and time takes it; empty for none. */
function localDateTime(instant: string): string {
  const date = new Date(instant)
  if (!instant || Number.isNaN(date.getTime())) return ''
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16)
}

/** The value as the server takes it: a local date and time becomes a point in time. */
function wireValue(field: ElicitationField, value: Value): Value {
  if (field.format !== 'date-time' || typeof value !== 'string' || !value) return value
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toISOString()
}
