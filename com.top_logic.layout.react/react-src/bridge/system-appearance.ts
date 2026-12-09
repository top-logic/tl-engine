import { useSyncExternalStore } from 'react';

const QUERY = '(prefers-color-scheme: dark)';

function query(): MediaQueryList | null {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function' ? window.matchMedia(QUERY) : null;
}

function subscribe(onChange: () => void): () => void {
  const list = query();
  if (typeof list?.addEventListener !== 'function') {
    return () => {};
  }
  list.addEventListener('change', onChange);
  return () => list.removeEventListener('change', onChange);
}

/**
 * Whether the operating system prefers a dark appearance, re-rendering the component when the preference changes.
 *
 * <p>This is the preference of the operating system, not `data-tl-mode` of the page: a user who selected a dark theme
 * on a light system gets a dark page, but the system still prefers light. What follows the system - the entry
 * "System" of the theme menu names the theme it applies - reads this.</p>
 */
export function useSystemPrefersDark(): boolean {
  return useSyncExternalStore(subscribe, () => query()?.matches === true, () => false);
}
