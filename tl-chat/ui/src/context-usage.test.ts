import { describe, expect, it } from 'vitest'

import { conversationTotals, totalsText } from './context-usage'
import { bundle } from './i18n'
import type { ChatMessage, RunMeta, TokenUsage } from './types'

const labels = bundle('en')

function runMeta(id: string, figures: { usage?: TokenUsage; cost?: number; currency?: string }): RunMeta {
  return { type: 'run_meta', id, runId: id, startedAt: 0, durationMs: 1000, timestamp: 0, ...figures }
}

/** The sum of a conversation the popup of the context ring shows. */
describe('the totals of a conversation', () => {
  it('add up the tokens of its runs', () => {
    const messages: ChatMessage[] = [
      runMeta('r1', { usage: { inputTokens: 100, outputTokens: 10, cacheReadTokens: 1000 } }),
      { type: 'user', id: 'u2', text: 'weiter', timestamp: 0 },
      runMeta('r2', { usage: { inputTokens: 50, outputTokens: 5, thinkingTokens: 2, cacheWriteTokens: 500 } }),
      runMeta('r3', {}),
    ]
    expect(conversationTotals(messages).usage).toEqual({
      inputTokens: 150,
      outputTokens: 15,
      thinkingTokens: 2,
      cacheReadTokens: 1000,
      cacheWriteTokens: 500,
    })
    expect(totalsText(conversationTotals(messages), labels, 'en')).toBe('150 in · 1.5K cache · 15 out')
  })

  it('add up the costs when every priced run has the same currency', () => {
    const totals = conversationTotals([
      runMeta('r1', { usage: { inputTokens: 100 }, cost: 0.25, currency: 'USD' }),
      runMeta('r2', { usage: { inputTokens: 100 } }),
      runMeta('r3', { cost: 0.5, currency: 'USD' }),
    ])
    expect([totals.cost, totals.currency]).toEqual([0.75, 'USD'])
    expect(totalsText(totals, labels, 'en')).toBe('200 in · $0.75')
  })

  it('give no cost when the priced runs have different currencies', () => {
    const totals = conversationTotals([
      runMeta('r1', { usage: { inputTokens: 100 }, cost: 0.25, currency: 'USD' }),
      runMeta('r2', { usage: { inputTokens: 100 }, cost: 0.5, currency: 'EUR' }),
    ])
    expect('cost' in totals).toBe(false)
    expect(totalsText(totals, labels, 'en')).toBe('200 in')
  })

  it('are empty for a conversation without consumption', () => {
    expect(totalsText(conversationTotals([runMeta('r1', {})]), labels, 'en')).toBe('')
  })
})
