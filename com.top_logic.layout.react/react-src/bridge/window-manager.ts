/**
 * Manages browser windows opened via server SSE events.
 *
 * Listens for WindowOpenEvent, WindowCloseEvent, WindowFocusEvent, WindowTitleEvent from the SSE stream.
 * Only acts on events where targetWindowId matches the current page's window name.
 */

import { BACKGROUND_COMMAND, enqueueCommand } from './command-channel';
import { isFollowingOwnLink } from './own-link';
import { getContextPath, getWindowName, WINDOW_PARAM } from './page-context';
import { closesWithOpener } from './page-leave';

/** Registry of windows opened from this page. */
const openWindows: Map<string, Window> = new Map();

/** Interval ID for polling closed windows. */
let pollIntervalId: ReturnType<typeof setInterval> | null = null;

/**
 * The token the server issued for this page, or undefined for a page that carries none.
 *
 * Reported with the unload notification, so that the server can tell the unload of the page it
 * displays from the late unload of a page a reload has already replaced.
 */
function getPageLoad(): string | undefined {
  return document.body.dataset.pageLoad;
}

/** Convert WindowOpenEvent options to window.open() features string. */
function buildFeatureString(event: WindowOpenEventData): string {
  const parts: string[] = [];
  if (event.width > 0) parts.push(`width=${event.width}`);
  if (event.height > 0) parts.push(`height=${event.height}`);
  parts.push(`resizable=${event.resizable ? 'yes' : 'no'}`);
  return parts.join(',');
}

/** Start polling for user-closed windows if not already running. */
function ensurePolling(): void {
  if (pollIntervalId !== null) return;
  pollIntervalId = setInterval(() => {
    for (const [windowId, ref] of openWindows) {
      if (ref.closed) {
        openWindows.delete(windowId);
        notifyWindowClosed(windowId);
      }
    }
    if (openWindows.size === 0 && pollIntervalId !== null) {
      clearInterval(pollIntervalId);
      pollIntervalId = null;
    }
  }, 2000);
}

/**
 * Notify server that a window was closed by the user. Best-effort: transport failures are only
 * logged; the server cleans up via heartbeat timeout if the notification is lost.
 */
function notifyWindowClosed(windowId: string): void {
  const contextPath = getContextPath();
  const myWindowId = getWindowName();
  void enqueueCommand(`${contextPath}/react-api/command`, {
    controlId: '',
    command: 'windowClosed',
    windowName: myWindowId,
    arguments: { windowId },
  }, BACKGROUND_COMMAND);
}

// Data types matching msgbuf-generated event shapes.
export interface WindowOpenEventData {
  targetWindowId: string;
  windowId: string;
  width: number;
  height: number;
  title: string;
  resizable: boolean;
}

export interface WindowCloseEventData {
  targetWindowId: string;
  windowId: string;
}

export interface WindowFocusEventData {
  targetWindowId: string;
  windowId: string;
}

export interface WindowTitleEventData {
  targetWindowId: string;
  title: string;
}

/**
 * The URL a window opened by the server is loaded under: the view application, with the window
 * name passed as {@link WINDOW_PARAM}, so that the page is rendered for the window the server
 * prepared.
 *
 * @param windowId The name of the window to open.
 */
export function windowUrl(windowId: string): string {
  return `${getContextPath()}/view/?${WINDOW_PARAM}=${encodeURIComponent(windowId)}`;
}

/** Handle a WindowOpenEvent from SSE. */
export function handleWindowOpen(event: WindowOpenEventData): void {
  const url = windowUrl(event.windowId);
  const ref = window.open(url, event.windowId, buildFeatureString(event));

  if (ref) {
    openWindows.set(event.windowId, ref);
    ensurePolling();
  } else {
    // Popup was blocked.
    notifyWindowBlocked(event.windowId);
  }
}

/**
 * The handle to a window this page opened, also one a previous load of this page opened: the
 * browser finds a window by its name, which is the window ID. Only a window that is still open
 * is answered; asking the browser for one that is gone would open an empty one, which is closed
 * again.
 */
function windowRef(windowId: string): Window | undefined {
  const known = openWindows.get(windowId);
  if (known && !known.closed) {
    return known;
  }
  openWindows.delete(windowId);
  // Opening an empty address under the name of an open window answers that window and leaves its
  // page alone. Without a click of the user the browser may refuse.
  const found = window.open('', windowId);
  if (!found) {
    return undefined;
  }
  let empty: boolean;
  try {
    empty = found.location.href === 'about:blank';
  } catch {
    // A page of another origin: not a window of the application.
    empty = true;
  }
  if (empty) {
    found.close();
    return undefined;
  }
  openWindows.set(windowId, found);
  ensurePolling();
  return found;
}

/** Handle a WindowCloseEvent from SSE. */
export function handleWindowClose(event: WindowCloseEventData): void {
  const ref = windowRef(event.windowId);
  if (ref) {
    ref.close();
  }
  openWindows.delete(event.windowId);
}

/** Handle a WindowFocusEvent from SSE. */
export function handleWindowFocus(event: WindowFocusEventData): void {
  const ref = windowRef(event.windowId);
  if (ref) {
    ref.focus();
  }
}

/** Handle a WindowTitleEvent from SSE: the window shows a new title. */
export function handleWindowTitle(event: WindowTitleEventData): void {
  if (event.title) {
    document.title = event.title;
  }
}

/** Notify server that a popup was blocked. Best-effort: transport failures are only logged. */
function notifyWindowBlocked(windowId: string): void {
  const contextPath = getContextPath();
  const myWindowId = getWindowName();
  void enqueueCommand(`${contextPath}/react-api/command`, {
    controlId: '',
    command: 'windowBlocked',
    windowName: myWindowId,
    arguments: { windowId },
  }, BACKGROUND_COMMAND);
}

/**
 * Send a self-close notification on page unload.
 * Handles the case where the opener has closed and nobody is polling this window.
 *
 * `beforeunload` cannot tell a reload from a close, so the notification is marked as an unload:
 * the server then keeps the window's state for a grace period instead of tearing it down, and a
 * reload arriving within that period keeps its control tree. A window that really went away is
 * collected once the grace period has passed.
 *
 * An unload announced while the client follows a link of its own ({@link isFollowingOwnLink}) sends
 * nothing: the address went to another application, and the page stays.
 */
export function initSelfCloseNotification(): void {
  if (closesWithOpener()) {
    // A page showing a part of its opener goes away with it.
    setInterval(() => {
      if (!window.opener || (window.opener as Window).closed) {
        window.close();
      }
    }, 2000);
  }

  window.addEventListener('beforeunload', () => {
    if (isFollowingOwnLink()) return;

    const contextPath = getContextPath();
    const myWindowId = getWindowName();
    if (!myWindowId) return;

    // Use sendBeacon for reliability during unload.
    // Wrap in Blob with application/json Content-Type since sendBeacon with
    // a plain string sends text/plain, which may not be parsed correctly.
    const payload = JSON.stringify({
      controlId: '',
      command: 'windowClosed',
      windowName: myWindowId,
      arguments: { windowId: myWindowId, unload: true, pageLoad: getPageLoad() },
    });
    const blob = new Blob([payload], { type: 'application/json' });
    navigator.sendBeacon(`${contextPath}/react-api/command`, blob);
  });
}
