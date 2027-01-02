import { afterEach, describe, expect, it, vi } from 'vitest'

// The sanitizer wants a DOM and this suite runs without one.
vi.mock('dompurify', () => ({
  default: { sanitize: (html: string) => html, addHook: () => undefined, removeHook: () => undefined },
}))

import { React } from 'tl-react-bridge'
import { renderToStaticMarkup } from 'react-dom/server'
import { resetTLBridge, setTLState } from '../test/tl-react-bridge'
import { bundle, type Language } from './i18n'
import { SourcePopover } from './markdown'
import { SourceRow } from './sources'
import { Thread } from './thread'
import type { ChatMessage, Citation } from './types'

const HOUR = 3600000

/** The offsets of Berlin since the summer of 2025, as the server sends them. */
const BERLIN = [
  { offset: 2 * HOUR },
  { offset: HOUR, from: Date.parse('2025-10-26T01:00:00Z') },
  { offset: 2 * HOUR, from: Date.parse('2026-03-29T01:00:00Z') },
  { offset: HOUR, from: Date.parse('2026-10-25T01:00:00Z') },
]

const KIRITIMATI = [{ offset: 14 * HOUR }]

const HONOLULU = [{ offset: -10 * HOUR }]

afterEach(() => {
  resetTLBridge()
  vi.unstubAllEnvs()
  vi.useRealTimers()
})

/** The browser in the given time zone, at the given time, showing the chat of an account with the given offsets. */
function inBrowser(zone: string, now: string, utcOffsets: unknown): void {
  vi.stubEnv('TZ', zone)
  vi.useFakeTimers({ toFake: ['Date'], now: Date.parse(now) })
  setTLState({ utcOffsets })
}

/** The time below an answer given at the given time. */
function answerTime(at: string, language: Language = 'de'): string {
  const timestamp = Date.parse(at)
  const messages: ChatMessage[] = [
    { type: 'user', id: 'q', text: 'Frage', timestamp },
    { type: 'assistant_text', id: 'a', text: 'Antwort', isStreaming: false, timestamp },
  ]
  const html = renderToStaticMarkup(
    <Thread
      messages={messages}
      traceMode="summary"
      welcomeName="Nutzer"
      busy={false}
      regenerating={false}
      feedback={[]}
      labels={bundle(language)}
      language={language}
      effort=""
      onEditSend={async () => true}
      onRegenerate={() => undefined}
      onRate={() => undefined}
      title="Titel"
    />,
  )
  return /<time class="answer-time"[^>]*>([^<]*)</.exec(html)![1]
}

describe('the time of an answer', () => {
  it('is the one in the time zone of the account', () => {
    inBrowser('Asia/Kolkata', '2026-07-01T12:00:00Z', BERLIN)
    expect(answerTime('2026-07-01T10:05:00Z')).toBe('12:05')
  })

  it('has no date on the day it is for the account, also where the browser has begun another day', () => {
    // In New York 23:30 and 00:30 of the next day.
    inBrowser('America/New_York', '2026-07-02T04:30:00Z', KIRITIMATI)
    expect(answerTime('2026-07-02T03:30:00Z')).toBe('17:30')

    inBrowser('America/New_York', '2026-07-02T04:30:00Z', HONOLULU)
    expect(answerTime('2026-07-02T03:30:00Z')).toBe('17:30')
  })

  it('has its date on another day of the account, also where it is today in the browser', () => {
    // In New York 05:30 and 06:30 of the same day.
    inBrowser('America/New_York', '2026-07-02T10:30:00Z', KIRITIMATI)
    expect(answerTime('2026-07-02T09:30:00Z')).toBe('02.07.2026, 23:30')

    inBrowser('America/New_York', '2026-07-02T10:30:00Z', HONOLULU)
    expect(answerTime('2026-07-02T09:30:00Z')).toBe('01.07.2026, 23:30')
    expect(answerTime('2026-07-02T09:30:00Z', 'en')).toBe('01/07/2026, 23:30')
  })

  it('is that of the clock of its day, on the other side of a clock change', () => {
    inBrowser('Asia/Kolkata', '2026-07-01T12:00:00Z', BERLIN)
    expect(answerTime('2026-01-15T10:05:00Z')).toBe('15.01.2026, 11:05')
    expect(answerTime('2025-08-15T10:05:00Z')).toBe('15.08.2025, 12:05')

    inBrowser('Asia/Kolkata', '2026-01-15T12:00:00Z', BERLIN)
    expect(answerTime('2025-10-26T00:59:00Z')).toBe('26.10.2025, 02:59')
    expect(answerTime('2025-10-26T01:00:00Z')).toBe('26.10.2025, 02:00')
  })
})

describe('the day of an archived copy', () => {
  const citation = {
    index: 1,
    toolName: 'web_search',
    toolCallId: 'c1',
    kind: 'web',
    id: 'https://example.org/',
    label: 'Example',
    url: 'https://example.org/',
    archiveUrl: '/archived-page/abc',
    archivedAt: '2026-10-10T10:30:00Z',
  } as Citation

  const texts = (language: Language) => [
    renderToStaticMarkup(<SourcePopover citation={citation} labels={bundle(language)} onOpen={() => {}} />),
    renderToStaticMarkup(
      <SourceRow
        source={{ citation, kind: 'web', label: 'Example', origin: 'example.org', markers: [] } as never}
        labels={bundle(language)}
        onOpen={() => {}}
      />,
    ),
  ]

  it('is the one in the time zone of the account', () => {
    inBrowser('Pacific/Honolulu', '2026-10-12T00:00:00Z', KIRITIMATI)
    for (const html of texts('de')) expect(html).toContain('Archivierte Kopie vom 11.10.2026')

    inBrowser('Pacific/Kiritimati', '2026-10-12T00:00:00Z', HONOLULU)
    for (const html of texts('en')) expect(html).toContain('Archived copy of 10/10/2026')
  })
})
