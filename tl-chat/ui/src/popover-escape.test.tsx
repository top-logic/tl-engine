// @vitest-environment jsdom
import { afterAll, afterEach, beforeAll, describe, expect, it } from 'vitest'
import { EscapeToClose, KeyboardScopeProvider, React } from 'tl-react-bridge'
import { createRoot, type Root } from 'react-dom/client'
import { ContextUsage } from './context-usage'
import { bundle } from './i18n'
import { Markdown } from './markdown'
import { createRunStore, EMPTY_RUN } from './store'
import { SubagentActivityPanel } from './subagents'
import type { Citation, SubagentActivity } from './types'
import { buttonMatching, buttonNamed } from '../test/buttons'
import { eventually } from '../test/eventually'

/**
 * The popovers of the chat beside its menus: the popup of the context usage, the panel of the subagents and the
 * popover of a source (#30668, #30674).
 *
 * They are surfaces of the UI standing in the body. Each one is a keyboard scope above the panel of the chat dock
 * around it: Escape closes the popover and nothing else, the Escape after that reaches the panel. Closing one gives
 * the focus back to where it came from - the trigger, or the marker of the source - never to the document. The menus
 * of the composer are tested with the composer (`composer.test.tsx`).
 */

const labels = bundle('en')

let mounted: { root: Root; container: HTMLElement } | null = null

/** How often Escape reached the surface around the element under test. */
let closed = 0

// jsdom lays nothing out; the surfaces only move the focus to elements that are rendered.
let originalGetClientRects: typeof Element.prototype.getClientRects
beforeAll(() => {
  originalGetClientRects = Element.prototype.getClientRects
  Element.prototype.getClientRects = function () {
    return [{}] as unknown as DOMRectList
  }
})
afterAll(() => {
  Element.prototype.getClientRects = originalGetClientRects
})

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

/** A key on the focused element, as the browser delivers it. */
function press(key: string, shiftKey = false) {
  const target = document.activeElement ?? document.body
  target.dispatchEvent(new window.KeyboardEvent('keydown', { key, shiftKey, bubbles: true, cancelable: true }))
}

/** A click, as the browser delivers it: the button pressed takes the focus first. */
function click(element: Element) {
  if (element instanceof HTMLElement) element.focus()
  element.dispatchEvent(new window.MouseEvent('click', { bubbles: true }))
}

/** The element `selector` names anywhere in the document: the popovers stand in the body. */
function find(selector: string): HTMLElement | null {
  return document.querySelector<HTMLElement>(selector)
}

/** Closes the open popover `selector` with Escape and checks that only the second Escape gets past it. */
async function escapeClosesOnly(selector: string) {
  press('Escape')
  await eventually(() => expect(find(selector)).toBeNull())
  expect(closed).toBe(0)

  press('Escape')
  expect(closed).toBe(1)
}

/** The ring of the context usage, named by what it measures. */
function contextRing(): HTMLElement | null {
  return buttonMatching(document.body, new RegExp(`^${labels.contextUsage}: `))
}

/** The chip of the subagents, named by how many work. */
function workingChip(): HTMLElement | null {
  return buttonMatching(document.body, new RegExp(`^${labels.working_plural} · `))
}

/** Mounts the ring of the context usage, with something measured. */
async function mountContextUsage() {
  const runs = createRunStore()
  runs.set({ ...EMPTY_RUN, measuredTokens: 12_000, contextWindow: 200_000 })
  mount(React.createElement(ContextUsage, { labels, runs }))
  await eventually(() => expect(contextRing()).not.toBeNull())
}

/** Mounts the chip of the subagents, with one working. */
async function mountSubagents() {
  const subagent: SubagentActivity = {
    subagentId: 'sa-1',
    targetAgentName: 'researcher',
    status: 'RUNNING',
    detail: 'find X',
    totalTokens: 0,
    durationMs: 0,
    hasTranscript: false,
  }
  mount(
    React.createElement(SubagentActivityPanel, {
      subagents: [subagent],
      labels,
      onCancel: async () => {},
      onStopAll: async () => {},
      onLoadTranscript: async () => [],
    }),
  )
  await eventually(() => expect(workingChip()).not.toBeNull())
}

/** A web source with an archived copy: its popover offers two actions. */
const CITATION: Citation = {
  index: 1,
  toolName: 'web_search',
  toolCallId: 'call-1',
  kind: 'web',
  id: 'https://example.org/fact',
  label: 'Example',
  url: 'https://example.org/fact',
  archiveUrl: 'https://archive.example.org/fact',
  archivedAt: '2026-11-30',
}

/** Mounts an answer citing {@link CITATION}, followed by a field the focus may go on to. */
async function mountAnswer(): Promise<HTMLElement> {
  mount(
    React.createElement(
      React.Fragment,
      null,
      React.createElement(Markdown, { text: 'A fact [1]', labels, citations: [CITATION] }),
      React.createElement('input', { id: 'after' }),
    ),
  )
  await eventually(() => expect(buttonNamed(document, labels.citationMarker(1))).not.toBeNull())
  return buttonNamed(document, labels.citationMarker(1))!
}

/** Focuses the marker, which opens the popover of its source once the answer listens. */
async function focusMarker(marker: HTMLElement) {
  // The answer listens for the focus from an effect, which may run after the marker is in place.
  await eventually(() => {
    marker.blur()
    marker.focus()
    expect(find('.cite-popover')).not.toBeNull()
  })
}

describe('Escape in a popover of the chat', () => {
  it('closes the popup of the context usage and leaves the surface around it open', async () => {
    await mountContextUsage()
    click(contextRing()!)
    await eventually(() => expect(find('.context-popover')).not.toBeNull())

    await escapeClosesOnly('.context-popover')
  })

  it('closes the panel of the subagents and leaves the surface around it open', async () => {
    await mountSubagents()
    click(workingChip()!)
    await eventually(() => expect(find('#subagent-activity-panel')).not.toBeNull())

    await escapeClosesOnly('#subagent-activity-panel')
  })

  it('closes the popover of a source and leaves the surface around it open', async () => {
    const marker = await mountAnswer()
    // The pointer resting on the marker opens the popover as well.
    await eventually(() => {
      marker.dispatchEvent(new window.MouseEvent('mouseover', { bubbles: true }))
      expect(find('.cite-popover')).not.toBeNull()
    })

    await escapeClosesOnly('.cite-popover')
  })
})

describe('the focus in a popup of the chat', () => {
  it('goes into the popup of the context usage and back to the ring on Escape', async () => {
    await mountContextUsage()
    const gauge = contextRing()!
    click(gauge)
    await eventually(() => expect(find('.context-popover')).not.toBeNull())
    expect(find('.context-popover')!.contains(document.activeElement)).toBe(true)
    expect(gauge.getAttribute('aria-expanded')).toBe('true')
    expect(gauge.getAttribute('aria-haspopup')).toBe('dialog')

    press('Escape')
    await eventually(() => expect(find('.context-popover')).toBeNull())
    expect(document.activeElement).toBe(gauge)
  })

  it('goes into the panel of the subagents and back to the chip on Escape', async () => {
    await mountSubagents()
    const chip = workingChip()!
    click(chip)
    await eventually(() => expect(find('#subagent-activity-panel')).not.toBeNull())
    expect(find('#subagent-activity-panel')!.contains(document.activeElement)).toBe(true)

    press('Escape')
    await eventually(() => expect(find('#subagent-activity-panel')).toBeNull())
    expect(document.activeElement).toBe(chip)
  })

  it('goes back to the chip when the panel of the subagents is closed with its "×"', async () => {
    await mountSubagents()
    const chip = workingChip()!
    click(chip)
    await eventually(() => expect(find('#subagent-activity-panel')).not.toBeNull())

    click(find(`#subagent-activity-panel [aria-label="${labels.closeActivity}"]`)!)
    await eventually(() => expect(find('#subagent-activity-panel')).toBeNull())
    expect(document.activeElement).toBe(chip)
  })
})

describe('the popover of a source', () => {
  /** The link to the archived copy in the open popover. */
  function archive(): HTMLElement | null {
    return find('.cite-popover .cite-popover-archive')
  }

  it('is reached with Tab from its marker, its last action included', async () => {
    const marker = await mountAnswer()
    await focusMarker(marker)

    press('Tab')
    expect(document.activeElement).toBe(buttonNamed(find('.cite-popover')!, labels.openSource))
    // From the first action, Tab goes on to the second, as the browser moves the focus.
    archive()!.focus()
    expect(document.activeElement).toBe(archive())
    expect(find('.cite-popover')).not.toBeNull()
  })

  it('gives the focus back to its marker on Escape', async () => {
    const marker = await mountAnswer()
    await focusMarker(marker)
    press('Tab')
    archive()!.focus()

    press('Escape')
    await eventually(() => expect(find('.cite-popover')).toBeNull())
    expect(document.activeElement).toBe(marker)
  })

  it('goes back to its marker with Shift+Tab from its first action, and stays open', async () => {
    const marker = await mountAnswer()
    await focusMarker(marker)
    press('Tab')

    press('Tab', true)
    expect(document.activeElement).toBe(marker)
    expect(find('.cite-popover')).not.toBeNull()
  })

  it('closes when Tab leaves its last action, the focus going on after the marker', async () => {
    const marker = await mountAnswer()
    await focusMarker(marker)
    press('Tab')
    archive()!.focus()

    press('Tab')
    await eventually(() => expect(find('.cite-popover')).toBeNull())
    expect(document.activeElement).toBe(find('#after'))
  })

  it('closes when the focus leaves the marker for anything but the popover', async () => {
    const marker = await mountAnswer()
    await focusMarker(marker)

    find('#after')!.focus()
    await eventually(() => expect(find('.cite-popover')).toBeNull())
  })
})
