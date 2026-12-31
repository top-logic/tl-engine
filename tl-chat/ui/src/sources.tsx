import { ActivationButton, LINK_REL, LINK_TARGET, React, activationProps, usePart, useTLDataUrl, VisibleText } from 'tl-react-bridge'
import { archivedPageHref } from './api'
import { DisclosureHead } from './disclosure-head'
import { kindIcon, sourceOrigin } from './citations'
import { useUtcOffsets, type bundle } from './i18n'
import type { ChatMessage, Citation } from './types'

const { useMemo, useState } = React

type Labels = ReturnType<typeof bundle>

/** One source this session cited, and every marker that points at it. */
export interface CitedSource {
  /** Kind and id together: the same source cited twice is one row. */
  key: string
  kind: string
  id: string
  label: string
  url: string
  /** Where it comes from: the web host for a URL, the host kind otherwise. */
  origin: string
  citation: Citation
  markers: { index: number; messageId: string }[]
}

/**
 * Every source cited in this chat, in the order they were first cited.
 *
 * The rail's list is session-wide, so the same page cited in three answers is one row with three
 * marker numbers rather than three rows.
 */
export function citedSources(messages: ChatMessage[]): CitedSource[] {
  const byKey = new Map<string, CitedSource>()
  for (const message of messages) {
    if (message.type !== 'assistant_text' || !message.citations?.length) continue
    for (const citation of message.citations) {
      const key = `${citation.kind}::${citation.id}`
      const known = byKey.get(key)
      if (known) {
        known.markers.push({ index: citation.index, messageId: message.id })
        if (!known.citation.excerpt && citation.excerpt) known.citation = citation
        continue
      }
      byKey.set(key, {
        key,
        kind: citation.kind,
        id: citation.id,
        label: citation.label || citation.id,
        url: citation.url,
        origin: sourceOrigin(citation),
        citation,
        markers: [{ index: citation.index, messageId: message.id }],
      })
    }
  }
  return [...byKey.values()]
}

/**
 * The sources of the newest answer - what the section's count badge reports.
 *
 * The list itself is the conversation's: a page cited in three answers stays one row for the whole
 * chat, and nothing a reader has seen is taken away from them. A *badge* of that list would be a
 * running total that only ever grows, sits on the Quellen icon for the rest of the chat and cannot
 * be dismissed (#495). What a badge is for is "look here now", so it counts what the answer in
 * front of the reader rests on: an answer that cited nothing carries no badge, and an answer that
 * is still streaming carries none either - its citations arrive with the finished text.
 */
export function latestAnswerSources(messages: ChatMessage[]): CitedSource[] {
  for (let at = messages.length - 1; at >= 0; at--) {
    const message = messages[at]
    if (message.type !== 'assistant_text') continue
    return message.citations?.length ? citedSources([message]) : []
  }
  return []
}

/** Above this many rows the list gets a filter field. */
const FILTER_FROM = 6

/**
 * The framework's `Quellen` section: what this chat has cited, with the markers that point at it.
 */
export function SourcesSection({
  sources,
  labels,
  onOpen,
  onGoTo,
}: {
  sources: CitedSource[]
  labels: Labels
  onOpen: (source: CitedSource) => void
  onGoTo: (messageId: string) => void
}) {
  const [filter, setFilter] = useState('')
  const wanted = filter.trim().toLocaleLowerCase()
  const shown = useMemo(
    () =>
      wanted
        ? sources.filter(
            (source) =>
              source.label.toLocaleLowerCase().includes(wanted) ||
              source.origin.toLocaleLowerCase().includes(wanted),
          )
        : sources,
    [sources, wanted],
  )

  return (
    <div className="sources">
      {sources.length === 0 ? (
        <p className="side-empty">{labels.sourcesEmpty}</p>
      ) : (
        <>
          {sources.length >= FILTER_FROM ? (
            <input
              type="search"
              className="sources-filter"
              value={filter}
              placeholder={labels.sourcesFilter}
              aria-label={labels.sourcesFilter}
              onChange={(event) => setFilter(event.currentTarget.value)}
            />
          ) : null}
          <ul className="sources-list">
            {shown.map((source) => (
              <li key={source.key}>
                <SourceRow source={source} labels={labels} onOpen={onOpen} onGoTo={onGoTo} />
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  )
}

/** One source: what it is, where it comes from, and which markers point at it. */
export function SourceRow({
  source,
  labels,
  onOpen,
  onGoTo,
}: {
  source: CitedSource
  labels: Labels
  onOpen: (source: CitedSource) => void
  onGoTo?: (messageId: string) => void
}) {
  const offsets = useUtcOffsets()
  const archive = archivedPageHref(useTLDataUrl(), source.citation.archiveUrl)
  const Button = usePart('Button')
  const action = { label: source.label, disabled: false, tooltip: labels.openSource }
  const open = () => onOpen(source)
  const activation = activationProps(action, open, 'click')
  return (
    <div className="source-row">
      <div {...activation} className={`source-head ${activation.className ?? ''}`}>
        <ActivationButton action={action} activate={open} />
        <span className="source-icon" aria-hidden="true">
          {kindIcon(source.kind)}
        </span>
        <span className="source-text">
          <span className="source-label">
            <VisibleText text={source.label} />
          </span>
          <span className="source-origin">
            <VisibleText text={source.origin} />
          </span>
        </span>
      </div>
      {archive ? (
        <a className="source-archive" href={archive} target={LINK_TARGET} rel={LINK_REL}>
          {labels.archivedCopy(source.citation.archivedAt ?? '', offsets)}
        </a>
      ) : null}
      {onGoTo ? (
        <div className="source-markers">
          {source.markers.map((marker, index) => (
            <Button
              key={`${marker.messageId}-${marker.index}-${index}`}
              label={String(marker.index)}
              display="label-only"
              appearance="ghost"
              aria-label={labels.goToAnswer(marker.index)}
              onClick={() => onGoTo(marker.messageId)}
            />
          ))}
        </div>
      ) : null}
    </div>
  )
}

/** The collapsed pill under an answer: how many sources it cited, expandable in place. */
export function AnswerSources({
  sources,
  labels,
  onOpen,
}: {
  sources: CitedSource[]
  labels: Labels
  onOpen: (source: CitedSource) => void
}) {
  const [open, setOpen] = useState(false)
  const listId = React.useId()
  if (sources.length === 0) return null
  const pill = labels.sourcesPill(sources.length)
  return (
    <div className="answer-sources">
      <DisclosureHead
        className="answer-sources-pill"
        expanded={open}
        label={open ? labels.collapse(pill) : labels.expand(pill)}
        controls={listId}
        onToggle={() => setOpen((value) => !value)}
      >
        <span className="source-icon" aria-hidden="true">
          {kindIcon(sources[0].kind)}
        </span>
        {pill}
      </DisclosureHead>
      {open ? (
        <ul id={listId} className="sources-list">
          {sources.map((source) => (
            <li key={source.key}>
              <SourceRow source={source} labels={labels} onOpen={onOpen} />
            </li>
          ))}
        </ul>
      ) : null}
    </div>
  )
}

/** The icon of the Quellen section on the 56 px strip. */
export const SourcesIcon = (
  <svg viewBox="0 0 16 16" aria-hidden="true">
    <path d="M3 4.2c1.6-.9 3.4-.9 5 0v8c-1.6-.9-3.4-.9-5 0zM13 4.2c-1.6-.9-3.4-.9-5 0v8c1.6-.9 3.4-.9 5 0z" />
  </svg>
)
