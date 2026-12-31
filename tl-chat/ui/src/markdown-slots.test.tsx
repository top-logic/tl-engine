// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { Markdown } from './markdown'
import { bundle } from './i18n'
import type { Citation } from './types'
import { buttonName } from '../test/buttons'

/**
 * The buttons inside an answer - the marker of a citation, the copy button of a code block - are
 * parts rendered into places of the hand-written markup. A delta writes the tail anew, and its
 * places with it, so the buttons have to follow the places without doubling and without staying in
 * places that left the answer.
 */

const labels = bundle('en')

const CITATION: Citation = {
  index: 1,
  toolName: 'web_search',
  toolCallId: 'call-1',
  kind: 'web',
  id: 'https://example.org/fact',
  label: 'Example',
  url: 'https://example.org/fact',
}

let mounted: { root: Root; container: HTMLElement } | null = null

afterEach(() => {
  mounted?.root.unmount()
  mounted?.container.remove()
  mounted = null
})

/** Renders a streaming answer saying `text`, into the same root on every call. */
function stream(text: string): HTMLElement {
  if (!mounted) {
    const container = document.createElement('div')
    document.body.append(container)
    mounted = { root: createRoot(container), container }
  }
  const { root, container } = mounted
  flushSync(() => root.render(<Markdown text={text} streaming labels={labels} citations={[CITATION]} />))
  return container
}

/** The marker buttons of the answer, found by their name. */
function markers(container: HTMLElement): HTMLButtonElement[] {
  return [...container.querySelectorAll('button')].filter((button) => buttonName(button) === labels.citationMarker(1))
}

describe('the buttons of a streamed answer', () => {
  it('keeps one marker per citation while the tail holding it is written anew', () => {
    let container = stream('First fact [1].\n\nSecond fact [1]\n')
    const firstPlaces = [...container.querySelectorAll('[data-cite-slot]')]
    expect(markers(container)).toHaveLength(2)

    container = stream('First fact [1].\n\nSecond fact [1]\nand')
    container = stream('First fact [1].\n\nSecond fact [1]\nand more')

    const places = [...container.querySelectorAll('[data-cite-slot]')]
    expect(places).toHaveLength(2)
    expect(markers(container)).toHaveLength(2)
    for (const place of places) expect(place.querySelectorAll('button')).toHaveLength(1)
    // The finished block keeps its place; the tail's place of the first render left the answer and
    // holds no button any more.
    expect(places[0]).toBe(firstPlaces[0])
    expect(firstPlaces[1].isConnected).toBe(false)
    expect(firstPlaces[1].querySelector('button')).toBeNull()
  })

  it('gives a code block of the tail one copy button, also after further deltas', () => {
    let container = stream('```java\nint a;')
    container = stream('```java\nint a;\nint b;')
    const copies = [...container.querySelectorAll('button')].filter((button) => buttonName(button) === labels.copyCode)
    expect(copies).toHaveLength(1)
    expect(container.querySelector('[data-code-copy]')!.contains(copies[0])).toBe(true)
  })

  it('copies the code itself, while the page names its invisible characters', () => {
    const copied: string[] = []
    vi.stubGlobal('navigator', { clipboard: { writeText: async (text: string) => void copied.push(text) } })
    try {
      const code = `int a${String.fromCodePoint(0x202e)}b;`
      const container = stream('```\n' + code + '\n```')
      expect(container.querySelector('code')!.textContent).toContain('aU+202Eb')
      const copy = [...container.querySelectorAll('button')].find((button) => buttonName(button) === labels.copyCode)!
      copy.click()
      expect(copied.map((text) => text.trim())).toEqual([code])
    } finally {
      vi.unstubAllGlobals()
    }
  })
})
