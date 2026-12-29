import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { keepUnsent, takeUnsent } from './unsent'

/**
 * The text of a send the page was reloaded over waits in the tab's `sessionStorage` for the reloaded
 * composer, once per conversation: the id of a stored chat, or the key of a conversation not stored
 * yet, which survives the reload (#574).
 */
describe('the message a reload interrupted', () => {
  const globals = globalThis as unknown as Record<string, unknown>
  let windowBefore: unknown

  beforeEach(() => {
    windowBefore = globals.window
    const items = new Map<string, string>()
    globals.window = {
      sessionStorage: {
        getItem: (key: string) => items.get(key) ?? null,
        setItem: (key: string, value: string) => items.set(key, value),
        removeItem: (key: string) => items.delete(key),
      },
    }
  })

  afterEach(() => {
    globals.window = windowBefore
  })

  it('is handed to the reloaded page once', () => {
    keepUnsent('t:abc', 'Hallo')

    expect(takeUnsent('t:abc')).toBe('Hallo')
    expect(takeUnsent('t:abc')).toBeNull()
  })

  it('belongs to its own conversation', () => {
    keepUnsent('t:abc', 'Hallo')

    expect(takeUnsent('s1')).toBeNull()
    expect(takeUnsent('t:abc')).toBe('Hallo')
  })

  it('keeps nothing for a message of blanks', () => {
    keepUnsent('s1', '   ')

    expect(takeUnsent('s1')).toBeNull()
  })
})
