import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { FILL_CLASS, React, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLTreeView from './TLTreeView';
import TLStack from './TLStack';
import DisclosureTogglePart from './button/DisclosureTogglePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const TREE_ID = 'empty-tree';

const STACK_ID = 'tree-stack';

/** The state telling that the tree is narrowed to the hits of a search (ReactTreeControl.FILTERED). */
const FILTERED = 'filtered';

const TextContent: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

const NODE = {
  id: 'n0', depth: 0, expandable: false, expanded: false, leaf: true, loading: false, selected: false,
  content: { controlId: 'text-0', module: 'EmptyTreeTestText', state: {} },
};

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // jsdom implements neither CSS.escape nor a layout.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  Element.prototype.scrollIntoView = () => {};
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('ProgressBar', () => null);
  register('EmptyTreeTestText', TextContent);
  register('TLTreeView', TLTreeView);
  register('TLStack', TLStack);
});

let mounted: string;

afterEach(() => {
  act(() => unmount(mounted));
  findMountPoint(mounted)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

function mountControl(id: string, module: string, state: Record<string, unknown>): void {
  mounted = id;
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, id);
  document.body.appendChild(element);
  act(() => mount(id, module, state, 'w', '/ctx'));
}

const tree = () => document.querySelector<HTMLElement>('[role="tree"]')!;

describe('a tree without entries', () => {
  it.each([
    ['says that there are none', false, 'No entries'],
    ['says that nothing matches while it is narrowed', true, 'No matching entries.'],
  ])('%s', (_name, filtered, text) => {
    mountControl(TREE_ID, 'TLTreeView', { nodes: [], [FILTERED]: filtered });
    expect(tree().querySelectorAll('[role="treeitem"]')).toHaveLength(0);
    const status = tree().querySelector('.tl-status')!;
    expect(status.textContent).toBe(text);
    expect(status.getAttribute('role')).toBe('none');
    // The text describes the tree, which has the focus.
    expect(document.getElementById(tree().getAttribute('aria-describedby')!)).toBe(status);
    expect(tree().hasAttribute('aria-activedescendant')).toBe(false);
  });

  it('shows no text beside entries', () => {
    mountControl(TREE_ID, 'TLTreeView', { nodes: [NODE], [FILTERED]: true });
    expect(tree().querySelector('.tl-status')).toBeNull();
    expect(tree().hasAttribute('aria-describedby')).toBe(false);
  });
});

describe('the height of a tree', () => {
  it('is the one its container offers, also through a stack around it', () => {
    mountControl(STACK_ID, 'TLStack', {
      children: [{ controlId: TREE_ID, module: 'TLTreeView', state: { nodes: [NODE] } }],
    });
    expect(tree().classList).toContain(FILL_CLASS);
    expect(document.getElementById(STACK_ID)!.classList).toContain(FILL_CLASS);
  });
});
