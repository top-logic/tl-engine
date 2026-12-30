import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

/** The parameter naming the window; spelled out to check the wire name. */
const WINDOW_PARAM = 'tl-window';

/** A window name in the form the server creates one. */
const WINDOW_ID = 'v0123456789abcdef';

/** Loads the module afresh, for a page of the application at the context path "/ctx". */
async function load(): Promise<typeof import('./window-manager')> {
  document.body.dataset.contextPath = '/ctx';
  vi.resetModules();
  return import('./window-manager');
}

describe('a window opened by the server', () => {
  afterEach(() => {
    delete document.body.dataset.contextPath;
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('is loaded under the view application with its name as parameter', async () => {
    const { windowUrl } = await load();

    expect(windowUrl(WINDOW_ID)).toBe(`/ctx/view/?${WINDOW_PARAM}=${WINDOW_ID}`);
  });

  it('is opened under that URL and with its name', async () => {
    const { handleWindowOpen } = await load();
    vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})));
    // A blocked popup: the page keeps no window it would have to poll.
    const open = vi.spyOn(window, 'open').mockReturnValue(null);

    handleWindowOpen({
      targetWindowId: 'v00000000000000ff', windowId: WINDOW_ID, width: 400, height: 300, title: 'T',
      resizable: true,
    });

    expect(open).toHaveBeenCalledOnce();
    expect(open.mock.calls[0][0]).toBe(`/ctx/view/?${WINDOW_PARAM}=${WINDOW_ID}`);
    expect(open.mock.calls[0][1]).toBe(WINDOW_ID);
  });
});

describe('a window the server asks to focus', () => {
  /** The page asking for the window. */
  const OPENER = 'v00000000000000ff';

  /** The time the browser is asked whether a window is closed after, in milliseconds. */
  const POLL_MILLIS = 2000;

  /** The commands sent. */
  let sent: Array<{ command: string; arguments: Record<string, unknown> }>;

  /** Whether the server knows the window opened again. */
  let known: boolean;

  /** The parts of a browser window the page uses. */
  interface FakeWindow {
    closed: boolean;
    focus: ReturnType<typeof vi.fn>;
    close: () => void;
    location: { href: string; replace: ReturnType<typeof vi.fn> };
  }

  function fakeWindow(href: string): FakeWindow {
    const result: FakeWindow = {
      closed: false,
      focus: vi.fn(),
      close: () => { result.closed = true; },
      location: { href, replace: vi.fn() },
    };
    return result;
  }

  /** Lets the browser answer the given window from now on. */
  function answerWindow(answer: FakeWindow | null) {
    return vi.spyOn(window, 'open').mockReturnValue(answer as unknown as Window | null);
  }

  const features = { targetWindowId: OPENER, windowId: WINDOW_ID, width: 400, height: 300, resizable: true };

  const commands = () => sent.map(({ command }) => command);

  beforeEach(() => {
    vi.useFakeTimers();
    sent = [];
    known = true;
    vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
      const body = JSON.parse(String(init?.body ?? '{}'));
      if (body.command !== undefined) {
        sent.push({ command: body.command, arguments: body.arguments });
      }
      return new Response(JSON.stringify({ success: known }), { status: known ? 200 : 400 });
    }));
    document.body.dataset.windowName = OPENER;
  });

  afterEach(() => {
    delete document.body.dataset.windowName;
    delete document.body.dataset.contextPath;
    vi.useRealTimers();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  /** A page that has opened the window. */
  async function loadWithWindow() {
    const manager = await load();
    const opened = fakeWindow('http://localhost/ctx/view/');
    answerWindow(opened);
    manager.handleWindowOpen({ ...features, title: 'T' });
    return { ...manager, opened };
  }

  it('comes to the front, without the browser being asked for it', async () => {
    const { handleWindowFocus, opened } = await loadWithWindow();
    const open = answerWindow(null);
    open.mockClear();

    handleWindowFocus({ ...features, focusCount: 1 });
    await vi.advanceTimersByTimeAsync(POLL_MILLIS);

    expect(opened.focus).toHaveBeenCalledOnce();
    expect(open).not.toHaveBeenCalled();
    expect(sent).toEqual([]);
  });

  it('is opened again if the user has closed it before the poll has found out', async () => {
    const { handleWindowFocus, windowUrl, opened } = await loadWithWindow();
    opened.closed = true;
    const again = fakeWindow('about:blank');
    const open = answerWindow(again);
    open.mockClear();

    handleWindowFocus({ ...features, focusCount: 1 });
    // The browser opens one window for a click, so it is asked once.
    expect(open).toHaveBeenCalledOnce();
    expect(open).toHaveBeenCalledWith('', WINDOW_ID, 'width=400,height=300,resizable=yes');
    expect(again.location.replace).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(POLL_MILLIS);

    expect(commands()).toEqual(['windowReopened']);
    expect(again.location.replace).toHaveBeenCalledWith(windowUrl(WINDOW_ID));

    // Closed once more, the window is reported with the request that has opened it again.
    again.closed = true;
    await vi.advanceTimersByTimeAsync(POLL_MILLIS);
    expect(sent[1]).toEqual({ command: 'windowClosed', arguments: { windowId: WINDOW_ID, focusCount: 1 } });
  });

  it('is opened again if the poll has reported it closed while the request was on its way', async () => {
    const { handleWindowFocus, opened } = await loadWithWindow();
    opened.closed = true;
    await vi.advanceTimersByTimeAsync(POLL_MILLIS);
    // The number tells the server that this page has not handled its request yet.
    expect(sent).toEqual([{ command: 'windowClosed', arguments: { windowId: WINDOW_ID, focusCount: 0 } }]);

    const again = fakeWindow('about:blank');
    answerWindow(again);
    handleWindowFocus({ ...features, focusCount: 1 });
    await vi.advanceTimersByTimeAsync(0);

    expect(commands()).toEqual(['windowClosed', 'windowReopened']);
    expect(again.location.replace).toHaveBeenCalledOnce();
  });

  it('comes to the front if an earlier load of the page has opened it', async () => {
    const { handleWindowFocus } = await load();
    const opened = fakeWindow('http://localhost/ctx/view/');
    answerWindow(opened);

    handleWindowFocus({ ...features, focusCount: 3 });
    await vi.advanceTimersByTimeAsync(0);
    expect(opened.focus).toHaveBeenCalledOnce();
    expect(sent).toEqual([]);

    // It is watched from now on.
    opened.closed = true;
    await vi.advanceTimersByTimeAsync(POLL_MILLIS);
    expect(sent).toEqual([{ command: 'windowClosed', arguments: { windowId: WINDOW_ID, focusCount: 3 } }]);
  });

  it('is opened again if an earlier load of the page has opened it and the user has closed it', async () => {
    const { handleWindowFocus } = await load();
    const again = fakeWindow('about:blank');
    answerWindow(again);

    handleWindowFocus({ ...features, focusCount: 1 });
    await vi.advanceTimersByTimeAsync(0);

    expect(commands()).toEqual(['windowReopened']);
    expect(again.location.replace).toHaveBeenCalledOnce();
  });

  it('is reported if the browser refuses to open it again', async () => {
    const { handleWindowFocus, opened } = await loadWithWindow();
    opened.closed = true;
    answerWindow(null);

    handleWindowFocus({ ...features, focusCount: 1 });
    await vi.advanceTimersByTimeAsync(POLL_MILLIS);

    expect(commands()).toEqual(['windowBlocked']);
  });

  it('is closed again if the server does not know it any more', async () => {
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const { handleWindowFocus } = await load();
    known = false;
    const again = fakeWindow('about:blank');
    answerWindow(again);

    handleWindowFocus({ ...features, focusCount: 1 });
    await vi.advanceTimersByTimeAsync(0);

    expect(again.closed).toBe(true);
    expect(again.location.replace).not.toHaveBeenCalled();
  });

  it('is not reported as closed while it reloads', async () => {
    await loadWithWindow();

    await vi.advanceTimersByTimeAsync(3 * POLL_MILLIS);

    expect(sent).toEqual([]);
  });
});

describe('the notification of an unloaded page', () => {
  /** The beacons the page sent. */
  let sendBeacon: ReturnType<typeof vi.fn>;

  /** The listeners the test registered at the window, removed after the test. */
  let windowListeners: Array<Parameters<typeof window.addEventListener>>;

  /**
   * Fresh window manager and links of the client, sharing one module state, with the notification
   * installed.
   */
  async function loadNotification() {
    const { initSelfCloseNotification } = await load();
    const ownLink = await import('./own-link');
    initSelfCloseNotification();
    return ownLink;
  }

  /** Announces the unload of the page, as the browser does. */
  function announceUnload(): void {
    window.dispatchEvent(new Event('beforeunload', { cancelable: true }));
  }

  /** Keeps the test page from following the links clicked in it. */
  function stayOnPage(event: Event): void {
    event.preventDefault();
  }

  beforeEach(() => {
    vi.useFakeTimers();
    document.body.dataset.windowName = WINDOW_ID;
    sendBeacon = vi.fn(() => true);
    (navigator as unknown as Record<string, unknown>).sendBeacon = sendBeacon;
    windowListeners = [];
    const addListener = window.addEventListener.bind(window);
    vi.spyOn(window, 'addEventListener').mockImplementation((...args: Parameters<typeof window.addEventListener>) => {
      windowListeners.push(args);
      addListener(...args);
    });
    document.addEventListener('click', stayOnPage);
  });

  afterEach(() => {
    for (const [type, listener, options] of windowListeners) {
      window.removeEventListener(type, listener, options);
    }
    document.removeEventListener('click', stayOnPage);
    delete (navigator as unknown as Record<string, unknown>).sendBeacon;
    delete document.body.dataset.windowName;
    delete document.body.dataset.contextPath;
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('is sent when the page is unloaded', async () => {
    await loadNotification();

    announceUnload();

    expect(sendBeacon).toHaveBeenCalledOnce();
    expect(sendBeacon.mock.calls[0][0]).toBe('/ctx/react-api/command');
  });

  it('is not sent for an unload announced while the client clicks a link of its own', async () => {
    const { followLink } = await loadNotification();
    // Chromium announces the unload for an address of another application within the click.
    const announce = () => announceUnload();
    document.addEventListener('click', announce);

    followLink('mailto:someone@example.com', { rel: 'noopener' });
    document.removeEventListener('click', announce);

    expect(sendBeacon).not.toHaveBeenCalled();
  });

  it('is not sent for an unload announced right after the client clicked a link of its own', async () => {
    const { followLink } = await loadNotification();

    followLink('mailto:someone@example.com', { rel: 'noopener' });
    // Firefox announces it in a task of its own, queued by the click.
    await Promise.resolve();
    announceUnload();

    expect(sendBeacon).not.toHaveBeenCalled();
  });

  it('is sent for an unload announced once the tasks queued by the click were processed', async () => {
    const { followLink, isFollowingOwnLink } = await loadNotification();

    followLink('mailto:someone@example.com', { rel: 'noopener' });
    expect(isFollowingOwnLink()).toBe(true);
    vi.advanceTimersByTime(0);
    expect(isFollowingOwnLink()).toBe(false);
    announceUnload();

    expect(sendBeacon).toHaveBeenCalledOnce();
  });

  it('is not sent before the tasks queued by the last of several links of the client were processed', async () => {
    const { followLink, isFollowingOwnLink } = await loadNotification();
    // The tasks queued after each click, run one by one by the test.
    const queued: Array<() => void> = [];
    vi.spyOn(window, 'setTimeout').mockImplementation(((task: () => void) => {
      queued.push(task);
      return 0;
    }) as unknown as typeof window.setTimeout);

    followLink('mailto:someone@example.com');
    followLink('tel:123');
    expect(queued).toHaveLength(2);
    // The tasks queued by the first click are processed, those of the second are not.
    queued[0]();
    expect(isFollowingOwnLink()).toBe(true);
    announceUnload();
    expect(sendBeacon).not.toHaveBeenCalled();

    queued[1]();
    expect(isFollowingOwnLink()).toBe(false);
    announceUnload();
    expect(sendBeacon).toHaveBeenCalledOnce();
  });
});

describe('the title of a window opened by the server', () => {
  afterEach(() => {
    delete document.body.dataset.contextPath;
    document.title = '';
  });

  it('follows the title its content announces', async () => {
    const { handleWindowTitle } = await load();
    document.title = 'Events';

    handleWindowTitle({ targetWindowId: WINDOW_ID, title: 'Summer party' });

    expect(document.title).toBe('Summer party');
  });

  it('is kept for an empty title', async () => {
    const { handleWindowTitle } = await load();
    document.title = 'Events';

    handleWindowTitle({ targetWindowId: WINDOW_ID, title: '' });

    expect(document.title).toBe('Events');
  });
});
