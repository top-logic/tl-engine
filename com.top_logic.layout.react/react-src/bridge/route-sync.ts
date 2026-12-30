/**
 * Client-side route synchronization: keeps the browser history and the server-side display on the
 * same page.
 *
 * <p>A navigation on the server arrives as a RouteChangeEvent and is written to the history as a
 * new entry or as a replacement of the current one. A move the browser makes by itself (the back
 * and forward buttons, an address the user types) arrives as a {@code popstate} and is reported to
 * the server with the {@link CMD_NAVIGATE_TO_ROUTE} command; the display may refuse it, e.g. over
 * a form holding unsaved changes, and the command's answer says so.</p>
 *
 * <p>To answer a refusal the browser is taken back to the entry the display belongs to, which
 * requires knowing where that entry is: every entry this module writes therefore carries its
 * position in {@code history.state} under {@link NAV_STATE_KEY}, stamped with the id of the page
 * load that wrote it. {@link _displayPos} is the position of the entry the display belongs to, so
 * a refused move is undone by going back the distance between the two - a move within the history,
 * which leaves every entry as it is. The distance to an entry without such a position - one an
 * earlier page load wrote, or the browser itself for a changed fragment - is asked of the browser
 * (see {@link distanceTo}). Only an entry the browser does not know the distance of either is
 * corrected by writing the display's address into it.</p>
 *
 * <p>The refused move is remembered, and a RouteResumeEvent - sent once the user has said what is
 * to become of the unsaved changes - makes it again, in the direction the user pressed. The move
 * is reported like any other, so the display takes up the URL it leads to and the entry the user
 * came from stays where it is, reachable by the button that leads back to it.</p>
 *
 * <p>A move to an entry of an earlier page load, or to an address the user types, is no
 * {@code popstate}: the browser loads the page of that entry. The server refuses such a move by
 * rendering the page that is kept, with {@link REFUSED_LOAD_ATTR} on its {@code <body>}. The browser
 * is then taken back in the same way, which loads the kept page once more, in the entry it belongs
 * to. What has to outlive these loads - which entry the display belongs to, and the refused move -
 * is kept in the storage of the tab.</p>
 *
 * <p>A step within the page - a jump to a section of a long text - is a history entry of its own as
 * well, written by {@link pushLocalStep} with the address of the page. A move between such entries
 * of the displayed page is not reported to the server, which has nothing to show differently: the
 * entry the browser arrives at shows itself again, e.g. by scrolling to where the reader was.</p>
 *
 * <p>An entry point other than the default view is a page of its own, whose view file leads every
 * URL of it. A move to an entry of another page is not reported to the server, whose display
 * belongs to the page loaded: the browser loads the page of that entry instead.</p>
 *
 * <p>A RouteChangeEvent also carries the title of the page its URL names, which becomes the title
 * of the document once the history is written, so that the entry is recorded under the title of
 * its page. A change of the title alone arrives with the URL the browser shows already, as a
 * replacement.</p>
 *
 * <p>A page another servlet of the application answered its request with - its {@code <body>}
 * carries {@link FIXED_URL_ATTR} - is shown under the URL of that servlet, which is not one of the
 * view application. Such a page leaves the address bar and the history unchanged: a reload asks
 * that servlet again.</p>
 */

import { enqueueCommand, leavePageWhenAnswered, type CommandResponse } from './command-channel';
import { getContextPath, getWindowName, withoutWindowParam } from './page-context';
import { leavePageInHistory } from './page-leave';
import { readTabStorage, removeTabStorage, writeTabStorage } from './tab-storage';

export interface RouteChangeEventData {
  url: string;
  replace: boolean;
  /** The title of the page the URL names, empty where the display names none. */
  title?: string;
}

export interface RouteResumeEventData {
  url: string;
  /** Whether the URL is reached by loading its page instead of reporting it to the display. */
  load?: boolean;
}

/**
 * Name of the command reporting a URL the browser moved to by itself. Must match
 * {@code ReactServlet#CMD_NAVIGATE_TO_ROUTE}.
 */
const CMD_NAVIGATE_TO_ROUTE = 'navigateToRoute';

/**
 * Name of the {@link CMD_NAVIGATE_TO_ROUTE} argument holding the URL to adopt. Must match
 * {@code ReactServlet#ARG_URL}.
 */
const ARG_URL = 'url';

/**
 * Name of the {@link CMD_NAVIGATE_TO_ROUTE} answer field that is set when the display does not
 * take up the URL. Must match {@code RouteRefusal.refused} in {@code answer.proto}.
 */
const FIELD_REFUSED = 'refused';

/**
 * Name of the {@link CMD_NAVIGATE_TO_ROUTE} answer field holding the URL of the page the display
 * is left on. Must match {@code RouteRefusal.currentUrl} in {@code answer.proto}.
 */
const FIELD_CURRENT_URL = 'currentUrl';

/**
 * The ending by which the leading segments of an address name a view file. Must match
 * {@code ViewServlet#VIEW_FILE_SUFFIX}.
 */
const VIEW_FILE_SUFFIX = '.view.xml';

/**
 * Attribute of the page body marking a page shown under a URL that is not one of the view
 * application. Must match {@code ViewServlet#FIXED_URL_ATTR}.
 */
export const FIXED_URL_ATTR = 'data-fixed-url';

/**
 * Attribute of the page body marking a page the display kept although another URL was loaded; its
 * value is the URL refused, relative to the view base. Must match
 * {@code ViewServlet#REFUSED_LOAD_ATTR}.
 */
export const REFUSED_LOAD_ATTR = 'data-refused-load';

/** Tab storage key holding the browser's key of the history entry the display belongs to. */
const DISPLAY_ENTRY_KEY = 'tlDisplayEntry';

/** Tab storage key holding the {@link StoredMove move the display refused last}. */
const REFUSED_MOVE_KEY = 'tlRefusedMove';

/** Key under which a history entry carries its {@link NavState}. */
const NAV_STATE_KEY = 'tlNav';

/** The bookkeeping a history entry written by this module carries. */
interface NavState {
  /** The page load that wrote the entry, identifying the positions it can be compared with. */
  load: string;
  /** The position of the entry within the entries written by that page load. */
  pos: number;
}

let _initialized = false;

/**
 * Whether the page keeps the browser history in step with the display: initialized, and shown
 * under a URL of its own rather than under the {@link FIXED_URL_ATTR fixed URL} of another servlet.
 */
let _historySynced = false;

/**
 * Identifies the current page load, so that an entry left in the history by an earlier load of
 * this window is recognized as one whose position says nothing about the current entries.
 */
const _loadId = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 10)}`;

/** The position of the history entry the display belongs to. */
let _displayPos = 0;

/**
 * The browser's key of the history entry the display belongs to, {@code null} where the browser
 * names none.
 */
let _displayKey: string | null = null;

/**
 * The address to restore in the entry a {@code history.go} is currently travelling to, set while
 * that move is in flight and read by the {@code popstate} it causes.
 */
let _restoredUrl: string | null = null;

/** A move the display refused, kept until it is resumed or a move of the user's replaces it. */
interface RefusedMove {
  /** The URL the move leads to. */
  url: string;
  /**
   * The distance from the display's entry to the one the move leads to, or {@code null} for a move
   * to an entry whose place in this load's history is unknown.
   */
  delta: number | null;
}

/** A {@link RefusedMove} as it is kept for the page loaded next, which counts positions anew. */
interface StoredMove {
  /** The URL the move leads to. */
  url: string;
  /** The browser's key of the entry the move leads to. */
  to: string;
  /** The browser's key of the display's entry, from which the move is made. */
  from: string;
}

/** The part of the browser's Navigation API that tells where in the history an entry is. */
interface BrowserHistory {
  currentEntry: BrowserEntry | null;
  entries(): BrowserEntry[];
}

/** An entry of the {@link BrowserHistory}. */
interface BrowserEntry {
  /** Identifies the entry, also after its page was loaded again. */
  key: string;
  index: number;
}

/** The move the display refused last, or {@code null} if none is waiting to be resumed. */
let _refusedMove: RefusedMove | null = null;

/** A history entry written by {@link pushLocalStep}, or the one such a step was taken from. */
interface LocalStep {
  /** The address of the entry. */
  url: string;
  /** Shows the state of the page the entry stands for. */
  show: () => void;
}

/** The entries within the displayed page that show themselves again, by position. */
const _localSteps = new Map<number, LocalStep>();

/** The address of the history entry the display belongs to. */
let _displayUrl = '';

/**
 * The view file of the page the display belongs to, as {@link viewFileOf} determines it; empty for
 * the default view.
 */
let _pageViewFile = '';

/**
 * The title the document was loaded with, shown while the display names no title of its own.
 * {@code null} until route synchronization is initialized.
 */
let _loadedTitle: string | null = null;

/**
 * Write a step within the displayed page to the history, e.g. a jump to a section of a long text.
 *
 * <p>The new entry has the address of the page. Going back to the entry the step was taken from
 * calls {@code leave}, going forward to the step again calls {@code arrive}; neither move is
 * reported to the server. A navigation of the display drops the steps beyond the entry it starts
 * from, as the browser drops those entries.</p>
 *
 * @param leave
 *        Shows the page as it was before the step, e.g. by restoring the scroll position.
 * @param arrive
 *        Shows the page as the step leaves it, e.g. by scrolling to the section jumped to.
 */
export function pushLocalStep(leave: () => void, arrive: () => void): void {
  if (!_historySynced) {
    arrive();
    return;
  }
  dropStepsBeyond(_displayPos);
  setRefusedMove(null);
  const url = window.location.pathname + window.location.search;
  _localSteps.set(_displayPos, { url, show: leave });
  const pos = _displayPos + 1;
  history.pushState(navState(pos), '', url);
  setDisplayEntry(pos, currentEntryKey());
  _displayUrl = url;
  _localSteps.set(pos, { url, show: arrive });
  arrive();
}

/** Forget the local steps at positions after the given one. */
function dropStepsBeyond(pos: number): void {
  for (const key of [..._localSteps.keys()]) {
    if (key > pos) {
      _localSteps.delete(key);
    }
  }
}

/**
 * Initialize route synchronization. Called once during bridge initialization.
 */
export function initRouteSync(): void {
  if (_initialized) return;
  _initialized = true;
  _loadedTitle = document.title;
  if (document.body.hasAttribute(FIXED_URL_ATTR)) {
    // The URL is the one of the servlet the page was forwarded from: neither it nor the history is
    // the page's to write.
    return;
  }
  _historySynced = true;

  window.addEventListener('popstate', (event: PopStateEvent) => {
    if (_restoredUrl !== null) {
      // The move back to the display's own entry has arrived; the browser is where the display is.
      finishRestore();
      return;
    }
    // A move of the user's own supersedes the one that was refused: it is the display's answer to
    // the unsaved changes that is awaited now, not a resume of a move the user has moved on from.
    setRefusedMove(null);
    const route = extractRoutePath() + window.location.search;
    if (leavesPage(route)) {
      // The entry belongs to another page: the server displays the page it was loaded for, so the
      // one the entry names is loaded.
      window.location.reload();
      return;
    }
    const target = readNavState(event.state) ?? locateCurrentEntry();
    const url = window.location.pathname + window.location.search;
    const step = target !== null ? _localSteps.get(target.pos) : undefined;
    if (step !== undefined && step.url === url && url === _displayUrl) {
      // A step within the displayed page: the page shows it itself.
      setDisplayEntry(target!.pos, currentEntryKey());
      step.show();
      return;
    }
    void sendRouteCommand(route, target);
  });

  initHistoryState();
}

/**
 * Handle RouteChangeEvent from server.
 */
export function handleRouteChangeEvent(event: RouteChangeEventData): void {
  const fullUrl = getViewBasePath() + event.url;
  if (event.replace) {
    history.replaceState(navState(_displayPos), '', fullUrl);
  } else {
    // A navigation of the display leaves the entries beyond it behind, the refused move's target
    // among them.
    setRefusedMove(null);
    dropStepsBeyond(_displayPos);
    const pos = _displayPos + 1;
    history.pushState(navState(pos), '', fullUrl);
    setDisplayEntry(pos, currentEntryKey());
  }
  _displayUrl = fullUrl;
  _pageViewFile = viewFileOf(event.url);
  // After the history is written: the browser records the title with the entry that is current.
  applyTitle(event.title);
}

/**
 * Show the given page title as the title of the document; an empty one restores the title the
 * document was loaded with.
 */
function applyTitle(title: string | undefined): void {
  if (title === undefined) return;
  if (title !== '') {
    document.title = title;
  } else if (_loadedTitle !== null) {
    document.title = _loadedTitle;
  }
}

/**
 * Handle RouteResumeEvent from server: make the refused move again, now that the unsaved changes
 * that stood in its way are resolved.
 *
 * <p>Travelling the remembered distance is what keeps the history as the user left it: the entry
 * the move leads to is the one they pressed for, and the entry they came from stays ahead of it.
 * The {@code popstate} this causes reports the move like any other, which is what takes the
 * display to the URL. A move whose entry this page load does not know - or one the user has
 * meanwhile moved on from - is made as a navigation to the URL instead, which is the best a page
 * can do for an entry it cannot travel to. A URL the display cannot take up, because it replaces
 * the display, is navigated to by loading its page.</p>
 */
export function handleRouteResumeEvent(event: RouteResumeEventData): void {
  const move = _refusedMove;
  setRefusedMove(null);
  if (move !== null && move.url === event.url && move.delta !== null && move.delta !== 0) {
    history.go(move.delta);
    return;
  }
  if (event.load) {
    leavePageWhenAnswered(getViewBasePath() + event.url);
    return;
  }
  // The entry is written here rather than travelled to, and reported like the move to it would be:
  // the command records it as the display's and answers a refusal of it as it does any other.
  const state = navState(_displayPos + 1);
  history.pushState(state, '', getViewBasePath() + event.url);
  void sendRouteCommand(event.url, state[NAV_STATE_KEY]);
}

/**
 * Report a URL the browser moved to by itself to the server, and act on its answer.
 *
 * <p>Dispatched through the strict FIFO command channel so navigation cannot overtake (or be
 * overtaken by) in-flight control commands. The entry moved to is the one the display belongs to
 * while the command is under way - the display adopting the URL reports the address it arrives at
 * as a replacement, which is written into that entry. A refusal takes both the bookkeeping and
 * the browser back to the entry the display is left on.</p>
 *
 * @param target
 *        The bookkeeping of the history entry the browser moved to, or {@code null} if its place
 *        in the history is unknown.
 */
async function sendRouteCommand(url: string, target: NavState | null): Promise<void> {
  const contextPath = getContextPath();
  const windowName = getWindowName();
  const displayPosBefore = _displayPos;
  const displayKeyBefore = _displayKey;
  setDisplayEntry(target !== null ? target.pos : _displayPos, currentEntryKey());
  const answer: CommandResponse | undefined = await enqueueCommand(`${contextPath}/react-api/command`, {
    controlId: '',
    command: CMD_NAVIGATE_TO_ROUTE,
    windowName,
    arguments: { [ARG_URL]: url },
  });

  if (answer?.[FIELD_REFUSED] === true) {
    setDisplayEntry(displayPosBefore, displayKeyBefore);
    restoreDisplayEntry(url, target, String(answer[FIELD_CURRENT_URL] ?? ''));
  } else {
    _displayUrl = getViewBasePath() + url;
    // An entry written as a step within its page shows that step, once the display is on the page.
    const step = target !== null ? _localSteps.get(target.pos) : undefined;
    if (step !== undefined && step.url === _displayUrl) {
      step.show();
    }
  }
}

/**
 * Take the browser back to the entry the display belongs to, after the display refused the URL of
 * the entry it moved to.
 *
 * <p>Going the distance between the two entries leaves both of them as they are, so the entries
 * the move skipped over stay reachable. An entry whose place in the history is unknown is given the
 * display's address, which is the best that can be done for it.</p>
 *
 * <p>The move is remembered, so that it can be made again once the user has answered about the
 * unsaved changes that refused it.</p>
 *
 * @param url
 *        The URL the refused move leads to.
 * @param currentUrl
 *        The URL of the page the display is left on, relative to the view base.
 */
function restoreDisplayEntry(url: string, target: NavState | null, currentUrl: string): void {
  const fullUrl = getViewBasePath() + currentUrl;
  if (target === null) {
    setRefusedMove({ url, delta: null });
    history.replaceState(navState(_displayPos), '', fullUrl);
    return;
  }
  // The direction the user pressed, which is what resuming the move travels again.
  setRefusedMove({ url, delta: target.pos - _displayPos });
  const delta = _displayPos - target.pos;
  if (delta === 0) {
    // The browser is on the display's own entry already; nothing was left behind to come back to.
    return;
  }
  _restoredUrl = fullUrl;
  history.go(delta);
}

/**
 * Complete the move back to the display's entry: that entry holds the address the display composes
 * unless the server has meanwhile composed a different one, in which case it is written into it.
 */
function finishRestore(): void {
  const fullUrl = _restoredUrl;
  _restoredUrl = null;
  if (fullUrl === null) return;
  if (window.location.pathname + window.location.search !== fullUrl) {
    history.replaceState(navState(_displayPos), '', fullUrl);
  }
}

/** Record the history entry the display belongs to, also for the page loaded next. */
function setDisplayEntry(pos: number, key: string | null): void {
  _displayPos = pos;
  _displayKey = key;
  if (key !== null) {
    writeTabStorage(DISPLAY_ENTRY_KEY, key);
  } else {
    removeTabStorage(DISPLAY_ENTRY_KEY);
  }
}

/**
 * Remember the move the display refused, also for the page loaded next; {@code null} forgets it.
 *
 * <p>Called for a refused move while the browser is on the entry the move leads to.</p>
 */
function setRefusedMove(move: RefusedMove | null): void {
  _refusedMove = move;
  const to = currentEntryKey();
  if (move !== null && move.delta !== null && to !== null && _displayKey !== null) {
    const stored: StoredMove = { url: move.url, to, from: _displayKey };
    writeTabStorage(REFUSED_MOVE_KEY, JSON.stringify(stored));
  } else {
    removeTabStorage(REFUSED_MOVE_KEY);
  }
}

/**
 * Take up the refused move an earlier page load remembered, if this page is loaded in the entry
 * the move was made from: the question about the unsaved changes is still open there.
 */
function restoreRefusedMove(): void {
  const json = readTabStorage(REFUSED_MOVE_KEY);
  if (!json) return;
  const stored = JSON.parse(json) as StoredMove;
  const delta = stored.from === _displayKey ? distanceTo(stored.to) : null;
  if (delta !== null) {
    _refusedMove = { url: stored.url, delta };
  } else {
    setRefusedMove(null);
  }
}

/** The history as the browser describes it, {@code null} for a browser that does not. */
function browserHistory(): BrowserHistory | null {
  return (window as { navigation?: BrowserHistory }).navigation ?? null;
}

/** The browser's key of the current history entry, {@code null} where it names none. */
function currentEntryKey(): string | null {
  return browserHistory()?.currentEntry?.key ?? null;
}

/**
 * The distance from the current history entry to the one with the given key, as
 * {@code history.go} takes it.
 *
 * @returns {@code null} where the browser cannot tell - it does not describe its history, the entry
 *          is gone, or a page of another site lies between the two.
 */
function distanceTo(key: string | null | undefined): number | null {
  const browser = browserHistory();
  const current = browser?.currentEntry;
  if (!key || !browser || !current) return null;
  const entry = browser.entries().find(candidate => candidate.key === key);
  return entry === undefined ? null : entry.index - current.index;
}

/**
 * The bookkeeping of the current history entry where the entry carries none itself, from its
 * distance to the display's entry; {@code null} where that is unknown.
 */
function locateCurrentEntry(): NavState | null {
  const distance = distanceTo(_displayKey);
  return distance === null ? null : { load: _loadId, pos: _displayPos - distance };
}

/** The {@code history.state} value marking an entry of this page load at the given position. */
function navState(pos: number): Record<string, NavState> {
  return { [NAV_STATE_KEY]: { load: _loadId, pos } };
}

/**
 * The bookkeeping carried by a history entry, or {@code null} if the entry carries none of this
 * page load's.
 */
function readNavState(state: unknown): NavState | null {
  if (typeof state !== 'object' || state === null) return null;
  const nav = (state as Record<string, unknown>)[NAV_STATE_KEY];
  if (typeof nav !== 'object' || nav === null) return null;
  const candidate = nav as Partial<NavState>;
  if (candidate.load !== _loadId || typeof candidate.pos !== 'number') return null;
  return { load: candidate.load, pos: candidate.pos };
}

/**
 * Take up the entry the page was loaded into as the display's first one, removing the
 * query parameter naming the window from the visible URL (see {@link withoutWindowParam}).
 *
 * <p>Loaded URL: /contextPath/view/property/42?tl-window=v0123456789abcdef, visible URL:
 * /contextPath/view/property/42. The other query parameters and the fragment stay. The entry is
 * rewritten in either case, so that it carries the position every further entry is counted from.</p>
 *
 * <p>A load the display refused (see {@link REFUSED_LOAD_ATTR}) leaves the entry as it is and takes
 * the browser back to the display's entry, whose place the page before has left in the storage of
 * the tab. Where that place is unknown, or the entry is the display's own, the page stays and the
 * server corrects the address of the entry.</p>
 */
function initHistoryState(): void {
  _displayUrl = window.location.pathname + withoutWindowParam(window.location.search);
  history.replaceState(navState(0), '', _displayUrl + window.location.hash);
  _pageViewFile = viewFileOf(extractRoutePath());

  const refusedUrl = document.body.getAttribute(REFUSED_LOAD_ATTR);
  if (refusedUrl !== null) {
    const displayKey = readTabStorage(DISPLAY_ENTRY_KEY) ?? null;
    const delta = distanceTo(displayKey);
    if (delta !== null && delta !== 0) {
      // The display is not on the entry the browser loaded, but still on the one it came from.
      setDisplayEntry(delta, displayKey);
      setRefusedMove({ url: refusedUrl, delta: -delta });
      leavePageInHistory(delta);
      return;
    }
  }
  setDisplayEntry(0, currentEntryKey());
  restoreRefusedMove();
}

/**
 * Whether the given address names another page than the one the display belongs to.
 *
 * @param route
 *        An address relative to the view base path, as {@link extractRoutePath} answers it.
 */
function leavesPage(route: string): boolean {
  return viewFileOf(route) !== _pageViewFile;
}

/**
 * The view file naming the page of the given address, empty where the address names the default
 * view by its routes alone.
 *
 * <p>The view file is the leading part of the path that ends in {@link VIEW_FILE_SUFFIX}, followed
 * by the end of the path or by the route inside the page; it may consist of several segments.</p>
 *
 * @param route
 *        An address relative to the view base path, with or without its query.
 */
function viewFileOf(route: string): string {
  const queryStart = route.indexOf('?');
  const pathEnd = queryStart < 0 ? route.length : queryStart;
  let suffix = route.indexOf(VIEW_FILE_SUFFIX);
  while (suffix >= 0) {
    const fileEnd = suffix + VIEW_FILE_SUFFIX.length;
    if (fileEnd > pathEnd) break;
    if (fileEnd === pathEnd || route.charAt(fileEnd) === '/') {
      return route.substring(0, fileEnd);
    }
    // Only a segment ending in the suffix names a file.
    suffix = route.indexOf(VIEW_FILE_SUFFIX, suffix + 1);
  }
  return '';
}

/**
 * Extract the route path from the current URL (without base path).
 * The path is the route alone: the window name travels in the query, see {@link withoutWindowParam}.
 */
function extractRoutePath(): string {
  const path = window.location.pathname;
  const basePath = getViewBasePath();
  return path.substring(basePath.length);
}

/**
 * Get the base path for views (up to and including /view/).
 * The visible URL is /contextPath/view/routeSegments...
 */
function getViewBasePath(): string {
  const path = window.location.pathname;
  const viewIdx = path.indexOf('/view/');
  if (viewIdx >= 0) {
    return path.substring(0, viewIdx + 6); // includes trailing /
  }
  return '/';
}
