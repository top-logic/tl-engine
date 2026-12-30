import React, { createContext, useContext, useSyncExternalStore } from 'react';

/**
 * The display class of the application: `compact` on a small screen, `regular` otherwise.
 *
 * <p>It is a property of the browser window, not of a component: every component of the window sees the same
 * class - the controls in the app shell, the dialogs the dialog manager shows beside the shell, and the content of
 * a portal or of the tooltip host. This module is the one place the breakpoint stands; the page reports the class
 * to the server (display-class-report.ts), and marks its root element with it for the style sheets (see
 * {@link DISPLAY_CLASS_ATTR}).</p>
 */
export type DisplayClass = 'compact' | 'regular';

/**
 * The attribute telling the style sheets the display class of what is inside an element. The page carries the class
 * of the window at its root element (see {@link initDisplayClassMark}); of several ancestors with the attribute, the
 * nearest one counts.
 */
export const DISPLAY_CLASS_ATTR = 'data-tl-display';

/** Viewport width (px) at or below which the window is `compact`. */
const COMPACT_MAX_WIDTH = 768;

const QUERY = `(max-width: ${COMPACT_MAX_WIDTH}px)`;

/** An explicit class for the components inside a {@link DisplayClassProvider}; `null` outside one. */
const DisplayClassContext = createContext<DisplayClass | null>(null);

/**
 * Gives the components inside a fixed display class instead of the one of the window, e.g. to render a component
 * in its compact form in a test or in a narrow preview. The element it renders around them tells the style sheets
 * (see {@link DISPLAY_CLASS_ATTR}) and takes no part in the layout.
 */
export function DisplayClassProvider({ value, children }: React.PropsWithChildren<{ value: DisplayClass }>) {
  return React.createElement(DisplayClassContext.Provider, { value },
    React.createElement('div', { [DISPLAY_CLASS_ATTR]: value, style: { display: 'contents' } }, children));
}

function query(): MediaQueryList | null {
  return typeof window !== 'undefined' && typeof window.matchMedia === 'function' ? window.matchMedia(QUERY) : null;
}

/**
 * Calls the given listener whenever the browser window crosses the breakpoint, until the returned function is
 * called.
 */
export function subscribeWindowDisplayClass(onChange: () => void): () => void {
  const list = query();
  if (list == null) {
    return () => {};
  }
  list.addEventListener('change', onChange);
  return () => list.removeEventListener('change', onChange);
}

/** The display class of the browser window, as it is now. */
export function windowDisplayClass(): DisplayClass {
  return query()?.matches ? 'compact' : 'regular';
}

/**
 * Marks the root element of the page with the display class of the window from now on, for the style sheets: the
 * mark is there before anything is rendered, and holds for the whole page, with and without an app shell.
 */
export function initDisplayClassMark(): void {
  const mark = () => document.documentElement.setAttribute(DISPLAY_CLASS_ATTR, windowDisplayClass());
  mark();
  subscribeWindowDisplayClass(mark);
}

/**
 * The display class the rendered component is shown in: the one of the browser window, re-rendering the component
 * when the window crosses the breakpoint, unless a {@link DisplayClassProvider} above it fixes another one.
 */
export function useDisplayClass(): DisplayClass {
  const fixed = useContext(DisplayClassContext);
  const measured = useSyncExternalStore(subscribeWindowDisplayClass, windowDisplayClass,
    () => 'regular' as DisplayClass);
  return fixed ?? measured;
}
