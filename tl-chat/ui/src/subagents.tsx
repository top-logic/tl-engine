import { ICON_CLOSE, React, usePart, usePopupTrigger, VisibleText } from 'tl-react-bridge'
import { formatTokens } from './context-usage'
import { DisclosureHead } from './disclosure-head'
import { formatMoney } from './money'
import { plainText } from './plain-text'
import { ChatPopup } from './popup'
import type { bundle } from './i18n'
import { isEnded, type ChatMessage, type SubagentActivity, type SubagentBudget, type SubagentLive } from './types'

const { useMemo, useState } = React

type Labels = ReturnType<typeof bundle>

/** The ID of the panel of the subagents, which the chip opening it names. */
const PANEL_ID = 'subagent-activity-panel'

/** A run's duration, as both the activity panel and a subagent's card show it. */
export function formatDuration(ms: number): string {
  if (ms <= 0) return ''
  if (ms < 1000) return `${ms}ms`
  if (ms < 60_000) return `${(ms / 1000).toFixed(1)}s`
  return `${Math.floor(ms / 60_000)}m ${Math.round((ms % 60_000) / 1000)}s`
}

export function transcriptLine(message: ChatMessage, labels: Labels): string | null {
  switch (message.type) {
    case 'user':
      return `${labels.you}: ${message.text}`
    case 'assistant_text':
      return `${labels.agentLabel}: ${message.text}`
    case 'tool_call':
      return `${labels.tool}: ${message.name}`
    case 'error':
      return `${labels.error}: ${message.message}`
    default:
      return null
  }
}

/**
 * What the subagents of the chat spent together, for the panel's header (#783): tokens - live while
 * they work -, money where their runs were priced, and the share of the budget they spend from.
 * Empty while there is nothing to sum.
 */
export function subagentCosts(
  subagents: SubagentActivity[],
  live: Record<string, SubagentLive>,
  budget: SubagentBudget | undefined,
  labels: Labels,
  language: string,
): string {
  let tokens = 0
  let money = 0
  let currency = ''
  for (const item of subagents) {
    const watched = live[item.subagentId]
    tokens += item.totalTokens || watched?.tokens || 0
    const cost = item.cost ?? watched?.cost
    const costCurrency = item.currency || watched?.currency || ''
    if (cost !== undefined && costCurrency) {
      money += cost
      currency = currency || costCurrency
    }
  }
  const parts: string[] = []
  if (tokens > 0) parts.push(`${formatTokens(tokens)} ${labels.tokens}`)
  if (currency && money > 0) parts.push(formatMoney(money, currency, language))
  const share =
    budget && budget.money > 0 && currency && budget.currency === currency
      ? money / budget.money
      : budget && budget.tokens > 0
        ? tokens / budget.tokens
        : undefined
  if (share !== undefined && (tokens > 0 || money > 0)) parts.push(labels.subagentsBudgetShare(percent(share)))
  return parts.join(' · ')
}

function percent(share: number): string {
  const value = share * 100
  if (value > 0 && value < 1) return '< 1'
  return String(Math.round(value))
}

export const SubagentActivityPanel = React.memo(function SubagentActivityPanel({
  subagents,
  labels,
  onCancel,
  onStopAll,
  onLoadTranscript,
  waiting,
  live = {},
  budget,
  language = 'de',
  onOpen,
}: {
  subagents: SubagentActivity[]
  labels: Labels
  onCancel: (id: string, parentToolCallId?: string) => Promise<void>
  onStopAll: () => Promise<void>
  onLoadTranscript: (id: string) => Promise<ChatMessage[]>
  /** The subagents whose question or approval is open; listed first. */
  waiting?: Set<string>
  /** What each subagent did live - its tokens and cost while the list does not know them yet. */
  live?: Record<string, SubagentLive>
  /** The budget the subagents spend from, as the last list said. */
  budget?: SubagentBudget
  language?: string
  /** Called when the panel opens: the list is read anew for the costs and the budget. */
  onOpen?: () => void
}) {
  const [open, setOpenState] = useState(false)
  const [chip, setChip] = useState<HTMLButtonElement | null>(null)
  // Opening reads the list anew, for the costs and the budget.
  const setOpen = (next: boolean) => {
    if (next && !open) onOpen?.()
    setOpenState(next)
  }
  const trigger = usePopupTrigger(open, setOpen, 'dialog')
  const [expanded, setExpanded] = useState<Set<string>>(() => new Set())
  const [transcripts, setTranscripts] = useState<Record<string, ChatMessage[]>>({})
  const [loadingTranscript, setLoadingTranscript] = useState<string | null>(null)
  const [error, setError] = useState('')
  const Button = usePart('Button')
  const MenuTrigger = usePart('MenuTrigger')

  const activeCount = useMemo(
    () => subagents.filter((item) => !isEnded(item.status)).length,
    [subagents],
  )
  // What needs the user first, then what works, then what has yet to start, then what has ended (#778).
  const ordered = useMemo(() => {
    const rank = (item: SubagentActivity) =>
      item.status === 'RUNNING' && waiting?.has(item.subagentId) ? 0
        : item.status === 'RUNNING' ? 1
          : item.status === 'QUEUED' ? 2
            : 3
    return [...subagents].sort((left, right) => rank(left) - rank(right))
  }, [subagents, waiting])

  if (subagents.length === 0) return null
  const costs = subagentCosts(subagents, live, budget, labels, language)

  const toggleDetails = (id: string) => {
    setExpanded((current) => {
      const next = new Set(current)
      if (next.has(id)) next.delete(id)
      else next.add(id)
      return next
    })
  }

  const loadTranscript = async (id: string) => {
    if (transcripts[id]) return
    setLoadingTranscript(id)
    setError('')
    try {
      const messages = await onLoadTranscript(id)
      setTranscripts((current) => ({ ...current, [id]: messages }))
      setExpanded((current) => new Set(current).add(id))
    } catch {
      setError(labels.transcriptFailed)
    } finally {
      setLoadingTranscript(null)
    }
  }

  return (
    <div className="subagent-activity">
      <MenuTrigger
        ref={setChip}
        appearance="secondary"
        expanded={trigger.expanded}
        haspopup={trigger.haspopup}
        aria-controls={open ? PANEL_ID : undefined}
        onClick={trigger.onClick}
      >
        <span className={`status-spinner${activeCount ? ' is-active' : ''}`} aria-hidden="true" />
        {activeCount ? `${labels.working_plural} · ${activeCount}` : `${labels.tasks} · ${subagents.length}`}
        <span aria-hidden="true">{open ? '⌃' : '⌄'}</span>
      </MenuTrigger>

      <span className="sr-only" aria-live="polite">
        {activeCount ? `${activeCount} × ${labels.working_plural}` : ''}
      </span>

      <ChatPopup
        open={open}
        anchor={chip}
        placement="top-start"
        onClose={() => setOpen(false)}
        id={PANEL_ID}
        label={labels.tasks}
        className="activity-panel"
      >
        <header className="activity-header">
          <div className="activity-title">
            <strong>{activeCount ? labels.working_plural : labels.tasks}</strong>
            {costs ? <span className="activity-cost">{costs}</span> : null}
          </div>
          <div>
            {activeCount ? (
              <Button
                label={labels.stopAll}
                display="label-only"
                appearance="ghost"
                onClick={() => {
                  setError('')
                  void onStopAll().catch(() => setError(labels.subagentsStopFailed))
                }}
              />
            ) : null}
            <Button
              label={labels.closeActivity}
              image={ICON_CLOSE}
              display="icon-only"
              appearance="ghost"
              onClick={() => setOpen(false)}
            />
          </div>
        </header>

        <div className="activity-list">
          {ordered.map((item) => {
            const isActive = !isEnded(item.status)
            const isExpanded = expanded.has(item.subagentId)
            const transcript = transcripts[item.subagentId]
            const title = plainText(item.detail) || item.targetAgentName
            const detailId = `${PANEL_ID}-${item.subagentId}`
            return (
              <article className={`activity-item status-${item.status.toLocaleLowerCase()}`} key={item.subagentId}>
                <DisclosureHead
                  className="activity-summary"
                  expanded={isExpanded}
                  label={isExpanded ? labels.collapse(title) : labels.expand(title)}
                  controls={detailId}
                  onToggle={() => toggleDetails(item.subagentId)}
                >
                  <span className={`activity-status${isActive ? ' is-active' : ''}`} aria-hidden="true" />
                  <div className="activity-disclosure">
                    <strong>
                      <VisibleText text={title} />
                    </strong>
                    <span>
                      {item.targetAgentName}
                      {item.durationMs ? ` · ${formatDuration(item.durationMs)}` : ''}
                      {item.totalTokens ? ` · ${formatTokens(item.totalTokens)} ${labels.tokens}` : ''}
                    </span>
                  </div>
                  {isActive ? (
                    <Button
                      label={labels.stop}
                      display="label-only"
                      appearance="ghost"
                      onClick={() =>
                        void onCancel(item.subagentId, item.parentToolCallId).catch(() => setError(labels.subagentStopFailed))
                      }
                    />
                  ) : null}
                </DisclosureHead>

                {isExpanded ? (
                  <div id={detailId} className="activity-detail">
                    <p>{plainText(item.detail) || labels.noDetails}</p>
                    {item.hasTranscript ? (
                      <Button
                        label={loadingTranscript === item.subagentId ? labels.loading : labels.viewTranscript}
                        display="label-only"
                        appearance="ghost"
                        disabled={loadingTranscript === item.subagentId}
                        onClick={() => void loadTranscript(item.subagentId)}
                      />
                    ) : null}
                    {transcript ? (
                      <div className="activity-transcript">
                        {transcript.map((message) => transcriptLine(message, labels)).filter(Boolean).map((line, index) => (
                          <p key={`${item.subagentId}-${index}`}>
                            <VisibleText text={line ?? ''} />
                          </p>
                        ))}
                      </div>
                    ) : null}
                  </div>
                ) : null}
              </article>
            )
          })}
        </div>
        {error ? <p className="activity-error" role="alert">{error}</p> : null}
      </ChatPopup>
    </div>
  )
})
