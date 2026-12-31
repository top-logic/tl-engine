// The strip and the content region of TLTabBar while tabs are hidden or none is selected.

import { describe, it, expect, vi, afterEach, beforeAll } from 'vitest';
import { act } from 'react';

/** The listeners the controls subscribed, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (patch: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (id: string, listener: (patch: Record<string, unknown>) => void) => { listeners.set(id, listener); },
  unsubscribe: (id: string) => { listeners.delete(id); },
}));

// The bridge first, as the page loads it: these modules must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, keyboardEntryProps, register } from 'tl-react-bridge';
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
  register('TestInput', () => <input />);
  register('TestList', () => <div><button>New</button><ul tabIndex={0} {...keyboardEntryProps()} /></div>);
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

/** Displays objects below a command, and marks where the keyboard enters. */
const LIST = { controlId: 'list', module: 'TestList', state: {} };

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

describe('the focus when a tab disappears', () => {
  const INPUT = { controlId: 'input', module: 'TestInput', state: {} };
  const tab = (id: string, hidden = false) => ({ id, label: id, hidden });

  /** Takes over a change of the state, and waits for the hand-over of the focus. */
  const receive = async (patch: Record<string, unknown>) => {
    act(() => listeners.get(ROOT_ID)!(patch));
    await act(() => new Promise<void>(resolve => setTimeout(resolve, 0)));
  };

  it('goes from the tab to the selected one, without any tab to the content', async () => {
    const root = draw({ tabs: [tab('a'), tab('b')], activeTabId: 'a', activeContent: INPUT });
    act(() => root.querySelector<HTMLElement>('[role="tab"]')!.focus());

    await receive({ tabs: [tab('a', true), tab('b')], activeTabId: 'b', activeContent: HINT });
    expect(document.activeElement).toBe(root.querySelector('[role="tab"][aria-selected="true"]'));

    await receive({ tabs: [tab('a', true), tab('b', true)], activeTabId: null });
    expect(document.activeElement).toBe(root.querySelector('.tl-tabs__panel'));
  });

  it('goes to the list in the content where the keyboard enters it, without any tab', async () => {
    const root = draw({ tabs: [tab('a')], activeTabId: 'a', activeContent: INPUT });
    act(() => root.querySelector<HTMLElement>('[role="tab"]')!.focus());

    await receive({ tabs: [tab('a', true)], activeTabId: null, activeContent: LIST });
    expect(document.activeElement).toBe(root.querySelector('ul'));
  });

  it('goes from the content of the tab to the selected one', async () => {
    const root = draw({ tabs: [tab('a'), tab('b')], activeTabId: 'a', activeContent: INPUT });
    act(() => root.querySelector('input')!.focus());

    await receive({ tabs: [tab('a', true), tab('b')], activeTabId: 'b', activeContent: HINT });
    expect(document.activeElement).toBe(root.querySelector('[role="tab"][aria-selected="true"]'));
  });

  it('stays where the user is when another tab disappears, and is not taken while all tabs stay', async () => {
    const root = draw({ tabs: [tab('a'), tab('b')], activeTabId: 'a', activeContent: INPUT });
    const input = root.querySelector('input')!;
    act(() => input.focus());

    await receive({ tabs: [tab('a'), tab('b', true)] });
    expect(document.activeElement).toBe(input);

    await receive({ activeContent: HINT });
    expect(document.activeElement).toBe(document.body);
  });
});
