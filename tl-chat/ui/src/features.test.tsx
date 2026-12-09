// @vitest-environment jsdom
import { describe, expect, it } from 'vitest'
import { React } from 'tl-react-bridge'
import { renderToStaticMarkup } from 'react-dom/server'
import { readComposerControls, readThreadConfig } from './chat-conversation'
import { Composer } from './composer'
import {
  ALL_FEATURES,
  attachmentRefusalOf,
  gateComposerControls,
  gateThreadConfig,
  readAttachmentPolicy,
  readFeatures,
  sameFeatures,
  type ConversationFeatures,
} from './features'
import { bundle } from './i18n'
import { chatReducer, type ChatAction } from './reducer'
import { Thread } from './thread'
import type { ChatMessage } from './types'

/**
 * What the chat offers in a conversation is what its answerer supports: everything for the
 * framework's own agent, what an external backend states for one of its conversations. One features
 * object decides it, with no knowledge in the browser of who answers.
 *
 * A live DOM, because the transcript sanitizes its markdown through DOMPurify, which needs one.
 */

const NONE: ConversationFeatures = {
  regenerate: false,
  editMessages: false,
  agentPicker: false,
  modelPicker: false,
  effortPicker: false,
  mcpPicker: false,
  attachments: { accept: '', types: [], maxFiles: 0, maxFileSize: 0, maxMessageSize: 0 },
  modelLimitsAttachments: false,
  approvals: false,
}

/** What a backend taking CSV and ZIP files states. */
const CSV_AND_ZIP = { accept: 'text/csv,.zip', types: ['text/csv', '*.zip'], maxFiles: 2, maxFileSize: 1024, maxMessageSize: 2048 }

describe('readFeatures', () => {
  it('reads an absent answer as everything', () => {
    expect(readFeatures(undefined)).toEqual(ALL_FEATURES)
    expect(readFeatures(null)).toEqual(ALL_FEATURES)
    expect(readFeatures({})).toEqual(ALL_FEATURES)
  })

  it('counts a function as unsupported only where it says false', () => {
    expect(readFeatures(NONE)).toEqual(NONE)
    expect(readFeatures({ regenerate: false })).toEqual({ ...ALL_FEATURES, regenerate: false })
  })

  it('reads the attachment policy the conversation states', () => {
    expect(readFeatures({ attachments: CSV_AND_ZIP }).attachments).toEqual(CSV_AND_ZIP)
    expect(readAttachmentPolicy(undefined)).toBeNull()
    expect(readAttachmentPolicy({ types: ['*/*'], maxFiles: 3 })).toEqual({
      accept: '',
      types: ['*/*'],
      maxFiles: 3,
      maxFileSize: 0,
      maxMessageSize: 0,
    })
  })

  it('compares by value', () => {
    expect(sameFeatures(readFeatures({}), ALL_FEATURES)).toBe(true)
    expect(sameFeatures(NONE, ALL_FEATURES)).toBe(false)
    expect(sameFeatures(readFeatures({ attachments: CSV_AND_ZIP }), readFeatures({ attachments: { ...CSV_AND_ZIP } }))).toBe(true)
    expect(sameFeatures(readFeatures({ attachments: CSV_AND_ZIP }), ALL_FEATURES)).toBe(false)
  })
})

describe('the files the selected model takes', () => {
  const REFUSAL = 'The model text-only takes no attachments.'
  const models = [{ id: 'text-only', attachmentRefusal: REFUSAL }, { id: 'reads-images', attachmentRefusal: '' }, { id: 'unstated' }]

  it('are none where the model of the own agent says so', () => {
    expect(attachmentRefusalOf(ALL_FEATURES, models, 'text-only')).toBe(REFUSAL)
  })

  it('follow the model picker', () => {
    expect(attachmentRefusalOf(ALL_FEATURES, models, 'reads-images')).toBe('')
    expect(attachmentRefusalOf(ALL_FEATURES, models, 'unstated')).toBe('')
    expect(attachmentRefusalOf(ALL_FEATURES, models, 'not-offered')).toBe('')
  })

  it('are the policy of the backend alone where a backend answers', () => {
    expect(attachmentRefusalOf({ ...ALL_FEATURES, modelLimitsAttachments: false }, models, 'text-only')).toBe('')
  })
})

describe('the gates', () => {
  const configured = readThreadConfig({})
  const controls = readComposerControls({})

  it('leave everything the element configured when everything is supported', () => {
    expect(gateThreadConfig(configured, ALL_FEATURES)).toEqual(configured)
    expect(gateComposerControls(controls, ALL_FEATURES)).toEqual(controls)
  })

  it('take away what the conversation does not support, and nothing else', () => {
    expect(gateThreadConfig(configured, NONE)).toEqual({ ...configured, regenerate: false })
    expect(gateComposerControls(controls, NONE)).toEqual({
      ...controls,
      agentPicker: false,
      modelPicker: false,
      thinking: false,
      mcp: false,
      attachmentsEnabled: false,
      autoApproveSwitch: false,
    })
  })

  it('take the attachment button away where the policy allows no file', () => {
    expect(gateComposerControls(controls, { ...ALL_FEATURES, attachments: CSV_AND_ZIP }).attachmentsEnabled).toBe(true)
    expect(gateComposerControls(controls, { ...ALL_FEATURES, attachments: NONE.attachments }).attachmentsEnabled).toBe(false)
    expect(gateComposerControls(controls, ALL_FEATURES).attachmentsEnabled).toBe(true)
  })

  it('never switch on what the element switched off', () => {
    const off = readComposerControls({ agentPicker: false, attachments: false })
    const gated = gateComposerControls(off, ALL_FEATURES)
    expect(gated.agentPicker).toBe(false)
    expect(gated.attachmentsEnabled).toBe(false)
    expect(gateThreadConfig(readThreadConfig({ regenerate: false }), ALL_FEATURES).regenerate).toBe(false)
  })
})

function composerProps() {
  return {
    onImprovePrompt: async (_draft: string, requestId: string) => ({ requestId, status: 'cancelled', improvedText: '', reason: '' }),
    onCancelImprovePrompt: () => {},
    onRespond: async () => {},
    agents: [],
    models: [{ id: 'claude-opus-5', label: 'Opus' }],
    agent: 'assistant',
    model: 'claude-opus-5',
    onAgent: () => {},
    onModel: () => {},
    mcpServers: [],
    selectedMcp: [],
    onToggleMcp: () => {},
    traceMode: 'none',
    onTraceMode: () => {},
    effort: '',
    effortLevels: ['low', 'high'],
    onEffort: () => {},
    labels: bundle('en'),
    autoApprove: false,
    onToggleAutoApprove: () => {},
    pendingApprovals: [],
    pendingQuestions: [],
    dispatch: () => {},
    promptImprovementEnabled: false,
    subagents: [],
    onCancelSubagent: async () => {},
    onStopSubagents: async () => {},
    onLoadSubagentTranscript: async () => [],
    busy: false,
    connection: 'open',
    notice: '',
    noticeDetail: '',
    noticeTone: 'info',
    onDismissNotice: () => {},
    onSend: async () => true,
    attachments: [],
    onAttach: async () => '',
    onRemoveAttachment: () => undefined,
    onStop: () => {},
  }
}

function composer(features: ConversationFeatures): string {
  return renderToStaticMarkup(
    React.createElement(Composer, {
      ...composerProps(),
      ...gateComposerControls(readComposerControls({}), features),
      attachmentAccept: features.attachments?.accept,
    } as never),
  )
}

function thread(features: ConversationFeatures): string {
  const actions: ChatAction[] = [
    { type: 'ADD_USER', id: 'u1', text: 'Hello?' },
    { type: 'START_RUN', runId: 'r1' },
    { type: 'ADD_ASSISTANT', id: 'a1', text: 'Hello.', isStreaming: false },
    { type: 'END_RUN', runId: 'r1' },
  ]
  let messages: ChatMessage[] = []
  for (const action of actions) messages = chatReducer(messages, action)
  const labels = bundle('en')
  return renderToStaticMarkup(
    React.createElement(Thread, {
      messages,
      traceMode: 'none',
      welcomeName: 'User',
      busy: false,
      regenerating: false,
      feedback: [],
      labels,
      language: 'en',
      effort: '',
      onEditSend: async () => true,
      onRegenerate: () => undefined,
      onRate: () => undefined,
      title: 'Title',
      canRegenerate: gateThreadConfig(readThreadConfig({}), features).regenerate,
      canEdit: features.editMessages,
    } as never),
  )
}

describe('the composer of a conversation', () => {
  it('offers files, the model menu and the auto-approve switch where everything is supported', () => {
    const markup = composer(ALL_FEATURES)
    expect(markup).toContain('type="file"')
    expect(markup).toContain('class="model-menu"')
    expect(markup).toContain('approve-switch')
  })

  it('offers only the file types the conversation takes in the file picker', () => {
    expect(composer({ ...ALL_FEATURES, attachments: CSV_AND_ZIP })).toContain('accept="text/csv,.zip"')
    expect(composer(ALL_FEATURES)).not.toContain('accept=')
  })

  it('offers none of them where nothing beyond sending is supported', () => {
    const markup = composer(NONE)
    expect(markup).not.toContain('type="file"')
    expect(markup).not.toContain('class="model-menu"')
    expect(markup).not.toContain('approve-switch')
    // Sending stays.
    expect(markup).toContain('token-input')
  })
})

describe('the transcript of a conversation', () => {
  const labels = bundle('en')

  it('offers edit and regenerate where they are supported', () => {
    const markup = thread(ALL_FEATURES)
    expect(markup).toContain(labels.editAndSendAgain)
    expect(markup).toContain(labels.regenerate)
  })

  it('offers neither where they are not', () => {
    const markup = thread(NONE)
    expect(markup).toContain('Hello?')
    expect(markup).not.toContain(labels.editAndSendAgain)
    expect(markup).not.toContain(labels.regenerate)
  })
})
