// The content of a tab and of a page of the sidebar is a control of its own: a content of the same kind shown after
// it starts afresh, with neither the scroll position nor the React state of the one shown before.
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listeners the controls subscribed, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (patch: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (id: string, listener: (patch: Record<string, unknown>) => void) => { listeners.set(id, listener); },
  unsubscribe: (id: string) => { listeners.delete(id); },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import TLSidebar from './TLSidebar';
import TLTabBar from './TLTabBar';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTAINER_ID = 'container';

/** Module of a stand-in content with a scroll position in the DOM and a state in React. */
const CONTENT = 'ActiveContentTest';

const Content: React.FC<TLCellProps> = ({ controlId }) => {
  const [clicked, setClicked] = React.useState(false);
  return <div id={controlId} onClick={() => setClicked(true)}>{clicked ? 'clicked' : 'fresh'}</div>;
};

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('DisclosureToggle', DisclosureTogglePart);
  register(CONTENT, Content);
  register('TLTabBar', TLTabBar);
  register('TLSidebar', TLSidebar);
});

afterEach(() => {
  act(() => unmount(CONTAINER_ID));
  findMountPoint(CONTAINER_ID)?.remove();
  vi.unstubAllGlobals();
});

const content = (controlId: string, state: Record<string, unknown> = {}) => ({ controlId, module: CONTENT, state });

describe.each([
  ['TLTabBar', { tabs: [{ id: 'a', label: 'A' }, { id: 'b', label: 'B' }], activeTabId: 'a' }],
  ['TLSidebar', { items: [{ id: 'a', type: 'nav', label: 'A' }], activeItemId: 'a', collapsed: false }],
])('the content of %s', (module, state) => {
  function mountContainer(): HTMLElement {
    vi.stubGlobal('matchMedia', (query: string) => ({
      matches: false, media: query, addEventListener: () => {}, removeEventListener: () => {},
    }));
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, CONTAINER_ID);
    document.body.appendChild(element);
    act(() => mount(CONTAINER_ID, module, { ...state, activeContent: content('first') }, 'w', '/ctx'));
    const first = document.getElementById('first')!;
    first.scrollTop = 200;
    act(() => first.click());
    expect(first.textContent).toBe('clicked');
    return first;
  }

  it('starts afresh when another content of the same kind is shown', () => {
    mountContainer();

    act(() => listeners.get(CONTAINER_ID)!({ activeContent: content('second') }));

    const second = document.getElementById('second')!;
    expect(second.textContent).toBe('fresh');
    expect(second.scrollTop).toBe(0);
  });

  it('stays as it is when its description is sent again', () => {
    const first = mountContainer();

    act(() => listeners.get(CONTAINER_ID)!({ activeContent: content('first', { title: 'new' }) }));

    expect(document.getElementById('first')).toBe(first);
    expect(first.textContent).toBe('clicked');
    expect(first.scrollTop).toBe(200);
  });
});
