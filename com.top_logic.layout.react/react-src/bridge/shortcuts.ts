/**
 * Whether the overview of the keyboard shortcuts is open, and the keys it lists.
 *
 * <p>The overview opens with `?` (a binding of the {@link globalScope global scope}, see
 * shortcuts-overview.tsx), from the user menu (the event ShowShortcutsEvent of the SSE stream, see
 * sse-client.ts), and by {@link showShortcuts}. It lists the keys in force when it opened
 * ({@link activeShortcuts}), before its own scope takes the keys.</p>
 */
import { activeShortcuts, type ShortcutGroup } from './keyboard-dispatcher';

/** The keys the open overview lists, `null` while it is closed. */
let _groups: readonly ShortcutGroup[] | null = null;

/** Listeners called when the overview opens or closes. */
const _listeners = new Set<() => void>();

function notify(): void {
  for (const listener of _listeners) {
    listener();
  }
}

/** Calls the given listener when the overview opens or closes; returns the unsubscribe function. */
export function subscribeShortcuts(listener: () => void): () => void {
  _listeners.add(listener);
  return () => _listeners.delete(listener);
}

/** The keys the open overview lists, `null` while it is closed. */
export function shownShortcuts(): readonly ShortcutGroup[] | null {
  return _groups;
}

/**
 * Opens the overview of the keyboard shortcuts with the keys in force now. While it is open, it
 * stays as it is.
 */
export function showShortcuts(): void {
  if (_groups !== null) {
    return;
  }
  _groups = activeShortcuts();
  notify();
}

/** Closes the overview of the keyboard shortcuts. */
export function closeShortcuts(): void {
  if (_groups === null) {
    return;
  }
  _groups = null;
  notify();
}
