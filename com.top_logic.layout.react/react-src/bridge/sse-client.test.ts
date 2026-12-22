import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

/** Session-storage key of a tab that polls, see `POLLING_KEY` in `sse-client.ts`. */
const POLLING_KEY = 'tl-react-sse-polling';

/** The stand-in event streams the client opened, newest last. */
let sources: FakeEventSource[];

/** An event stream that only records how it is used; a test drives its callbacks. */
class FakeEventSource {
  static readonly CONNECTING = 0;
  static readonly OPEN = 1;
  static readonly CLOSED = 2;

  readyState = FakeEventSource.CONNECTING;
  onmessage: ((event: MessageEvent) => void) | null = null;
  onerror: (() => void) | null = null;

  constructor(readonly url: string) {
    sources.push(this);
  }

  close(): void {
    this.readyState = FakeEventSource.CLOSED;
  }

  /** The browser aborts the stream, as it does when a navigation starts. */
  abort(): void {
    this.readyState = FakeEventSource.CLOSED;
    this.onerror?.();
  }
}

/** The page transition listeners the modules of the current test put on the window. */
const windowListeners: Array<[string, EventListenerOrEventListenerObject]> = [];

/** Fresh module state per test, with the window listeners of the loaded modules recorded. */
async function load() {
  vi.resetModules();
  const add = window.addEventListener.bind(window);
  const spy = vi.spyOn(window, 'addEventListener').mockImplementation(
    (type: string, listener: EventListenerOrEventListenerObject, options?: boolean | AddEventListenerOptions) => {
      windowListeners.push([type, listener]);
      add(type, listener, options);
    });
  try {
    const client = await import('./sse-client');
    const pageLeave = await import('./page-leave');
    return { ...client, ...pageLeave };
  } finally {
    spy.mockRestore();
  }
}

/** A message of the stream, so that the first-message check passes. */
function heartbeat(source: FakeEventSource): void {
  source.readyState = FakeEventSource.OPEN;
  source.onmessage?.(new MessageEvent('message', { data: JSON.stringify(['Heartbeat', {}]), lastEventId: '1' }));
}

beforeEach(() => {
  sources = [];
  window.sessionStorage.clear();
  vi.useFakeTimers();
  vi.stubGlobal('EventSource', FakeEventSource);
  vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})));
  vi.spyOn(console, 'warn').mockImplementation(() => {});
  vi.spyOn(console, 'log').mockImplementation(() => {});
});

afterEach(() => {
  for (const [type, listener] of windowListeners.splice(0)) {
    window.removeEventListener(type, listener);
  }
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('an event stream the browser aborts for a navigation', () => {
  it('does not make the tab poll', async () => {
    const { connect, isPageLeaving } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);

    window.dispatchEvent(new Event('beforeunload'));
    sources[0].abort();
    vi.advanceTimersByTime(1_000);

    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
    expect(fetch).not.toHaveBeenCalled();
    expect(isPageLeaving()).toBe(false);
  });

  it('is opened again when the page is still there after the navigation it announced', async () => {
    const { connect, NAVIGATION_START_GRACE_MS } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);

    window.dispatchEvent(new Event('beforeunload'));
    sources[0].abort();
    vi.advanceTimersByTime(NAVIGATION_START_GRACE_MS);

    expect(sources).toHaveLength(2);
    // Names the last event received, so that the server replays what the first stream lost.
    expect(sources[1].url).toBe('/ctx/react-api/events?windowName=v1a2b&after=1');
    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
  });

  it('stays closed when the page is left', async () => {
    const { connect, NAVIGATION_START_GRACE_MS } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);

    window.dispatchEvent(new Event('beforeunload'));
    sources[0].abort();
    window.dispatchEvent(new PageTransitionEvent('pagehide', { persisted: false }));
    vi.advanceTimersByTime(NAVIGATION_START_GRACE_MS);

    expect(sources).toHaveLength(1);
    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
  });
});

describe('an event stream that fails while a navigation may be starting', () => {
  it('is closed rather than left to reconnect, and opened again afterwards', async () => {
    const { connect, NAVIGATION_START_GRACE_MS } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);

    window.dispatchEvent(new Event('beforeunload'));
    // The server ended the stream: the browser would reconnect it by itself.
    sources[0].readyState = FakeEventSource.CONNECTING;
    sources[0].onerror?.();

    expect(sources[0].readyState).toBe(FakeEventSource.CLOSED);
    expect(sources).toHaveLength(1);

    vi.advanceTimersByTime(NAVIGATION_START_GRACE_MS);

    expect(sources).toHaveLength(2);
    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
  });
});

describe('a tab that polls', () => {
  /** A poll answer with no events. */
  function emptyAnswer(): Response {
    return new Response(JSON.stringify({ last: 0, token: 't', events: [] }), { status: 200 });
  }

  it('reads no events while a navigation may be starting', async () => {
    window.sessionStorage.setItem(POLLING_KEY, '1');
    let release: () => void = () => {};
    const fetchMock = vi.fn(() => new Promise<Response>((resolve) => {
      release = () => resolve(emptyAnswer());
    }));
    vi.stubGlobal('fetch', fetchMock);
    const { connect, NAVIGATION_START_GRACE_MS } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    await vi.advanceTimersByTimeAsync(0);
    expect(fetchMock).toHaveBeenCalledTimes(1);

    window.dispatchEvent(new Event('beforeunload'));
    // The server ends the waiting poll when it renders the next page.
    release();
    await vi.advanceTimersByTimeAsync(NAVIGATION_START_GRACE_MS - 1);

    expect(fetchMock).toHaveBeenCalledTimes(1);

    await vi.advanceTimersByTimeAsync(1);

    expect(fetchMock).toHaveBeenCalledTimes(2);
  });
});

describe('an event stream refused without a navigation', () => {
  it('makes the tab poll', async () => {
    const { connect } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);

    sources[0].abort();

    expect(window.sessionStorage.getItem(POLLING_KEY)).toBe('1');
    expect(fetch).toHaveBeenCalled();
  });
});

/** A heartbeat of the stream carrying the given number, as the server's first heartbeat does. */
function numbered(source: FakeEventSource, id: string): void {
  source.readyState = FakeEventSource.OPEN;
  source.onmessage?.(new MessageEvent('message', { data: JSON.stringify(['Heartbeat', {}]), lastEventId: id }));
}

describe('a page loaded again while the numbering of its window continues', () => {
  it('takes the number its stream starts from, so that a command naming it makes it not poll', async () => {
    const { connect, expectEvents } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    numbered(sources[0], '120');

    expectEvents(120);
    await vi.advanceTimersByTimeAsync(5_000);

    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
    expect(fetch).not.toHaveBeenCalled();
  });

  it('does not step back when the number of the stream start arrives after a later event', async () => {
    const { connect, expectEvents } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    // An event flushed to the new stream before its first heartbeat.
    numbered(sources[0], '121');
    numbered(sources[0], '120');

    expectEvents(121);
    await vi.advanceTimersByTimeAsync(5_000);

    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
  });

  it('opens its first stream without naming an event', async () => {
    const { connect } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');

    expect(sources[0].url).toBe('/ctx/react-api/events?windowName=v1a2b');
  });

  it('polls when the events a command names do not arrive', async () => {
    const { connect, expectEvents } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    numbered(sources[0], '');

    expectEvents(120);
    await vi.advanceTimersByTimeAsync(5_000);

    expect(window.sessionStorage.getItem(POLLING_KEY)).toBe('1');
  });
});

describe('a cancelled beforeunload', () => {
  it('does not stop the commands', async () => {
    const { mayBeNavigating, isPageLeaving } = await load();
    const { enqueueCommand } = await import('./command-channel');
    vi.stubGlobal('fetch', vi.fn(async () => new Response('{"success":true}', { status: 200 })));

    window.dispatchEvent(new Event('beforeunload'));

    expect(mayBeNavigating()).toBe(true);
    expect(isPageLeaving()).toBe(false);
    await expect(enqueueCommand('/ctx/react-api/command', {
      controlId: 'c1', command: 'click', windowName: 'v1a2b', arguments: {},
    })).resolves.toEqual({ success: true });
  });

  it('is only a hint for a while', async () => {
    const { mayBeNavigating, NAVIGATION_START_GRACE_MS } = await load();

    window.dispatchEvent(new Event('beforeunload'));
    vi.advanceTimersByTime(NAVIGATION_START_GRACE_MS);

    expect(mayBeNavigating()).toBe(false);
  });
});

describe('an event stream the server stops answering', () => {
  /** The answer of the application to a check for a window it knows. */
  function known(): Response {
    return new Response('{"last":1}', { status: 200 });
  }

  it('disconnects the page and is opened again, naming the last event, when the window is still known', async () => {
    const { connect } = await load();
    const { isConnected, MIN_RETRY_BACKOFF_MS } = await import('./connection');
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);

    // The server is gone: the browser tries to reconnect the stream by itself.
    sources[0].readyState = FakeEventSource.CONNECTING;
    sources[0].onerror?.();

    expect(isConnected()).toBe(false);

    vi.stubGlobal('fetch', vi.fn(async () => known()));
    await vi.advanceTimersByTimeAsync(MIN_RETRY_BACKOFF_MS);

    expect(fetch).toHaveBeenCalledWith('/ctx/react-api/poll?windowName=v1a2b&peek=true', expect.anything());
    expect(isConnected()).toBe(true);
    expect(sources).toHaveLength(2);
    expect(sources[1].url).toBe('/ctx/react-api/events?windowName=v1a2b&after=1');
    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
  });

  it('does not make the tab poll when the servlet container refuses it meanwhile', async () => {
    const { connect } = await load();
    const { isConnected } = await import('./connection');
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);
    sources[0].readyState = FakeEventSource.CONNECTING;
    sources[0].onerror?.();

    // The reconnect of the browser reaches the error page of a container whose application is not
    // started yet.
    sources[0].abort();

    expect(isConnected()).toBe(false);
    expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
  });
});

describe('a poll refused by a proxy', () => {
  it('does not load the page again, but disconnects it', async () => {
    window.sessionStorage.setItem(POLLING_KEY, '1');
    vi.stubGlobal('fetch', vi.fn(async () => new Response('<html>Unauthorized</html>', { status: 401 })));
    const replace = vi.fn();
    const reload = vi.fn();
    const realLocation = window.location;
    Object.defineProperty(window, 'location', {
      configurable: true,
      value: { origin: 'http://localhost', pathname: '/ctx/view/', search: '?tl-window=v1a2b', hash: '', href: 'http://localhost/ctx/view/?tl-window=v1a2b', replace, reload },
    });
    try {
      const { connect, isPageLeaving } = await load();
      const { isConnected } = await import('./connection');
      connect('/ctx/react-api/events?windowName=v1a2b');
      await vi.advanceTimersByTimeAsync(0);

      expect(isConnected()).toBe(false);
      expect(isPageLeaving()).toBe(false);
      expect(replace).not.toHaveBeenCalled();
      expect(reload).not.toHaveBeenCalled();
    } finally {
      Object.defineProperty(window, 'location', { configurable: true, value: realLocation });
    }
  });

  it('loads the page again when the application refuses it as stale', async () => {
    window.sessionStorage.setItem(POLLING_KEY, '1');
    vi.stubGlobal('fetch', vi.fn(async () => new Response(
      JSON.stringify({ success: false, errorCode: 'stale-ui', error: 'No session.' }), { status: 401 })));
    const replace = vi.fn();
    const realLocation = window.location;
    Object.defineProperty(window, 'location', {
      configurable: true,
      value: { origin: 'http://localhost', pathname: '/ctx/view/', search: '?tl-window=v1a2b', hash: '', href: 'http://localhost/ctx/view/?tl-window=v1a2b', replace, reload: vi.fn() },
    });
    try {
      const { connect } = await load();
      connect('/ctx/react-api/events?windowName=v1a2b');
      await vi.advanceTimersByTimeAsync(0);

      expect(replace).toHaveBeenCalledWith('http://localhost/ctx/view/');
      // A tab entered again for a lost session tries the stream first again.
      expect(window.sessionStorage.getItem(POLLING_KEY)).toBeNull();
    } finally {
      Object.defineProperty(window, 'location', { configurable: true, value: realLocation });
    }
  });
});

describe('the wait for the events of an answer', () => {
  /** A state event with the given number. */
  function event(source: FakeEventSource, seq: number): void {
    source.onmessage?.(new MessageEvent('message', {
      data: JSON.stringify(['PatchEvent', { controlId: 'c', patch: '{"value":1}' }]), lastEventId: String(seq),
    }));
  }

  it('ends once the event with the given number has reached the controls', async () => {
    const { connect, subscribe, eventsDelivered } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);
    const order: string[] = [];
    subscribe('c', () => order.push('state'));
    const waited = eventsDelivered(3).then(() => order.push('delivered'));

    event(sources[0], 2);
    await Promise.resolve();
    await Promise.resolve();
    expect(order).toEqual(['state']);

    event(sources[0], 3);
    await waited;
    expect(order).toEqual(['state', 'state', 'delivered']);
  });

  it('is none for an event received before, and on a page that receives no events', async () => {
    const { connect, eventsDelivered } = await load();
    await eventsDelivered(7);
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);
    await eventsDelivered(1);
  });
});

describe('a message carrying the events the server had waiting', () => {
  it('dispatches each of them, in their order', async () => {
    const { connect, subscribe } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);
    const received: unknown[] = [];
    subscribe('a', (patch) => received.push(['a', patch]));
    subscribe('b', (patch) => received.push(['b', patch]));

    sources[0].onmessage?.(new MessageEvent('message', {
      data: JSON.stringify([
        ['PatchEvent', { controlId: 'a', patch: '{"value":1}' }],
        ['PatchEvent', { controlId: 'b', patch: '{"value":2}' }],
      ]),
      lastEventId: '3',
    }));

    expect(received).toEqual([['a', { value: 1 }], ['b', { value: 2 }]]);
  });

  it('dispatches the events after one that fails', async () => {
    const { connect, subscribe } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);
    vi.spyOn(console, 'error').mockImplementation(() => {});
    const received: unknown[] = [];
    subscribe('b', (patch) => received.push(patch));

    sources[0].onmessage?.(new MessageEvent('message', {
      data: JSON.stringify([
        ['PatchEvent', { controlId: 'a', patch: 'not json' }],
        ['PatchEvent', { controlId: 'b', patch: '{"value":2}' }],
      ]),
      lastEventId: '3',
    }));

    expect(received).toEqual([{ value: 2 }]);
  });
});

describe('the event ShowShortcutsEvent', () => {
  it('opens the overview of the keyboard shortcuts', async () => {
    const { connect } = await load();
    const shortcuts = await import('./shortcuts');
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);
    expect(shortcuts.shownShortcuts()).toBeNull();

    sources[0].onmessage?.(new MessageEvent('message', {
      data: JSON.stringify([['ShowShortcutsEvent', {}]]),
      lastEventId: '3',
    }));

    expect(shortcuts.shownShortcuts()).not.toBeNull();
    shortcuts.closeShortcuts();
  });
});

describe('the event CopyTextEvent', () => {
  it('copies its text to the clipboard', async () => {
    const writeText = vi.fn(() => Promise.resolve());
    vi.stubGlobal('isSecureContext', true);
    vi.stubGlobal('navigator', { clipboard: { writeText } });
    const { connect } = await load();
    connect('/ctx/react-api/events?windowName=v1a2b');
    heartbeat(sources[0]);

    sources[0].onmessage?.(new MessageEvent('message', {
      data: JSON.stringify([['CopyTextEvent', { key: 'k1', text: 'a\n\tb', confirm: false }]]),
      lastEventId: '3',
    }));

    expect(writeText).toHaveBeenCalledWith('a\n\tb');
  });
});
