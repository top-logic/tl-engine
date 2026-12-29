import type { ChatActions, ChatHandle, ChatState } from '../src/chat-store'

/**
 * The store of a mounted chat element, as a component test reads it: each element has a store of
 * its own, which only `useChat` holds.
 *
 * A test file records the stores of its elements with
 *
 * ```ts
 * vi.mock('./chat-store', async (original) => recordHandles(await original()))
 * ```
 *
 * and reads the store of an element by its control id with {@link storeOf}. What it reads is what
 * the element rendered last, so a test waits for the render that follows a change before it asks.
 */

/** The handle the element of each control id got from its last render. */
const HANDLES = new Map<string, ChatHandle>()

type ChatStoreModule = typeof import('../src/chat-store')

/** The module with a `useChat` that records the handle of every element it serves. */
export function recordHandles(actual: ChatStoreModule): ChatStoreModule {
  return {
    ...actual,
    useChat: (...args: Parameters<ChatStoreModule['useChat']>) => {
      const handle = actual.useChat(...args)
      HANDLES.set(args[0], handle)
      return handle
    },
  }
}

/** What a test reads of the store of an element. */
export interface ElementStore {
  getState(): ChatState
  actions: ChatActions
}

/** The store of the element of the given control, as it rendered last. */
export function storeOf(controlId: string): ElementStore {
  return {
    getState: () => {
      const handle = HANDLES.get(controlId)
      if (!handle) throw new Error(`No element of control ${controlId} has rendered.`)
      return handle.chat
    },
    get actions() {
      const handle = HANDLES.get(controlId)
      if (!handle) throw new Error(`No element of control ${controlId} has rendered.`)
      return handle.actions
    },
  }
}

/** Forgets the elements recorded so far. */
export function resetHandles(): void {
  HANDLES.clear()
}
