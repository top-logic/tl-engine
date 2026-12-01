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

function contentArea(): HTMLElement {
  return document.querySelector<HTMLElement>(`#${DETAIL_ID} > .tl-adaptive-detail__content`)!;
}

describe('the content of an adaptive master-detail', () => {
  it('is a bounded region holding its content to the height below the breadcrumb', () => {
    mountDetail({ content: content('selector'), overlay: null, breadcrumb: null });

    const area = contentArea();
    expect(area.classList).toContain('tl-region');
    expect(area.querySelector('#selector')).not.toBeNull();
  });

  it('gives the detail an area of its own, not the scroll position of the selector', () => {
    mountDetail({ content: content('selector'), overlay: null, breadcrumb: null });
    const selectorArea = contentArea();
    selectorArea.scrollTop = 1200;

    act(() => sse.deliver(DETAIL_ID, {
      content: content('detail'),
      breadcrumb: [{ depth: 0, label: 'Overview' }, { depth: 1, label: LONG_LABEL }],
    }));

    const detailArea = contentArea();
    expect(detailArea).not.toBe(selectorArea);
    expect(detailArea.scrollTop).toBe(0);
    expect(detailArea.querySelector('#detail')).not.toBeNull();
  });
});

describe('the breadcrumb of an adaptive master-detail', () => {
  it('shows the current level as one element with its full label, which the ellipsis cuts off as a whole', () => {
    mountDetail({
      content: content('detail'),
      overlay: null,
      breadcrumb: [{ depth: 0, label: 'Overview' }, { depth: 1, label: LONG_LABEL }],
    });

    const current = document.querySelector<HTMLElement>('.tl-breadcrumb__current')!;
    expect(current.getAttribute('aria-current')).toBe('page');
    expect(current.textContent).toBe(LONG_LABEL);
    expect(current.children).toHaveLength(0);
    const back = document.querySelector<HTMLElement>('.tl-breadcrumb__entry .tl-button__label')!;
    expect(back.textContent).toBe('Overview');
  });
});
