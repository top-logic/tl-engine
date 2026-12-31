import { afterEach, describe, expect, it } from 'vitest'
import { React } from 'tl-react-bridge'
import { renderToStaticMarkup } from 'react-dom/server'
// @ts-expect-error The type check of the browser bundle knows no Node modules; the test runs on Node.
import { readFileSync } from 'node:fs'
import { escapeHandlers, resetTLBridge, setTLState, tlCommands } from '../test/tl-react-bridge'
import {
  ARG_OPEN,
  CMD_SET_OPEN,
  DOCK_BADGE,
  DOCK_HEIGHT,
  DOCK_SAVED_HEIGHT,
  DOCK_SAVED_WIDTH,
  DOCK_SHOWN_OUTSIDE,
  DOCK_WIDTH,
  launcherMark,
  readDockState,
  TLChatDock,
} from './chat-dock'

afterEach(() => resetTLBridge())

/** The one `<chat>` an application normally nests in the dock, as the browser sees it. */
const CHAT = { controlId: 'c2', module: 'TLStack', state: {} }

/** The state a `<chat-dock/>` control writes. */
function dockState(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    controlId: 'dock-test',
    authenticated: true,
    language: 'en',
    icon: 'css:bi bi-stars',
    label: 'Albert',
    dockOpen: false,
    content: CHAT,
    ...overrides,
  }
}

/** Renders the dock against a control state, without a browser. */
function render(state: Record<string, unknown>): string {
  setTLState(state)
  return renderToStaticMarkup(
    React.createElement(TLChatDock, { controlId: state.controlId as string, state }),
  )
}

describe('readDockState', () => {
  it('reads the frame the control serialized', () => {
    expect(readDockState(dockState())).toEqual({
      icon: 'css:bi bi-stars',
      label: 'Albert',
      open: false,
      shownOutside: false,
      badge: null,
      width: null,
      height: null,
      saved: null,
      position: null,
      filling: false,
    })
  })

  it('reads the configured and the remembered size', () => {
    const read = readDockState(
      dockState({ [DOCK_WIDTH]: '60%', [DOCK_HEIGHT]: '600px', [DOCK_SAVED_WIDTH]: 900, [DOCK_SAVED_HEIGHT]: 500 }),
    )
    expect(read.width).toBe('60%')
    expect(read.height).toBe('600px')
    expect(read.saved).toEqual({ width: 900, height: 500 })
  })

  it('takes from the server whether a page shows the conversation of the dock', () => {
    expect(readDockState({ [DOCK_SHOWN_OUTSIDE]: true }).shownOutside).toBe(true)
    expect(readDockState({ [DOCK_SHOWN_OUTSIDE]: false }).shownOutside).toBe(false)
  })

  it('takes the panel state from dockOpen', () => {
    expect(readDockState({ dockOpen: true }).open).toBe(true)
    expect(readDockState({ open: true }).open).toBe(false)
  })

  it('reads the badge the server sends', () => {
    expect(readDockState({ [DOCK_BADGE]: { content: '4', label: 'New' } }).badge).toEqual({
      content: '4',
      label: 'New',
    })
    expect(readDockState({ [DOCK_BADGE]: null }).badge).toBeNull()
  })

  it('is empty rather than broken when the control wrote nothing', () => {
    expect(readDockState({})).toEqual({
      icon: '',
      label: '',
      open: false,
      shownOutside: false,
      badge: null,
      width: null,
      height: null,
      saved: null,
      position: null,
      filling: false,
    })
  })
})

describe('launcherMark', () => {
  it('shows the run before the count, and neither while the panel is open', () => {
    const count = { content: '3' }
    expect(launcherMark(false, true, count)).toBe('busy')
    expect(launcherMark(false, false, count)).toBe('badge')
    expect(launcherMark(false, false, null)).toBe('none')
    expect(launcherMark(true, true, count)).toBe('none')
  })
})

describe('Escape in the dock', () => {
  /**
   * Escape reaches the dock through the keyboard dispatcher's stack of scopes: the panel is a scope
   * of its own, binding Escape to closing the dock, so a layer opened inside it - the drawer of a
   * side rail, a popover - is a scope above it and answers Escape first. That the inner layer wins is
   * the dispatcher's rule, tested with the drawer in the engine (TLDrawer.test.tsx).
   */
  it('binds Escape in the scope of its panel to closing the dock', () => {
    render(dockState({ dockOpen: true }))
    expect(escapeHandlers).toHaveLength(1)

    escapeHandlers[0]()
    expect(tlCommands().map((sent) => [sent.name, sent.args])).toContainEqual([CMD_SET_OPEN, { [ARG_OPEN]: false }])
  })
})

describe('the panel of the dock', () => {
  /**
   * A drawer opened inside the dock - the drawer of a side rail - is anchored at the nearest
   * positioned element around it. That must be the panel, which clips it, not the dock with its
   * launcher: otherwise the drawer and its scrim overflow the panel and cover the launcher.
   */
  it('is the positioned, clipping anchor of what opens inside it', () => {
    const css: string = readFileSync(new URL('./styles.css', import.meta.url), 'utf8')
    const rule = /\.tl-chat-dock__panel\s*\{([^}]*)\}/.exec(css)?.[1] ?? ''
    expect(rule).toMatch(/position:\s*relative/)
    expect(rule).toMatch(/overflow:\s*hidden/)
  })
})

describe('the stylesheet of the dock', () => {
  const css: string = readFileSync(new URL('./styles.css', import.meta.url), 'utf8')
  const rule = (selector: string) => css.split(`\n${selector} {`)[1]?.split('}')[0] ?? ''

  it('keeps the dock out of the safe areas at the lower and the upper edge of the screen', () => {
    const dock = rule('.tl-chat-dock')
    expect(dock).toContain('--chat-dock-bottom: max(var(--chat-dock-offset), env(safe-area-inset-bottom, 0px));')
    expect(dock).toContain('--chat-dock-top: max(var(--chat-dock-offset), env(safe-area-inset-top, 0px));')
    expect(dock).toContain('inset-block-end: var(--chat-dock-bottom);')
    expect(dock).toMatch(/--chat-dock-max-height: calc\(.* - var\(--chat-dock-top\) - var\(--chat-dock-bottom\)\);/)
    expect(rule('.tl-chat-dock__panel')).toContain('max-height: var(--chat-dock-max-height);')
  })

  it('leaves the page beside the launcher and the panel to the pointer', () => {
    expect(rule('.tl-chat-dock')).toMatch(/pointer-events:\s*none/)
    expect(rule('.tl-chat-dock__panel')).toMatch(/pointer-events:\s*auto/)
    expect(rule('.tl-chat-dock__launcher')).toMatch(/pointer-events:\s*auto/)
  })

  it('keeps a finger that drags the launcher from scrolling the page', () => {
    expect(rule('.tl-chat-dock__launcher')).toMatch(/touch-action:\s*none/)
  })
})

describe('the rendered dock', () => {
  it('renders a launcher that says what it controls and that it is closed', () => {
    const html = render(dockState())
    expect(html).toContain('class="tl-chat-dock"')
    expect(html).toContain('aria-expanded="false"')
    expect(html).toContain('aria-controls="dock-test-panel"')
    expect(html).toContain('aria-label="Open Albert"')
    expect(html).toContain('data-image="css:bi bi-stars"')
  })

  /**
   * Hidden, not dropped.
   *
   * The conversation's event stream and its transcript live in the elements inside the panel, and
   * the store drops a chat when its last element leaves - so a dock that unmounted its panel would
   * hand the user a new, empty chat on every open. That the content is then mounted inside it is
   * what `chat-dock-mount.test.tsx` shows in a live DOM.
   */
  it('keeps the panel mounted and hides it while the dock is closed', () => {
    const html = render(dockState())
    expect(html).toMatch(/class="tl-chat-dock__panel"[^>]*hidden/)
  })

  it('writes the css-class of the element on its root, after its own classes', () => {
    const html = render(dockState({ cssClass: 'appDock' }))
    expect(html).toMatch(/^<div id="dock-test" class="tl-chat-dock appDock"/)
  })

  /** Whether the page shows its conversation is the server's state, known with the first render. */
  it('mounts its content with the first render', () => {
    expect(render(dockState({ controlId: 'dock-first-commit' }))).toContain('data-module="TLStack"')
  })

  it('shows the panel and the close wording while the dock is open', () => {
    const html = render(dockState({ dockOpen: true, controlId: 'dock-open' }))
    expect(html).toContain('class="tl-chat-dock is-open"')
    expect(html).toContain('aria-expanded="true"')
    expect(html).toContain('aria-label="Close Albert"')
    expect(html).not.toMatch(/class="tl-chat-dock__panel"[^>]*hidden/)
  })

  it('names the assistant itself when the application configured no label', () => {
    expect(render(dockState({ label: '', controlId: 'dock-unnamed' }))).toContain(
      'aria-label="Open Assistant"',
    )
  })

  /** The badge the server sends stands on the launcher of a closed dock, not beside the open panel. */
  it('shows the badge of the server on the launcher of a closed dock', () => {
    const badge = { content: '4', label: 'New' }
    const html = render(dockState({ controlId: 'dock-badge', [DOCK_BADGE]: badge }))
    expect(html).toContain('aria-label="Open Albert, New: 4"')
    expect(html).toContain('<tl-badge data-content="4" data-label="New" data-alone="true"></tl-badge>')

    const open = render(dockState({ controlId: 'dock-badge', [DOCK_BADGE]: badge, dockOpen: true }))
    expect(open).not.toContain('tl-badge')
    expect(render(dockState({ controlId: 'dock-badge' }))).not.toContain('tl-badge')
  })

  /** A launcher onto a chat the servlet refuses every call of is an invitation to a dead end. */
  it('offers nothing at all in a session that is not signed in', () => {
    const html = render(dockState({ authenticated: false, controlId: 'dock-signed-out' }))
    expect(html).toContain('is-stood-down')
    expect(html).not.toContain('data-module')
    expect(html).not.toContain('<button')
  })

  /**
   * The other case where a dock must not appear: the page is showing this very conversation, as the
   * server says. The content is unmounted rather than hidden, so the conversation inside the dock
   * stops offering anything beside the page's.
   */
  it('stands down entirely while the server says a page shows its conversation', () => {
    const html = render(dockState({ controlId: 'dock-stand-down', [DOCK_SHOWN_OUTSIDE]: true }))
    expect(html).toContain('is-stood-down')
    expect(html).not.toContain('<button')
    expect(html).not.toContain('data-module')

    // The page's conversation goes away (the user navigated): the dock comes back with it.
    const back = render(dockState({ controlId: 'dock-stand-down', [DOCK_SHOWN_OUTSIDE]: false }))
    expect(back).not.toContain('is-stood-down')
  })

  /** The dock is a frame; a dock with nothing in it is a configuration, not a crash. */
  it('renders an empty panel when nothing is configured inside', () => {
    const html = render(dockState({ content: undefined, controlId: 'dock-empty' }))
    expect(html).toContain('class="tl-chat-dock__body"')
    expect(html).not.toContain('data-module')
  })
})
