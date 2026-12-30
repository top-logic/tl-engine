import { readTabStorage, removeTabStorage, writeTabStorage } from 'tl-react-bridge'

/**
 * Where the user stood in the conversations of a page, kept for the page loaded after it in the same
 * browser tab: a link in an answer loads another page of the application, on which the dock shows the
 * same conversation.
 */

/** Key of the tab's storage: the position of each conversation, by its id. */
const STORAGE_KEY = 'tl-chat-reading-positions'

/** Tells the position of one displayed conversation: `null` at its end. */
type PositionSource = () => { conversationId: string; top: number } | null

const sources = new Set<PositionSource>()

/** What the page before left, read when first asked for. */
let left: Record<string, number> | null = null

function leave(): void {
  const positions: Record<string, number> = {}
  for (const source of sources) {
    const position = source()
    if (position) positions[position.conversationId] = position.top
  }
  if (Object.keys(positions).length > 0) writeTabStorage(STORAGE_KEY, JSON.stringify(positions))
}

function positionsLeft(): Record<string, number> {
  if (left === null) {
    left = {}
    try {
      const parsed: unknown = JSON.parse(readTabStorage(STORAGE_KEY) ?? 'null')
      if (parsed && typeof parsed === 'object') left = parsed as Record<string, number>
    } catch {
      // Nothing the page before left that way.
    }
    removeTabStorage(STORAGE_KEY)
  }
  return left
}

/**
 * Leaves the position the source tells to the next page of the tab, when this one is left.
 *
 * @returns ends it, for a conversation no longer displayed.
 */
export function keepReadingPosition(source: PositionSource): () => void {
  if (sources.size === 0) window.addEventListener('pagehide', leave)
  sources.add(source)
  return () => {
    sources.delete(source)
    if (sources.size === 0) window.removeEventListener('pagehide', leave)
  }
}

/**
 * The scroll position the page before left the given conversation at, `null` for none. Answered once:
 * the conversation opened again on this page starts at its end.
 */
export function takeReadingPosition(conversationId: string | null | undefined): number | null {
  if (!conversationId) return null
  const positions = positionsLeft()
  const top = positions[conversationId]
  delete positions[conversationId]
  return typeof top === 'number' ? top : null
}

/** Forgets what the page before left, as a page loaded anew. For tests. */
export function resetReadingPositions(): void {
  left = null
}
