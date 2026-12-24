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
import { LONG_PRESS_EVENT, React, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import ButtonPart from './button/ButtonPart';
import TLDataGrid from './TLDataGrid';
import TLStack from './TLStack';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command a control sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const CONTROL_ID = 'locked-items';

/** The commands of the containers (ReactLayoutControl, ReactDataGridControl). */
const SELECT_ITEM = 'selectItem';
const ACTIVATE_ITEM = 'activateItem';
const SELECT_CARD = 'selectCard';

/** The index of the locked item. */
const LOCKED = 1;

/** The stand-in for the content of an item, holding a button of its own. */
const Content: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}><button type="button">do</button></span>;

const contents = [0, 1, 2].map((n) => ({ controlId: 'content-' + n, module: 'LockedItemsContent', state: {} }));

let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('Badge', () => null);
  register('LockedItemsContent', Content);
  register('TLStack', TLStack);
  register('TLDataGrid', TLDataGrid);
});

afterEach(() => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Mounts the control and records the commands it sends. */
function mountControl(module: string, state: Record<string, unknown>): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === CONTROL_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  document.body.appendChild(element);
  act(() => mount(CONTROL_ID, module, state, 'w', '/ctx'));
}

const KEYS = ['k0', 'k1', 'k2'];

const OPEN = { label: 'Open', disabled: false, tooltip: null };

/** A list of three items, the one at {@link LOCKED} locked and without an action. */
function mountList(state: Record<string, unknown>): void {
  mountControl('TLStack', { children: contents, itemKeys: KEYS, locked: [KEYS[LOCKED]], ...state });
}

/** A board of one column with three cards, the one at {@link LOCKED} locked. */
function mountGrid(state: Record<string, unknown>): void {
  const cards = contents.map((content, n) => ({
    key: KEYS[n], content, draggable: true, ...(n === LOCKED ? { locked: true } : {}),
  }));
  mountControl('TLDataGrid', { columns: [{ key: 'c', label: 'C', count: 3, cards }], rows: [], selected: [], ...state });
}

/** The wrapper of the item with the given index. */
function itemAt(index: number): HTMLElement {
  const element = document.getElementById('content-' + index)?.closest<HTMLElement>('.tl-item');
  expect(element, 'item ' + index).toBeTruthy();
  return element!;
}

/** Makes every gesture that selects an item, on the item with the given index. */
function selectGestures(index: number): void {
  const item = itemAt(index);
  act(() => {
    item.click();
    item.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', bubbles: true, cancelable: true }));
    item.dispatchEvent(new CustomEvent(LONG_PRESS_EVENT, { bubbles: true }));
  });
}

const words = (index: number) => (itemAt(index).getAttribute('data-tl-state') ?? '').split(' ').filter(Boolean);

const CONTAINERS: [string, (state: Record<string, unknown>) => void, string, string][] = [
  ['list', (state) => mountList({ selectable: true, selected: [], ...state }), SELECT_ITEM, 'key'],
  ['data grid', mountGrid, SELECT_CARD, 'card'],
];

describe.each(CONTAINERS)('an item of a %s that cannot be selected', (_name, mountItems, command, keyArgument) => {
  it.each([false, true])('announces no selection state (several: %s)', (multiSelect) => {
    mountItems({ multiSelect });
    expect(itemAt(LOCKED).getAttribute('role')).toBe('option');
    expect(itemAt(LOCKED).hasAttribute('aria-selected')).toBe(false);
    expect(words(LOCKED)).toEqual(['locked']);
    expect(itemAt(0).getAttribute('aria-selected')).toBe('false');
    expect(words(0)).toEqual([]);
  });

  it('ignores click, Space and long press, which select any other item', async () => {
    mountItems({ multiSelect: true });
    selectGestures(LOCKED);
    selectGestures(0);
    await vi.waitFor(() => expect(sent).toHaveLength(3));
    const args = { [keyArgument]: KEYS[0], range: false };
    expect(sent).toEqual([
      { command, args: { ...args, toggle: false } },
      { command, args: { ...args, toggle: false } },
      { command, args: { ...args, toggle: true } },
    ]);
  });
});

it('a locked card is still dragged', () => {
  mountGrid({ dragEnabled: true });
  expect(itemAt(LOCKED).getAttribute('draggable')).toBe('true');
});

describe('a locked item of an activatable list', () => {
  const itemActions = [OPEN, null, OPEN];

  it('is not opened by a double-click or Enter and has no open button', async () => {
    mountList({ selectable: true, selected: [], itemActions, activationButton: true });
    expect(itemAt(LOCKED).querySelector('.tl-overlay__action')).toBeNull();
    expect(itemAt(2).querySelector('.tl-overlay__action')).toBeTruthy();
    for (const index of [LOCKED, 2]) {
      act(() => {
        itemAt(index).dispatchEvent(new MouseEvent('dblclick', { bubbles: true }));
        itemAt(index).dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true }));
      });
    }
    await vi.waitFor(() => expect(sent).toHaveLength(2));
    expect(sent).toEqual([
      { command: ACTIVATE_ITEM, args: { key: KEYS[2] } },
      { command: ACTIVATE_ITEM, args: { key: KEYS[2] } },
    ]);
  });

  it('is not opened by a click in a list without selection', async () => {
    mountList({ itemActions });
    expect(words(LOCKED)).toEqual(['locked']);
    expect(words(0)).toEqual([]);
    act(() => itemAt(LOCKED).click());
    act(() => itemAt(0).click());
    await vi.waitFor(() => expect(sent).toEqual([{ command: ACTIVATE_ITEM, args: { key: KEYS[0] } }]));
  });
});
