import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

/** The answer the server gives to a command for a page it no longer knows. */
const STALE_ANSWER = { status: 409, body: JSON.stringify({ errorCode: 'stale-ui' }) };

/** The answer the server gives to a command for a control that is no longer displayed. */
const GONE_ANSWER = {
  status: 404,
  body: JSON.stringify({ success: false, errorCode: 'control-gone', error: 'Control not found: c1' }),
};

/** A command as a control sends it. */
const PAYLOAD = { controlId: 'c1', command: 'click', windowName: 'v1a2b', arguments: {} };

const COMMAND_URL = '/ctx/react-api/command';

const realLocation = window.location;

/** The navigation methods of the stand-in for {@code window.location}. */
let nav: { reload: ReturnType<typeof vi.fn>; assign: ReturnType<typeof vi.fn>; replace: ReturnType<typeof vi.fn> };

/** Lets the page stand at the given address, with navigation methods that only record calls. */
function standAt(url: string): void {
  const parsed = new URL(url, 'http://localhost');
  nav = { reload: vi.fn(), assign: vi.fn(), replace: vi.fn() };
  Object.defineProperty(window, 'location', {
    configurable: true,
    value: { origin: parsed.origin, pathname: parsed.pathname, search: parsed.search, hash: parsed.hash, href: parsed.href, ...nav },
  });
}

/** An answer of the command endpoint, to be released by the test. */
function deferredAnswer(): { promise: Promise<Response>; answer: (status: number, body: string) => void } {
  let answer!: (status: number, body: string) => void;
  const promise = new Promise<Response>((resolve) => {
    answer = (status, body) => resolve(new Response(body, { status }));
  });
  return { promise, answer };
}

/** The page transition listeners the modules loaded by the current test put on the window. */
const transitionListeners: Array<[string, EventListenerOrEventListenerObject]> = [];

/**
 * Fresh module state per test: the leaving state of one test must not leak into the next, nor may
 * the window listeners of an earlier test's module instance react to this test's events.
 */
async function load() {
  vi.resetModules();
  const add = window.addEventListener.bind(window);
  const spy = vi.spyOn(window, 'addEventListener').mockImplementation(
    (type: string, listener: EventListenerOrEventListenerObject, options?: boolean | AddEventListenerOptions) => {
      if (type === 'pagehide' || type === 'pageshow') transitionListeners.push([type, listener]);
      add(type, listener, options);
    });
  try {
    const pageLeave = await import('./page-leave');
    const channel = await import('./command-channel');
    return { ...pageLeave, ...channel };
  } finally {
    spy.mockRestore();
  }
}

beforeEach(() => {
  window.sessionStorage.clear();
  standAt('/ctx/view/property/42?tab=2&tl-window=v0123456789abcdef#section');
});

afterEach(() => {
  for (const [type, listener] of transitionListeners.splice(0)) {
    window.removeEventListener(type, listener);
  }
  Object.defineProperty(window, 'location', { configurable: true, value: realLocation });
  vi.unstubAllGlobals();
});

describe('a page that is leaving', () => {
  it('sends no command', async () => {
    const fetchMock = vi.fn();
    vi.stubGlobal('fetch', fetchMock);
    const { enqueueCommand, leavePage, isPageLeaving } = await load();

    leavePage();

    expect(isPageLeaving()).toBe(true);
    expect(nav.reload).toHaveBeenCalledTimes(1);
    await expect(enqueueCommand(COMMAND_URL, PAYLOAD)).resolves.toBeUndefined();
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('drops the commands still waiting in the channel', async () => {
    const first = deferredAnswer();
    const fetchMock = vi.fn().mockReturnValueOnce(first.promise);
    vi.stubGlobal('fetch', fetchMock);
    const { enqueueCommand, leavePage } = await load();

    const sent = enqueueCommand(COMMAND_URL, PAYLOAD);
    const waiting = enqueueCommand(COMMAND_URL, PAYLOAD);
    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(1));

    leavePage('/ctx/login');
    first.answer(200, '{"success":true}');

    await expect(sent).resolves.toEqual({ success: true });
    await expect(waiting).resolves.toBeUndefined();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(nav.assign).toHaveBeenCalledWith('/ctx/login');
  });

  it('does not reload for a stale answer to a command the navigation overtook', async () => {
    const pending = deferredAnswer();
    vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(pending.promise));
    const { enqueueCommand, leavePage } = await load();

    const sent = enqueueCommand(COMMAND_URL, PAYLOAD);
    await Promise.resolve();
    leavePage();
    pending.answer(STALE_ANSWER.status, STALE_ANSWER.body);

    await expect(sent).resolves.toBeUndefined();
    expect(nav.reload).toHaveBeenCalledTimes(1);
    expect(nav.replace).not.toHaveBeenCalled();
    expect(nav.assign).not.toHaveBeenCalled();
  });

  it('is marked by a navigation the browser starts itself', async () => {
    const { isPageLeaving } = await load();
    expect(isPageLeaving()).toBe(false);

    window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: false }));

    expect(isPageLeaving()).toBe(true);
  });

  it('loads itself again when the browser shows it from its back-forward cache', async () => {
    const { isPageLeaving } = await load();
    window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: true }));

    window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: true }));

    expect(nav.reload).toHaveBeenCalledTimes(1);
    expect(isPageLeaving()).toBe(true);
  });

  it('is not reloaded when shown by an ordinary load', async () => {
    const { isPageLeaving } = await load();

    window.dispatchEvent(new PageTransitionEvent('pageshow', { persisted: false }));

    expect(nav.reload).not.toHaveBeenCalled();
    expect(isPageLeaving()).toBe(false);
  });

  it('starts no second navigation', async () => {
    const { leavePage } = await load();

    leavePage('/ctx/first');
    leavePage('/ctx/second');
    leavePage();

    expect(nav.assign).toHaveBeenCalledTimes(1);
    expect(nav.assign).toHaveBeenCalledWith('/ctx/first');
    expect(nav.reload).not.toHaveBeenCalled();
  });

  it('tells its listeners once', async () => {
    const { leavePage, onPageLeave } = await load();
    const listener = vi.fn();
    onPageLeave(listener);

    leavePage();
    window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: false }));

    expect(listener).toHaveBeenCalledTimes(1);
  });
});

describe('a page that goes away with its opener', () => {
  afterEach(() => {
    delete document.body.dataset.closeWithOpener;
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('reports no failed command when its opener closes it meanwhile', async () => {
    vi.useFakeTimers();
    document.body.dataset.closeWithOpener = 'true';
    vi.stubGlobal('fetch', vi.fn().mockRejectedValueOnce(new TypeError('Failed to fetch')));
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    const { enqueueCommand, CLOSE_WITH_OPENER_GRACE_MS } = await load();

    await expect(enqueueCommand(COMMAND_URL, PAYLOAD)).resolves.toBeUndefined();
    window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: false }));
    vi.advanceTimersByTime(CLOSE_WITH_OPENER_GRACE_MS);

    expect(error).not.toHaveBeenCalled();
  });

  it('reports a failed command once it is still there after the grace period', async () => {
    vi.useFakeTimers();
    document.body.dataset.closeWithOpener = 'true';
    vi.stubGlobal('fetch', vi.fn().mockRejectedValueOnce(new TypeError('Failed to fetch')));
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    const { enqueueCommand, CLOSE_WITH_OPENER_GRACE_MS } = await load();

    await enqueueCommand(COMMAND_URL, PAYLOAD);
    expect(error).not.toHaveBeenCalled();
    vi.advanceTimersByTime(CLOSE_WITH_OPENER_GRACE_MS);

    expect(error).toHaveBeenCalledWith('[TLReact] Command error:', expect.any(TypeError));
  });
});

describe('a navigation the server asks for', () => {
  it('waits for the answer of the command already sent', async () => {
    const pending = deferredAnswer();
    vi.stubGlobal('fetch', vi.fn().mockReturnValueOnce(pending.promise));
    const { enqueueCommand, leavePageWhenAnswered, isPageLeaving } = await load();

    const sent = enqueueCommand(COMMAND_URL, PAYLOAD);
    await vi.waitFor(() => expect(fetch).toHaveBeenCalledTimes(1));
    leavePageWhenAnswered();
    await Promise.resolve();

    expect(isPageLeaving()).toBe(false);
    expect(nav.reload).not.toHaveBeenCalled();

    pending.answer(200, '{"success":true}');

    await expect(sent).resolves.toEqual({ success: true });
    await vi.waitFor(() => expect(nav.reload).toHaveBeenCalledTimes(1));
  });

  it('leaves at once without a command on its way', async () => {
    const { leavePageWhenAnswered } = await load();

    leavePageWhenAnswered('/ctx/next');

    await vi.waitFor(() => expect(nav.assign).toHaveBeenCalledWith('/ctx/next'));
  });
});

describe('a page the server no longer knows', () => {
  it('is entered again through the address without the window name', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(STALE_ANSWER.body, { status: STALE_ANSWER.status })));
    const { enqueueCommand, isPageLeaving } = await load();

    await enqueueCommand(COMMAND_URL, PAYLOAD);

    expect(nav.replace).toHaveBeenCalledWith('http://localhost/ctx/view/property/42?tab=2');
    expect(nav.reload).not.toHaveBeenCalled();
    expect(isPageLeaving()).toBe(true);
  });

  it('is kept by a command that only tidies up', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(STALE_ANSWER.body, { status: STALE_ANSWER.status })));
    const { enqueueCommand, isPageLeaving } = await load();

    await expect(enqueueCommand(COMMAND_URL, PAYLOAD, { ignoreStaleUi: true })).resolves.toBeUndefined();

    expect(nav.replace).not.toHaveBeenCalled();
    expect(nav.reload).not.toHaveBeenCalled();
    expect(isPageLeaving()).toBe(false);
    expect(window.sessionStorage.getItem('tlReactStaleUiReloadTime')).toBeNull();
  });

  it('is not reloaded again right after such a reload', async () => {
    window.sessionStorage.setItem('tlReactStaleUiReloadTime', String(Date.now()));
    const fetchMock = vi.fn().mockResolvedValue(new Response(STALE_ANSWER.body, { status: STALE_ANSWER.status }));
    vi.stubGlobal('fetch', fetchMock);
    const { enqueueCommand, isPageLeaving } = await load();

    await enqueueCommand(COMMAND_URL, PAYLOAD);

    expect(nav.replace).not.toHaveBeenCalled();
    expect(isPageLeaving()).toBe(false);
  });

  it('shares its guard with every other part of the page', async () => {
    const { reloadForStaleUi, STALE_UI_RELOAD_TIME_KEY } = await load();

    expect(reloadForStaleUi()).toBe(true);

    expect(STALE_UI_RELOAD_TIME_KEY).toBe('tlReactStaleUiReloadTime');
    expect(Number(window.sessionStorage.getItem(STALE_UI_RELOAD_TIME_KEY))).toBeGreaterThan(0);
  });

  it('waits for the guard where asked to', async () => {
    vi.useFakeTimers();
    try {
      window.sessionStorage.setItem('tlReactStaleUiReloadTime', String(Date.now()));
      const { reloadForStaleUi } = await load();

      expect(reloadForStaleUi({ waitForGuard: true })).toBe(true);
      expect(nav.replace).not.toHaveBeenCalled();

      vi.advanceTimersByTime(10_000);

      expect(nav.replace).toHaveBeenCalledWith('http://localhost/ctx/view/property/42?tab=2');
    } finally {
      vi.useRealTimers();
    }
  });
});

describe('a command for a control that is gone', () => {
  it('is dropped silently when it only tidies up', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(GONE_ANSWER.body, { status: GONE_ANSWER.status })));
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    try {
      const { enqueueCommand, isPageLeaving } = await load();

      await expect(enqueueCommand(COMMAND_URL, PAYLOAD, { ignoreStaleUi: true })).resolves.toBeUndefined();

      expect(error).not.toHaveBeenCalled();
      expect(nav.replace).not.toHaveBeenCalled();
      expect(nav.reload).not.toHaveBeenCalled();
      expect(isPageLeaving()).toBe(false);
    } finally {
      error.mockRestore();
    }
  });

  it('is logged as failed otherwise, without loading the page again', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(GONE_ANSWER.body, { status: GONE_ANSWER.status })));
    const error = vi.spyOn(console, 'error').mockImplementation(() => {});
    try {
      const { enqueueCommand, isPageLeaving } = await load();

      await expect(enqueueCommand(COMMAND_URL, PAYLOAD)).resolves.toBeUndefined();

      expect(error).toHaveBeenCalledWith('[TLReact] Command failed:', GONE_ANSWER.status, GONE_ANSWER.body);
      expect(nav.replace).not.toHaveBeenCalled();
      expect(nav.reload).not.toHaveBeenCalled();
      expect(isPageLeaving()).toBe(false);
      expect(window.sessionStorage.getItem('tlReactStaleUiReloadTime')).toBeNull();
    } finally {
      error.mockRestore();
    }
  });
});

/** The payload of the command the given fetch mock sent as its call with the given index. */
function sentPayload(fetchMock: ReturnType<typeof vi.fn>, index: number): Record<string, unknown> {
  const init = fetchMock.mock.calls[index][1] as RequestInit;
  return JSON.parse(init.body as string) as Record<string, unknown>;
}

describe('the tidy-up flag of a command', () => {
  it('travels with a command that only tidies up and with a field value, not with others', async () => {
    const fetchMock = vi.fn().mockImplementation(() => Promise.resolve(new Response('{"success":true}', { status: 200 })));
    vi.stubGlobal('fetch', fetchMock);
    const { enqueueCommand, CMD_VALUE_CHANGED, FIELD_IGNORE_STALE_UI } = await load();

    await enqueueCommand(COMMAND_URL, PAYLOAD, { ignoreStaleUi: true });
    await enqueueCommand(COMMAND_URL, { ...PAYLOAD, command: CMD_VALUE_CHANGED });
    await enqueueCommand(COMMAND_URL, PAYLOAD);
    await enqueueCommand(COMMAND_URL, PAYLOAD, { ignoreStaleUi: false });

    expect(fetchMock).toHaveBeenCalledTimes(4);
    expect(sentPayload(fetchMock, 0)[FIELD_IGNORE_STALE_UI]).toBe(true);
    expect(sentPayload(fetchMock, 1)[FIELD_IGNORE_STALE_UI]).toBe(true);
    expect(sentPayload(fetchMock, 2)).not.toHaveProperty(FIELD_IGNORE_STALE_UI);
    expect(sentPayload(fetchMock, 3)).not.toHaveProperty(FIELD_IGNORE_STALE_UI);
    expect(PAYLOAD).not.toHaveProperty(FIELD_IGNORE_STALE_UI);
  });

  it('does not keep a field value from loading a page again the server no longer knows', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(STALE_ANSWER.body, { status: STALE_ANSWER.status })));
    const { enqueueCommand, isPageLeaving, CMD_VALUE_CHANGED } = await load();

    await enqueueCommand(COMMAND_URL, { ...PAYLOAD, command: CMD_VALUE_CHANGED });

    expect(nav.replace).toHaveBeenCalledWith('http://localhost/ctx/view/property/42?tab=2');
    expect(isPageLeaving()).toBe(true);
  });
});

describe('the re-entry address', () => {
  it('drops the window name and the fragment', async () => {
    const { reentryUrl } = await load();
    expect(reentryUrl()).toBe('http://localhost/ctx/view/property/42?tab=2');
  });

  it('keeps a route starting with the letter of a window name', async () => {
    standAt('/ctx/view/vbeef/42?tab=2');
    const { reentryUrl } = await load();
    expect(reentryUrl()).toBe('http://localhost/ctx/view/vbeef/42?tab=2');
  });

  it('is the view application itself for a window without route', async () => {
    standAt('/ctx/view/?tl-window=v0123456789abcdef');
    const { reentryUrl } = await load();
    expect(reentryUrl()).toBe('http://localhost/ctx/view/');
  });

  it('keeps the origin for a path starting with two slashes', async () => {
    for (const path of ['//host/..;/view/', '//host/..;/ctx/view/']) {
      standAt('http://localhost' + path + '?tab=2');
      const { reentryUrl } = await load();
      expect(new URL(reentryUrl(), 'http://localhost/').href).toBe('http://localhost' + path + '?tab=2');
    }
  });
});

describe('a tab without session storage', () => {
  it('still enters a page the server no longer knows again, after the guard interval', async () => {
    vi.useFakeTimers();
    vi.spyOn(console, 'warn').mockImplementation(() => {});
    const storage = vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('Storage disabled', 'SecurityError');
    });
    try {
      const { reloadForStaleUi, STALE_UI_RELOAD_GUARD_MS } = await load();

      expect(reloadForStaleUi()).toBe(true);
      vi.advanceTimersByTime(STALE_UI_RELOAD_GUARD_MS - 1);
      expect(nav.replace).not.toHaveBeenCalled();

      vi.advanceTimersByTime(1);

      expect(nav.replace).toHaveBeenCalledWith('http://localhost/ctx/view/property/42?tab=2');
    } finally {
      storage.mockRestore();
      vi.useRealTimers();
      vi.restoreAllMocks();
    }
  });
});
