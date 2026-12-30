import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { CommandResponse } from './command-channel';

/** The answer to the next reports, `undefined` for a report that does not reach the server. */
let answer: CommandResponse | undefined;

const enqueueCommand = vi.fn((_url: string, _payload: unknown, _options?: unknown) => Promise.resolve(answer));

vi.mock('./command-channel', () => ({
  BACKGROUND_COMMAND: { background: true },
  enqueueCommand: (url: string, payload: unknown, options?: unknown) => enqueueCommand(url, payload, options),
}));

let connected = true;
let connectionListeners: Array<() => void> = [];

vi.mock('./connection', () => ({
  isConnected: () => connected,
  subscribeConnection: (listener: () => void) => { connectionListeners.push(listener); },
}));

/** A media query list whose match a test switches, as a browser does when the window is resized. */
class FakeQuery extends EventTarget {
  matches = false;

  set(matches: boolean) {
    this.matches = matches;
    this.dispatchEvent(new Event('change'));
  }
}

let query: FakeQuery;
let mountContext: (contextPath: string | undefined, windowName: string) => void;

beforeEach(async () => {
  vi.resetModules();
  enqueueCommand.mockClear();
  answer = { success: true };
  connected = true;
  connectionListeners = [];
  delete document.body.dataset.windowName;
  delete document.body.dataset.contextPath;
  query = new FakeQuery();
  window.matchMedia = (() => query) as unknown as typeof window.matchMedia;

  // A page load of its own for each test.
  const report = await import('./display-class-report');
  mountContext = (await import('./page-context')).setMountContext;
  report.initDisplayClassReport();
});

/** The display classes reported so far. */
function reported(): unknown[] {
  return enqueueCommand.mock.calls.map(([, payload]) =>
    (payload as { arguments: Record<string, unknown> }).arguments.displayClass);
}

/** Lets the answers of the reports arrive. */
async function settle(): Promise<void> {
  await new Promise<void>((resolve) => setTimeout(resolve, 0));
}

function setConnection(state: boolean): void {
  connected = state;
  connectionListeners.forEach((listener) => listener());
}

describe('the report of the display class', () => {
  it('names the window and its class, in the background, with the first control mounted', () => {
    query.matches = true;
    document.body.dataset.windowName = 'w1';
    document.body.dataset.contextPath = '/ctx';
    expect(enqueueCommand).not.toHaveBeenCalled();

    mountContext('/ctx', 'w1');

    expect(enqueueCommand.mock.calls).toEqual([['/ctx/react-api/command', {
      controlId: '',
      command: 'reportDisplayClass',
      windowName: 'w1',
      arguments: { displayClass: 'COMPACT' },
    }, { background: true }]]);
  });

  it('is sent for a wide window as well, since a reloaded window may have been narrow before', () => {
    mountContext('/ctx', 'w1');

    expect(reported()).toEqual(['REGULAR']);
  });

  it('is sent exactly once for each change', async () => {
    mountContext('/ctx', 'w1');
    await settle();

    query.set(true);
    await settle();
    expect(reported()).toEqual(['REGULAR', 'COMPACT']);

    query.set(false);
    await settle();
    expect(reported()).toEqual(['REGULAR', 'COMPACT', 'REGULAR']);
  });

  it('is not sent again without a change: for further controls, or when the server answers again', async () => {
    mountContext('/ctx', 'w1');
    await settle();

    mountContext('/ctx', 'w1');
    query.set(false);
    setConnection(false);
    setConnection(true);
    await settle();

    expect(reported()).toEqual(['REGULAR']);
  });

  it('waits for a mount that names the window', () => {
    mountContext(undefined, '');
    mountContext('/ctx', '');
    expect(reported()).toEqual([]);

    mountContext('/ctx', 'w1');
    expect(reported()).toEqual(['REGULAR']);
  });

  it('is made up for once the server answers again, with the class of that moment', async () => {
    mountContext('/ctx', 'w1');
    await settle();

    answer = undefined;
    setConnection(false);
    query.set(true);
    await settle();
    expect(reported()).toEqual(['REGULAR', 'COMPACT']);

    answer = { success: true };
    setConnection(true);
    await settle();
    expect(reported()).toEqual(['REGULAR', 'COMPACT', 'COMPACT']);

    setConnection(false);
    setConnection(true);
    await settle();
    expect(reported()).toHaveLength(3);
  });
});
