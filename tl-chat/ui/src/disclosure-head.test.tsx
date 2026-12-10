// @vitest-environment jsdom
import { afterEach, describe, expect, it } from 'vitest'
import { React } from 'tl-react-bridge'
import { flushSync } from 'react-dom'
import { createRoot, type Root } from 'react-dom/client'
import { DisclosureHead } from './disclosure-head'
import { buttonNamed } from '../test/buttons'

let mounted: { root: Root; container: HTMLElement } | null = null

afterEach(() => {
  mounted?.root.unmount()
  mounted?.container.remove()
  mounted = null
})

/** A head with a stop button in it, counting how often it was toggled. */
function mountHead(): { container: HTMLElement; toggles: () => number; stops: () => number } {
  let toggled = 0
  let stopped = 0
  const container = document.createElement('div')
  document.body.append(container)
  const root = createRoot(container)
  mounted = { root, container }
  flushSync(() =>
    root.render(
      <DisclosureHead className="head" expanded={false} label="Expand Task" controls="body" onToggle={() => toggled++}>
        <span className="title">Task</span>
        <button type="button" onClick={() => stopped++}>
          Stop
        </button>
      </DisclosureHead>,
    ),
  )
  return { container, toggles: () => toggled, stops: () => stopped }
}

describe('the head of content shown and hidden', () => {
  it('toggles once by its toggle, which the keyboard reaches by its name', () => {
    const { container, toggles } = mountHead()
    buttonNamed(container, 'Expand Task')!.click()
    expect(toggles()).toBe(1)
  })

  it('toggles on a click on its plain content', () => {
    const { container, toggles } = mountHead()
    ;(container.querySelector('.title') as HTMLElement).click()
    expect(toggles()).toBe(1)
  })

  it('leaves a click on interactive content in the row to that content', () => {
    const { container, toggles, stops } = mountHead()
    buttonNamed(container, 'Stop')!.click()
    expect(stops()).toBe(1)
    expect(toggles()).toBe(0)
  })
})
