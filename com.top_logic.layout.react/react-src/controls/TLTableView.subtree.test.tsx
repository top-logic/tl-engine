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

const TABLE_ID = 'subtree-table';

/** The command selecting a row (TableViewControl.CMD_SELECT). */
const CMD_SELECT = 'select';

/** The command selecting or deselecting the subtree of a row (TableViewControl.CMD_SELECT_SUBTREE). */
const CMD_SELECT_SUBTREE = 'selectSubtree';

/** The command of the header checkbox (TableViewControl.CMD_SELECT_ALL). */
const CMD_SELECT_ALL = 'selectAll';

/** The argument naming the row of a command. */
const ARG_ROW_ID = 'rowId';

/** The argument of a {@link CMD_SELECT} toggling the row into the selection. */
const ARG_CTRL_KEY = 'ctrlKey';

/** The argument of a {@link CMD_SELECT} extending the selection up to the row. */
const ARG_SHIFT_KEY = 'shiftKey';

/** The argument of {@link CMD_SELECT_SUBTREE} and {@link CMD_SELECT_ALL}: select or deselect. */
const ARG_SELECTED = 'selected';

/** The state key of the subtree states of the rows (TableViewControl.SUBTREE_SELECTION). */
const SUBTREE_SELECTION = 'subtreeSelection';

/** The key of the row index of a subtree state. */
const SUBTREE_INDEX = 'index';

/** The key of how completely the rows below the row are selected, in a subtree state. */
const SUBTREE_DESCENDANTS = 'descendants';

/** The state key of the selected rows. */
const SELECTED_ROWS = 'selectedRows';

/** The state key of what the header checkbox shows. */
const SELECT_ALL_STATE = 'selectAllState';

const NONE = 'none';

const SOME = 'some';

const ALL = 'all';

/** The class of a box drawn outlined (CheckboxPartProps.outlined). */
const OUTLINED_CLASS = 'tl-checkbox--outlined';

/** The column of every row. */
const COL_INFO = 'info';

/** The stand-in for a value displayed in a cell. */
const TextCell: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

function row(index: number): Record<string, unknown> {
  return {
    id: 'r' + index,
    index,
    cells: { [COL_INFO]: { controlId: 'text-' + index, module: 'SubtreeTestText', state: {} } },
  };
}

/** The subtree state of the row of the given index. */
function subtree(index: number, descendants: string): Record<string, unknown> {
  return { [SUBTREE_INDEX]: index, [SUBTREE_DESCENDANTS]: descendants };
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
  register('SubtreeTestText', TextCell);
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

/** Mounts a table of the given number of rows selecting several of them, and records the commands it sends. */
function mountTable(state: Record<string, unknown>, rowCount = 4): void {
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
    rows: Array.from({ length: rowCount }, (_, index) => row(index)),
    totalRowCount: rowCount,
    viewportStart: 0,
    selectionMode: 'multi',
    ...state,
  }, 'w', '/ctx'));
}

/** The checkbox of the row of the given index. */
function rowBox(index: number): HTMLInputElement {
  const rowElement = document.getElementById('text-' + index)?.closest('[role="row"]');
  const box = rowElement?.querySelector<HTMLInputElement>('input[type="checkbox"]');
  expect(box, 'checkbox of row ' + index).toBeTruthy();
  return box!;
}

/** The checkbox of the header. */
function headerBox(): HTMLInputElement {
  const box = document.querySelector<HTMLInputElement>('[role="columnheader"] input[type="checkbox"]');
  expect(box).toBeTruthy();
  return box!;
}

/** What a checkbox shows: its tick, its dash, and whether it is drawn outlined instead of filled. */
type Shown = { checked: boolean; indeterminate: boolean; outlined: boolean };

/** What the given checkbox shows. */
function shown(box: HTMLInputElement): Shown {
  return { checked: box.checked, indeterminate: box.indeterminate, outlined: box.classList.contains(OUTLINED_CLASS) };
}

/** Clicks the given checkbox. */
function click(box: HTMLInputElement): void {
  act(() => box.click());
}

/** Waits until the table has sent the given commands. */
async function expectSent(expected: Sent[]): Promise<void> {
  await vi.waitFor(() => expect(sent).toEqual(expected));
}

describe('the checkbox of a row in a table selecting subtrees', () => {
  /**
   * Row 0: nothing selected; row 1: the row selected, nothing below it; row 2: the subtree selected
   * completely; row 3: the rows below it selected, the row not.
   */
  const states = {
    [SELECTED_ROWS]: [1, 2],
    [SUBTREE_SELECTION]: [
      subtree(0, NONE),
      subtree(1, NONE),
      subtree(2, ALL),
      subtree(3, ALL),
    ],
  };

  /**
   * One row per combination of the selection of the row and of the rows below it: row 0 nothing,
   * row 1 the row alone, row 2 the row and some rows below it, row 3 the row and all rows below it,
   * row 4 some rows below the row, the row not, row 5 all rows below the row, the row not.
   */
  const combinations = {
    [SELECTED_ROWS]: [1, 2, 3],
    [SUBTREE_SELECTION]: [
      subtree(0, NONE),
      subtree(1, NONE),
      subtree(2, SOME),
      subtree(3, ALL),
      subtree(4, SOME),
      subtree(5, ALL),
    ],
  };

  it('is empty where neither the row nor a row below it is selected', () => {
    mountTable(combinations, 6);
    expect(shown(rowBox(0))).toEqual({ checked: false, indeterminate: false, outlined: false });
  });

  it('shows an outlined tick where the row is selected and none of the rows below it', () => {
    mountTable(combinations, 6);
    expect(shown(rowBox(1))).toEqual({ checked: true, indeterminate: false, outlined: true });
  });

  it('shows an outlined tick where the row is selected and some of the rows below it', () => {
    mountTable(combinations, 6);
    expect(shown(rowBox(2))).toEqual({ checked: true, indeterminate: false, outlined: true });
  });

  it('shows a filled tick where the row and all rows below it are selected', () => {
    mountTable(combinations, 6);
    expect(shown(rowBox(3))).toEqual({ checked: true, indeterminate: false, outlined: false });
  });

  it('shows an outlined dash where some rows below the row are selected, the row not', () => {
    mountTable(combinations, 6);
    expect(shown(rowBox(4))).toEqual({ checked: false, indeterminate: true, outlined: true });
  });

  it('shows a filled dash where all rows below the row are selected, the row not', () => {
    mountTable(combinations, 6);
    expect(shown(rowBox(5))).toEqual({ checked: false, indeterminate: true, outlined: false });
  });

  it('tells the row selected alone from the rows below it selected without the row', () => {
    mountTable(combinations, 6);
    expect(shown(rowBox(1))).not.toEqual(shown(rowBox(4)));
    expect(rowBox(1).checked).toBe(true);
    expect(rowBox(4).checked).toBe(false);
  });

  it('draws a selected row without rows below it as an ordinary checked box', () => {
    // A row without counting rows below it reports all of them selected exactly while it is selected.
    mountTable({ [SELECTED_ROWS]: [0], [SUBTREE_SELECTION]: [subtree(0, ALL), subtree(1, NONE)] });
    expect(shown(rowBox(0))).toEqual({ checked: true, indeterminate: false, outlined: false });
    expect(shown(rowBox(1))).toEqual({ checked: false, indeterminate: false, outlined: false });
  });

  it('selects the row where nothing is selected', async () => {
    mountTable(states);
    click(rowBox(0));
    await expectSent([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r0', [ARG_CTRL_KEY]: true, [ARG_SHIFT_KEY]: false } }]);
  });

  it('selects the subtree where the row alone is selected', async () => {
    mountTable(states);
    click(rowBox(1));
    await expectSent([{ command: CMD_SELECT_SUBTREE, args: { [ARG_ROW_ID]: 'r1', [ARG_SELECTED]: true } }]);
  });

  it('deselects the row where the subtree is selected completely', async () => {
    mountTable(states);
    click(rowBox(2));
    await expectSent([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r2', [ARG_CTRL_KEY]: true, [ARG_SHIFT_KEY]: false } }]);
  });

  it('deselects the subtree where the rows below the row are selected, the row not', async () => {
    mountTable(states);
    click(rowBox(3));
    await expectSent([{ command: CMD_SELECT_SUBTREE, args: { [ARG_ROW_ID]: 'r3', [ARG_SELECTED]: false } }]);
  });

  it('toggles the row where some of the rows below it are selected', async () => {
    mountTable({
      [SELECTED_ROWS]: [0],
      [SUBTREE_SELECTION]: [subtree(0, SOME), subtree(1, NONE), subtree(2, NONE), subtree(3, NONE)],
    });
    expect(shown(rowBox(0))).toEqual({ checked: true, indeterminate: false, outlined: true });
    click(rowBox(0));
    await expectSent([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r0', [ARG_CTRL_KEY]: true, [ARG_SHIFT_KEY]: false } }]);
  });

  it('follows the subtree states the server sends', () => {
    mountTable(states);
    act(() => listeners.get(TABLE_ID)!({ [SUBTREE_SELECTION]: [subtree(0, ALL)], [SELECTED_ROWS]: [0] }));
    expect(shown(rowBox(0))).toEqual({ checked: true, indeterminate: false, outlined: false });
  });

  it('leaves the header checkbox selecting all rows', async () => {
    mountTable({ ...states, [SELECT_ALL_STATE]: SOME });
    expect(headerBox().indeterminate).toBe(true);
    click(headerBox());
    await expectSent([{ command: CMD_SELECT_ALL, args: { [ARG_SELECTED]: true } }]);
  });
});

describe('the checkbox of a row in a flat table', () => {
  it('shows the selection of the row and toggles it', async () => {
    mountTable({ [SELECTED_ROWS]: [1] });

    expect([0, 1].map(index => shown(rowBox(index)))).toEqual([
      { checked: false, indeterminate: false, outlined: false },
      { checked: true, indeterminate: false, outlined: false },
    ]);

    click(rowBox(1));
    await expectSent([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r1', [ARG_CTRL_KEY]: true, [ARG_SHIFT_KEY]: false } }]);
  });

  it('deselects all rows from the checked header', async () => {
    mountTable({ [SELECTED_ROWS]: [0, 1, 2, 3], [SELECT_ALL_STATE]: ALL });
    expect(headerBox().checked).toBe(true);
    click(headerBox());
    await expectSent([{ command: CMD_SELECT_ALL, args: { [ARG_SELECTED]: false } }]);
  });
});
