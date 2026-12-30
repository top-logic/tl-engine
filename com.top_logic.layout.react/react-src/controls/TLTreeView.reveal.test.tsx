import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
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

const TREE_ID = 'reveal-tree';

/** The height of a node. */
const ROW = 20;

/** The state telling that the tree is narrowed to the hits of a search (ReactTreeControl.FILTERED). */
const FILTERED = 'filtered';

const TextContent: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

/** The visible height of the tree, and the callbacks observing it. */
let boxHeight = 0;
const observers = new Set<() => void>();

/** Nodes `0` to `count - 1`, one of them selected. */
function nodeStates(count: number, selected: number | null): Record<string, unknown>[] {
  return Array.from({ length: count }, (_, n) => ({
    id: String(n),
    depth: 0,
    expandable: false,
    expanded: false,
    leaf: true,
    loading: false,
    selected: n === selected,
    content: { controlId: 'text-' + n, module: 'RevealTreeTestText', state: {} },
  }));
}

const tree = () => document.querySelector<HTMLElement>('[role="tree"]')!;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  Element.prototype.scrollIntoView = () => {};
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('ProgressBar', () => null);
  register('RevealTreeTestText', TextContent);
  register('TLTreeView', TLTreeView);
});

// jsdom lays nothing out: the nodes stand one below the other in a box of the given height.
beforeEach(() => {
  boxHeight = 5 * ROW;
  const isTree = (element: Element) => element.getAttribute('role') === 'tree';
  vi.spyOn(Element.prototype, 'clientHeight', 'get').mockImplementation(function (this: Element) {
    return isTree(this) ? boxHeight : ROW;
  });
  vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockImplementation(function (this: Element) {
    return isTree(this) ? this.children.length * ROW : ROW;
  });
  vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
    const top = isTree(this) ? 0 : [...tree().children].indexOf(this) * ROW - tree().scrollTop;
    return new DOMRect(0, top, 100, isTree(this) ? boxHeight : ROW);
  });
});

afterEach(() => {
  act(() => unmount(TREE_ID));
  findMountPoint(TREE_ID)?.remove();
  observers.clear();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

function mountTree(state: Record<string, unknown>): void {
  vi.stubGlobal('ResizeObserver', class {
    constructor(private readonly _callback: () => void) {}
    observe(element: Element): void {
      if (element.getAttribute('role') === 'tree') observers.add(this._callback);
    }
    unobserve(): void {}
    disconnect(): void {
      observers.delete(this._callback);
    }
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, TREE_ID);
  document.body.appendChild(element);
  act(() => mount(TREE_ID, 'TLTreeView', state, 'w', '/ctx'));
}

const update = (state: Record<string, unknown>) => act(() => listeners.get(TREE_ID)!(state));

/** The container gives the tree another height. */
function resize(height: number): void {
  boxHeight = height;
  act(() => [...observers].forEach(callback => callback()));
}

/** The user turns the mouse wheel over the tree, which scrolls to the given offset. */
function scrollByUser(offset: number): void {
  act(() => {
    tree().dispatchEvent(new WheelEvent('wheel', { bubbles: true }));
    tree().scrollTop = offset;
  });
}

describe('a tree displayed for the first time', () => {
  it('shows its selected entry, without taking the focus', () => {
    mountTree({ nodes: nodeStates(50, 30) });
    expect(tree().scrollTop).toBe(26 * ROW);
    expect(document.activeElement).toBe(document.body);
  });

  it('shows it as soon as its container bounds the tree', () => {
    boxHeight = 50 * ROW;
    mountTree({ nodes: nodeStates(50, 30) });
    expect(tree().scrollTop).toBe(0);
    resize(5 * ROW);
    expect(tree().scrollTop).toBe(26 * ROW);
  });

  it('stays where it is while the entry is visible', () => {
    mountTree({ nodes: nodeStates(50, 3) });
    expect(tree().scrollTop).toBe(0);
  });

  it('stays where the user has scrolled it to', () => {
    mountTree({ nodes: nodeStates(50, 30) });
    scrollByUser(0);
    resize(4 * ROW);
    update({ nodes: nodeStates(50, 30) });
    expect(tree().scrollTop).toBe(0);
  });

  it('shows the entry when it becomes visible itself, whatever the user did before', () => {
    boxHeight = 0;
    mountTree({ nodes: nodeStates(50, 30) });
    act(() => document.body.dispatchEvent(new MouseEvent('pointerdown', { bubbles: true })));
    resize(5 * ROW);
    expect(tree().scrollTop).toBe(26 * ROW);
  });
});

describe('a tree whose search is cleared', () => {
  it('shows the selected entry', () => {
    mountTree({ nodes: nodeStates(50, 30) });
    scrollByUser(0);
    update({ nodes: nodeStates(31, 30).slice(30), [FILTERED]: true });
    update({ nodes: nodeStates(50, 30), [FILTERED]: false });
    expect(tree().scrollTop).toBe(26 * ROW);
  });

  it('shows an entry that was no hit and is selected again in a later update', () => {
    mountTree({ nodes: nodeStates(50, 30) });
    scrollByUser(0);
    update({ nodes: nodeStates(2, null), [FILTERED]: true });
    update({ [FILTERED]: false });
    update({ nodes: nodeStates(50, null) });
    update({ nodes: nodeStates(50, 30) });
    expect(tree().scrollTop).toBe(26 * ROW);
  });

  it('is not moved while the search only changes', () => {
    mountTree({ nodes: nodeStates(50, 30), [FILTERED]: true });
    scrollByUser(0);
    update({ nodes: nodeStates(40, 30), [FILTERED]: true });
    expect(tree().scrollTop).toBe(0);
  });
});
