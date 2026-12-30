/**
 * The session storage of the browser tab: what a page leaves for the page loaded after it.
 *
 * <p>A browser may refuse the storage. Reading and writing never fails then; the next page finds
 * nothing.</p>
 */

/** The value stored under the key, `null` where there is none, `undefined` without storage. */
export function readTabStorage(key: string): string | null | undefined {
  try {
    return window.sessionStorage.getItem(key);
  } catch {
    return undefined;
  }
}

/** Stores the value under the key, where there is a storage. */
export function writeTabStorage(key: string, value: string): void {
  try {
    window.sessionStorage.setItem(key, value);
  } catch {
    // Storage refused the write: the next page does without the value.
  }
}

/** Removes the value stored under the key, where there is a storage. */
export function removeTabStorage(key: string): void {
  try {
    window.sessionStorage.removeItem(key);
  } catch {
    // No storage: there is nothing to remove.
  }
}
