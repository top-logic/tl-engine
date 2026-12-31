import {
  focusTargetProps,
  ICON_ADD,
  ICON_FILE,
  ICON_IMPROVE,
  ICON_NEXT,
  ICON_SEARCH,
  ICON_SEND,
  ICON_STOP,
  ICON_UNDO,
  Menu,
  MenuHeader,
  MenuItem,
  MenuSeparator,
  React,
  ThemeIcon,
  tooltipProps,
  useMenuPages,
  usePart,
  usePopupTrigger,
  VisibleText,
} from 'tl-react-bridge'
import type { ListboxEntry, ListboxPartProps } from 'tl-react-bridge'
import { ForbiddenError } from './api'
import type { InteractionAnswer, PromptImproved, ElicitationOutcome, ElicitationResponse, ElicitationValues, SignInOutcome, SignInStart } from './api'
import { dragHasFiles } from './attachments'
import type { AttachmentPolicy } from './features'
import { ContextUsage, formatTokens, type ConversationTotals } from './context-usage'
import type { RunStore } from './store'
import type { bundle } from './i18n'
import { DEFAULT_EFFORT, agentLabel, effortLabel, modelLabel } from './models'
import { ComposerNotice } from './notice'
import type { ComposerApi, ComposerMenuItem, ReferenceCandidate } from './extensions'
import { draftIsEmpty, type ReferenceToken } from './reference'
import { TokenInput, type TokenInputHandle } from './token-input'
import { PromptStack } from './prompts'
import { touchOnly } from './touch'
import { subagentsWaitingForUser } from './subagent-card'
import { SubagentActivityPanel } from './subagents'
import type { ChatAction } from './reducer'
import type {
  AgentOption,
  ApprovalRequest,
  ChatMessage,
  DraftAttachment,
  InteractionRequest,
  McpServerOption,
  ModelOption,
  NoticeTone,
  SubagentActivity,
  SubagentBudget,
  SubagentLive,
  TraceMode,
  SignInAccount,
} from './types'
import { randomId } from './ids'

const { useEffect, useImperativeHandle, useMemo, useRef, useState } = React

/** How long the sentence about a file that was not attached stays on screen. */
const ATTACH_ERROR_MILLIS = 6000

/** Shown for a reference candidate the host gave no icon of its own. */
const DefaultSourceIcon = (
  <svg viewBox="0 0 16 16" aria-hidden="true">
    <path d="M4 2.5h5.2L12 5.3v8.2H4zM9 2.6v3h3" />
  </svg>
)

/** The pages of the "+" menu, each behind a row of its first level. */
type MenuPane = 'agent' | 'model' | 'mcp' | 'trace' | 'effort'

/** The page of the "+" menu choosing the agent. */
const PANE_AGENT: MenuPane = 'agent'

/** The page choosing the model, in the "+" menu and in the model menu. */
const PANE_MODEL: MenuPane = 'model'

/** The page switching the MCP servers on and off. */
const PANE_MCP: MenuPane = 'mcp'

/** The page choosing the detail of the trace. */
const PANE_TRACE: MenuPane = 'trace'

/** The page choosing the effort, in the "+" menu and in the model menu. */
const PANE_EFFORT: MenuPane = 'effort'

/** The keys that stay in the search field of the "+" menu: they move its caret rather than the focus over the entries. */
const SEARCH_FIELD_KEYS = ['Home', 'End']

type Labels = ReturnType<typeof bundle>

function traceOptions(labels: Labels): { id: TraceMode; label: string; description: string }[] {
  return [
    { id: 'none', label: labels.traceNone, description: labels.traceNoneHint },
    { id: 'summary', label: labels.traceSummary, description: labels.traceSummaryHint },
    { id: 'detailed', label: labels.traceDetailed, description: labels.traceDetailedHint },
  ]
}

function paneTitle(pane: MenuPane, labels: Labels): string {
  switch (pane) {
    case 'agent':
      return labels.agent
    case 'model':
      return labels.model
    case 'mcp':
      return labels.mcpServers
    case 'effort':
      return labels.effort
    case 'trace':
      return labels.traceLevel
  }
}

const Icon = {
  paperclip: (
    <svg viewBox="0 0 16 16" aria-hidden="true">
      <path d="M12.5 7.5 7.8 12.2a2.9 2.9 0 0 1-4.1-4.1l5-5a1.9 1.9 0 1 1 2.7 2.7l-5 5a.9.9 0 1 1-1.3-1.3l4.6-4.6" />
    </svg>
  ),
  agent: (
    <svg viewBox="0 0 16 16" aria-hidden="true">
      <rect x="3" y="5.5" width="10" height="7.5" rx="2" />
      <path d="M8 2.5v3M5.8 9h.01M10.2 9h.01" />
    </svg>
  ),
  model: (
    <svg viewBox="0 0 16 16" aria-hidden="true">
      <path d="M8 2.2 13.4 5.4v5.2L8 13.8 2.6 10.6V5.4z" />
    </svg>
  ),
  mcp: (
    <svg viewBox="0 0 16 16" aria-hidden="true">
      <path d="M6.5 9.5 9.5 6.5" />
      <path d="M9 4.6 10.4 3.2a2.6 2.6 0 0 1 3.7 3.7L12.7 8.3" />
      <path d="M7 11.4 5.6 12.8a2.6 2.6 0 0 1-3.7-3.7L3.3 7.7" />
    </svg>
  ),
  trace: (
    <svg viewBox="0 0 16 16" aria-hidden="true">
      <path d="M3 4.5h10M3 8h7M3 11.5h4" />
    </svg>
  ),
  effort: (
    <svg viewBox="0 0 16 16" aria-hidden="true">
      <path d="M8 2.5a5.5 5.5 0 0 1 3 10.1V14H5v-1.4A5.5 5.5 0 0 1 8 2.5z" />
      <path d="M6.5 14h3" />
    </svg>
  ),
}

const SendButton = React.memo(function SendButton({
  disabled,
  busy,
  labels,
  onSend,
  onStop,
}: {
  disabled: boolean
  busy: boolean
  labels: Labels
  onSend: () => void
  onStop: () => void
}) {
  const Button = usePart('Button')
  return (
    <Button
      label={busy ? labels.stopRun : labels.send}
      image={busy ? ICON_STOP : ICON_SEND}
      display="icon-only"
      appearance="primary"
      disabled={!busy && disabled}
      onClick={busy ? onStop : onSend}
    />
  )
})

/**
 * The icon of an entry of a chat menu, before its label: one of the chat's own drawings, or the icon a host gave its
 * menu item. An entry without one keeps the space, so that the labels of the first level align.
 */
function menuIcon(icon?: React.ReactNode): React.ReactNode {
  return (
    <span className="tl-menu__icon tl-icon-sm chat-menu-icon" aria-hidden="true">
      {icon}
    </span>
  )
}

/** The value at the end of an entry, e.g. the size of the context window of a model. */
function menuValue(value: string): React.ReactNode {
  // The space before the value makes the name "Model GPT 5.6".
  return (
    <>
      {' '}
      <span className="tl-menu__value tl-type-body">{value}</span>
    </>
  )
}

/** The end of a row opening a page: its value, and the chevron pointing to the page. */
function pageRowTrailing(value: string): React.ReactNode {
  return (
    <>
      {menuValue(value)}
      <ThemeIcon encoded={ICON_NEXT} className="tl-menu__chevron tl-icon-sm" />
    </>
  )
}

/** The groups of entries of a menu level, the empty ones left out, a separator between two. */
function groups(...parts: React.ReactNode[][]): React.ReactNode[] {
  const present = parts.filter((part) => part.length > 0)
  return present.flatMap((part, index) => (index === 0 ? part : [<MenuSeparator key={`separator-${index}`} />, ...part]))
}

/**
 * The search field of the "+" menu, on its first level: the part `TextInput` as a search with the magnifier. The arrow
 * keys go on to the entries of the menu (down to the first hit); Home and End stay in the field and move its caret.
 */
function MenuSearch({
  value,
  onChange,
  label,
  placeholder,
}: {
  value: string
  onChange: (value: string) => void
  label: string
  placeholder: string
}) {
  const TextInput = usePart('TextInput')
  return (
    <div className="plus-search">
      <TextInput
        type="search"
        icon={ICON_SEARCH}
        value={value}
        onChange={onChange}
        placeholder={placeholder}
        aria-label={label}
        onKeyDown={(event) => {
          if (SEARCH_FIELD_KEYS.includes(event.key)) event.stopPropagation()
        }}
      />
    </div>
  )
}

/** The "@" list: the part `Listbox`, drawn while it is open. */
function MentionList(props: ListboxPartProps) {
  const Listbox = usePart('Listbox')
  return <Listbox {...props} />
}

/** Whether the plus menu has anything to offer. Used by {@code <chat-conversation/>} when every picker is off. */
export function plusMenuVisible(flags: {
  attachmentsEnabled: boolean
  agentPicker: boolean
  modelPicker: boolean
  thinking: boolean
  mcp: boolean
  tracePicker: boolean
  extraMenuItems?: { length: number }
}): boolean {
  return (
    flags.attachmentsEnabled ||
    flags.agentPicker ||
    flags.modelPicker ||
    flags.thinking ||
    flags.mcp ||
    flags.tracePicker ||
    (flags.extraMenuItems?.length ?? 0) > 0
  )
}

export const Composer = React.memo(
  React.forwardRef(function Composer({
  onImprovePrompt,
  onCancelImprovePrompt,
  onRespond,
  onSignIn,
  onStartSignIn,
  onAnswerElicitation,
  agents,
  models,
  agent,
  model,
  onAgent,
  onModel,
  mcpServers,
  selectedMcp,
  onToggleMcp,
  traceMode,
  onTraceMode,
  effort,
  effortLevels,
  onEffort,
  labels,
  autoApprove,
  onToggleAutoApprove,
  pendingApprovals,
  pendingQuestions,
  dispatch,
  promptImprovementEnabled,
  subagents,
  subagentLive,
  subagentBudget,
  onRefreshSubagents,
  language,
  onCancelSubagent,
  onStopSubagents,
  onLoadSubagentTranscript,
  busy,
  notice,
  noticeDetail,
  noticeTone,
  onDismissNotice,
  onSend,
  attachments,
  onAttach,
  onRemoveAttachment,
  onStop,
  onDraft,
  extraMenuItems,
  referenceCandidates,
  attachmentsEnabled = true,
  attachmentPolicy = null,
  agentPicker = true,
  modelPicker: modelPickerEnabled = true,
  thinking = true,
  mcp = true,
  tracePicker = true,
  autoApproveSwitch = true,
  enterHint = true,
  placeholder,
  runs,
  totals,
}: {
  /**
   * Improves the draft: settles with the result once the model is done, see
   * `ChatActions.improvePrompt`.
   */
  onImprovePrompt: (draft: string, requestId: string) => Promise<PromptImproved>
  /** Cancels an improvement {@link onImprovePrompt} started. */
  onCancelImprovePrompt: (requestId: string) => void
  /** Answers an approval or a question of the cards above the field. */
  onRespond: (answer: InteractionAnswer) => Promise<void>
  /** Signs in for a sign-in card above the field with the token the user entered. */
  onSignIn: (requestId: string, secret: string, account?: SignInAccount) => Promise<SignInOutcome>
  /** Starts the sign-in at the page of the service for a sign-in card above the field. */
  onStartSignIn: (requestId: string, account?: SignInAccount) => Promise<SignInStart>
  /** Answers a question of a service in a card above the field. */
  onAnswerElicitation: (
    requestId: string,
    response: ElicitationResponse,
    values?: ElicitationValues,
  ) => Promise<ElicitationOutcome>
  agents: AgentOption[]
  models: ModelOption[]
  agent: string
  model: string
  onAgent: (name: string) => void
  onModel: (id: string) => void
  mcpServers: McpServerOption[]
  selectedMcp: string[]
  onToggleMcp: (name: string) => void
  traceMode: TraceMode
  onTraceMode: (mode: TraceMode) => void
  /** Effort level in force, empty when none is chosen or the model offers none. */
  effort: string
  /** Levels the selected model offers; empty means the setting is not offered at all. */
  effortLevels: string[]
  onEffort: (level: string) => void
  labels: Labels
  autoApprove: boolean
  onToggleAutoApprove: () => void
  pendingApprovals: ApprovalRequest[]
  pendingQuestions: InteractionRequest[]
  dispatch: React.Dispatch<ChatAction>
  promptImprovementEnabled: boolean
  subagents: SubagentActivity[]
  /** What each subagent did live; the panel sums its tokens and cost. */
  subagentLive?: Record<string, SubagentLive>
  /** The budget the subagents spend from. */
  subagentBudget?: SubagentBudget
  /** Reads the subagents anew; called when their panel opens. */
  onRefreshSubagents?: () => Promise<void>
  /** The chat's language, for the money in the panel. */
  language?: string
  onCancelSubagent: (id: string, parentToolCallId?: string) => Promise<void>
  onStopSubagents: () => Promise<void>
  onLoadSubagentTranscript: (id: string) => Promise<ChatMessage[]>
  busy: boolean
  notice: string
  /** What stands behind the notice technically, shown as its tooltip; empty when there is none. */
  noticeDetail: string
  /** Whether the strip reports a failure or only says what happened. */
  noticeTone: NoticeTone
  onDismissNotice: () => void
  /** Sends the text, with the files {@link attachments} lists. */
  onSend: (text: string) => Promise<boolean>
  /** The files attached to the message, as the server holds them until the message is sent. */
  attachments: DraftAttachment[]
  /**
   * Attaches dropped, pasted or picked files to the message.
   *
   * @returns why files were not attached, ready to show; empty when all of them were.
   */
  onAttach: (files: File[]) => Promise<string>
  /** Takes a file off the message. */
  onRemoveAttachment: (id: string) => void
  onStop: () => void
  /**
   * What stands unsent in the field, for a host that follows the draft.
   *
   * `settled` is true for the two moments the host must not learn late: the field losing the focus,
   * and the send. Everything else is a keystroke, which the caller is free to let pause first.
   */
  onDraft?: (text: string, settled: boolean) => void
  extraMenuItems?: ComposerMenuItem[]
  referenceCandidates?: (query: string) => ReferenceCandidate[]
  /** Whether files can be attached. Default on, matching today's composer. */
  attachmentsEnabled?: boolean
  /**
   * Which files a message may carry: the file picker offers their types, and the entry of the "+"
   * menu names them. `null` while it is not known, where the picker offers every file and the entry
   * has no hint.
   */
  attachmentPolicy?: AttachmentPolicy | null
  agentPicker?: boolean
  modelPicker?: boolean
  thinking?: boolean
  mcp?: boolean
  tracePicker?: boolean
  autoApproveSwitch?: boolean
  enterHint?: boolean
  /**
   * The host's own invitation for the empty field, replacing both framework variants.
   *
   * Idle only: while the agent works the field keeps the framework's "type your next message",
   * which is about the run rather than about the application (#420).
   */
  placeholder?: string
  /** The run store of the chat this composer belongs to; the context ring reads it. */
  runs?: RunStore
  /** What the runs of the shown conversation consumed and cost together, for the context ring's popup. */
  totals?: ConversationTotals
}, handle: React.Ref<ComposerApi>) {
  const [text, setText] = useState('')
  const [attachError, setAttachError] = useState('')
  const attachErrorTimer = useRef<number | undefined>(undefined)
  useEffect(() => () => window.clearTimeout(attachErrorTimer.current), [])
  const [dropping, setDropping] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  // The compact dropdown beside the send button: effort and model, one level deep each.
  const [modelMenuOpen, setModelMenuOpen] = useState(false)
  const [query, setQuery] = useState('')
  // The triggers of the two menus, at which the menus stand.
  const [plusTrigger, setPlusTrigger] = useState<HTMLButtonElement | null>(null)
  const [modelTrigger, setModelTrigger] = useState<HTMLButtonElement | null>(null)
  const MenuTrigger = usePart('MenuTrigger')
  const Checkbox = usePart('Checkbox')
  const Chip = usePart('Chip')
  const Spinner = usePart('Spinner')
  /**
   * The draft the "improve" pause has elapsed for, or null while none has.
   *
   * The chip's visibility is *derived* from this and never stored: an effect that writes state on
   * every keystroke is a nested update per keystroke, and React counts fifty of those in a row
   * without an idle frame as "maximum update depth exceeded" - which typing at full speed reaches
   * (#419). Written once by the timer below and by nothing else; a keystroke hides the chip by
   * moving `text` away from it, with no render of its own.
   */
  const [improvePausedFor, setImprovePausedFor] = useState<string | null>(null)
  const [improving, setImproving] = useState(false)
  const [improveError, setImproveError] = useState('')
  const [improveUnchanged, setImproveUnchanged] = useState(false)
  const [undoDraft, setUndoDraft] = useState<string | null>(null)
  /** The "@…" being typed, or null when the picker is closed. */
  const [mention, setMention] = useState<string | null>(null)
  const [mentionIndex, setMentionIndex] = useState(0)
  // The box around the input, at which the "@" list stands.
  const [inputBox, setInputBox] = useState<HTMLDivElement | null>(null)
  const area = useRef<TokenInputHandle>(null)
  const file = useRef<HTMLInputElement>(null)
  /**
   * What an entry of the "+" menu does once the menu has closed: a host's menu item that moves the focus (into the
   * field, say) does so after the menu has given the focus back to its trigger, not before.
   */
  const afterMenuClose = useRef<(() => void) | null>(null)
  const surface = useRef<HTMLDivElement>(null)
  const improveId = useRef<string | null>(null)
  /** How many cards over the composer the user has answered here. */
  const [answered, setAnswered] = useState(0)
  // The card took the focus along with the button that answered it: the user goes on in the message box.
  useEffect(() => {
    if (answered === 0) return
    const active = document.activeElement
    if (active && active !== document.body && !active.closest('.prompt-stack')) return
    if (touchOnly()) surface.current?.focus()
    else area.current?.focus()
  }, [answered])
  // No model to choose while no provider has its credentials; the run's error names the missing secret.
  const modelPicker = modelPickerEnabled && models.length > 0
  const showPlus = plusMenuVisible({
    attachmentsEnabled,
    agentPicker,
    modelPicker,
    thinking,
    mcp,
    tracePicker,
    extraMenuItems,
  })
  // The menu holds the model and the effort rows; with neither to offer it stays away.
  const showModelMenu = modelPicker || (thinking && effortLevels.length > 0)

  useEffect(() => {
    if (!promptImprovementEnabled || improving || draftIsEmpty(text)) return
    const timer = window.setTimeout(() => setImprovePausedFor(text), 700)
    return () => window.clearTimeout(timer)
  }, [improving, promptImprovementEnabled, text])

  // The pause is over and it was this sentence the user stopped on. Returning to a sentence the
  // pause already elapsed for - a character typed and taken back again - offers the chip at once
  // rather than waiting another 700 ms, which is the same answer to the same draft.
  const improveVisible = improvePausedFor === text

  const closeMenu = () => {
    setMenuOpen(false)
    setQuery('')
  }
  const closeModelMenu = () => setModelMenuOpen(false)
  const plusPages = useMenuPages({ open: menuOpen })
  const modelPages = useMenuPages({ open: modelMenuOpen })
  const plusTriggerProps = usePopupTrigger(menuOpen, (open) => (open ? setMenuOpen(true) : closeMenu()), 'menu')
  const modelTriggerProps = usePopupTrigger(modelMenuOpen, setModelMenuOpen, 'menu')

  useEffect(() => {
    if (menuOpen) return
    const action = afterMenuClose.current
    afterMenuClose.current = null
    action?.()
  }, [menuOpen])

  const addFiles = async (incoming: File[]) => {
    if (!attachmentsEnabled) return
    const rejected = await onAttach(incoming)
    // One timer for the refusal on screen: a refusal that follows another one stays its own six
    // seconds.
    window.clearTimeout(attachErrorTimer.current)
    setAttachError(rejected)
    if (rejected) {
      attachErrorTimer.current = window.setTimeout(() => setAttachError(''), ATTACH_ERROR_MILLIS)
    }
  }

  /**
   * Files may be dropped anywhere over the chat, not only on the composer.
   *
   * The listeners hang on the cockpit element rather than on the composer, so the thread area is a
   * drop target too - dragging a screenshot onto the conversation is the obvious gesture and
   * dropping it there must not navigate the browser away from the application.
   */
  useEffect(() => {
    if (!attachmentsEnabled) return
    const root = surface.current?.closest('.tl-chat-conversation') as HTMLElement | null
    if (!root) return
    let depth = 0
    const onEnter = (event: DragEvent) => {
      if (!dragHasFiles(event.dataTransfer)) return
      event.preventDefault()
      depth++
      setDropping(true)
    }
    const onOver = (event: DragEvent) => {
      if (!dragHasFiles(event.dataTransfer)) return
      event.preventDefault()
      if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy'
    }
    const onLeave = (event: DragEvent) => {
      if (!dragHasFiles(event.dataTransfer)) return
      depth = Math.max(0, depth - 1)
      if (depth === 0) setDropping(false)
    }
    const onDrop = (event: DragEvent) => {
      if (!dragHasFiles(event.dataTransfer)) return
      event.preventDefault()
      depth = 0
      setDropping(false)
      void addFiles(Array.from(event.dataTransfer?.files ?? []))
      area.current?.focus()
    }
    root.addEventListener('dragenter', onEnter)
    root.addEventListener('dragover', onOver)
    root.addEventListener('dragleave', onLeave)
    root.addEventListener('drop', onDrop)
    return () => {
      root.removeEventListener('dragenter', onEnter)
      root.removeEventListener('dragover', onOver)
      root.removeEventListener('dragleave', onLeave)
      root.removeEventListener('drop', onDrop)
    }
  })

  const q = query.trim().toLocaleLowerCase()
  // Searched by what is on screen and by the identifier, because both are things a user types: the
  // one they read in the row, and the one they know from the configuration.
  const agentHits = agentPicker
    ? agents.filter(
        (item) =>
          !q ||
          item.name.toLocaleLowerCase().includes(q) ||
          (item.label ?? '').toLocaleLowerCase().includes(q) ||
          (item.summary ?? '').toLocaleLowerCase().includes(q),
      )
    : []
  const modelHits = modelPicker
    ? models.filter(
        (item) => !q || item.id.toLocaleLowerCase().includes(q) || (item.provider ?? '').toLocaleLowerCase().includes(q),
      )
    : []
  const mcpHits = mcp ? mcpServers.filter((item) => !q || item.name.toLocaleLowerCase().includes(q)) : []
  const traces = traceOptions(labels)
  const traceHits = tracePicker
    ? traces.filter(
        (item) => !q || item.label.toLocaleLowerCase().includes(q) || item.description.toLocaleLowerCase().includes(q),
      )
    : []
  // The default stands in front of the levels, so that a chosen level can be taken back.
  const effortChoices = effortLevels.length ? [DEFAULT_EFFORT, ...effortLevels] : []
  const effortHits = thinking
    ? effortChoices.filter(
        (level) => !q || effortLabel(level, labels).toLocaleLowerCase().includes(q) || level.toLocaleLowerCase().includes(q),
      )
    : []
  // With a search term the root pane is a result list across all four sections, as in a command
  // palette: typing "opus" must find the model without first walking into the model pane.
  const searching = q.length > 0

  /** What a host does to the composer: from the `+` menu, from the "@" picker, from its own pane. */
  const composerApi: ComposerApi = useMemo(
    () => ({
      insertReference: (token: ReferenceToken) => area.current?.insertReference(token),
      setDraft: (draft: string) => area.current?.setDraft(draft),
      restoreDraft: (draft: string) => area.current?.restoreDraft(draft),
      focus: () => area.current?.focus(),
    }),
    [],
  )
  useImperativeHandle(handle, () => composerApi, [composerApi])

  // Whatever changed the text - a keystroke, an inserted reference, an improved prompt, a host's
  // own write - the host hears the same thing. Blur, the send and the field the send empties report
  // it again, settled.
  useEffect(() => {
    onDraft?.(text, false)
  }, [text, onDraft])

  const mentionQuery = mention == null ? '' : mention.replace(/^@/, '')
  const candidates = useMemo(
    () => (mention == null ? [] : (referenceCandidates?.(mentionQuery) ?? []).slice(0, 8)),
    [mention, mentionQuery, referenceCandidates],
  )

  // The "@" list is the part Listbox at the input, which keeps the focus: the input is a combobox naming the list and
  // its active entry.
  const mentionOpen = mention != null && candidates.length > 0
  const mentionListId = React.useId()
  const mentionOptionId = (index: number) => `${mentionListId}-${index}`
  const mentionEntries: ListboxEntry[] = candidates.map((candidate, index) => ({
    id: mentionOptionId(index),
    label: candidate.label,
    // The drawing, in the chat's stroke style; the part draws the space for it.
    icon: <span className="chat-menu-icon">{candidate.icon ?? DefaultSourceIcon}</span>,
    description: candidate.hint,
  }))

  const takeCandidate = (candidate: ReferenceCandidate) => {
    // The "@query" the user typed is replaced by the token it stood for.
    area.current?.replaceBefore(mention?.length ?? 0, '')
    area.current?.insertReference(candidate.token)
    setMention(null)
  }

  const submit = () => {
    const trimmed = text.trim()
    if (draftIsEmpty(text) && attachments.length === 0) return
    // Before the send, not after: what the host reads must be the sentence that is going.
    onDraft?.(text, true)
    void onSend(trimmed).then((sent) => {
      if (!sent) return
      // The emptied field is settled too: a host that goes away right after the send - the window
      // following to a page the run opened - must not keep the sent sentence as its draft.
      onDraft?.('', true)
      setText('')
      setUndoDraft(null)
      setMention(null)
    })
  }

  const runImprove = async () => {
    const draft = text.trim()
    if (draftIsEmpty(text) || improving) return
    const requestId = randomId()
    const previous = improveId.current
    improveId.current = requestId
    if (previous) onCancelImprovePrompt(previous)
    setImproving(true)
    setImproveError('')
    setImproveUnchanged(false)
    try {
      const result = await onImprovePrompt(draft, requestId)
      if (improveId.current !== requestId) return
      const improvedText = result.improvedText
      if (result.status === 'completed' && improvedText) {
        if (improvedText.trim() === draft) {
          // The server hands the draft back when there is nothing to rewrite - a confirmation, a
          // single word, a prompt already fine. Saying so beats silently replacing text with itself.
          setImproveUnchanged(true)
          window.setTimeout(() => setImproveUnchanged(false), 4000)
        } else {
          setUndoDraft(draft)
          setText(improvedText)
        }
        area.current?.focus()
      } else if (result.status !== 'cancelled' && result.status !== 'stale') {
        setImproveError(result.reason || labels.improveFailed)
      }
    } catch (err) {
      if (improveId.current !== requestId) return
      setImproveError((err instanceof ForbiddenError && err.reason) || labels.improveFailed)
    } finally {
      if (improveId.current === requestId) {
        improveId.current = null
        setImproving(false)
      }
    }
  }

  const cancelImprove = () => {
    const requestId = improveId.current
    improveId.current = null
    if (requestId) onCancelImprovePrompt(requestId)
    setImproving(false)
    area.current?.focus()
  }

  const undoImprove = () => {
    if (undoDraft == null) return
    setText(undoDraft)
    setUndoDraft(null)
    area.current?.focus()
  }

  // The composer says what a turn will actually run with: the model, and the effort when one is set.
  const modelName = model ? modelLabel(model) : labels.model
  const triggerLabel = effort ? `${modelName} · ${effortLabel(effort, labels)}` : modelName
  const agentEffort = agents.find((item) => item.name === agent)?.reasoningEffort
  const defaultEffortHint = agentEffort ? labels.effortOfAgent(effortLabel(agentEffort, labels)) : labels.effortOfModel

  /** Runs what an entry chose and closes the "+" menu; the focus goes back to its trigger. */
  const choose = (action: () => void) => {
    action()
    closeMenu()
  }

  const agentEntries = (items: AgentOption[]) =>
    items.map((item) => (
      <MenuItem
        key={item.name}
        label={agentLabel(item.name, agents)}
        description={item.summary || undefined}
        current={item.name === agent}
        onSelect={() => choose(() => onAgent(item.name))}
      />
    ))

  const modelEntries = (items: ModelOption[], close: () => void) =>
    items.map((item) => (
      <MenuItem
        key={item.id}
        label={modelLabel(item.id)}
        description={item.id}
        current={item.id === model}
        trailing={item.contextWindow ? menuValue(formatTokens(item.contextWindow)) : undefined}
        onSelect={() => {
          onModel(item.id)
          close()
        }}
      />
    ))

  const effortEntries = (levels: string[], close: () => void) =>
    levels.map((level) => (
      <MenuItem
        key={level}
        label={effortLabel(level, labels)}
        description={level === DEFAULT_EFFORT ? defaultEffortHint : undefined}
        current={level === effort}
        onSelect={() => {
          onEffort(level)
          close()
        }}
      />
    ))

  // A switch: the menu stays open, and the entry shows the new state when the host has it.
  const mcpEntries = (items: McpServerOption[]) =>
    items.map((item) => (
      <MenuItem
        key={item.name}
        label={item.name}
        description={item.status === 'connected' ? labels.connected : labels.notConnected}
        checked={selectedMcp.includes(item.name)}
        onSelect={() => onToggleMcp(item.name)}
      />
    ))

  const traceEntries = (items: { id: TraceMode; label: string; description: string }[]) =>
    items.map((item) => (
      <MenuItem
        key={item.id}
        label={item.label}
        description={item.description}
        current={item.id === traceMode}
        onSelect={() => choose(() => onTraceMode(item.id))}
      />
    ))

  /** A row of the first level of the "+" menu that opens a page. */
  const plusPageRow = (pane: MenuPane, icon: React.ReactNode, hint: string, value: string) => (
    <MenuItem
      key={pane}
      {...plusPages.rowProps(pane)}
      label={paneTitle(pane, labels)}
      description={hint}
      leading={menuIcon(icon)}
      trailing={pageRowTrailing(value)}
    />
  )

  /** The entries of the level of the "+" menu shown: the first level, a page, or the hits of a search. */
  const plusEntries = (): React.ReactNode => {
    switch (plusPages.page as MenuPane | null) {
      case PANE_AGENT:
        return agentEntries(agentHits)
      case PANE_MODEL:
        return modelEntries(modelHits, closeMenu)
      case PANE_EFFORT:
        return effortEntries(effortHits, closeMenu)
      case PANE_MCP:
        return mcpServers.length ? mcpEntries(mcpHits) : <MenuHeader label={labels.noMcpServers} />
      case PANE_TRACE:
        return traceEntries(traceHits)
    }
    if (searching) {
      // A result list across all sections, as in a command palette: typing "opus" finds the model without first
      // walking into the page of the models.
      const found = groups(
        agentHits.length ? [<MenuHeader key="agent" label={labels.agent} />, ...agentEntries(agentHits)] : [],
        modelHits.length ? [<MenuHeader key="model" label={labels.model} />, ...modelEntries(modelHits, closeMenu)] : [],
        effortHits.length
          ? [<MenuHeader key="effort" label={labels.effort} />, ...effortEntries(effortHits, closeMenu)]
          : [],
        mcpHits.length ? [<MenuHeader key="mcp" label={labels.mcpServers} />, ...mcpEntries(mcpHits)] : [],
        traceHits.length ? [<MenuHeader key="trace" label={labels.traceLevel} />, ...traceEntries(traceHits)] : [],
      )
      return found.length ? found : <MenuHeader label={labels.nothingMatches(query.trim())} />
    }
    return groups(
      [
        ...(attachmentsEnabled
          ? [
              <MenuItem
                key="upload"
                label={labels.uploadFile}
                description={
                  attachmentPolicy
                    ? labels.uploadFileHint(attachmentPolicy.typeNames, attachmentPolicy.maxFiles)
                    : undefined
                }
                leading={menuIcon(Icon.paperclip)}
                onSelect={() => choose(() => file.current?.click())}
              />,
            ]
          : []),
        ...(extraMenuItems ?? []).map((item) => (
          <MenuItem
            key={item.id}
            label={item.label}
            description={item.description}
            leading={menuIcon(item.icon)}
            onSelect={() => {
              afterMenuClose.current = () => item.action(composerApi)
              closeMenu()
            }}
          />
        )),
      ],
      [
        ...(agentPicker
          ? [plusPageRow(PANE_AGENT, Icon.agent, labels.agentHint, agent ? agentLabel(agent, agents) : labels.defaultValue)]
          : []),
        ...(modelPicker ? [plusPageRow(PANE_MODEL, Icon.model, labels.modelHint, modelName)] : []),
        ...(thinking && effortLevels.length
          ? [
              plusPageRow(
                PANE_EFFORT,
                Icon.effort,
                labels.effortHint,
                effortLabel(effort, labels),
              ),
            ]
          : []),
      ],
      [
        ...(mcp
          ? [
              plusPageRow(
                PANE_MCP,
                Icon.mcp,
                labels.mcpHint,
                selectedMcp.length ? labels.enabledCount(selectedMcp.length) : labels.none,
              ),
            ]
          : []),
        ...(tracePicker
          ? [
              plusPageRow(
                PANE_TRACE,
                Icon.trace,
                labels.traceHint,
                traces.find((item) => item.id === traceMode)?.label ?? labels.traceSummary,
              ),
            ]
          : []),
      ],
    )
  }

  /** The entries of the level of the model menu shown. */
  const modelMenuEntries = (): React.ReactNode => {
    switch (modelPages.page as MenuPane | null) {
      case PANE_EFFORT:
        return effortEntries(effortChoices, closeModelMenu)
      case PANE_MODEL:
        return models.length ? modelEntries(models, closeModelMenu) : <MenuHeader label={labels.none} />
    }
    return [
      // Offered only for a model whose reasoning can be controlled - see ModelOptionDto.effortLevels.
      ...(thinking && effortLevels.length
        ? [
            <MenuItem
              key={PANE_EFFORT}
              {...modelPages.rowProps(PANE_EFFORT)}
              label={labels.effort}
              trailing={pageRowTrailing(effortLabel(effort, labels))}
            />,
          ]
        : []),
      ...(modelPicker
        ? [
            <MenuItem
              key={PANE_MODEL}
              {...modelPages.rowProps(PANE_MODEL)}
              label={labels.model}
              trailing={pageRowTrailing(modelName)}
            />,
          ]
        : []),
    ]
  }

  // Subagents whose question or approval is open: said before the working chip, because it is the
  // one thing about them that needs the user.
  const waitingSubagents = subagentsWaitingForUser([...pendingApprovals, ...pendingQuestions])
  const waitingForYou = waitingSubagents.size

  return (
    <footer className={`composer${dropping ? ' is-dropping' : ''}`}>
      <div className="composer-overlays">
        <PromptStack
          approvals={pendingApprovals}
          questions={pendingQuestions}
          onRespond={onRespond}
          onSignIn={onSignIn}
          onStartSignIn={onStartSignIn}
          onAnswerElicitation={onAnswerElicitation}
          onAnswered={() => setAnswered((count) => count + 1)}
          labels={labels}
          dispatch={dispatch}
        />
        <div className="composer-chips">
          {waitingForYou > 0 ? (
            <span role="status">
              <Chip label={labels.subagentsWaitingForYou(waitingForYou)} colorRole="warning" />
            </span>
          ) : null}
          <SubagentActivityPanel
            subagents={subagents}
            waiting={waitingSubagents}
            live={subagentLive}
            budget={subagentBudget}
            language={language}
            onOpen={onRefreshSubagents ? () => void onRefreshSubagents() : undefined}
            labels={labels}
            onCancel={onCancelSubagent}
            onStopAll={onStopSubagents}
            onLoadTranscript={onLoadSubagentTranscript}
          />
          {promptImprovementEnabled && improving ? (
            <Chip
              label={
                <>
                  <Spinner size="small" />
                  {labels.improving}
                </>
              }
              detail={labels.cancel}
              onClick={cancelImprove}
            />
          ) : null}
          {promptImprovementEnabled && !improving && improveUnchanged ? (
            <span role="status">
              <Chip label={labels.improveNoChanges} />
            </span>
          ) : null}
          {promptImprovementEnabled && !improving && undoDraft != null ? (
            <Chip label={labels.undoImprovement} icon={ICON_UNDO} onClick={undoImprove} />
          ) : null}
          {promptImprovementEnabled && !improving && !improveUnchanged && undoDraft == null && improveVisible ? (
            <Chip label={labels.improvePrompt} icon={ICON_IMPROVE} colorRole="brand" onClick={() => void runImprove()} />
          ) : null}
          {improveError ? (
            <Chip label={`${improveError} · ${labels.retry}`} colorRole="error" onClick={() => void runImprove()} />
          ) : null}
        </div>
      </div>

      {/* Why a file was not attached answers what the user just did, so it stands in front of the
          conversation's notice for its time; that notice is back once it is gone. */}
      {attachError ? (
        <ComposerNotice
          text={attachError}
          tone="warn"
          labels={labels}
          onDismiss={() => {
            window.clearTimeout(attachErrorTimer.current)
            setAttachError('')
          }}
        />
      ) : notice ? (
        <ComposerNotice text={notice} detail={noticeDetail} tone={noticeTone} labels={labels} onDismiss={onDismissNotice} />
      ) : null}

      {/* On a touch device the box takes the focus in place of its field, which would open the keyboard:
          of two marked elements the first one is asked. */}
      <div
        className={`composer-surface${dropping ? ' is-dropping' : ''}`}
        ref={surface}
        {...(touchOnly() ? { ...focusTargetProps, tabIndex: -1 } : {})}
      >
        {attachments.length > 0 ? (
          <div className="attach-row">
            {attachments.map((item) => (
              <Chip
                key={item.id}
                label={<VisibleText text={item.fileName} />}
                icon={ICON_FILE}
                onRemove={() => onRemoveAttachment(item.id)}
                removeLabel={labels.removeFile(item.fileName)}
              />
            ))}
          </div>
        ) : null}

        {/*
          Two rows, as the layout reference has them: the sentence on its own full width, the
          controls beneath. One row made the text column collapse to 45 px beside a document
          pane, which broke German compounds over twenty lines.
        */}
        <div className="composer-input" ref={setInputBox}>
          <TokenInput
            ref={area}
            focusTarget
            combobox={
              referenceCandidates
                ? {
                    expanded: mentionOpen,
                    controls: mentionOpen ? mentionListId : undefined,
                    activeDescendant: mentionOpen ? mentionOptionId(mentionIndex) : undefined,
                  }
                : undefined
            }
            value={text}
            onBlur={() => onDraft?.(text, true)}
            onChange={(next) => {
              setText(next)
              // Reading the word under the caret after the change, so "@" opens the picker on the
              // keystroke that typed it and closes it again when the "@" is deleted.
              const word = area.current?.wordBeforeCaret() ?? ''
              if (word.startsWith('@') && referenceCandidates) {
                setMention(word)
                setMentionIndex(0)
              } else {
                setMention(null)
              }
            }}
            onPasteFiles={(pasted) => void addFiles(pasted)}
            ariaLabel={placeholder || labels.askAnything}
            placeholder={
              // The host's invitation is the *idle* one. "Type your next message" is about the run,
              // not about this application, so a host that replaced it would be inviting the user
              // to start something that is already under way (#420).
              busy
                ? labels.typeNext
                : placeholder || (referenceCandidates ? labels.askAnythingWithAt : labels.askAnything)
            }
            onKeyDown={(event) => {
              if (event.key === 'Escape' && improving) {
                event.preventDefault()
                cancelImprove()
                return
              }
              if (mention != null && candidates.length > 0) {
                if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
                  event.preventDefault()
                  setMentionIndex((current) => {
                    const next = current + (event.key === 'ArrowDown' ? 1 : -1)
                    return (next + candidates.length) % candidates.length
                  })
                  return
                }
                if (event.key === 'Enter' || event.key === 'Tab') {
                  event.preventDefault()
                  takeCandidate(candidates[mentionIndex] ?? candidates[0])
                  return
                }
              }
              if (event.key === 'Escape' && mention != null) {
                event.preventDefault()
                setMention(null)
                return
              }
              if (event.key === 'Enter' && !event.shiftKey) {
                event.preventDefault()
                submit()
              }
            }}
          />
          {mentionOpen ? (
            <MentionList
              id={mentionListId}
              aria-label={labels.addSource}
              anchor={inputBox}
              // Above the input, as the controls of the composer stand below it.
              placement="top-start"
              entries={mentionEntries}
              activeIndex={mentionIndex}
              onPick={(index) => takeCandidate(candidates[index])}
              onActivate={setMentionIndex}
              onDismiss={() => setMention(null)}
            />
          ) : null}
        </div>

        <div className="composer-row">
          {attachmentsEnabled ? (
            <input
              ref={file}
              type="file"
              accept={attachmentPolicy?.accept || undefined}
              multiple
              hidden
              onChange={async (event) => {
                const list = Array.from(event.target.files ?? [])
                event.target.value = ''
                closeMenu()
                await addFiles(list)
              }}
            />
          ) : null}

          {showPlus ? (
            <div className="plus-menu">
              <MenuTrigger
                ref={setPlusTrigger}
                appearance="secondary"
                expanded={plusTriggerProps.expanded}
                haspopup={plusTriggerProps.haspopup}
                label={labels.plusMenuLabel}
                icon={ICON_ADD}
                onClick={plusTriggerProps.onClick}
              />
              <Menu
                open={menuOpen}
                anchor={plusTrigger}
                placement="top-start"
                onClose={closeMenu}
                {...plusPages.menuProps}
              >
                {plusPages.page === null ? (
                  <MenuSearch
                    value={query}
                    onChange={setQuery}
                    label={labels.searchMenuLabel}
                    placeholder={labels.searchMenu}
                  />
                ) : null}
                {plusPages.level(plusEntries(), plusPages.page === null ? undefined : paneTitle(plusPages.page as MenuPane, labels))}
              </Menu>
            </div>
          ) : null}

          <div className="composer-actions">
            {showModelMenu ? (
              <div className="model-menu">
                <MenuTrigger
                  ref={setModelTrigger}
                  appearance="ghost"
                  expanded={modelTriggerProps.expanded}
                  haspopup={modelTriggerProps.haspopup}
                  label={triggerLabel}
                  aria-label={`${labels.model}: ${triggerLabel}`}
                  {...tooltipProps(`${labels.model}: ${triggerLabel}`)}
                  onClick={modelTriggerProps.onClick}
                />
                <Menu
                  open={modelMenuOpen}
                  anchor={modelTrigger}
                  placement="top-end"
                  onClose={closeModelMenu}
                  {...modelPages.menuProps}
                >
                  {modelPages.level(
                    modelMenuEntries(),
                    modelPages.page === null ? undefined : paneTitle(modelPages.page as MenuPane, labels),
                  )}
                </Menu>
              </div>
            ) : null}
            <ContextUsage labels={labels} runs={runs} totals={totals} language={language} />
            <SendButton
              disabled={!text.trim() && attachments.length === 0}
              busy={busy}
              labels={labels}
              onSend={submit}
              onStop={onStop}
            />
          </div>
        </div>
      </div>

      <div className="composer-foot">
        {autoApproveSwitch ? (
          <Checkbox
            display="switch"
            checked={autoApprove}
            label={labels.autoApprove}
            {...tooltipProps(labels.autoApprove)}
            onChange={() => onToggleAutoApprove()}
          />
        ) : null}
        {enterHint ? (
          <span className="composer-hint" title={labels.enterSends}>
            <span className="composer-hint-long">{labels.enterSends}</span>
            <span className="composer-hint-short">{labels.enterSendsShort}</span>
          </span>
        ) : null}
      </div>

      {dropping ? (
        <div className="drop-veil" aria-hidden="true">
          <span>{labels.dropHint}</span>
        </div>
      ) : null}
    </footer>
  )
  }),
)
