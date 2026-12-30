// The strip and the content region of TLTabBar while tabs are hidden or none is selected.

import { describe, it, expect, vi, afterEach, beforeAll } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it: these modules must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register } from 'tl-react-bridge';
import TLTabBar from './TLTabBar';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'tabs';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  register('TLTabBar', TLTabBar);
  register('TestText', () => <p>Hint</p>);
});

afterEach(() => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
});

function draw(state: Record<string, unknown>): HTMLElement {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TLTabBar', state, 'w', '/ctx'));
  return element;
}

const HINT = { controlId: 'hint', module: 'TestText', state: {} };

describe('TLTabBar without a selected tab', () => {
  it('draws the content without a strip while all tabs are hidden', () => {
    const root = draw({
      tabs: [{ id: 'a', label: 'Open', hidden: true }], activeTabId: null, activeContent: HINT,
    });

    expect(root.querySelector('[role="tablist"]')).toBeNull();
    expect(root.querySelector('[role="tabpanel"]')).toBeNull();
    expect(root.querySelector('.tl-tabs__panel')!.textContent).toBe('Hint');
  });

  it('draws an empty region without tabs and content', () => {
    const root = draw({ tabs: [], activeTabId: null, activeContent: null });

    expect(root.querySelector('[role="tab"]')).toBeNull();
    expect(root.querySelector('.tl-tabs__panel')!.textContent).toBe('');
  });

  it('names the content by no tab while a tab is offered but none is selected', () => {
    const root = draw({ tabs: [{ id: 'a', label: 'Open' }], activeTabId: null, activeContent: HINT });

    expect(root.querySelector('[role="tab"]')!.getAttribute('aria-selected')).toBe('false');
    expect(root.querySelector('[role="tabpanel"]')!.hasAttribute('aria-labelledby')).toBe(false);
  });

  it('names the content by the selected tab and leaves out a hidden one', () => {
    const root = draw({
      tabs: [{ id: 'a', label: 'Open', hidden: true }, { id: 'b', label: 'Done' }], activeTabId: 'b',
    });

    const tabs = root.querySelectorAll('[role="tab"]');
    expect(Array.from(tabs).map(tab => tab.textContent)).toEqual(['Done']);
    expect(root.querySelector('[role="tabpanel"]')!.getAttribute('aria-labelledby')).toBe(tabs[0].id);
  });
});
