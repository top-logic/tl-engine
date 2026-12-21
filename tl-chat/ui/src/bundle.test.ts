import { describe, expect, it } from 'vitest'
// @ts-expect-error The type check of the browser bundle knows no Node modules; the test runs on Node.
import { existsSync, readdirSync, readFileSync } from 'node:fs'

/** Where `vite build` writes the bundle; the Maven build runs it before the tests. */
const OUT_DIR = new URL('../../src/main/webapp/script/', import.meta.url)

const ENTRIES = ['tl-chat-ui.js', 'tl-chat-seams.js']

function relativeImports(entry: string): string[] {
  const code: string = readFileSync(new URL(entry, OUT_DIR), 'utf8')
  return [...code.matchAll(/from\s*["']\.\/([^"']+)["']/g)].map((match) => match[1])
}

/**
 * The page loads an entry under a URL with its content version, and the entry loads the rest by
 * file name. A name that stays the same from build to build keeps a browser on the copy it cached
 * of an older build, because the server answers its revalidation of a file from a jar with "not
 * modified".
 */
describe.skipIf(!existsSync(OUT_DIR))('the built bundle', () => {
  it('imports its shared code under a name that changes with its content', () => {
    for (const entry of ENTRIES) {
      const imports = relativeImports(entry)
      expect(imports.length, entry).toBeGreaterThan(0)
      for (const name of imports) {
        expect(name).toMatch(/^tl-chat-shared-[\w-]+\.js$/)
        expect(existsSync(new URL(name, OUT_DIR)), name).toBe(true)
      }
    }
  })

  it('holds the shared code of the last build only', () => {
    const chunks = (readdirSync(OUT_DIR) as string[]).filter((name) => name.startsWith('tl-chat-shared'))
    expect(chunks).toEqual([...new Set(ENTRIES.flatMap(relativeImports))])
  })
})
