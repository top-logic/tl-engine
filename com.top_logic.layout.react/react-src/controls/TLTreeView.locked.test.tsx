import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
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

/** A command the tree sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const TREE_ID = 'locked-tree';

/** The entry of a node that cannot be selected (ReactTreeControl.NODE_LOCKED). */
const NODE_LOCKED = 'locked';

/** The commands of the tree (ReactTreeControl). */
const SELECT_COMMAND = 'select';
const ACTIVATE_COMMAND = 'activate';
const EXPAND_COMMAND = 'expand';
const CONTEXT_MENU_COMMAND = 'contextMenu';

/** The index of the locked node, which can be expanded. */
const LOCKED = 1;

/** The stand-in for the content of a node. */
const TextContent: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

/** The three nodes of the tree, the one at {@link LOCKED} locked if asked for. */
function nodeStates(locked: boolean): Record<string, unknown>[] {
  return [0, 1, 2].map((index) => ({
    id: 'n' + index,
    depth: 0,
    expandable: index === LOCKED,
    expanded: false,
    leaf: index !== LOCKED,
    loading: false,
    selected: false,
    content: { controlId: 'text-' + index, module: 'LockedTreeTestText', state: {} },
    ...(locked && index === LOCKED ? { [NODE_LOCKED]: true } : {}),
  }));
}

let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('ProgressBar', () => null);
  register('LockedTreeTestText', TextContent);
  register('TLTreeView', TLTreeView);
});

afterEach(() => {
  act(() => unmount(TREE_ID));
  findMountPoint(TREE_ID)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Mounts the tree with the node at {@link LOCKED} locked, and records the commands it sends. */
function mountTree(state: Record<string, unknown>): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === TREE_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, TREE_ID);
  document.body.appendChild(element);
  act(() => mount(TREE_ID, 'TLTreeView', { nodes: nodeStates(true), selectionMode: 'single', ...state }, 'w', '/ctx'));
}

/** The node of the given index. */
function nodeAt(index: number): HTMLElement {
  const element = document.getElementById('text-' + index)?.closest<HTMLElement>('[role="treeitem"]');
  expect(element, 'node ' + index).toBeTruthy();
  return element!;
}

/** Whether the given node carries the given word in its state attribute. */
function hasState(node: HTMLElement, word: string): boolean {
  return (node.getAttribute('data-tl-state') ?? '').split(' ').includes(word);
}

/** Presses a key on the tree. */
function press(key: string, shiftKey = false): void {
  const tree = document.querySelector<HTMLElement>('[role="tree"]')!;
  act(() => {
    tree.focus();
    tree.dispatchEvent(new KeyboardEvent('keydown', { key, shiftKey, bubbles: true, cancelable: true }));
  });
}

/** The arguments of a click on the node of the given index. */
const click = (index: number) => ({ nodeId: 'n' + index, ctrlKey: false, shiftKey: false });

describe('a node that cannot be selected', () => {
  it.each(['single', 'multi'])('announces no selection state in the mode %s', (selectionMode) => {
    mountTree({ selectionMode });
    expect(nodeAt(LOCKED).hasAttribute('aria-selected')).toBe(false);
    expect(hasState(nodeAt(LOCKED), 'locked')).toBe(true);
    expect(nodeAt(0).getAttribute('aria-selected')).toBe('false');
    expect(hasState(nodeAt(0), 'locked')).toBe(false);
  });

  it('takes the cursor on a click, and ignores Space, Enter and a double-click', async () => {
    mountTree({ selectionMode: 'multi' });
    act(() => nodeAt(LOCKED).click());
    expect(hasState(nodeAt(LOCKED), 'cursor')).toBe(true);
    press(' ');
    press('Enter');
    act(() => {
      nodeAt(LOCKED).dispatchEvent(new MouseEvent('dblclick', { bubbles: true }));
    });
    act(() => {
      nodeAt(2).dispatchEvent(new MouseEvent('dblclick', { bubbles: true }));
    });
    press(' ');
    await vi.waitFor(() => expect(sent).toEqual([
      { command: SELECT_COMMAND, args: click(LOCKED) },
      { command: ACTIVATE_COMMAND, args: { nodeId: 'n2' } },
      { command: SELECT_COMMAND, args: { nodeId: 'n2', ctrlKey: true, shiftKey: false } },
    ]));
  });

  it('tells the server that an arrow key moved the cursor there', async () => {
    mountTree({});
    act(() => nodeAt(0).click());
    press('ArrowDown');
    expect(hasState(nodeAt(LOCKED), 'cursor')).toBe(true);
    await vi.waitFor(() => expect(sent).toEqual([
      { command: SELECT_COMMAND, args: click(0) },
      { command: SELECT_COMMAND, args: { ...click(LOCKED), cursorMove: true } },
    ]));
  });

  it('is expanded and offers its context menu', async () => {
    mountTree({ ownContextMenu: true });
    act(() => nodeAt(LOCKED).querySelector('button')!.click());
    act(() => {
      nodeAt(LOCKED).dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 1, clientY: 2 }));
    });
    await vi.waitFor(() => expect(sent).toEqual([
      { command: EXPAND_COMMAND, args: { nodeId: 'n1' } },
      { command: CONTEXT_MENU_COMMAND, args: { nodeId: 'n1', x: 1, y: 2 } },
    ]));
  });

  it('announces its selection state once the server frees it', () => {
    mountTree({});
    act(() => listeners.get(TREE_ID)!({ nodes: nodeStates(false) }));
    expect(nodeAt(LOCKED).getAttribute('aria-selected')).toBe('false');
    expect(hasState(nodeAt(LOCKED), 'locked')).toBe(false);
  });
});
