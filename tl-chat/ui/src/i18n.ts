/**
 * The chat's own strings, in the language the application runs in.
 *
 * The language comes from the user's TopLogic locale, pushed into the bootstrap state by
 * every chat control, so the chat speaks whatever the app bar and the rest of the view layer speak.
 * Anything the framework renders is already localized by the framework; only the strings this
 * bundle owns live here.
 */
import { useTLState, wallClock, type UtcOffsetJson } from 'tl-react-bridge'

export type Language = 'en' | 'de'

/** The locale dates and times are written in. */
const LOCALES: Record<Language, string> = { en: 'en-GB', de: 'de-DE' }

/** The time zone a {@link wallClock} is written in. */
const WALL_TIMEZONE = 'UTC'

const NO_OFFSETS: readonly UtcOffsetJson[] = []

/**
 * The offsets of the account's time zone, which every chat control carries in its state: they cover the time of every
 * message, however old it is, and the time now.
 */
export function useUtcOffsets(): readonly UtcOffsetJson[] {
  return (useTLState().utcOffsets as UtcOffsetJson[] | undefined) ?? NO_OFFSETS
}

/** The day of the given ISO-8601 time in the time zone of the given offsets; empty for a text that is no time. */
function formatDay(at: string, language: Language, offsets: readonly UtcOffsetJson[]): string {
  const timestamp = Date.parse(at)
  return Number.isNaN(timestamp)
    ? ''
    : new Date(wallClock(offsets, timestamp)).toLocaleDateString(LOCALES[language], { timeZone: WALL_TIMEZONE })
}

const EN = {
  chats: 'Chats',
  newChat: 'New chat',
  chatsLoadFailed: 'Chats could not be loaded.',
  chatsRefreshFailed: 'Chats could not be refreshed.',
  /** Above the composer of the new chat shown in place of a chat that cannot be opened. */
  chatOpenFailed: 'The chat could not be opened.',
  today: 'Today',
  recent: 'Recent',
  older: 'Older',
  delete: 'Delete',
  cancel: 'Cancel',

  greeting: (name: string) => (name ? `Hello ${name}.` : 'Hello.'),
  howCanIHelp: 'What can I help you with?',
  askAnything: 'Ask anything…',
  /** Shown when the host offers sources, so the "@" is worth mentioning. */
  askAnythingWithAt: 'Ask anything. Type @ for a source',
  typeNext: 'Type your next message…',
  enterSends: 'Enter sends · Shift+Enter adds a line',
  enterSendsShort: 'Enter sends',
  autoApprove: 'Auto-approve',
  send: 'Send',
  stopRun: 'Stop the run',
  generating: 'Generating a response',
  jumpToLatest: 'Jump to latest',
  /** Names the row of configured prompt cards for a screen reader; the cards say the rest. */
  promptCards: 'Suggested questions',

  workedFor: (duration: string) => `Worked for ${duration}`,
  working: 'Working…',
  toolCalls: (count: number) => `${count} tool call${count === 1 ? '' : 's'}`,
  skillLabel: 'skill',
  editAndSendAgain: 'Edit and send again',
  editedMarker: 'edited',
  signInHeading: 'Sign in to use the chat',
  signInBody: 'The agent works with your data and with your permissions, so it needs to know who you are.',
  readOnly: 'Read only',
  /** Stands in place of a conversation while none is chosen, not even a new one. */
  noneChosen: 'Choose a chat or start a new one.',
  edited: 'edited',
  laterTurnsRemoved: (count: number) =>
    `${count} later answer${count === 1 ? ' was' : 's were'} removed.`,
  copyAnswer: 'Copy answer',
  copied: 'Copied',
  copyFailed: 'Could not copy - select the text and press Ctrl+C',
  copyCode: 'Copy code',
  goodAnswer: 'Good answer',
  badAnswer: 'Bad answer',
  regenerate: 'Answer again',
  regenerating: 'Answering again…',
  feedbackNotePlaceholder: 'What was wrong with it? (optional)',
  feedbackNoteSave: 'Save',
  feedbackNoteSkip: 'Skip',

  uploadFile: 'Upload file',
  /** Which files a message may carry: the names of their types, none where every type is allowed, and their number. */
  uploadFileHint: (typeNames: string[], maxFiles: number) => {
    const files = maxFiles === 1 ? '1 file' : `up to ${maxFiles} files`
    return typeNames.length ? `${typeNames.join(', ')}, ${files}` : files.charAt(0).toUpperCase() + files.slice(1)
  },
  agent: 'Agent',
  agentHint: 'Who answers and which tools it has',
  model: 'Model',
  modelHint: 'The model this chat runs on',
  effort: 'Effort',
  effortHint: 'How long the model may think before answering',
  effortNone: 'Off',
  effortMinimal: 'Minimal',
  effortLow: 'Low',
  effortMedium: 'Medium',
  effortHigh: 'High',
  effortXhigh: 'Very high',
  effortMax: 'Maximum',
  effortOfModel: 'As much as the model thinks by itself',
  effortOfAgent: (level: string) => `Set for this agent: ${level}`,
  mcpServers: 'MCP servers',
  mcpHint: 'External tool servers for this turn',
  noMcpServers: 'No MCP server is configured',
  traceLevel: 'Trace level',
  traceHint: "How much of the agent's work is shown",
  traceNone: 'None',
  traceNoneHint: 'Only the answer',
  traceSummary: 'Summary',
  traceSummaryHint: 'A collapsed line naming the tools that ran; click to expand',
  traceDetailed: 'Detailed',
  traceDetailedHint: 'Every step with its arguments and result',
  searchMenu: 'Search agents, models, settings…',
  searchMenuLabel: 'Search agents, models and settings',
  nothingMatches: (query: string) => `Nothing matches “${query}”`,
  defaultValue: 'Default',
  none: 'None',
  on: 'On',
  off: 'Off',
  connected: 'Connected',
  notConnected: 'Not connected',
  enabledCount: (count: number) => `${count} on`,
  plusMenuLabel: 'Attach a file or change the agent, model or trace level',

  improvePrompt: 'Improve prompt',
  improving: 'Improving…',
  improveFailed: 'The prompt could not be improved.',
  improveNoChanges: 'Nothing to improve — the draft is fine as it is.',
  undoImprovement: 'Undo improvement',
  retry: 'Retry',
  dropHint: 'Drop files to attach',
  /** Stands in for the message text of a send that is nothing but an attachment. */
  attachmentOnly: 'Attachment',
  dismiss: 'Dismiss',
  busyHint:
    'The agent is still working on the previous message. Your text is kept — send it again when the run has finished.',
  sendFailed: 'The message could not be sent.',
  attachFailed: 'The files could not be attached.',
  /**
   * Shown when the server no longer knows this page's window and the page has just been reloaded
   * for that reason once already, so it is not reloaded again (issue #574).
   */
  staleWindow: 'This page is out of date because the sign-in has changed. Reload the page to continue.',
  /** Shown when the server refused a request but sent no reason of its own. */
  notAllowed: 'This agent, model or MCP server is not available to you.',
  noAttachments: 'this chat takes no files',
  typeNotAllowed: (types: string) => `this file type cannot be attached; allowed: ${types}`,
  largerThan: (limit: string) => `larger than ${limit}`,
  messageLargerThan: (limit: string) => `the files of one message may be at most ${limit} in all`,
  atMostFiles: (max: number) => `at most ${max} ${max === 1 ? 'file' : 'files'}`,
  removeFile: (name: string) => `Remove ${name}`,
  /** The tooltip of a file of a message, which a click saves. */
  downloadFile: (name: string) => `Download ${name}`,
  /** The notice after a failed download of a file that may still exist. */
  downloadFailed: (name: string) => `${name} could not be downloaded. Please try again.`,
  /** The tooltip of a file of a message that was deleted or has expired. */
  fileUnavailable: 'This file is no longer available.',
  /** Stands for a file of a message whose name is not known. */
  unnamedFile: 'File',

  contextUsage: 'Context usage',
  contextFull: (percent: string) => `${percent} full`,
  systemPrompt: 'System prompt',
  toolDefinitions: 'Tool definitions',
  conversation: 'Conversation',
  toolResults: 'Tool results',
  lastAnswer: 'Last answer',
  /** The popup's line summing the tokens and costs of all runs of the conversation. */
  conversationTotal: 'This conversation',
  tokensWritten: (tokens: string) => `${tokens} tokens written`,
  contextMeasured:
    'Measured by the provider for the last request - everything the model read, tool results included. Rows marked ~ are estimates of how that total splits.',
  contextEstimated:
    'Estimated until the first answer of this chat; the next turn reports the measured size.',
  tokens: 'tokens',

  approval: 'Approval',
  question: 'Question',
  approvalUserScoped: 'Changes your personal settings.',
  approvalDataWrite: 'Changes shared application data.',
  approvalStructural: 'Changes the structure of the application.',
  approvalExternal: 'Sends data to a system outside this application.',
  approvalGeneric: 'Needs your approval before it runs.',
  deny: 'Deny',
  allowThisChat: 'Allow this chat',
  /**
   * What approving for the chat actually covers.
   *
   * Said on the card rather than left to be found out: the decision is remembered per tool name,
   * so a turn that calls two writing tools stops twice and this button answers for only one of
   * them (#511).
   */
  allowThisChatHint: 'Covers every further call of this tool in this chat - no other tool of this turn.',
  allowOnce: 'Allow once',
  skip: 'Skip',
  continueLabel: 'Continue',
  yourAnswer: 'Your answer',
  /** The row under a choice question's options that lets the user answer in their own words (#679). */
  ownAnswer: 'Own answer…',
  /** Names the background subagent behind a question or approval card. */
  askedBySubagent: (id: string, agent: string) =>
    agent ? `Asked by subagent ${id} (${agent}), not by the main agent` : `Asked by subagent ${id}, not by the main agent`,
  timeIsUp: 'Time is up',
  /** Under a card whose answer was not taken by the server; the card stays open for another try. */
  answerNotDelivered: 'Your answer did not reach the server. Try again.',
  leftToAnswer: ' left to answer',
  collapse: (kind: string) => `Collapse ${kind}`,
  expand: (kind: string) => `Expand ${kind}`,
  /** The kind of card that asks the user to sign in at a service an agent wants to use. */
  signInKind: 'Sign-in',
  signInRequest: (agent: string, service: string) =>
    `${agent || 'The agent'} wants to use ${service}. Please sign in.`,
  signInAction: 'Sign in',
  signInDialogTitle: (service: string) => `Sign in to ${service}`,
  signInToken: 'Access token',
  signInRejected: 'The service did not accept this token. Please check it and try again.',
  signInFailed: 'The token could not be checked, because the service did not answer. Please try again later.',
  signInGone:
    'This request has ended, and the token was not stored. You can still sign in under Settings › Connected applications › Sign in to service.',
  signInOpened: (service: string) =>
    `Sign in to ${service} in the new window. The agent goes on once you are signed in.`,
  signInPopupBlocked:
    'The browser did not open a window for the page of the service. Please allow pop-ups for this application and try again.',
  signInStartFailed: 'The sign-in could not be started. Please try again later.',
  /** The kind of card that shows a question of a service (an MCP server). */
  elicitationKind: 'Question of a service',
  elicitationTitle: (service: string) => `${service} asks you`,
  /** Under the question: whose words these are. */
  elicitationOrigin: (service: string) =>
    `This text comes from ${service}, and this application did not check it. Do not enter any passwords here.`,
  /** Above the address of the page a service wants the user to visit. */
  elicitationPage: 'The service wants to open this page:',
  elicitationPageHint: 'Open the page only if you know this address.',
  elicitationPageRefused: 'This address cannot be opened.',
  elicitationOpenPage: 'Open page',
  elicitationPopupBlocked:
    'The browser did not open a window for the page. Please allow pop-ups for this application and try again.',
  elicitationAgree: 'Agree',
  elicitationSend: 'Send',
  elicitationDecline: 'Decline',
  elicitationRequired: 'required',
  elicitationChoose: 'Please choose',

  trace: 'Trace',
  toolsUsed: (count: number) => `${count} tool${count === 1 ? '' : 's'} used`,
  stepsUsed: (count: number) => `${count} step${count === 1 ? '' : 's'}`,
  thinking: 'Thinking',
  output: 'Output',
  argumentsLabel: 'Arguments',
  /** What a call would change that waits for its approval; the change is worded as done. */
  approvalPlanned: (change: string) => `Planned: ${change}`,
  /** What a call would have changed that was not approved. */
  approvalNotDone: (change: string) => `Not done: ${change}`,
  /** Opens what stands behind an approval's summary: why it is asked, and the call's arguments. */
  approvalDetails: 'Details',
  /** Over the files an approved call would send along. */
  approvalFiles: 'Attached files',
  result: 'Result',
  error: 'Error',
  reason: 'Reason',
  tool: 'Tool',
  running: 'running',
  waiting: 'waiting',
  answered: 'answered',
  timedOut: 'timed out',
  stopped: 'stopped',
  /** How a recorded approval ended, in the reader's language (#512). */
  approvalOutcomeApproved: 'approved once',
  approvalOutcomeSession: 'approved for this chat',
  approvalOutcomeRejected: 'denied',
  approvalOutcomeTimedOut: 'timed out',
  approvalOutcomeCancelled: 'stopped',
  approvalOutcomeInterrupted: 'lapsed, no run waits for it',
  showLess: 'Show less',
  showMore: (chars: number) => `Show ${chars} more characters`,

  working_plural: 'Working',
  tasks: 'Tasks',
  stopAll: 'Stop all',
  stop: 'Stop',
  closeActivity: 'Close activity',
  viewTranscript: 'View transcript',
  loading: 'Loading…',
  noDetails: 'No details available.',
  transcriptFailed: 'The subagent transcript could not be loaded.',
  /** The status chip of a subagent's card. */
  subagentQueued: 'queued',
  subagentRunning: 'running',
  subagentWaiting: 'waiting for you',
  /** A subagent that asked its lead (ask_lead) and waits for the reply. */
  subagentWaitingLead: (lead: string) => `waiting for ${lead}`,
  /** Who it waits for when the lead agent has no name to show. */
  subagentLeadFallback: 'the main agent',
  /** Before the working chip above the composer: how many subagents wait for the user's answer. */
  subagentsWaitingForYou: (count: number) => `${count} waiting for you`,
  /** The summary row of a turn with many subagents: "5 subagents: 1 waiting, 2 running, 2 done". */
  subagentsCount: (count: number) => `${count} subagent${count === 1 ? '' : 's'}`,
  subagentsWaitingN: (count: number) => `${count} waiting`,
  subagentsRunningN: (count: number) => `${count} running`,
  subagentsQueuedN: (count: number) => `${count} queued`,
  subagentsDoneN: (count: number) => `${count} done`,
  subagentsLimitN: (count: number) => `${count} at the limit`,
  subagentsFailedN: (count: number) => `${count} failed`,
  subagentsCancelledN: (count: number) => `${count} cancelled`,
  /** Unfolds the ended cards of such a turn. */
  subagentsShowEnded: (count: number) => `Show ended (${count})`,
  subagentsHideEnded: 'Hide ended',
  /** In the panel header: the share of the run's budget the subagents spent ("4", "< 1"). */
  subagentsBudgetShare: (percent: string) => `${percent} % of the budget`,
  subagentDone: 'done',
  /** Stopped in order at a limit (turns, budget, output): its answer may be incomplete. */
  subagentLimit: 'limit reached',
  subagentFailed: 'failed',
  subagentCancelled: 'cancelled',
  subagentNoSteps: 'No steps yet.',
  subagentTurns: (count: number) => `${count} turn${count === 1 ? '' : 's'}`,
  subagentStopFailed: 'The subagent could not be stopped.',
  /** The accessible name of the stop on one subagent's card. */
  subagentStopOne: (name: string) => `Stop ${name}`,
  /** Beside the agent's name on the card of a synchronous delegation: the agent waits for it. */
  delegationTag: 'delegated',
  /** The field in a running subagent's open card, to write to it directly. */
  subagentMessagePlaceholder: 'Message …',
  subagentMessageLabel: (name: string) => `Message to ${name}`,
  /** Under the field: when the subagent reads what is written. */
  subagentMessageHint: 'It reads your message before its next step.',
  /** The list of what the user wrote to the subagent. */
  subagentMessagesLabel: 'Your messages to this subagent',
  /** The receipt of a message: written, and not yet read. */
  subagentMessageSent: 'sent',
  /** The receipt of a message the subagent has read. */
  subagentMessageRead: 'read',
  subagentMessageEnded: 'The subagent has ended and reads no more messages.',
  subagentMessageFailed: 'The message could not be sent.',
  subagentsStopFailed: 'The subagents could not be stopped.',
  you: 'You',
  agentLabel: 'Agent',
  providerError: 'The model returned an error. The attempt was discarded; you can send again.',
  modelSwitched: 'The configured model could not answer. The rest of this reply comes from another one.',
  transactionRolledBack:
    'The data changes of this reply were discarded. Nothing of what the agent wrote in this step was saved.',
  providerErrorRateLimited: 'The model is being asked too often just now. Try again in a moment.',
  /** The run waits for a model that refused the call as rate limited, and asks again by itself (#678). */
  retryRateLimited: (seconds: number) =>
    `The model is busy with other requests. The agent waits and asks again in ${seconds} s.`,
  /** The run waits for a model that refused the call as overloaded, and asks again by itself. */
  retryOverloaded: (seconds: number) =>
    `The model is overloaded. The agent waits and asks again in ${seconds} s.`,
  providerErrorBilling: 'The model account cannot be billed. Please tell your administrator.',
  providerErrorUsageLimit: 'The usage limit of the account for the AI model is exhausted. Sending again does not help until the limit is renewed. Please tell your administrator.',
  providerErrorOverloaded: 'The model is overloaded just now. Try again in a moment.',
  providerErrorContext: 'The conversation has grown past what this model can read. Start a new chat, or switch to a model with a larger context.',
  providerErrorAuth: 'The model rejected the access key. Please tell your administrator.',
  providerErrorNoCredentials: 'No AI model is available: its provider has no access key. Please contact your administrator.',
  providerErrorInvalid: 'The model refused the request. The attempt was discarded; you can send again.',
  applicationError: 'The application could not complete this request. That is not the model’s doing, so sending the same message again will not help.',
  errorDetails: 'Technical details',
  cancelled: 'Stopped.',
  /** A run the server restart cut off (#598): it ended without anybody stopping it. */
  interrupted: 'The server was restarted before this reply was finished. Send your message again to continue.',
  /** A turn no message of the user started: subagents finished or asked the agent something. */
  leadWoken: 'Subagents reported back. The agent continues on its own.',
  /** What one subagent of such a turn did, after its name: "sa-2 (Counter) is done". */
  wokenFinished: 'is done',
  wokenLimit: 'reached its limit',
  wokenFailed: 'failed',
  wokenCancelled: 'was cancelled',
  /** Followed by the start of the question. */
  wokenAsks: 'asks:',
  /** Ends the line that names the subagents. */
  leadWokenContinues: 'The agent continues on its own.',
  /** The accessible name of a subagent's name in that line, which scrolls to its card. */
  wokenShowCard: (name: string) => `Show the card of ${name}`,
  /** The agent has been started for subagents' news as often as it may without the user. */
  leadWakesExhausted: 'More subagent results are waiting. The agent reads them with your next message.',

  /** The floating launcher, for an application that configured no name of its own. */
  dockName: 'Assistant',
  dockOpen: (name: string) => `Open ${name}`,
  dockClose: (name: string) => `Close ${name}`,
  /** How the launcher is moved: in its tooltip, and read out as its description. */
  dockMoveHint: 'To move this button, drag it or press the left or right arrow key.',
  /** Read out after the launcher was moved with the keys. */
  dockMoved: (percent: number) => `Button moved: ${percent}% from the left`,
  /** Read out beside the launcher while the agent works behind a closed panel. */
  dockBusy: 'Working…',
  /** The bundle's own language, named in itself - what the agent is told to answer in. */
  languageName: 'English',
  /** The language of the bundle, for the format of a number. */
  locale: 'en',
  addSource: 'Add a source',
  sourcesTitle: 'Sources',
  sourcesEmpty: 'This chat has not cited anything yet.',
  sourcesFilter: 'Filter sources',
  sourcesPill: (count: number) => `Sources · ${count === 1 ? '1 cited' : `${count} cited`}`,
  openSource: 'Open source →',
  /** The copy of a web page kept when the agent read it (#617): the day of `at` (ISO-8601) in the account's time zone. */
  archivedCopy: (at: string, offsets: readonly UtcOffsetJson[]) => {
    const day = formatDay(at, 'en', offsets)
    return day ? `Archived copy of ${day}` : 'Archived copy'
  },
  goToAnswer: (marker: number) => `Go to marker ${marker}`,
  citationMarker: (n: number) => `Source ${n}`,
  runSteps: (count: number) => (count === 1 ? 'Done in 1 step' : `Done in ${count} steps`),
  /** A run that ended before it finished - cancelled, or cut off by a restart (#598). */
  runStepsStopped: (count: number) => (count === 1 ? 'Stopped after 1 step' : `Stopped after ${count} steps`),
  /** The input of a run that was not read from the cache, in the run's line; `tokens` is formatted. */
  runTokensIn: (tokens: string) => `${tokens} in`,
  /** The cache a run read and wrote, in the run's line. */
  runTokensCache: (tokens: string) => `${tokens} cache`,
  /** What a run wrote, reasoning included, in the run's line. */
  runTokensOut: (tokens: string) => `${tokens} out`,
  /** The tooltip of a run's tokens: every count, each one formatted. */
  runTokensBreakdown: (input: string, cacheRead: string, cacheWrite: string, output: string, reasoning: string) =>
    `Input ${input} · Cache read ${cacheRead} · Cache written ${cacheWrite} · Output ${output}, of which reasoning ${reasoning}`,
  /** Tooltip of a picture in an answer, which shows as a thumbnail. */
  imageEnlarge: 'Show in full size',
  /** The close button of a picture shown in full size. */
  imageClose: 'Close image',
}

type Bundle = typeof EN

const DE: Bundle = {
  chats: 'Chats',
  newChat: 'Neuer Chat',
  chatsLoadFailed: 'Die Chats konnten nicht geladen werden.',
  chatsRefreshFailed: 'Die Chats konnten nicht aktualisiert werden.',
  chatOpenFailed: 'Der Chat konnte nicht geöffnet werden.',
  today: 'Heute',
  recent: 'Kürzlich',
  older: 'Älter',
  delete: 'Löschen',
  cancel: 'Abbrechen',

  greeting: (name: string) => (name ? `Hallo ${name}.` : 'Hallo.'),
  howCanIHelp: 'Womit kann ich helfen?',
  askAnything: 'Frag mich etwas …',
  askAnythingWithAt: 'Frag mich etwas. @ für eine Quelle',
  typeNext: 'Nächste Nachricht schreiben …',
  enterSends: 'Enter sendet · Umschalt+Enter macht einen Zeilenumbruch',
  enterSendsShort: 'Enter sendet',
  autoApprove: 'Automatisch freigeben',
  send: 'Senden',
  stopRun: 'Lauf abbrechen',
  generating: 'Antwort wird erzeugt',
  jumpToLatest: 'Zum Ende springen',
  promptCards: 'Vorgeschlagene Fragen',

  workedFor: (duration: string) => `${duration} gearbeitet`,
  working: 'Arbeitet …',
  toolCalls: (count: number) => `${count} Tool-Aufruf${count === 1 ? '' : 'e'}`,
  skillLabel: 'Skill',
  editAndSendAgain: 'Bearbeiten und erneut senden',
  editedMarker: 'bearbeitet',
  signInHeading: 'Melde dich an, um den Chat zu nutzen',
  signInBody: 'Der Agent arbeitet mit deinen Daten und mit deinen Rechten - dafür muss er wissen, wer du bist.',
  readOnly: 'Nur lesen',
  noneChosen: 'Wähle einen Chat oder beginne einen neuen.',
  edited: 'bearbeitet',
  laterTurnsRemoved: (count: number) =>
    `${count} spätere ${count === 1 ? 'Antwort wurde' : 'Antworten wurden'} entfernt.`,
  copyAnswer: 'Antwort kopieren',
  copied: 'Kopiert',
  copyFailed: 'Kopieren nicht möglich - Text markieren und Strg+C drücken',
  copyCode: 'Code kopieren',
  goodAnswer: 'Gute Antwort',
  badAnswer: 'Schlechte Antwort',
  regenerate: 'Neu beantworten',
  regenerating: 'Wird neu beantwortet …',
  feedbackNotePlaceholder: 'Was war daran falsch? (optional)',
  feedbackNoteSave: 'Speichern',
  feedbackNoteSkip: 'Überspringen',

  uploadFile: 'Datei hochladen',
  uploadFileHint: (typeNames: string[], maxFiles: number) => {
    const files = maxFiles === 1 ? '1 Datei' : `bis zu ${maxFiles} Dateien`
    return typeNames.length ? `${typeNames.join(', ')}, ${files}` : files.charAt(0).toUpperCase() + files.slice(1)
  },
  agent: 'Agent',
  agentHint: 'Wer antwortet und welche Tools er hat',
  model: 'Modell',
  modelHint: 'Das Modell, mit dem dieser Chat läuft',
  effort: 'Nachdenken',
  effortHint: 'Wie lange das Modell vor der Antwort nachdenken darf',
  effortNone: 'Aus',
  effortMinimal: 'Minimal',
  effortLow: 'Kurz',
  effortMedium: 'Mittel',
  effortHigh: 'Lang',
  effortXhigh: 'Sehr lang',
  effortMax: 'Maximal',
  effortOfModel: 'So lange, wie das Modell von sich aus nachdenkt',
  effortOfAgent: (level: string) => `Für diesen Agenten eingestellt: ${level}`,
  mcpServers: 'MCP-Server',
  mcpHint: 'Externe Tool-Server für diese Runde',
  noMcpServers: 'Es ist kein MCP-Server konfiguriert',
  traceLevel: 'Detailgrad',
  traceHint: 'Wie viel von der Arbeit des Agenten gezeigt wird',
  traceNone: 'Keiner',
  traceNoneHint: 'Nur die Antwort',
  traceSummary: 'Zusammenfassung',
  traceSummaryHint: 'Eine aufklappbare Zeile mit den benutzten Tools',
  traceDetailed: 'Ausführlich',
  traceDetailedHint: 'Jeder Schritt mit Argumenten und Ergebnis',
  searchMenu: 'Agenten, Modelle, Einstellungen …',
  searchMenuLabel: 'Agenten, Modelle und Einstellungen durchsuchen',
  nothingMatches: (query: string) => `Nichts passt zu „${query}“`,
  defaultValue: 'Standard',
  none: 'Keine',
  on: 'An',
  off: 'Aus',
  connected: 'Verbunden',
  notConnected: 'Nicht verbunden',
  enabledCount: (count: number) => `${count} aktiv`,
  plusMenuLabel: 'Datei anhängen oder Agent, Modell und Detailgrad ändern',

  improvePrompt: 'Prompt verbessern',
  improving: 'Wird verbessert …',
  improveFailed: 'Der Prompt konnte nicht verbessert werden.',
  improveNoChanges: 'Nichts zu verbessern — der Entwurf passt so.',
  undoImprovement: 'Verbesserung rückgängig',
  retry: 'Erneut',
  dropHint: 'Dateien zum Anhängen hier ablegen',
  attachmentOnly: 'Anhang',
  dismiss: 'Schließen',
  busyHint:
    'Der Agent arbeitet noch an der vorherigen Nachricht. Dein Text bleibt erhalten — sende ihn erneut, wenn der Lauf fertig ist.',
  sendFailed: 'Die Nachricht konnte nicht gesendet werden.',
  attachFailed: 'Die Dateien konnten nicht angehängt werden.',
  staleWindow:
    'Diese Seite ist nicht mehr aktuell, weil sich die Anmeldung geändert hat. Bitte die Seite neu laden.',
  notAllowed: 'Dieser Agent, dieses Modell oder dieser MCP-Server steht dir nicht zur Verfügung.',
  noAttachments: 'dieser Chat nimmt keine Dateien an',
  typeNotAllowed: (types: string) => `dieser Dateityp kann nicht angehängt werden; erlaubt: ${types}`,
  largerThan: (limit: string) => `größer als ${limit}`,
  messageLargerThan: (limit: string) => `die Dateien einer Nachricht dürfen zusammen höchstens ${limit} groß sein`,
  atMostFiles: (max: number) => `höchstens ${max} ${max === 1 ? 'Datei' : 'Dateien'}`,
  removeFile: (name: string) => `${name} entfernen`,
  downloadFile: (name: string) => `${name} herunterladen`,
  downloadFailed: (name: string) => `${name} konnte nicht heruntergeladen werden. Bitte erneut versuchen.`,
  fileUnavailable: 'Diese Datei ist nicht mehr verfügbar.',
  unnamedFile: 'Datei',

  contextUsage: 'Kontextnutzung',
  contextFull: (percent: string) => `${percent} belegt`,
  systemPrompt: 'System-Prompt',
  toolDefinitions: 'Tool-Definitionen',
  conversation: 'Konversation',
  toolResults: 'Tool-Ergebnisse',
  lastAnswer: 'Letzte Antwort',
  conversationTotal: 'Diese Unterhaltung',
  tokensWritten: (tokens: string) => `${tokens} Token geschrieben`,
  contextMeasured:
    'Vom Anbieter für die letzte Anfrage gemessen - alles, was das Modell gelesen hat, Tool-Ergebnisse eingeschlossen. Mit ~ markierte Zeilen schätzen die Aufteilung.',
  contextEstimated:
    'Geschätzt bis zur ersten Antwort dieses Chats; die nächste Runde meldet die gemessene Größe.',
  tokens: 'Token',

  approval: 'Freigabe',
  question: 'Rückfrage',
  approvalUserScoped: 'Ändert deine persönlichen Einstellungen.',
  approvalDataWrite: 'Ändert gemeinsame Anwendungsdaten.',
  approvalStructural: 'Ändert die Struktur der Anwendung.',
  approvalExternal: 'Sendet Daten an ein System außerhalb dieser Anwendung.',
  approvalGeneric: 'Braucht deine Freigabe, bevor es ausgeführt wird.',
  deny: 'Ablehnen',
  allowThisChat: 'In diesem Chat erlauben',
  allowThisChatHint: 'Gilt in diesem Chat für jeden weiteren Aufruf dieses Tools - für kein anderes Tool dieser Runde.',
  allowOnce: 'Einmal erlauben',
  skip: 'Überspringen',
  continueLabel: 'Weiter',
  yourAnswer: 'Deine Antwort',
  ownAnswer: 'Eigene Antwort…',
  askedBySubagent: (id: string, agent: string) =>
    agent
      ? `Gefragt von Subagent ${id} (${agent}), nicht vom Hauptagenten`
      : `Gefragt von Subagent ${id}, nicht vom Hauptagenten`,
  timeIsUp: 'Zeit abgelaufen',
  answerNotDelivered: 'Deine Antwort hat den Server nicht erreicht. Versuche es erneut.',
  leftToAnswer: ' verbleiben zum Antworten',
  collapse: (kind: string) => `${kind} einklappen`,
  expand: (kind: string) => `${kind} ausklappen`,
  signInKind: 'Anmeldung',
  signInRequest: (agent: string, service: string) =>
    `${agent || 'Der Agent'} möchte ${service} nutzen. Dafür ist eine Anmeldung nötig.`,
  signInAction: 'Anmelden',
  signInDialogTitle: (service: string) => `Bei ${service} anmelden`,
  signInToken: 'Zugangstoken',
  signInRejected: 'Der Dienst hat dieses Token nicht angenommen. Token prüfen und erneut versuchen.',
  signInFailed: 'Das Token ließ sich nicht prüfen, weil der Dienst nicht geantwortet hat. Später erneut versuchen.',
  signInGone:
    'Diese Anfrage ist beendet, das Token wurde nicht gespeichert. Die Anmeldung ist weiter möglich unter Einstellungen › Verbundene Anwendungen › Dienst anmelden.',
  signInOpened: (service: string) =>
    `Die Anmeldung bei ${service} läuft im neuen Fenster. Danach arbeitet der Agent weiter.`,
  signInPopupBlocked:
    'Der Browser hat kein Fenster für die Seite des Dienstes geöffnet. Pop-ups für diese Anwendung erlauben und erneut versuchen.',
  signInStartFailed: 'Die Anmeldung ließ sich nicht starten. Später erneut versuchen.',
  elicitationKind: 'Rückfrage eines Dienstes',
  elicitationTitle: (service: string) => `${service} fragt dich`,
  elicitationOrigin: (service: string) =>
    `Dieser Text kommt von ${service} und ist von dieser Anwendung nicht geprüft. Gib hier keine Passwörter ein.`,
  elicitationPage: 'Der Dienst möchte diese Seite öffnen:',
  elicitationPageHint: 'Öffne die Seite nur, wenn du diese Adresse kennst.',
  elicitationPageRefused: 'Diese Adresse lässt sich nicht öffnen.',
  elicitationOpenPage: 'Seite öffnen',
  elicitationPopupBlocked:
    'Der Browser hat kein Fenster für die Seite geöffnet. Pop-ups für diese Anwendung erlauben und erneut versuchen.',
  elicitationAgree: 'Zustimmen',
  elicitationSend: 'Senden',
  elicitationDecline: 'Ablehnen',
  elicitationRequired: 'erforderlich',
  elicitationChoose: 'Bitte auswählen',

  trace: 'Verlauf',
  toolsUsed: (count: number) => `${count} Tool${count === 1 ? '' : 's'} benutzt`,
  stepsUsed: (count: number) => `${count} Schritt${count === 1 ? '' : 'e'}`,
  thinking: 'Nachdenken',
  output: 'Ausgabe',
  argumentsLabel: 'Argumente',
  approvalPlanned: (change: string) => `Geplant: ${change}`,
  approvalNotDone: (change: string) => `Nicht ausgeführt: ${change}`,
  approvalDetails: 'Details',
  approvalFiles: 'Angehängte Dateien',
  result: 'Ergebnis',
  error: 'Fehler',
  reason: 'Grund',
  tool: 'Tool',
  running: 'läuft',
  waiting: 'wartet',
  answered: 'beantwortet',
  timedOut: 'Zeit abgelaufen',
  stopped: 'gestoppt',
  approvalOutcomeApproved: 'einmal freigegeben',
  approvalOutcomeSession: 'für diesen Chat freigegeben',
  approvalOutcomeRejected: 'abgelehnt',
  approvalOutcomeTimedOut: 'Zeit abgelaufen',
  approvalOutcomeCancelled: 'gestoppt',
  approvalOutcomeInterrupted: 'verfallen, kein Lauf wartet darauf',
  showLess: 'Weniger anzeigen',
  showMore: (chars: number) => `${chars} weitere Zeichen anzeigen`,

  working_plural: 'Arbeitet',
  tasks: 'Aufgaben',
  stopAll: 'Alle abbrechen',
  stop: 'Abbrechen',
  closeActivity: 'Aktivität schließen',
  viewTranscript: 'Protokoll ansehen',
  loading: 'Wird geladen …',
  noDetails: 'Keine Details vorhanden.',
  transcriptFailed: 'Das Protokoll des Subagenten konnte nicht geladen werden.',
  subagentQueued: 'wartet auf Start',
  subagentRunning: 'läuft',
  subagentWaiting: 'wartet auf dich',
  subagentWaitingLead: (lead: string) => `wartet auf ${lead}`,
  subagentLeadFallback: 'den Hauptagenten',
  subagentsWaitingForYou: (count: number) => `${count} ${count === 1 ? 'wartet' : 'warten'} auf dich`,
  subagentsCount: (count: number) => `${count} ${count === 1 ? 'Subagent' : 'Subagenten'}`,
  subagentsWaitingN: (count: number) => `${count} ${count === 1 ? 'wartet' : 'warten'}`,
  subagentsRunningN: (count: number) => `${count} ${count === 1 ? 'läuft' : 'laufen'}`,
  subagentsQueuedN: (count: number) => `${count} ${count === 1 ? 'wartet' : 'warten'} auf Start`,
  subagentsDoneN: (count: number) => `${count} fertig`,
  subagentsLimitN: (count: number) => `${count} am Limit`,
  subagentsFailedN: (count: number) => `${count} fehlgeschlagen`,
  subagentsCancelledN: (count: number) => `${count} abgebrochen`,
  subagentsShowEnded: (count: number) => `Beendete zeigen (${count})`,
  subagentsHideEnded: 'Beendete ausblenden',
  subagentsBudgetShare: (percent: string) => `${percent} % des Budgets`,
  subagentDone: 'fertig',
  subagentLimit: 'Limit erreicht',
  subagentFailed: 'fehlgeschlagen',
  subagentCancelled: 'abgebrochen',
  subagentNoSteps: 'Noch keine Schritte.',
  subagentTurns: (count: number) => `${count} ${count === 1 ? 'Runde' : 'Runden'}`,
  subagentStopFailed: 'Der Subagent konnte nicht abgebrochen werden.',
  subagentStopOne: (name: string) => `${name} abbrechen`,
  delegationTag: 'delegiert',
  subagentMessagePlaceholder: 'Nachricht …',
  subagentMessageLabel: (name: string) => `Nachricht an ${name}`,
  subagentMessageHint: 'Er liest deine Nachricht vor seinem nächsten Schritt.',
  subagentMessagesLabel: 'Deine Nachrichten an diesen Subagenten',
  subagentMessageSent: 'gesendet',
  subagentMessageRead: 'gelesen',
  subagentMessageEnded: 'Der Subagent ist beendet und liest keine Nachrichten mehr.',
  subagentMessageFailed: 'Die Nachricht konnte nicht gesendet werden.',
  subagentsStopFailed: 'Die Subagenten konnten nicht abgebrochen werden.',
  you: 'Du',
  agentLabel: 'Agent',
  providerError: 'Das Modell hat einen Fehler gemeldet. Der Versuch wurde verworfen, du kannst erneut senden.',
  modelSwitched: 'Das eingestellte Modell konnte nicht antworten. Der Rest dieser Antwort kommt von einem anderen.',
  transactionRolledBack:
    'Die Datenänderungen dieser Antwort wurden verworfen. Nichts von dem, was der Agent in diesem Schritt geschrieben hat, wurde gespeichert.',
  providerErrorRateLimited: 'Das Modell wird gerade zu oft angefragt. Versuche es gleich noch einmal.',
  retryRateLimited: (seconds: number) =>
    `Das Modell ist mit anderen Anfragen beschäftigt. Der Agent wartet und fragt in ${seconds} s erneut.`,
  retryOverloaded: (seconds: number) =>
    `Das Modell ist überlastet. Der Agent wartet und fragt in ${seconds} s erneut.`,
  providerErrorBilling: 'Das Modellkonto kann nicht abgerechnet werden. Bitte wende dich an deine Administration.',
  providerErrorUsageLimit: 'Das Nutzungslimit des Kontos für das KI-Modell ist ausgeschöpft. Erneutes Senden hilft erst, wenn das Limit erneuert ist. Bitte wende dich an deine Administration.',
  providerErrorOverloaded: 'Das Modell ist gerade überlastet. Versuche es gleich noch einmal.',
  providerErrorContext: 'Das Gespräch ist länger, als dieses Modell lesen kann. Beginne einen neuen Chat oder wechsle zu einem Modell mit größerem Kontext.',
  providerErrorAuth: 'Das Modell hat den Zugangsschlüssel abgelehnt. Bitte wende dich an deine Administration.',
  providerErrorNoCredentials: 'Es ist kein KI-Modell verfügbar: Seinem Anbieter fehlt der Zugangsschlüssel. Bitte wende dich an deine Administration.',
  providerErrorInvalid: 'Das Modell hat die Anfrage abgelehnt. Der Versuch wurde verworfen, du kannst erneut senden.',
  applicationError: 'Die Anwendung konnte diese Anfrage nicht abschließen. Das lag nicht am Modell, ein erneutes Senden derselben Nachricht hilft also nicht.',
  errorDetails: 'Technische Details',
  cancelled: 'Abgebrochen.',
  interrupted: 'Der Server wurde neu gestartet, bevor diese Antwort fertig war. Sende deine Nachricht noch einmal, um weiterzumachen.',
  leadWoken: 'Subagenten haben sich gemeldet. Der Agent macht von sich aus weiter.',
  wokenFinished: 'ist fertig',
  wokenLimit: 'hat sein Limit erreicht',
  wokenFailed: 'ist fehlgeschlagen',
  wokenCancelled: 'wurde abgebrochen',
  wokenAsks: 'fragt:',
  leadWokenContinues: 'Der Agent macht von sich aus weiter.',
  wokenShowCard: (name: string) => `Karte von ${name} zeigen`,
  leadWakesExhausted: 'Weitere Ergebnisse von Subagenten warten. Der Agent liest sie mit deiner nächsten Nachricht.',

  dockName: 'Assistent',
  dockOpen: (name: string) => `${name} öffnen`,
  dockClose: (name: string) => `${name} schließen`,
  dockMoveHint: 'Zum Verschieben diesen Knopf ziehen oder die Pfeiltaste links oder rechts drücken.',
  dockMoved: (percent: number) => `Knopf verschoben: ${percent} % von links`,
  dockBusy: 'Arbeitet…',
  languageName: 'Deutsch',
  locale: 'de',
  addSource: 'Quelle hinzufügen',
  sourcesTitle: 'Quellen',
  sourcesEmpty: 'In diesem Chat wurde noch nichts zitiert.',
  sourcesFilter: 'Quellen filtern',
  sourcesPill: (count: number) => `Quellen · ${count === 1 ? '1 zitiert' : `${count} zitiert`}`,
  openSource: 'Quelle öffnen →',
  archivedCopy: (at: string, offsets: readonly UtcOffsetJson[]) => {
    const day = formatDay(at, 'de', offsets)
    return day ? `Archivierte Kopie vom ${day}` : 'Archivierte Kopie'
  },
  goToAnswer: (marker: number) => `Zu Markierung ${marker} springen`,
  citationMarker: (n: number) => `Quelle ${n}`,
  runSteps: (count: number) => (count === 1 ? 'In 1 Schritt erledigt' : `In ${count} Schritten erledigt`),
  runStepsStopped: (count: number) => (count === 1 ? 'Nach 1 Schritt beendet' : `Nach ${count} Schritten beendet`),
  runTokensIn: (tokens: string) => `${tokens} ein`,
  runTokensCache: (tokens: string) => `${tokens} Cache`,
  runTokensOut: (tokens: string) => `${tokens} aus`,
  runTokensBreakdown: (input: string, cacheRead: string, cacheWrite: string, output: string, reasoning: string) =>
    `Eingabe ${input} · Cache gelesen ${cacheRead} · Cache geschrieben ${cacheWrite} · Ausgabe ${output}, davon Reasoning ${reasoning}`,
  imageEnlarge: 'In voller Größe anzeigen',
  imageClose: 'Bild schließen',
}

const BUNDLES: Record<Language, Bundle> = { en: EN, de: DE }

/** The language of a TopLogic locale tag such as `de_DE`; anything unknown falls back to English. */
export function toLanguage(locale: unknown): Language {
  const tag = typeof locale === 'string' ? locale.toLowerCase() : ''
  return tag.startsWith('de') ? 'de' : 'en'
}

/** The strings of the given language. */
export function bundle(language: Language): Bundle {
  return BUNDLES[language] ?? EN
}

/**
 * Formats a timestamp the way the user's locale writes it: the time alone for today, the date and
 * the time otherwise, because a time without a date is ambiguous the moment it is not today.
 *
 * Both, the time and what is today, are those of the account's time zone.
 *
 * @param offsets The offsets of that time zone, see {@link useUtcOffsets}.
 */
export function formatTimestamp(
  timestamp: number,
  language: Language,
  offsets: readonly UtcOffsetJson[],
): string {
  const date = new Date(wallClock(offsets, timestamp))
  const locale = LOCALES[language]
  const now = new Date(wallClock(offsets, Date.now()))
  const sameDay =
    date.getUTCFullYear() === now.getUTCFullYear() &&
    date.getUTCMonth() === now.getUTCMonth() &&
    date.getUTCDate() === now.getUTCDate()
  if (sameDay) {
    return date.toLocaleTimeString(locale, { hour: '2-digit', minute: '2-digit', timeZone: WALL_TIMEZONE })
  }
  return date.toLocaleString(locale, {
    timeZone: WALL_TIMEZONE,
    day: '2-digit',
    month: '2-digit',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  })
}

/**
 * Error kind of a run whose model's provider has no credentials in this application.
 *
 * Unlike `AUTHENTICATION` - a key the provider rejected - no key was there to send.
 */
export const PROVIDER_ERROR_NO_CREDENTIALS = 'NO_CREDENTIALS'

/** Error kind of a run the provider refused because the usage limit of its account is exhausted. */
export const PROVIDER_ERROR_USAGE_LIMIT = 'USAGE_LIMIT'

/**
 * What a failed run says to the reader, in their language.
 *
 * The provider's own message names a field of a JSON request and is written for whoever wrote that
 * request, not for whoever was typing. The `kind` is the part that means something to a reader -
 * that the model was busy, that the conversation outgrew it, that a key is wrong - so the error
 * card says that, and the provider's wording is its detail.
 *
 * `APPLICATION_ERROR` is the one kind that is not the provider's: the server sends it when the run
 * died in this application, not at the model. It reads differently on purpose - every other text
 * here ends in "try again", and for this one trying again repeats the same failure (#410).
 *
 * {@link PROVIDER_ERROR_NO_CREDENTIALS} is not the provider's either: no request was sent, because
 * this application holds no key for the model's provider. Its `serverMessage` is written by the
 * application in the reader's language and names the secret to set, so it is the text itself; the
 * generic label stands in only when the server sent none. The same holds for
 * {@link PROVIDER_ERROR_USAGE_LIMIT}, whose `serverMessage` names the end of the limit if the
 * provider told it.
 */
export function providerErrorText(kind: string | undefined, language: Language, serverMessage?: string): string {
  const labels = bundle(language)
  switch ((kind ?? '').toUpperCase()) {
    case PROVIDER_ERROR_NO_CREDENTIALS:
      return serverMessage?.trim() || labels.providerErrorNoCredentials
    case PROVIDER_ERROR_USAGE_LIMIT:
      return serverMessage?.trim() || labels.providerErrorUsageLimit
    case 'RATE_LIMITED':
      return labels.providerErrorRateLimited
    case 'BILLING':
      return labels.providerErrorBilling
    case 'OVERLOADED':
      return labels.providerErrorOverloaded
    case 'CONTEXT_WINDOW_EXCEEDED':
      return labels.providerErrorContext
    case 'AUTHENTICATION':
      return labels.providerErrorAuth
    case 'INVALID_REQUEST':
      return labels.providerErrorInvalid
    case 'APPLICATION_ERROR':
      return labels.applicationError
    default:
      return labels.providerError
  }
}
