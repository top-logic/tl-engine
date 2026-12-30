import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listener of every mounted control for the updates the server sends, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (state: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (state: Record<string, unknown>) => void) => {
    listeners.set(controlId, listener);
  },
  unsubscribe: (controlId: string) => {
    listeners.delete(controlId);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLTreeView from './TLTreeView';
import DisclosureTogglePart from './button/DisclosureTogglePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const TREE_ID = 'cursor-tree';

const TextContent: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

function nodeStates(ids: string[], selected: string[]): Record<string, unknown>[] {
  return ids.map(id => ({
    id,
    depth: 0,
    expandable: false,
    expanded: false,
    leaf: true,
    loading: false,
    selected: selected.includes(id),
    content: { controlId: 'text-' + id, module: 'CursorTreeTestText', state: {} },
  }));
}

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('ProgressBar', () => null);
  register('CursorTreeTestText', TextContent);
  register('TLTreeView', TLTreeView);
});

afterEach(() => {
  act(() => unmount(TREE_ID));
  findMountPoint(TREE_ID)?.remove();
  vi.unstubAllGlobals();
});

function mountTree(ids: string[], selected: string[] = [], selectionMode = 'single', serverCursor?: object): void {
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, TREE_ID);
  document.body.appendChild(element);
  act(() => mount(TREE_ID, 'TLTreeView', { nodes: nodeStates(ids, selected), selectionMode, cursor: serverCursor }, 'w', '/ctx'));
}

/** The server displays the given nodes. */
function show(ids: string[], selected: string[] = []): void {
  act(() => listeners.get(TREE_ID)!({ nodes: nodeStates(ids, selected) }));
}

function press(key: string): void {
  const tree = document.querySelector<HTMLElement>('[role="tree"]')!;
  act(() => {
    tree.focus();
    tree.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
  });
}

/** The ID of the node carrying the cursor, `null` for none. */
function cursor(): string | null {
  const node = document.querySelector('[data-tl-state~="cursor"]');
  return node ? node.querySelector('[id^="text-"]')!.id.substring('text-'.length) : null;
}

const click = (id: string) => act(() => document.getElementById('text-' + id)!.closest<HTMLElement>('[role="treeitem"]')!.click());

describe('the arrow keys after the node carrying the cursor is deleted', () => {
  it.each([
    ['ArrowDown', 'd'],
    ['ArrowUp', 'b'],
  ])('%s continues at the gap', (key, expected) => {
    mountTree(['a', 'b', 'c', 'd', 'e']);
    click('c');
    show(['a', 'b', 'c', 'd', 'e'], ['c']);
    show(['a', 'b', 'd', 'e']);
    expect(cursor()).toBeNull();

    press(key);
    expect(cursor()).toBe(expected);
  });

  it('continue at the gap a node selected elsewhere has left', () => {
    mountTree(['a', 'b', 'c', 'd'], ['c']);
    show(['a', 'b', 'd']);
    press('ArrowDown');
    expect(cursor()).toBe('d');
  });

  it('continue at the end when the last node is gone', () => {
    mountTree(['a', 'b', 'c']);
    click('c');
    show(['a', 'b']);
    press('ArrowDown');
    expect(cursor()).toBe('b');
  });

  it('follow the neighbours while other nodes come and go', () => {
    mountTree(['a', 'b', 'c', 'd', 'e']);
    click('c');
    show(['b', 'd', 'e']);
    show(['x', 'b', 'e']);
    press('ArrowDown');
    expect(cursor()).toBe('e');
  });

  it('continue at the gap although other nodes stay selected', () => {
    mountTree(['a', 'b', 'c', 'd'], ['a', 'c'], 'multi');
    click('c');
    show(['a', 'b', 'd'], ['a']);
    press('ArrowDown');
    expect(cursor()).toBe('d');
  });

  it('take up a node selected afterwards', () => {
    mountTree(['a', 'b', 'c', 'd']);
    click('c');
    show(['a', 'b', 'd']);
    show(['a', 'b', 'd'], ['a']);
    expect(cursor()).toBe('a');
    press('ArrowDown');
    expect(cursor()).toBe('b');
  });
});

describe('the cursor of a tree displayed at another place', () => {
  it('is where the user has moved it', () => {
    mountTree(['a', 'b', 'c'], ['a'], 'multi', { node: 'b', revision: 1 });
    expect(cursor()).toBe('b');
    press('ArrowDown');
    expect(cursor()).toBe('c');
  });

  it.each([
    ['ArrowDown', 'c'],
    ['ArrowUp', 'b'],
  ])('is at the gap its node has left, where %s continues', (key, expected) => {
    mountTree(['a', 'b', 'c'], ['a'], 'multi', { node: 'gone', revision: 0, gap: 2 });
    expect(cursor()).toBeNull();
    press(key);
    expect(cursor()).toBe(expected);
  });

  it('is at the gap at the end', () => {
    mountTree(['a', 'b'], [], 'multi', { node: 'gone', revision: 0, gap: 2 });
    press('ArrowUp');
    expect(cursor()).toBe('b');
  });

  it('is told to the server when an arrow key moves it without selecting', async () => {
    mountTree(['a', 'b', 'c'], ['a'], 'multi');
    press('ArrowDown');
    await act(async () => { await new Promise(resolve => setTimeout(resolve, 0)); });
    const sent = vi.mocked(fetch).mock.calls.map(([, init]) => String(init?.body)).join();
    expect(sent).toContain('moveCursor');
    expect(sent).toContain('"node":"b"');

    // The answer to an earlier key does not move it back.
    press('ArrowDown');
    act(() => listeners.get(TREE_ID)!({ cursor: { node: 'b', revision: 0 } }));
    expect(cursor()).toBe('c');
  });
});

describe('a node selected by the server', () => {
  /** The server gives the cursor to a node it has selected. */
  function select(ids: string[], selected: string[], node: string, revision: number): void {
    act(() => listeners.get(TREE_ID)!({ nodes: nodeStates(ids, selected), cursor: { node, revision } }));
  }

  it('takes the cursor from a node that is still displayed', () => {
    mountTree(['a', 'b']);
    click('a');
    show(['a', 'b'], ['a']);

    select(['a', 'a1', 'b'], ['a1'], 'a1', 1);
    expect(cursor()).toBe('a1');
    const tree = document.querySelector('[role="tree"]')!;
    expect(document.getElementById(tree.getAttribute('aria-activedescendant')!)!.querySelector('#text-a1')).not.toBeNull();

    press('ArrowDown');
    expect(cursor()).toBe('b');
    show(['a', 'a1', 'b'], ['b']);
    expect(cursor()).toBe('b');

    select(['a', 'a1', 'b'], ['a1'], 'a1', 2);
    expect(cursor()).toBe('a1');
  });

  it('is scrolled to once', () => {
    mountTree(['a', 'b', 'c']);
    click('a');
    show(['a', 'b', 'c'], ['a']);
    const scrolled = vi.spyOn(Element.prototype, 'scrollIntoView');
    try {
      select(['a', 'b', 'c'], ['b'], 'b', 1);
      expect(scrolled).toHaveBeenCalledTimes(1);
      press('ArrowDown');
      expect(scrolled).toHaveBeenCalledTimes(2);
    } finally {
      scrolled.mockRestore();
    }
  });

  it('does not take it when a late answer selects the node an arrow key has left', () => {
    mountTree(['a', 'b', 'c'], ['a']);
    press('ArrowDown');
    press('ArrowDown');
    show(['a', 'b', 'c'], ['b']);
    expect(cursor()).toBe('c');
  });
});

describe('a selected node whose parent is collapsed and expanded again', () => {
  it.each(['single', 'multi'])('has the cursor again in a tree of selection mode %s', (mode) => {
    const others = mode === 'multi' ? ['c'] : [];
    // Selected elsewhere, not by a gesture on the tree.
    mountTree(['a', 'b', 'b1', 'c'], ['b1', ...others], mode);
    expect(cursor()).toBe('b1');
    show(['a', 'b', 'c'], others);
    expect(cursor()).toBeNull();

    show(['a', 'b', 'b1', 'c'], ['b1', ...others]);
    expect(cursor()).toBe('b1');
  });

  it('has the cursor again while another node before it stays selected', () => {
    mountTree(['a', 'b', 'b1'], ['a'], 'multi');
    click('b1');
    show(['a', 'b', 'b1'], ['a', 'b1']);
    show(['a', 'b'], ['a']);
    show(['a', 'b', 'b1'], ['a', 'b1']);
    expect(cursor()).toBe('b1');
  });

  it('does not take the cursor back after the user has moved on', () => {
    mountTree(['b', 'b1', 'c'], ['b1'], 'multi');
    show(['b', 'c']);
    press('ArrowDown');
    expect(cursor()).toBe('c');

    show(['b', 'b1', 'c'], ['b1']);
    expect(cursor()).toBe('c');
  });

  it('is not scrolled to, while a node selected afterwards is', () => {
    mountTree(['b', 'b1', 'c', 'd'], ['b1']);
    const scrolled = vi.spyOn(Element.prototype, 'scrollIntoView');
    try {
      show(['b', 'c', 'd']);
      show(['b', 'b1', 'c', 'd'], ['b1']);
      expect(scrolled).not.toHaveBeenCalled();

      show(['b', 'b1', 'c', 'd'], ['d']);
      expect(scrolled).toHaveBeenCalledTimes(1);
      show(['b', 'b1', 'c', 'd'], ['b1']);
      expect(scrolled).toHaveBeenCalledTimes(2);
    } finally {
      scrolled.mockRestore();
    }
  });
});
