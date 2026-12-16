/**
 * Manages browser windows opened via server SSE events.
 *
 * Listens for WindowOpenEvent, WindowCloseEvent, WindowFocusEvent from the SSE stream.
 * Only acts on events where targetWindowId matches the current page's window name.
 */

import { BACKGROUND_COMMAND, enqueueCommand } from './command-channel';
import { isFollowingOwnLink } from './own-link';
import { getContextPath, getWindowName, WINDOW_PARAM } from './page-context';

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

/** Handle a WindowCloseEvent from SSE. */
export function handleWindowClose(event: WindowCloseEventData): void {
  const ref = openWindows.get(event.windowId);
  if (ref) {
    ref.close();
    openWindows.delete(event.windowId);
  }
}

/** Handle a WindowFocusEvent from SSE. */
export function handleWindowFocus(event: WindowFocusEventData): void {
  const ref = openWindows.get(event.windowId);
  if (ref && !ref.closed) {
    ref.focus();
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
