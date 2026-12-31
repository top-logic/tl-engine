import { describe, expect, it } from 'vitest'
import { React } from 'tl-react-bridge'
import { renderToStaticMarkup } from 'react-dom/server'
// @ts-expect-error The type check of the browser bundle knows no Node modules; the test runs on Node.
import { readFileSync } from 'node:fs'
// @ts-expect-error The package brings no types; the test reads the markup it wrote with it.
import { JSDOM } from 'jsdom'
import { PromptStack } from './prompts'
import { bundle } from './i18n'
import { SIGN_IN_METHOD_TOKEN, type ApprovalRequest, type InteractionRequest } from './types'

/**
 * The buttons of a card stay on the page, however long its content is.
 *
 * No test here lays a page out, so this reads what makes the browser do it: the buttons stand outside of
 * the part that scrolls, and every box from the stage down to that part gives its height back.
 */
describe('a card taller than the chat', () => {
  const css: string = readFileSync(new URL('./styles.css', import.meta.url), 'utf8').replace(/\/\*[\s\S]*?\*\//g, '')

  /** The declarations of all rules that stand for exactly this selector. */
  function rule(selector: string): string {
    return [...css.matchAll(/([^{}]+)\{([^{}]*)\}/g)]
      .filter((match) => match[1].split(',').some((part) => part.trim() === selector))
      .map((match) => match[2])
      .join(';')
  }

  function layout(html: string): { content: Element; panel: Element } {
    const root: Element = new JSDOM(html).window.document.body
    const cards = root.querySelectorAll('.prompt-stack > .prompt-card')
    expect(cards).toHaveLength(1)
    const panel = root.querySelector('.prompt-card > .prompt-card-panel')!
    return { panel, content: panel.querySelector(':scope > .prompt-card-content')! }
  }

  function stack(approvals: ApprovalRequest[], questions: InteractionRequest[]): string {
    return renderToStaticMarkup(
      React.createElement(PromptStack, {
        approvals,
        questions,
        onRespond: async () => undefined,
        onSignIn: async () => 'signed_in' as const,
        onStartSignIn: async () => ({ kind: 'gone' }) as const,
        onAnswerElicitation: async () => ({ kind: 'gone' }) as const,
        labels: bundle('de'),
        dispatch: () => undefined,
      }),
    )
  }

  const question = (over: Partial<InteractionRequest> = {}) =>
    stack([], [{ type: 'interaction_request', id: 'q', requestId: 'q', interactionType: 'text', question: 'Warum?', timestamp: 0, ...over }])

  const approval = (over: Partial<ApprovalRequest> = {}) =>
    stack([{ type: 'approval_request', id: 'a', approvalRequestId: 'a', toolCallId: 't', toolName: 'editText', argsJson: '{"text":"x"}', displayReason: '', outcome: 'pending', timestamp: 0, ...over }], [])

  it('keeps the buttons of every kind of card outside of what scrolls', () => {
    const signIn = { method: SIGN_IN_METHOD_TOKEN, agent: 'Albert', label: 'Dienst' } as InteractionRequest['signIn']
    for (const html of [
      approval(),
      approval({ confirmEveryCall: true }),
      question(),
      question({ interactionType: 'sign_in', signIn }),
    ]) {
      const { panel, content } = layout(html)
      expect(content.querySelector('.prompt-card-title')).not.toBeNull()
      expect(content.querySelector('.prompt-card-footer')).toBeNull()
      expect(panel.querySelector(':scope > .prompt-card-footer button')).not.toBeNull()
    }
    expect(rule('.prompt-card-content')).toMatch(/overflow(-y)?:\s*auto/)
    expect(rule('.prompt-card-footer')).toMatch(/flex:\s*none/)
  })

  it('gives its height back from the composer down to the content, and leaves the title bar its place', () => {
    for (const selector of ['.composer', '.composer-overlays', '.prompt-stack', '.prompt-card', '.prompt-card-panel']) {
      const declarations = rule(selector)
      expect(declarations, selector).toMatch(/display:\s*flex/)
      expect(declarations, selector).toMatch(/flex-direction:\s*column/)
      expect(declarations, selector).toMatch(/min-height:\s*0/)
      expect(declarations, selector).not.toMatch(/flex:\s*none|flex-shrink:\s*0/)
    }
    // What the user types into and answers with keeps its height.
    for (const selector of ['.composer-surface', '.composer-foot', '.composer-notice', '.composer-chips', '.prompt-card-head', '.thread-bar']) {
      expect(rule(selector), selector).toMatch(/flex:\s*none/)
    }
    // The conversation gives way to the card down to its title bar, which may be higher than its least
    // height: the transcript asks for no height, so the bar is what is left of the content.
    expect(rule('.thread-shell')).toMatch(/min-height:\s*auto/)
    expect(rule('.thread-shell')).not.toMatch(/overflow/)
    expect(rule('.thread-room')).toMatch(/(^|[;\s])height:\s*0/)
    expect(rule('.thread-room')).toMatch(/flex:\s*1 1 auto/)
    expect(rule('.stage.is-empty .thread-room')).toMatch(/height:\s*auto/)
  })

  it('shows a text in full: only the content of the card scrolls', () => {
    const box = rule('.prompt-card .tool-args-text')
    expect(box).toMatch(/max-height:\s*none/)
    expect(box).toMatch(/overflow:\s*visible/)
    // In the trace the block stays bounded.
    expect(rule('.tool-args-text')).toMatch(/max-height:\s*calc/)
  })

  it('keeps the button to the end of the transcript below the title bar', () => {
    const room = rule('.thread-room')
    expect(room).toMatch(/position:\s*relative/)
    expect(room).toMatch(/overflow:\s*hidden/)
    expect(rule('.jump-latest')).toMatch(/position:\s*absolute/)
  })

  it('scrolls the stack when several cards wait', () => {
    expect(rule('.prompt-stack:has(> .prompt-card ~ .prompt-card)')).toMatch(/overflow(-y)?:\s*auto/)
    expect(rule('.prompt-card:not(:only-of-type)')).toMatch(/flex-shrink:\s*0/)
    // No card of the stack cuts its own content off.
    for (const selector of ['.prompt-card-content', '.prompt-card:not(:only-of-type) .prompt-card-content']) {
      expect(rule(selector), selector).not.toMatch(/max-height/)
    }
  })
})
