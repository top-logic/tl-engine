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
import TLTableView from './TLTableView';
import ButtonPart from './button/ButtonPart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import ChipPart from './chip/ChipPart';
import SkeletonPart from './skeleton/SkeletonPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import BadgePart from './chip/BadgePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command the table sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const TABLE_ID = 'locked-table';

/** The entry of a row that cannot be selected (TableViewControl.ROW_LOCKED). */
const ROW_LOCKED = 'locked';

/** The state key of the keyboard cursor row index. */
const CURSOR_INDEX = 'cursorIndex';

/** The state key of the id of the row at the keyboard cursor. */
const CURSOR_ID = 'cursorId';

/** The command selecting a row (TableViewControl.CMD_SELECT). */
const CMD_SELECT = 'select';

/** The column of every row. */
const COL_INFO = 'info';

/** The index of the locked row. */
const LOCKED = 1;

/** The stand-in for a value displayed in a cell. */
const TextCell: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

/** The three rows of the table, the one at {@link LOCKED} locked if asked for. */
function rowStates(locked: boolean): Record<string, unknown>[] {
  return [0, 1, 2].map((index) => ({
    id: 'r' + index,
    index,
    cells: { [COL_INFO]: { controlId: 'text-' + index, module: 'LockedTestText', state: {} } },
    ...(locked && index === LOCKED ? { [ROW_LOCKED]: true } : {}),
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
  registerPart('Button', ButtonPart);
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('TextInput', TextInputPart);
  registerPart('Chip', ChipPart);
  registerPart('Skeleton', SkeletonPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Badge', BadgePart);
  register('LockedTestText', TextCell);
  register('TLTableView', TLTableView);
});

afterEach(() => {
  act(() => unmount(TABLE_ID));
  findMountPoint(TABLE_ID)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Mounts the table with the row at {@link LOCKED} locked, and records the commands it sends. */
function mountTable(state: Record<string, unknown>): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === TABLE_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, TABLE_ID);
  document.body.appendChild(element);
  act(() => mount(TABLE_ID, 'TLTableView', {
    columns: [{ name: COL_INFO, label: 'Info', width: 100, sortable: false }],
    rows: rowStates(true),
    totalRowCount: 3,
    viewportStart: 0,
    selectionMode: 'multi',
    ...state,
  }, 'w', '/ctx'));
}

/** The row of the given index. */
function rowAt(index: number): HTMLElement {
  const element = document.getElementById('text-' + index)?.closest<HTMLElement>('[role="row"]');
  expect(element, 'row ' + index).toBeTruthy();
  return element!;
}

/** Whether the given row carries the given word in its state attribute. */
function hasState(row: HTMLElement, word: string): boolean {
  return (row.getAttribute('data-tl-state') ?? '').split(' ').includes(word);
}

/** The checkbox in the given element, `null` if it has none. */
function boxIn(element: Element): Element | null {
  return element.querySelector('input[type="checkbox"]');
}

/** Presses Space on the grid. */
function pressSpace(): void {
  const grid = document.querySelector<HTMLElement>('[role="grid"]')!;
  act(() => {
    grid.focus();
    grid.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', code: 'Space', bubbles: true, cancelable: true }));
  });
}

describe('a row that cannot be selected', () => {
  it('has no checkbox, while the other rows and the header have one', () => {
    mountTable({});
    expect(boxIn(rowAt(LOCKED))).toBeNull();
    expect(boxIn(rowAt(0))).not.toBeNull();
    expect(boxIn(rowAt(2))).not.toBeNull();
    expect(boxIn(document.querySelector('[role="columnheader"]')!)).not.toBeNull();
  });

  it('keeps its cell in the selection column', () => {
    mountTable({});
    expect(rowAt(LOCKED).querySelectorAll('[role="gridcell"]').length)
      .toBe(rowAt(0).querySelectorAll('[role="gridcell"]').length);
  });

  it.each(['single', 'multi'])('announces no selection state in the mode %s', (selectionMode) => {
    mountTable({ selectionMode });
    expect(rowAt(LOCKED).hasAttribute('aria-selected')).toBe(false);
    expect(hasState(rowAt(LOCKED), 'locked')).toBe(true);
    expect(rowAt(0).getAttribute('aria-selected')).toBe('false');
    expect(hasState(rowAt(0), 'locked')).toBe(false);
  });

  it('gives the grid the focus and tells the server of a click', async () => {
    mountTable({});
    act(() => document.getElementById('text-' + LOCKED)!.click());
    expect(document.activeElement?.getAttribute('role')).toBe('grid');
    await vi.waitFor(() => expect(sent).toEqual([
      { command: CMD_SELECT, args: { rowId: 'r1', ctrlKey: false, shiftKey: false } },
    ]));
  });

  it('ignores Space, which toggles any other row', async () => {
    mountTable({ [CURSOR_INDEX]: LOCKED, [CURSOR_ID]: 'r1' });
    pressSpace();
    act(() => listeners.get(TABLE_ID)!({ [CURSOR_INDEX]: 2, [CURSOR_ID]: 'r2' }));
    pressSpace();
    await vi.waitFor(() => expect(sent).toEqual([
      { command: CMD_SELECT, args: { rowId: 'r2', ctrlKey: true, shiftKey: false } },
    ]));
  });

  it('gets its checkbox once the server frees it', () => {
    mountTable({});
    act(() => listeners.get(TABLE_ID)!({ rows: rowStates(false) }));
    expect(boxIn(rowAt(LOCKED))).not.toBeNull();
    expect(rowAt(LOCKED).getAttribute('aria-selected')).toBe('false');
  });
});
