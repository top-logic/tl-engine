import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// The bar above the detail of a compact drill-in: one link back to the previous level.

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register } from 'tl-react-bridge';
import TLAdaptiveDetail from './TLAdaptiveDetail';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'adaptive';

/** A command the control sent. */
type Sent = { command: string; args: Record<string, unknown> };

/** The commands the control sent. */
let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  register('TLAdaptiveDetail', TLAdaptiveDetail);
});

afterEach(() => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Mounts the control with the levels the server sends, and records the commands it sends. */
async function mountDetail(breadcrumb: { depth: number; label: string }[] | null): Promise<HTMLElement> {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (typeof body.command === 'string') {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  document.body.appendChild(element);
  await act(async () => mount(CONTROL_ID, 'TLAdaptiveDetail', { content: null, breadcrumb }, 'w', '/ctx'));
  return document.getElementById(CONTROL_ID)!;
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
    const root = await mountDetail([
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

  it('is read by a screen reader as the way back to the previous level', async () => {
    const root = await mountDetail([
      { depth: 0, label: 'Overview' },
      { depth: 1, label: LONG_NAME },
      { depth: 2, label: 'Milestone 1' },
    ]);

    expect(barButtons(root)[0].getAttribute('aria-label')).toBe('Back to ' + LONG_NAME);
  });

  it('leads back to the first level from the first detail', async () => {
    const root = await mountDetail([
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
    const root = await mountDetail(null);

    expect(root.querySelector('.tl-adaptive-detail__bar')).toBeNull();
  });
});
