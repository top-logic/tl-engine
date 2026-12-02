import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/**
 * The SSE listeners subscribed by the bridge, by control ID: delivering an event to a control calls
 * its listeners like the SSE client does with a patch of the server.
 */
const sse = vi.hoisted(() => {
  const listeners = new Map<string, Set<(data: Record<string, unknown>) => void>>();
  return {
    listeners,
    deliver(controlId: string, data: Record<string, unknown>): void {
      for (const listener of listeners.get(controlId) ?? []) {
        listener(data);
      }
    },
  };
});

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    let set = sse.listeners.get(controlId);
    if (!set) {
      set = new Set();
      sse.listeners.set(controlId, set);
    }
    set.add(listener);
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    const set = sse.listeners.get(controlId);
    set?.delete(listener);
    if (set?.size === 0) {
      sse.listeners.delete(controlId);
    }
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLAdaptiveDetail from './TLAdaptiveDetail';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const DETAIL_ID = 'adaptive';

/** The stand-in for the selector and the detail. */
const Content: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className="test-content" />;

function content(controlId: string): Record<string, unknown> {
  return { controlId, module: 'AdaptiveTestContent', state: {} };
}

/** A log file path, longer than a phone is wide. */
const LONG_LABEL = './tmp/app-data/logs/DemoWarningTask_2026_11_10_T_03_24_39_794.log';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register('AdaptiveTestContent', Content);
  register('TLAdaptiveDetail', TLAdaptiveDetail);
});

afterEach(async () => {
  act(() => unmount(DETAIL_ID));
  findMountPoint(DETAIL_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(async () => {
  // The bridge entry adds a tooltip host to the page. It goes while the test environment exists, so that the DOM
  // observer of the bridge does not see its removal by the teardown of the environment.
  document.body.replaceChildren();
  await settle();
});

/** Waits until the DOM observer of the bridge has seen the changes. */
async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await new Promise<void>(resolve => setTimeout(resolve, 0));
  }
}

function mountDetail(state: Record<string, unknown>): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, DETAIL_ID);
  document.body.appendChild(element);
  act(() => mount(DETAIL_ID, 'TLAdaptiveDetail', state, 'w', '/ctx'));
}

function panes(): HTMLElement[] {
  return [...document.querySelectorAll<HTMLElement>(`#${DETAIL_ID} > .tl-adaptive-detail__content > .tl-adaptive-detail__pane`)];
}

function paneOf(controlId: string): HTMLElement {
  return document.getElementById(controlId)!.closest<HTMLElement>('.tl-adaptive-detail__pane')!;
}

const BREADCRUMB = [{ depth: 0, label: 'Overview' }, { depth: 1, label: LONG_LABEL }];

describe('the content of an adaptive master-detail', () => {
  it('is a bounded region holding its content to the height below the bar', () => {
    mountDetail({ content: content('selector'), parked: null, overlay: null, breadcrumb: null });

    expect(panes()).toHaveLength(1);
    expect(panes()[0].classList).toContain('tl-region');
    expect(panes()[0].querySelector('#selector')).not.toBeNull();
  });

  it('gives the detail a region of its own and keeps the selector covered behind it, as the user left it', () => {
    mountDetail({ content: content('selector'), parked: null, overlay: null, breadcrumb: null });
    const selectorPane = paneOf('selector');
    selectorPane.scrollTop = 1200;

    act(() => sse.deliver(DETAIL_ID, { content: content('detail'), parked: content('selector'), breadcrumb: BREADCRUMB }));

    expect(panes()).toEqual([selectorPane, paneOf('detail')]);
    expect(selectorPane.getAttribute('data-tl-state')).toBe('covered');
    expect(paneOf('detail').getAttribute('data-tl-state')).toBeNull();
    expect(paneOf('detail').scrollTop).toBe(0);
  });

  it('shows the kept selector again in the very element it had, with its scroll position', () => {
    mountDetail({ content: content('selector'), parked: null, overlay: null, breadcrumb: null });
    const selectorPane = paneOf('selector');
    const selectorElement = document.getElementById('selector');
    selectorPane.scrollTop = 1200;
    act(() => sse.deliver(DETAIL_ID, { content: content('detail'), parked: content('selector'), breadcrumb: BREADCRUMB }));

    act(() => sse.deliver(DETAIL_ID, { content: content('selector'), parked: null, breadcrumb: null }));

    expect(panes()).toEqual([selectorPane]);
    expect(document.getElementById('selector')).toBe(selectorElement);
    expect(selectorPane.getAttribute('data-tl-state')).toBeNull();
    expect(selectorPane.scrollTop).toBe(1200);
    expect(document.getElementById('detail')).toBeNull();
  });
});

/** A command the control sent. */
type Sent = { command: string; args: Record<string, unknown> };

/** The commands the control sent. */
let sent: Sent[] = [];

/** Mounts the control with the levels the server sends, and records the commands it sends. */
async function mountLevels(breadcrumb: { depth: number; label: string }[] | null): Promise<HTMLElement> {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (typeof body.command === 'string') {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, DETAIL_ID);
  document.body.appendChild(element);
  await act(async () => mount(DETAIL_ID, 'TLAdaptiveDetail', { content: null, breadcrumb }, 'w', '/ctx'));
  return document.getElementById(DETAIL_ID)!;
}

/** The controls in the bar above the detail that a user can press. */
function barButtons(root: HTMLElement): HTMLButtonElement[] {
  return [...root.querySelectorAll<HTMLButtonElement>('.tl-adaptive-detail__bar button')];
}

/** Waits until the given command was sent, and answers its arguments. */
async function sentCommand(command: string): Promise<Record<string, unknown>> {
  let found: Sent | undefined;
  await vi.waitFor(() => {
    found = sent.find((entry) => entry.command === command);
    expect(found).toBeDefined();
  });
  return found!.args;
}

const LONG_NAME = 'Scope with a name that is much too long for the width of a phone';

describe('the bar of the compact drill-in', () => {
  it('shows one link back to the previous level, and goes there', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_NAME },
      { depth: 2, label: 'Milestone 1' },
    ]);

    const buttons = barButtons(root);
    expect(buttons).toHaveLength(1);
    // The bar shows the previous level only: not the levels above it, and not the shown level.
    expect(root.querySelector('.tl-adaptive-detail__bar')!.textContent).toBe(LONG_NAME);

    act(() => buttons[0].click());
    expect(await sentCommand('navigate')).toEqual({ depth: 1 });
  });

  it('holds a long name in one element with its full text, which the ellipsis cuts off as a whole', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_LABEL },
      { depth: 2, label: 'Milestone 1' },
    ]);

    // The tooltip of cut-off text shows the full name only if one element holds all the text of the link.
    const link = barButtons(root)[0];
    const name = link.querySelector<HTMLElement>('.tl-button__label')!;
    expect(name.textContent).toBe(LONG_LABEL);
    expect(name.children).toHaveLength(0);
    expect(link.textContent).toBe(LONG_LABEL);
  });

  it('is read by a screen reader as the way back to the previous level', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_NAME },
      { depth: 2, label: 'Milestone 1' },
    ]);

    expect(barButtons(root)[0].getAttribute('aria-label')).toBe('Back to ' + LONG_NAME);
  });

  it('leads back to the first level from the first detail', async () => {
    const root = await mountLevels([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_NAME },
    ]);

    const buttons = barButtons(root);
    expect(buttons).toHaveLength(1);
    expect(root.querySelector('.tl-adaptive-detail__bar')!.textContent).toBe('Overview');

    act(() => buttons[0].click());
    expect(await sentCommand('navigate')).toEqual({ depth: 0 });
  });

  it('is not shown while nothing is selected', async () => {
    const root = await mountLevels(null);

    expect(root.querySelector('.tl-adaptive-detail__bar')).toBeNull();
  });
});
