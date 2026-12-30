// A page without an app shell reports its display class: the report belongs to the page, not to a control.
import { afterAll, beforeAll, expect, it, vi } from 'vitest';
import { act } from 'react';

/** What the page did, in order. */
const log = vi.hoisted(() => [] as string[]);

vi.mock('./sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./sse-client')>()),
  connect: () => { log.push('connect'); },
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, mount, unmount } from './tl-react-bridge';
import { register } from 'tl-react-bridge';
import type { TLCellProps } from './types';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const IDS = ['first', 'second'];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  register('TestReportProbe', ({ controlId }: TLCellProps) => <div id={controlId} />);
});

afterAll(() => {
  act(() => IDS.forEach((id) => unmount(id)));
  document.body.replaceChildren();
  vi.unstubAllGlobals();
});

it('reports once, after connecting, for a page of controls without an app shell', async () => {
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const { command, windowName, arguments: args } = JSON.parse(String(init?.body ?? '{}'));
    if (command !== undefined) {
      log.push([command, windowName, args.displayClass].join(' '));
    }
    return new Response('{"success":true}', { status: 200 });
  }));

  for (const id of IDS) {
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, id);
    document.body.appendChild(element);
    act(() => mount(id, 'TestReportProbe', {}, 'w1', '/ctx'));
  }
  await act(async () => { await new Promise<void>((resolve) => setTimeout(resolve, 0)); });

  expect(log).toEqual(['connect', 'connect', 'reportDisplayClass w1 REGULAR']);
});
