/**
 * The message of a send the page was reloaded over (#574).
 *
 * A send is a command of a chat control, and the bridge's command channel reloads a page whose UI
 * the server no longer knows (a login or logout in another tab of the same browser, an application
 * restart) instead of answering the command. What the user typed is the one thing of theirs that
 * would be lost with the page, so the store keeps it here before it sends, and the reloaded composer
 * puts it back.
 *
 * The message waits under the key of its conversation (`ConversationSnapshot#key`): the id of a
 * stored chat, or the key of a conversation not stored yet, which survives the reload because the
 * server keeps the control tree of the window.
 */

/** Where a message the reload interrupted waits for the reloaded page, per conversation. */
const UNSENT_KEY = 'tl-chat-unsent'

function unsentKey(conversationKey: string): string {
  return `${UNSENT_KEY}:${conversationKey.trim()}`
}

/** Keeps a message the user is sending in the given conversation, for a page reloaded before it went. */
export function keepUnsent(conversationKey: string, text: string): void {
  if (!text.trim()) return
  try {
    window.sessionStorage.setItem(unsentKey(conversationKey), text)
  } catch {
    /* the message is lost with the page, as it was before */
  }
}

/** The message a reload interrupted in the given conversation, taken out of storage; `null` for none. */
export function takeUnsent(conversationKey: string): string | null {
  try {
    const key = unsentKey(conversationKey)
    const text = window.sessionStorage.getItem(key)
    if (text === null) return null
    window.sessionStorage.removeItem(key)
    return text
  } catch {
    return null
  }
}
