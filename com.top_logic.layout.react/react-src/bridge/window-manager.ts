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

/**
 * The number of the last request to focus a window this page has handled, by window ID (see
 * {@link WindowFocusEventData.focusCount}).
 */
const handledFocus: Map<string, number> = new Map();

/**
 * Command name for telling the server that a closed window was opened again. Must match
 * {@code ReactServlet#CMD_WINDOW_REOPENED}.
 */
export const CMD_WINDOW_REOPENED = 'windowReopened';

/**
 * Argument of the report of a closed window: the number of the last request to focus it this page
 * has handled. Must match {@code ReactServlet#ARG_FOCUS_COUNT}.
 */
export const ARG_FOCUS_COUNT = 'focusCount';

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

/** Convert the display options of an event to a window.open() features string. */
function buildFeatureString(event: WindowFeatures): string {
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
        notifyWindowClosed(windowId);
        forgetWindow(windowId);
      }
    }
    if (openWindows.size === 0 && pollIntervalId !== null) {
      clearInterval(pollIntervalId);
      pollIntervalId = null;
    }
  }, 2000);
}

/** Forgets a window that is closed. */
function forgetWindow(windowId: string): void {
  openWindows.delete(windowId);
  handledFocus.delete(windowId);
}

/**
 * Notify server that a window was closed by the user. The report names the last request to focus the
 * window this page has handled: with a later one on its way, the window is about to be opened again,
 * and the server keeps it. Best-effort: transport failures are only
 * logged; the server cleans up via heartbeat timeout if the notification is lost.
 */
function notifyWindowClosed(windowId: string): void {
  const contextPath = getContextPath();
  const myWindowId = getWindowName();
  void enqueueCommand(`${contextPath}/react-api/command`, {
    controlId: '',
    command: 'windowClosed',
    windowName: myWindowId,
    arguments: { windowId, [ARG_FOCUS_COUNT]: handledFocus.get(windowId) ?? 0 },
  }, BACKGROUND_COMMAND);
}

// Data types matching msgbuf-generated event shapes.
/** How the browser displays a window it opens. */
interface WindowFeatures {
  width: number;
  height: number;
  resizable: boolean;
}

export interface WindowOpenEventData extends WindowFeatures {
  targetWindowId: string;
  windowId: string;
  title: string;
}

export interface WindowCloseEventData {
  targetWindowId: string;
  windowId: string;
}

export interface WindowFocusEventData extends WindowFeatures {
  targetWindowId: string;
  windowId: string;
  /** The number of this request among those to focus the window. */
  focusCount: number;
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

/** Handle a WindowCloseEvent from SSE. */
export function handleWindowClose(event: WindowCloseEventData): void {
  // The browser finds a window by its name, which is the window ID, also one a previous load of this
  // page opened. One that is gone answers an empty window, which is closed again.
  const ref = openWindows.get(event.windowId) ?? window.open('', event.windowId);
  ref?.close();
  forgetWindow(event.windowId);
}

/**
 * Handle a WindowFocusEvent from SSE: brings the window to the front, or opens it again if it is
 * closed.
 *
 * The server asks for the focus of a window it takes to be open. The user may have closed it without
 * the server knowing yet: the poll has not found it closed, or this page was loaded again since it
 * opened the window and does not poll it. A window that is reloading is open.
 */
export function handleWindowFocus(event: WindowFocusEventData): void {
  const { windowId } = event;
  handledFocus.set(windowId, event.focusCount);

  const known = openWindows.get(windowId);
  if (known && !known.closed) {
    known.focus();
    return;
  }

  // Opening an empty address under the name of an open window answers that window and leaves its page
  // and its size alone; for a closed one the browser opens an empty window. It is asked only once,
  // because it opens no more than one window for a click of the user.
  const ref = window.open('', windowId, buildFeatureString(event));
  if (!ref) {
    forgetWindow(windowId);
    notifyWindowBlocked(windowId);
    return;
  }
  openWindows.set(windowId, ref);
  ensurePolling();
  if (showsApplication(ref)) {
    ref.focus();
  } else {
    void loadReopened(windowId, ref);
  }
}

/** Whether the given window shows a page of the application, not an empty or a foreign one. */
function showsApplication(ref: Window): boolean {
  try {
    return ref.location.href !== 'about:blank';
  } catch {
    // A page of another origin.
    return false;
  }
}

/**
 * Loads the page of a window opened again into the empty window, once the server has learned that the
 * window starts anew. A window the server does not know any more is closed.
 */
async function loadReopened(windowId: string, ref: Window): Promise<void> {
  const answer = await enqueueCommand(`${getContextPath()}/react-api/command`, {
    controlId: '',
    command: CMD_WINDOW_REOPENED,
    windowName: getWindowName(),
    arguments: { windowId },
  }, BACKGROUND_COMMAND);
  if (answer === undefined) {
    ref.close();
    forgetWindow(windowId);
    return;
  }
  ref.location.replace(windowUrl(windowId));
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
