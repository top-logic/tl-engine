// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest'
import { EscapeToClose, KeyboardScopeProvider, React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { ContextUsage } from './context-usage'
import { bundle } from './i18n'
import { Markdown } from './markdown'
import { createRunStore, EMPTY_RUN } from './store'
import { SubagentActivityPanel } from './subagents'
import type { Citation, SubagentActivity } from './types'
import { eventually } from '../test/eventually'

/**
 * Escape in a popover of the chat, inside a surface that Escape closes itself - the panel of the
 * chat dock (#30668).
 *
 * The open popover is a keyboard scope of its own (`useStandaloneKeyboardScope`), above the panel's:
 * Escape closes the popover and nothing else, the Escape after that reaches the panel. The menus
 * of the composer are tested with the composer (`composer.test.tsx`).
 */

const labels = bundle('en')

let mounted: { root: Root; container: HTMLElement } | null = null

/** How often Escape reached the surface around the element under test. */
let closed = 0

afterEach(() => {
  mounted?.root.unmount()
  mounted?.container.remove()
  mounted = null
  closed = 0
})

/** Renders `element` into the document, in a keyboard scope binding Escape as the dock's panel does. */
function mount(element: React.ReactElement): HTMLElement {
  const container = document.createElement('div')
  document.body.append(container)
  const root = createRoot(container)
  mounted = { root, container }
  root.render(
    React.createElement(
      KeyboardScopeProvider,
      null,
      React.createElement(EscapeToClose, {
        onClose: () => {
          closed++
        },
      }),
      element,
    ),
  )
  return container
}

/** Escape on the focused element, as the browser delivers it. */
function pressEscape() {
  const target = document.activeElement ?? document.body
  target.dispatchEvent(new window.KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }))
}

function click(element: Element) {
  element.dispatchEvent(new window.MouseEvent('click', { bubbles: true }))
}

/** Closes the open popover `selector` with Escape and checks that only the second Escape gets past it. */
async function escapeClosesOnly(container: HTMLElement, selector: string) {
  pressEscape()
  await eventually(() => expect(container.querySelector(selector)).toBeNull())
  expect(closed).toBe(0)

  pressEscape()
  expect(closed).toBe(1)
}

describe('Escape in a popover of the chat', () => {
  it('closes the popover of the context usage and leaves the surface around it open', async () => {
    const runs = createRunStore()
    runs.set({ ...EMPTY_RUN, measuredTokens: 12_000, contextWindow: 200_000 })
    const container = mount(React.createElement(ContextUsage, { labels, runs }))
    await eventually(() => expect(container.querySelector('.context-gauge')).not.toBeNull())

    click(container.querySelector('.context-gauge')!)
    await eventually(() => expect(container.querySelector('.context-popover')).not.toBeNull())

    await escapeClosesOnly(container, '.context-popover')
  })

  it('closes the panel of the subagents and leaves the surface around it open', async () => {
    const subagent: SubagentActivity = {
      subagentId: 'sa-1',
      targetAgentName: 'researcher',
      status: 'RUNNING',
      detail: 'find X',
      totalTokens: 0,
      durationMs: 0,
      hasTranscript: false,
    }
    const container = mount(
      React.createElement(SubagentActivityPanel, {
        subagents: [subagent],
        labels,
        onCancel: async () => {},
        onStopAll: async () => {},
        onLoadTranscript: async () => [],
      }),
    )
    await eventually(() => expect(container.querySelector('.working-chip')).not.toBeNull())

    click(container.querySelector('.working-chip')!)
    await eventually(() => expect(container.querySelector('#subagent-activity-panel')).not.toBeNull())

    await escapeClosesOnly(container, '#subagent-activity-panel')
  })

  it('closes the popover of a source and leaves the surface around it open', async () => {
    const citation: Citation = {
      index: 1,
      toolName: 'web_search',
      toolCallId: 'call-1',
      kind: 'web',
      id: 'https://example.org/fact',
      label: 'Example',
      url: 'https://example.org/fact',
    }
    const container = mount(
      React.createElement(Markdown, { text: 'A fact [1]', labels, citations: [citation] }),
    )
    // The answer listens for the pointer from an effect, which may run after the marker is in place:
    // the pointer moves onto the marker again until the popover answers.
    await eventually(() => {
      container
        .querySelector('.cite-marker')
        ?.dispatchEvent(new window.MouseEvent('mouseover', { bubbles: true }))
      expect(container.querySelector('.cite-anchor')).not.toBeNull()
    })

    await escapeClosesOnly(container, '.cite-anchor')
  })
})
