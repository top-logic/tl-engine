import { useSyncExternalStore } from 'react';

/**
 * A device whose only pointer is a finger, as the style sheets of the design system ask for it where they give touch
 * targets their size.
 */
const QUERY = '(hover: none) and (pointer: coarse)';

function query(): MediaQueryList | null {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function' ? window.matchMedia(QUERY) : null;
}

function subscribe(onChange: () => void): () => void {
  const list = query();
  if (list == null) {
    return () => {};
  }
  list.addEventListener('change', onChange);
  return () => list.removeEventListener('change', onChange);
}

const isTouchOnly = (): boolean => query()?.matches === true;

/**
 * Whether the only pointer of the device is a finger, for a control that computes with a length the design system
 * gives a touch target (`--tl-size-touch-target`) on such a device only. Renders the component again when it changes,
 * e.g. when a mouse is connected.
 */
export function useTouchOnly(): boolean {
  return useSyncExternalStore(subscribe, isTouchOnly, () => false);
}
