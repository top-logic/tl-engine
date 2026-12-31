import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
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

/** The options of every command enqueued to the command channel, by command name. */
const enqueued = vi.hoisted(() => [] as { command: string; options: unknown }[]);

vi.mock('../bridge/command-channel', async (importOriginal) => {
  const original = await importOriginal<typeof import('../bridge/command-channel')>();
  return {
    ...original,
    enqueueCommand: (...args: Parameters<typeof original.enqueueCommand>) => {
      enqueued.push({ command: args[1].command, options: args[2] });
      return original.enqueueCommand(...args);
    },
  };
});

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLTableView from './TLTableView';
import TLTextInput from './TLTextInput';
import TLButton from './TLButton';
import ButtonPart from './button/ButtonPart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import FieldValuePart from './form/FieldValuePart';
import ChipPart from './chip/ChipPart';
import SkeletonPart from './skeleton/SkeletonPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import BadgePart from './chip/BadgePart';
import TLDatePicker from './TLDatePicker';
import MonthGridPart from './calendar/MonthGridPart';
import TimeBandsPart from './calendar/TimeBandsPart';
import { activeShortcuts, initKeyboardDispatcher } from '../bridge/keyboard-dispatcher';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command the table sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const TABLE_ID = 'table';

/** The command selecting a row (TableViewControl.CMD_SELECT). */
const CMD_SELECT = 'select';

/** The argument of a {@link CMD_SELECT} naming the row. */
const ARG_ROW_ID = 'rowId';

/** The argument of a {@link CMD_SELECT} toggling the row into the selection. */
const ARG_CTRL_KEY = 'ctrlKey';

/** The argument of a {@link CMD_SELECT} extending the selection up to the row. */
const ARG_SHIFT_KEY = 'shiftKey';

/** The state key switching on the selection of a row by the focus of a control in its cells. */
const SELECT_ON_EDITOR_FOCUS = 'selectOnEditorFocus';

/** The state key telling that a row is edited by selecting it (TableViewControl.EDIT_ON_SELECT). */
const EDIT_ON_SELECT = 'editOnSelect';

/** The column holding an editor in every row. */
const COL_NAME = 'name';

/** The column displaying text in every row. */
const COL_INFO = 'info';

/** The stand-in for an editor in a cell. */
const EditorCell: React.FC<TLCellProps> = ({ controlId }) => <input id={controlId} />;

/** The stand-in for a value displayed in a cell. */
const TextCell: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId} tabIndex={-1}>text</span>;

/** The stand-in for a command on a row. */
const ButtonCell: React.FC<TLCellProps> = ({ controlId }) => <button id={controlId}>Run</button>;

function row(index: number): Record<string, unknown> {
  return {
    id: 'r' + index,
    index,
    cells: {
      [COL_NAME]: { controlId: editorId(index), module: 'TableTestEditor', state: {} },
      [COL_INFO]: { controlId: textId(index), module: 'TableTestText', state: {} },
    },
  };
}

function editorId(index: number): string {
  return 'editor-' + index;
}

function textId(index: number): string {
  return 'text-' + index;
}

let sent: Sent[] = [];

/** The commands the controls in the cells sent. */
let sentByCells: Sent[] = [];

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
  registerPart('FieldValue', FieldValuePart);
  registerPart('Chip', ChipPart);
  registerPart('Skeleton', SkeletonPart);
  // The gear of the view is on every table.
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Badge', BadgePart);
  register('TableTestEditor', EditorCell);
  register('TableTestText', TextCell);
  register('TableTestButton', ButtonCell);
  register('TLTableView', TLTableView);
  registerPart('MonthGrid', MonthGridPart);
  registerPart('TimeBands', TimeBandsPart);
  register('TLDatePicker', TLDatePicker);
  initKeyboardDispatcher();
  register('TLTextInput', TLTextInput);
});

afterEach(async () => {
  act(() => unmount(TABLE_ID));
  findMountPoint(TABLE_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

/** Mounts a table of three rows with the given state, and records the commands it sends. */
function mountTable(state: Record<string, unknown>, parent: HTMLElement = document.body): void {
  sent = [];
  sentByCells = [];
  enqueued.length = 0;
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === TABLE_ID) {
      sent.push({ command: body.command, args: body.arguments });
    } else if (body.command !== undefined) {
      sentByCells.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, TABLE_ID);
  parent.appendChild(element);
  act(() => mount(TABLE_ID, 'TLTableView', {
    columns: [
      { name: COL_NAME, label: 'Name', width: 100, sortable: false },
      { name: COL_INFO, label: 'Info', width: 100, sortable: false },
    ],
    rows: [row(0), row(1), row(2)],
    totalRowCount: 3,
    viewportStart: 0,
    selectionMode: 'single',
    ...state,
  }, 'w', '/ctx'));
}

/** Waits until the command channel has handed all queued commands to fetch. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Delivers an update of the table's state, as the server sends it. */
function update(state: Record<string, unknown>): void {
  act(() => listeners.get(TABLE_ID)!(state));
}

/** Moves the focus to the element of the given ID, as a click or Tab does. */
function focus(id: string): void {
  act(() => document.getElementById(id)!.focus());
}

/** The selections the table sent. */
function selections(): Sent[] {
  return sent.filter(command => command.command === CMD_SELECT);
}

describe('a table whose rows are all edited', () => {
  it('selects the row of an editor taking the focus', async () => {
    mountTable({ [SELECT_ON_EDITOR_FOCUS]: true, selectedRows: [0] });
    focus(editorId(2));
    await settle();

    expect(selections()).toEqual([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r2', [ARG_CTRL_KEY]: false, [ARG_SHIFT_KEY]: false } }]);
  });

  it('selects the row of an editor clicked with Ctrl only by the focus', async () => {
    mountTable({ [SELECT_ON_EDITOR_FOCUS]: true, selectionMode: 'multi', selectedRows: [0] });
    const editor = document.getElementById(editorId(2))!;
    focus(editorId(2));
    act(() => {
      editor.dispatchEvent(new MouseEvent('click', { bubbles: true, ctrlKey: true }));
    });
    await settle();

    expect(selections()).toEqual([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r2', [ARG_CTRL_KEY]: false, [ARG_SHIFT_KEY]: false } }]);
  });

  it('sends nothing for the focus of an editor in the selected row', async () => {
    mountTable({ [SELECT_ON_EDITOR_FOCUS]: true, selectedRows: [1] });
    focus(editorId(1));
    await settle();

    expect(selections()).toEqual([]);
  });

  it('sends nothing for the focus of a displayed value', async () => {
    mountTable({ [SELECT_ON_EDITOR_FOCUS]: true, selectedRows: [0] });
    focus(textId(2));
    await settle();

    expect(selections()).toEqual([]);
  });
});

/** The state key letting Enter and Escape in an editor of a row save and discard the row. */
const ROW_EDIT_KEYS = 'rowEditKeys';

/** The command saving a row (TableViewControl.CMD_COMMIT_ROW). */
const CMD_COMMIT_ROW = 'commitRow';

/** The command discarding the changes of a row (TableViewControl.CMD_DISCARD_ROW). */
const CMD_DISCARD_ROW = 'discardRow';

/** Presses the given key in the element of the given ID. */
function press(id: string, init: KeyboardEventInit): void {
  act(() => {
    document.getElementById(id)!.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true, cancelable: true, ...init }));
  });
}

/** The commands ending the edit of a row the table sent. */
function rowEdits(): Sent[] {
  return sent.filter(command => command.command === CMD_COMMIT_ROW || command.command === CMD_DISCARD_ROW);
}

describe('a table editing its rows one by one', () => {
  it('saves the row of the editor Enter is pressed in', async () => {
    mountTable({ [ROW_EDIT_KEYS]: true, [SELECT_ON_EDITOR_FOCUS]: true, selectedRows: [1] });
    focus(editorId(1));
    press(editorId(1), { key: 'Enter' });
    await settle();

    expect(rowEdits()).toEqual([{ command: CMD_COMMIT_ROW, args: { [ARG_ROW_ID]: 'r1', column: COL_NAME } }]);
  });

  it('discards the changes of the row of the editor Escape is pressed in', async () => {
    mountTable({ [ROW_EDIT_KEYS]: true, [SELECT_ON_EDITOR_FOCUS]: true, selectedRows: [1] });
    focus(editorId(1));
    press(editorId(1), { key: 'Escape' });
    await settle();

    expect(rowEdits()).toEqual([{ command: CMD_DISCARD_ROW, args: { [ARG_ROW_ID]: 'r1', column: COL_NAME } }]);
  });

  it('reports leaving a row by selecting the row the focus moves to', async () => {
    mountTable({ [ROW_EDIT_KEYS]: true, [SELECT_ON_EDITOR_FOCUS]: true, selectedRows: [0] });
    focus(editorId(0));
    focus(editorId(2));
    await settle();

    expect(selections()).toEqual([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r2', [ARG_CTRL_KEY]: false, [ARG_SHIFT_KEY]: false } }]);
    expect(rowEdits()).toEqual([]);
  });

  it('leaves Enter to an input method composing a character', async () => {
    mountTable({ [ROW_EDIT_KEYS]: true, selectedRows: [1] });
    focus(editorId(1));
    press(editorId(1), { key: 'Enter', isComposing: true });
    await settle();

    expect(rowEdits()).toEqual([]);
  });

  it('leaves Enter and Escape alone in a displayed value', async () => {
    mountTable({ [ROW_EDIT_KEYS]: true, selectedRows: [1] });
    focus(textId(1));
    press(textId(1), { key: 'Enter' });
    press(textId(1), { key: 'Escape' });
    await settle();

    expect(rowEdits()).toEqual([]);
  });
});

describe('the popover of a date in a table editing all rows', () => {
  /** A row whose name is a point in time. */
  const datedRow = (index: number) => ({
    ...row(index),
    cells: {
      [COL_NAME]: {
        controlId: editorId(index),
        module: 'TLDatePicker',
        state: {
          inputType: 'datetime-local', value: '2026-06-01T14:30', displayValue: '01.06.2026 14:30',
          precision: 'minutes', locale: 'de-DE', hourCycle: 'h23', firstDayOfWeek: 1, sendValueOnBlur: true,
        },
      },
    },
  });
  const popover = () => document.querySelector<HTMLElement>('[role="dialog"]');

  it('is closed by Escape, which neither discards the row nor selects another', async () => {
    mountTable({ [ROW_EDIT_KEYS]: true, [SELECT_ON_EDITOR_FOCUS]: true, selectedRows: [1],
      rows: [datedRow(0), datedRow(1), datedRow(2)] });
    const cell = document.getElementById(editorId(1))!;
    const input = cell.querySelector('input')!;
    const pressIn = (element: Element, init: KeyboardEventInit) => act(() => {
      element.dispatchEvent(new KeyboardEvent('keydown', { bubbles: true, cancelable: true, ...init }));
    });

    // From a day and from a band of the time of day.
    for (const target of ['button[aria-pressed="true"]', '[role="listbox"]']) {
      act(() => input.focus());
      pressIn(input, { key: 'ArrowDown', altKey: true });
      await settle();
      const element = popover()!.querySelector<HTMLElement>(target)!;
      act(() => element.focus());
      pressIn(element, { key: 'Escape' });
      await settle();

      expect(popover()).toBeNull();
      expect(document.activeElement).toBe(input);
      expect(rowEdits()).toEqual([]);
      expect(selections()).toEqual([]);
    }

    // With the popover closed, Escape is the row's again.
    pressIn(input, { key: 'Escape' });
    await settle();
    expect(rowEdits()).toEqual([{ command: CMD_DISCARD_ROW, args: { [ARG_ROW_ID]: 'r1', column: COL_NAME } }]);
  });
});

/** The state key of the server's request to move the focus to a row. */
const FOCUS_REQUEST = 'focusRequest';

describe('a focus request of the server', () => {
  it('moves the focus into the editor of the requested column of the row, from outside the table', async () => {
    const outside = document.createElement('button');
    document.body.appendChild(outside);
    outside.focus();
    mountTable({ selectedRows: [1], [FOCUS_REQUEST]: { id: 1, index: 1, editor: true, col: COL_NAME } });
    await settle();

    expect(document.activeElement?.id).toBe(editorId(1));
    outside.remove();
  });

  it('brings the cell into view that takes the focus', async () => {
    const revealed = await revealedDuring(async () => {
      mountTable({ selectedRows: [1], [FOCUS_REQUEST]: { id: 4, index: 1, editor: true, col: COL_NAME } });
      await settle();
    });

    expect(revealed).toEqual([document.querySelector(`[data-row="r1"][data-col="${COL_NAME}"]`)]);
  });

  it('moves the focus onto the grid for a row without an editor', async () => {
    mountTable({ selectedRows: [1], [FOCUS_REQUEST]: { id: 2, index: 1, editor: false } });
    await settle();

    expect(document.activeElement?.getAttribute('role')).toBe('grid');
  });

  it('is answered once: a table mounted again leaves the focus where it is', async () => {
    mountTable({ selectedRows: [1], [FOCUS_REQUEST]: { id: 3, index: 1, editor: true, col: COL_NAME } });
    await settle();
    expect(document.activeElement?.id).toBe(editorId(1));
    act(() => unmount(TABLE_ID));
    findMountPoint(TABLE_ID)?.remove();

    const outside = document.createElement('button');
    document.body.appendChild(outside);
    outside.focus();
    mountTable({ selectedRows: [1], [FOCUS_REQUEST]: { id: 3, index: 1, editor: true, col: COL_NAME } });
    await settle();

    expect(document.activeElement).toBe(outside);
    outside.remove();
  });
});

describe('a request to focus the control a table belongs to', () => {
  /** The state key of the request to move the focus into a control. */
  const FOCUS = 'focus';

  /** jsdom lays nothing out; every element counts as shown. */
  function allShown(): () => void {
    const spy = vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
    return () => spy.mockRestore();
  }

  it('moves the focus into the first editor of the selected row', async () => {
    const restore = allShown();
    mountTable({ selectedRows: [1] });
    await settle();

    update({ [FOCUS]: 1 });

    expect(document.activeElement?.id).toBe(editorId(1));
    restore();
  });

  it('moves the focus into the first editor shown without a selected row', async () => {
    const restore = allShown();
    mountTable({});
    await settle();

    // A number of its own: the answered requests are remembered beyond the mounted table.
    update({ [FOCUS]: 2 });

    expect(document.activeElement?.id).toBe(editorId(0));
    restore();
  });
});

describe('a table whose rows are edited in a form', () => {
  it('sends no row edit for Enter and Escape in an editor', async () => {
    mountTable({ selectedRows: [1] });
    focus(editorId(1));
    press(editorId(1), { key: 'Enter' });
    press(editorId(1), { key: 'Escape' });
    await settle();

    expect(rowEdits()).toEqual([]);
  });
});

describe('a table whose rows are not all edited', () => {
  it('leaves the selection alone when an editor takes the focus', async () => {
    mountTable({ selectedRows: [0] });
    focus(editorId(2));
    await settle();

    expect(selections()).toEqual([]);
  });
});

describe('the heading of a column that requires a value', () => {
  const REQUIRED = '.tl-table__required';

  it('shows the required mark, hidden from assistive technology, in a sortable and in a plain heading', () => {
    mountTable({
      columns: [
        { name: COL_NAME, label: 'Name', width: 100, sortable: true, required: true },
        { name: COL_INFO, label: 'Info', width: 100, sortable: false, required: true },
      ],
    });

    const marks = document.querySelectorAll(REQUIRED);
    expect(marks).toHaveLength(2);
    marks.forEach(mark => expect(mark.getAttribute('aria-hidden')).toBe('true'));
    expect(document.querySelector('.tl-table__sort ' + REQUIRED)).not.toBeNull();
  });

  it('shows no mark for a column that does not require a value', () => {
    mountTable({});

    expect(document.querySelector(REQUIRED)).toBeNull();
  });
});

describe('a table whose rows in the visible window are not all sent', () => {
  it('draws the missing rows as text skeletons and marks the grid busy', async () => {
    // jsdom lays nothing out: the body shows five rows of the fallback row height (36px).
    const clientHeight = vi.spyOn(Element.prototype, 'clientHeight', 'get')
      .mockImplementation(function (this: Element) { return this.classList.contains('tl-table__body') ? 5 * 36 : 0; });
    try {
      mountTable({ totalRowCount: 10 });
      await settle();

      const placeholders = Array.from(document.querySelectorAll('.tl-table__placeholder'));
      expect(placeholders).toHaveLength(2);
      for (const placeholder of placeholders) {
        expect(placeholder.getAttribute('aria-hidden')).toBe('true');
        const skeleton = placeholder.firstElementChild!;
        expect(skeleton.className).toBe('tl-skeleton tl-skeleton--text');
        expect(skeleton.getAttribute('aria-hidden')).toBe('true');
      }
      expect(document.querySelector('.tl-table__grid')!.getAttribute('aria-busy')).toBe('true');
    } finally {
      clientHeight.mockRestore();
    }
  });

  it('does not mark the grid busy when all rows of the window are sent', async () => {
    mountTable({});
    await settle();

    expect(document.querySelectorAll('.tl-table__placeholder')).toHaveLength(0);
    expect(document.querySelector('.tl-table__grid')!.hasAttribute('aria-busy')).toBe(false);
  });
});

/** The command reporting the rows the table shows (TableViewControl.CMD_SCROLL). */
const CMD_SCROLL = 'scroll';

/** The delay after which the table reports the rows a scroll brought into view. */
const SCROLL_REPORT_DELAY = 80;

/** Gives the body of the table the height of two rows and scrolls it, as the user does. */
function scrollBody(): void {
  const body = document.querySelector<HTMLElement>(`#${TABLE_ID} .tl-table__body`)!;
  Object.defineProperty(body, 'clientHeight', { configurable: true, get: () => 72 });
  act(() => {
    body.dispatchEvent(new Event('scroll'));
  });
}

/** The scroll commands the table sent. */
function scrolls(): Sent[] {
  return sent.filter(command => command.command === CMD_SCROLL);
}

describe('the viewport report of a table', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('reports the rows a scroll brought into view in the background, ignoring a disposed table', async () => {
    mountTable({});
    await settle();
    vi.useFakeTimers();
    scrollBody();
    act(() => {
      vi.advanceTimersByTime(SCROLL_REPORT_DELAY);
    });
    vi.useRealTimers();
    await settle();

    expect(scrolls()).toEqual([{ command: CMD_SCROLL, args: { start: 0, count: 2 } }]);
    expect(enqueued.filter(entry => entry.command === CMD_SCROLL))
      .toEqual([{ command: CMD_SCROLL, options: { background: true, ignoreStaleUi: true } }]);
  });

  it('reports nothing when it is removed before the report is due', async () => {
    mountTable({});
    await settle();
    vi.useFakeTimers();
    scrollBody();
    act(() => unmount(TABLE_ID));

    expect(vi.getTimerCount()).toBe(0);
    act(() => {
      vi.advanceTimersByTime(SCROLL_REPORT_DELAY);
    });
    vi.useRealTimers();
    await settle();

    expect(scrolls()).toEqual([]);
  });
});

/** State key of the grouping: the names of the grouping columns, outermost group level first. */
const STATE_GROUPING = 'grouping';

describe('the marks in the header of a table', () => {
  /** The header cell of the given column. */
  function header(column: string): HTMLElement {
    return document.querySelector<HTMLElement>(`.tl-table__header-cell[data-col="${column}"]`)!;
  }

  /** Mounts the table sorted by the given priorities of its two columns (0: unsorted) and grouped as given. */
  function mountMarked(namePriority: number, infoPriority: number, grouping: string[]): void {
    const sort = (priority: number) => priority > 0 ? { sortDirection: 'asc', sortPriority: priority } : {};
    mountTable({
      columns: [
        { name: COL_NAME, label: 'Name', width: 100, sortable: true, ...sort(namePriority) },
        { name: COL_INFO, label: 'Info', width: 100, sortable: true, ...sort(infoPriority) },
      ],
      [STATE_GROUPING]: grouping,
    });
  }

  it('numbers the group level of each grouping column while the rows are grouped by several', () => {
    mountMarked(0, 0, [COL_INFO, COL_NAME]);

    // The badge stands inside the mark, so that the mark's tooltip covers it.
    const outer = header(COL_INFO).querySelector('.tl-table__mark > .tl-badge')!;
    expect(outer.textContent).toBe('1');
    expect(outer.getAttribute('aria-hidden')).toBe('true');
    const mark = header(COL_NAME).querySelector('.tl-table__mark')!;
    expect(mark.querySelector(':scope > .tl-badge')!.textContent).toBe('2');
    expect(header(COL_NAME).querySelectorAll('.tl-badge')).toHaveLength(1);
    expect(mark.getAttribute('data-tooltip')).toBe('text:The rows are grouped by this column, level 2');
  });

  it('shows no group level while the rows are grouped by a single column', () => {
    mountMarked(0, 0, [COL_NAME]);

    expect(header(COL_NAME).querySelector('.tl-table__mark')).not.toBeNull();
    expect(header(COL_NAME).querySelector('.tl-badge')).toBeNull();
    expect(header(COL_NAME).querySelector('.tl-table__mark')!.getAttribute('data-tooltip'))
      .toBe('text:The rows are grouped by this column');
  });

  it('draws the sort priority through the part Badge, read with the label', () => {
    mountMarked(2, 1, []);

    const badge = header(COL_NAME).querySelector('.tl-table__sort .tl-badge')!;
    expect(badge.textContent).toBe('2');
    expect(badge.getAttribute('role')).toBe('img');
    expect(badge.getAttribute('aria-label')).toBe('Sort priority: 2');
    expect(header(COL_INFO).querySelector('.tl-table__sort .tl-badge')!.textContent).toBe('1');
  });

  it('shows no sort priority while the table is sorted by a single column', () => {
    mountMarked(1, 0, []);

    expect(document.querySelector('.tl-table__header-cell .tl-badge')).toBeNull();
  });
});

describe('the menu of a column header', () => {
  /** The labels of the entries in the menu of the header of the given column. */
  function menuOf(column: string): string[] {
    const header = document.querySelector<HTMLElement>(`.tl-table__header-cell[data-col="${column}"]`)!;
    act(() => {
      header.dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 10, clientY: 10 }));
    });
    return [...document.querySelectorAll<HTMLElement>('[role=menuitem]')].map(item => item.textContent ?? '');
  }

  /** Mounts the table with the column "name" groupable and the column "info" not. */
  function mountGroupable(): void {
    mountTable({
      columns: [
        { name: COL_NAME, label: 'Name', width: 100, sortable: false, groupable: true },
        { name: COL_INFO, label: 'Info', width: 100, sortable: false, groupable: false },
      ],
    });
  }

  it('offers the grouping by a column the rows can be grouped by', () => {
    mountGroupable();

    expect(menuOf(COL_NAME)).toContain('Group by this column');
  });

  it('offers no grouping by a column the rows cannot be grouped by', () => {
    mountGroupable();

    const entries = menuOf(COL_INFO);
    expect(entries.length).toBeGreaterThan(0);
    expect(entries).not.toContain('Group by this column');
  });

  it('removes the sort by a sorted column, and offers nothing of the kind at an unsorted one', async () => {
    mountTable({
      columns: [
        { name: COL_NAME, label: 'Name', width: 100, sortable: true, sortDirection: 'desc', sortPriority: 1 },
        { name: COL_INFO, label: 'Info', width: 100, sortable: true },
      ],
    });

    expect(menuOf(COL_INFO)).not.toContain('Remove sorting by this column');
    act(() => { document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true })); });
    expect(menuOf(COL_NAME)).toContain('Remove sorting by this column');
    const entry = [...document.querySelectorAll<HTMLElement>('[role=menuitem]')]
      .find(item => item.textContent === 'Remove sorting by this column')!;
    act(() => entry.click());
    await settle();

    expect(sent.filter(({ command }) => command === 'sort').map(({ args }) => args))
      .toEqual([{ column: COL_NAME, mode: 'remove' }]);
    expect(document.querySelector('[role=menuitem]')).toBeNull();
  });

  it('keeps the grouping by one column when another one is added before the server has answered', async () => {
    mountTable({
      columns: [COL_NAME, COL_INFO]
        .map(name => ({ name, label: name, width: 100, sortable: false, groupable: true })),
    });
    const choose = (column: string, label: string) => {
      menuOf(column);
      const entry = [...document.querySelectorAll<HTMLElement>('[role=menuitem]')].find(item => item.textContent === label)!;
      act(() => entry.click());
    };
    choose(COL_NAME, 'Group by this column');
    choose(COL_INFO, 'Additionally group by this column');
    await settle();

    expect(sent.filter(({ command }) => command === 'group').map(({ args }) => args.columns))
      .toEqual([[COL_NAME], [COL_NAME, COL_INFO]]);
  });
});

/** The command moving the cursor and the selection by the keyboard (TableViewControl.CMD_MOVE_SELECTION). */
const CMD_MOVE_SELECTION = 'moveSelection';

/** The height of a row in jsdom: the fallback of the token, which jsdom does not resolve. */
const ROW_HEIGHT = 36;

/**
 * Records the elements {@link Element.scrollIntoView} is called on, for the duration of the given
 * action.
 */
async function revealedDuring(action: () => Promise<void>): Promise<Element[]> {
  const revealed: Element[] = [];
  const spy = vi.spyOn(Element.prototype, 'scrollIntoView').mockImplementation(function (this: Element) {
    revealed.push(this);
  });
  try {
    await action();
  } finally {
    spy.mockRestore();
  }
  return revealed;
}

/** Gives the element a scroll position of its own: jsdom keeps none. */
function scrollable(element: HTMLElement): void {
  let top = 0;
  let left = 0;
  Object.defineProperty(element, 'scrollTop', { configurable: true, get: () => top, set: (v: number) => { top = v; } });
  Object.defineProperty(element, 'scrollLeft', { configurable: true, get: () => left, set: (v: number) => { left = v; } });
}

describe('the cursor row of a table whose body is as high as all its rows', () => {
  const ROWS = 30;
  const SCROLLER_HEIGHT = 200;

  it('is brought into view vertically only, by the scroller around the table', async () => {
    // A body higher than the window does not scroll itself; the scroller around it shows a part of it.
    const clientHeight = vi.spyOn(Element.prototype, 'clientHeight', 'get').mockImplementation(function (this: Element) {
      return this.classList.contains('tl-table__body') ? ROWS * ROW_HEIGHT
        : (this as HTMLElement).dataset?.scroller ? SCROLLER_HEIGHT : 0;
    });
    const scrollHeight = vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockImplementation(function (this: Element) {
      return this.classList.contains('tl-table__body') || (this as HTMLElement).dataset?.scroller ? ROWS * ROW_HEIGHT : 0;
    });
    const scroller = document.createElement('div');
    scroller.dataset.scroller = 'true';
    scroller.style.overflowY = 'auto';
    scrollable(scroller);
    document.body.appendChild(scroller);
    try {
      const rows = Array.from({ length: ROWS }, (_, index) => row(index));
      mountTable({ rows, totalRowCount: ROWS, cursorIndex: 0, selectedRows: [0] }, scroller);
      await settle();
      const body = document.querySelector<HTMLElement>(`#${TABLE_ID} .tl-table__body`)!;
      scrollable(body);

      const revealed = await revealedDuring(async () => {
        update({ cursorIndex: 10, selectedRows: [10] });
        await settle();
      });

      expect(scroller.scrollTop).toBe(11 * ROW_HEIGHT - SCROLLER_HEIGHT);
      expect(scroller.scrollLeft).toBe(0);
      expect(body.scrollLeft).toBe(0);
      expect(revealed).toEqual([]);
    } finally {
      act(() => unmount(TABLE_ID));
      scroller.remove();
      clientHeight.mockRestore();
      scrollHeight.mockRestore();
    }
  });
});

describe('the cursor row of a table that scrolls its rows', () => {
  const ROWS = 60;
  const BODY_HEIGHT = 200;
  const rows = Array.from({ length: ROWS }, (_, index) => row(index));
  let body: HTMLElement;
  let restore: () => void;

  beforeEach(async () => {
    const clientHeight = vi.spyOn(Element.prototype, 'clientHeight', 'get').mockImplementation(function (this: Element) {
      return this.classList.contains('tl-table__body') ? BODY_HEIGHT : 0;
    });
    const scrollHeight = vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockImplementation(function (this: Element) {
      return this.classList.contains('tl-table__body') ? ROWS * ROW_HEIGHT : 0;
    });
    restore = () => { clientHeight.mockRestore(); scrollHeight.mockRestore(); };
    mountTable({ rows, totalRowCount: ROWS, cursorIndex: 0, cursorId: 'r0', selectedRows: [0] });
    await settle();
    body = document.querySelector<HTMLElement>(`#${TABLE_ID} .tl-table__body`)!;
    scrollable(body);
  });

  afterEach(() => restore());

  /** Where the table is scrolled to after the given update of its state. */
  async function scrollTopAfter(patch: Record<string, unknown>): Promise<number> {
    update(patch);
    await settle();
    return body.scrollTop;
  }

  it('is brought into view when another row takes the cursor', async () => {
    expect(await scrollTopAfter({ cursorIndex: 40, cursorId: 'r40' })).toBe(41 * ROW_HEIGHT - BODY_HEIGHT);
  });

  it('does not scroll the table when the row is at another place', async () => {
    expect(await scrollTopAfter({ cursorIndex: 40, cursorId: 'r0' })).toBe(0);
  });

  it('does not scroll the table when the row is displayed again', async () => {
    await scrollTopAfter({ cursorIndex: -1, cursorId: null });
    expect(await scrollTopAfter({ cursorIndex: 40, cursorId: 'r0' })).toBe(0);
  });

  it('is brought into view when the server gives the row the focus', async () => {
    expect(await scrollTopAfter({
      cursorIndex: 40, cursorId: 'r0', focusRequest: { id: 4711, index: 40, editor: false },
    })).toBe(41 * ROW_HEIGHT - BODY_HEIGHT);
  });
});

describe('a table that edits only the selected row', () => {
  /** The stand-in for the value of the edited column in a row that is not edited. */
  function nameTextId(index: number): string {
    return 'name-text-' + index;
  }

  /** A row whose name column holds an editor when it is edited, a displayed value otherwise. */
  function editRow(index: number, edited: boolean): Record<string, unknown> {
    return {
      id: 'r' + index,
      index,
      cells: {
        [COL_NAME]: edited
          ? { controlId: editorId(index), module: 'TableTestEditor', state: {} }
          : { controlId: nameTextId(index), module: 'TableTestText', state: {} },
        [COL_INFO]: { controlId: textId(index), module: 'TableTestText', state: {} },
      },
    };
  }

  /** The rows of the table with the row of the given index edited. */
  function editRows(edited: number): Record<string, unknown>[] {
    return [0, 1, 2].map(index => editRow(index, index === edited));
  }

  /** The cell of the given row in the given column. */
  function cell(index: number, column: string): HTMLElement {
    return document.querySelector<HTMLElement>(`[data-row="r${index}"][data-col="${column}"]`)!;
  }

  it('brings the cell into view that Tab over the end of the row reaches in the next row', async () => {
    mountTable({ [EDIT_ON_SELECT]: true, rows: editRows(0), cursorIndex: 0, selectedRows: [0] });
    await settle();
    focus(editorId(0));

    const revealed = await revealedDuring(async () => {
      act(() => {
        document.getElementById(editorId(0))!.dispatchEvent(
          new KeyboardEvent('keydown', { key: 'Tab', bubbles: true, cancelable: true }));
      });
      await settle();
      expect(sent.filter(command => command.command === CMD_MOVE_SELECTION)).toHaveLength(1);
      update({ rows: editRows(1), cursorIndex: 1, selectedRows: [1] });
      await settle();
    });

    expect(document.activeElement).toBe(document.getElementById(editorId(1)));
    expect(revealed).toEqual([cell(1, COL_NAME)]);
  });

  it('brings nothing into view when a click enters a cell for editing', async () => {
    mountTable({ rows: editRows(0), cursorIndex: 0, selectedRows: [0] });
    await settle();

    const revealed = await revealedDuring(async () => {
      act(() => {
        document.getElementById(nameTextId(1))!.dispatchEvent(new MouseEvent('click', { bubbles: true }));
      });
      await settle();
      expect(selections()).toEqual([{ command: CMD_SELECT, args: { [ARG_ROW_ID]: 'r1', [ARG_CTRL_KEY]: false, [ARG_SHIFT_KEY]: false } }]);
      update({ rows: editRows(1), cursorIndex: 1, selectedRows: [1] });
      await settle();
    });

    expect(document.activeElement).toBe(document.getElementById(editorId(1)));
    expect(revealed).toEqual([]);
  });
});

describe('Tab at the end of a row', () => {
  function buttonId(index: number): string {
    return 'button-' + index;
  }

  /** A row with a button, an editor in front of it when it is edited; without a button if `bare`. */
  function buttonRow(index: number, { edited = false, bare = false, ...more }: Record<string, unknown> = {}): Record<string, unknown> {
    return {
      id: 'r' + index,
      index,
      cells: {
        [COL_NAME]: edited
          ? { controlId: editorId(index), module: 'TableTestEditor', state: {} }
          : { controlId: 'value-' + index, module: 'TableTestText', state: {} },
        [COL_INFO]: bare
          ? { controlId: 'bare-' + index, module: 'TableTestText', state: {} }
          : { controlId: buttonId(index), module: 'TableTestButton', state: {} },
      },
      ...more,
    };
  }

  /** Presses Tab on the element having the focus; answers whether the browser is left to move the focus. */
  function tab(shiftKey = false): boolean {
    let native = true;
    act(() => {
      native = document.activeElement!.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'Tab', shiftKey, bubbles: true, cancelable: true }));
    });
    return native;
  }

  /** The commands sent that change the selection or the cursor. */
  function moves(): Sent[] {
    return sent.filter(({ command }) => command === CMD_SELECT || command === CMD_MOVE_SELECTION);
  }

  describe('of a table that is not edited', () => {
    const three = [buttonRow(0), buttonRow(1), buttonRow(2)];

    for (const [direction, shiftKey] of [['forward', false], ['backward', true]] as const) {
      it(`goes on ${direction} by the browser from every row, out of the first and the last one, too`, async () => {
        mountTable({ rows: three, cursorIndex: 1, selectedRows: [1] });
        await settle();
        for (const index of [0, 1, 2]) {
          focus(buttonId(index));
          expect(tab(shiftKey)).toBe(true);
        }
        await settle();
        expect(moves()).toEqual([]);
      });
    }

    describe('with rows the server has not sent', () => {
      const ROWS = 60;
      let restore: () => void;

      /** Mounts the table with the given rows of 60 and a body showing five of them, scrolled by the given offset. */
      async function mountScrolling(rows: Record<string, unknown>[], scrollTop = 0): Promise<HTMLElement> {
        const size = (prop: 'clientHeight' | 'scrollHeight', value: number) =>
          vi.spyOn(Element.prototype, prop, 'get').mockImplementation(function (this: Element) {
            return this.classList.contains('tl-table__body') ? value : 0;
          });
        const spies = [size('clientHeight', 5 * ROW_HEIGHT), size('scrollHeight', ROWS * ROW_HEIGHT),
          vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([{}] as unknown as DOMRectList)];
        restore = () => spies.forEach(spy => spy.mockRestore());
        mountTable({ rows, totalRowCount: ROWS });
        await settle();
        const body = document.querySelector<HTMLElement>(`#${TABLE_ID} .tl-table__body`)!;
        scrollable(body);
        body.scrollTop = scrollTop;
        return body;
      }

      afterEach(() => restore());

      it('scrolls to the next row and focuses its button once it is there', async () => {
        const body = await mountScrolling([0, 1, 2, 3, 4].map(index => buttonRow(index)));
        focus(buttonId(4));
        expect(tab()).toBe(false);
        expect(body.scrollTop).toBe(ROW_HEIGHT);

        update({ rows: [1, 2, 3, 4, 5, 6].map(index => buttonRow(index)) });
        await settle();
        expect(document.activeElement?.id).toBe(buttonId(5));
        expect(moves()).toEqual([]);
      });

      it('scrolls to the row before and focuses its button once it is there', async () => {
        const body = await mountScrolling([20, 21, 22, 23, 24].map(index => buttonRow(index)), 20 * ROW_HEIGHT);
        focus(buttonId(20));
        expect(tab(true)).toBe(false);
        expect(body.scrollTop).toBe(19 * ROW_HEIGHT);

        update({ rows: [18, 19, 20, 21, 22].map(index => buttonRow(index)) });
        await settle();
        expect(document.activeElement?.id).toBe(buttonId(19));
      });

      it('passes rows without a button, and leaves the table behind the last one', async () => {
        const behind = document.createElement('button');
        document.body.appendChild(behind);
        try {
          await mountScrolling([50, 51, 52, 53, 54].map(index => buttonRow(index)), 50 * ROW_HEIGHT);
          document.body.appendChild(behind);
          focus(buttonId(54));
          expect(tab()).toBe(false);
          update({ rows: [53, 54, 55, 56].map(index => buttonRow(index, { bare: index > 54 })) });
          await settle();
          expect(document.activeElement?.id).toBe(buttonId(54));
          update({ rows: [53, 54, 55, 56, 57, 58, 59].map(index => buttonRow(index, { bare: index > 54 })) });
          await settle();
          expect(document.activeElement).toBe(behind);
        } finally {
          behind.remove();
        }
      });
    });
  });

  describe('of a table that edits the selected row', () => {
    /** Three rows of which the given ones show an editor. */
    const editing = (...edited: number[]) => [0, 1, 2].map(index => buttonRow(index, { edited: edited.includes(index) }));

    function mountEdited(rows: Record<string, unknown>[], selected: number, more: Record<string, unknown> = {}): void {
      mountTable({ [EDIT_ON_SELECT]: true, rows, cursorIndex: selected, selectedRows: [selected], ...more });
    }

    it('selects the next row and goes to its editor', async () => {
      mountEdited(editing(0), 0);
      await settle();
      focus(buttonId(0));
      expect(tab()).toBe(false);
      await settle();
      expect(moves()).toEqual([{ command: CMD_MOVE_SELECTION, args: { direction: 'down', extend: false, move: false } }]);
      update({ rows: editing(1), cursorIndex: 1, selectedRows: [1] });
      await settle();
      expect(document.activeElement?.id).toBe(editorId(1));
    });

    it('selects the row before and goes to its last stop', async () => {
      mountEdited(editing(1), 1);
      await settle();
      focus(editorId(1));
      expect(tab(true)).toBe(false);
      await settle();
      update({ rows: editing(0), cursorIndex: 0, selectedRows: [0] });
      await settle();
      expect(document.activeElement?.id).toBe(buttonId(0));
    });

    it('leaves the table at its end and its start by the browser', async () => {
      mountEdited(editing(2), 2);
      await settle();
      focus(buttonId(2));
      expect(tab()).toBe(true);
      update({ rows: editing(0), cursorIndex: 0, selectedRows: [0] });
      focus(editorId(0));
      expect(tab(true)).toBe(true);
      await settle();
      expect(moves()).toEqual([]);
    });

    it('goes to the button of a row that is not edited when it is selected, and on from there', async () => {
      mountEdited(editing(0), 0);
      await settle();
      focus(buttonId(0));
      tab();
      await settle();
      // The selection arrives before the rows: the row may still become editable.
      update({ cursorIndex: 1, selectedRows: [1] });
      update({ rows: editing() });
      await settle();
      expect(document.activeElement?.id).toBe(buttonId(1));

      expect(tab()).toBe(false);
      await settle();
      update({ rows: editing(2), cursorIndex: 2, selectedRows: [2] });
      await settle();
      expect(document.activeElement?.id).toBe(editorId(2));
    });

    it('passes a row that is not edited and has nothing to stop at', async () => {
      const rows = (edited: number) => [buttonRow(0, { edited: edited === 0 }), buttonRow(1, { bare: true }),
        buttonRow(2, { edited: edited === 2 })];
      mountEdited(rows(0), 0);
      await settle();
      focus(buttonId(0));
      tab();
      await settle();
      update({ rows: rows(1), cursorIndex: 1, selectedRows: [1] });
      await settle();
      expect(moves()).toHaveLength(2);
      update({ rows: rows(2), cursorIndex: 2, selectedRows: [2] });
      await settle();
      expect(document.activeElement?.id).toBe(editorId(2));
    });

    it('does not select a group or a locked row', async () => {
      const rows = [buttonRow(0, { edited: true }), buttonRow(1, { bare: true, groupCount: 1 }), buttonRow(2, { locked: true })];
      mountEdited(rows, 0);
      await settle();
      focus(buttonId(0));
      expect(tab()).toBe(true);
      await settle();
      expect(moves()).toEqual([]);
    });
  });
});

describe('the scroll padding of the body of a table', () => {
  /** State key of the number of frozen columns. */
  const FROZEN_COLUMN_COUNT = 'frozenColumnCount';

  /** The body of the mounted table. */
  function body(): HTMLElement {
    return document.querySelector<HTMLElement>(`#${TABLE_ID} .tl-table__body`)!;
  }

  it('keeps the width of the frozen columns clear at the start', () => {
    mountTable({ [FROZEN_COLUMN_COUNT]: 1 });

    expect(body().style.scrollPaddingInlineStart).toBe('100px');
  });

  it('is not set while no column is frozen or pinned', () => {
    mountTable({});

    expect(body().style.scrollPaddingInlineStart).toBe('');
    expect(body().style.scrollPaddingInlineEnd).toBe('');
  });

  it('keeps the width of the pinned columns clear at the end', () => {
    mountTable({
      columns: [
        { name: COL_NAME, label: 'Name', width: 100, sortable: false },
        { name: 'copy', label: '', width: 40, sortable: false, pinnedEnd: true },
        { name: 'delete', label: '', width: 48, sortable: false, pinnedEnd: true },
      ],
    });

    expect(body().style.scrollPaddingInlineEnd).toBe('88px');
  });
});

/** The state key of how many selected rows the filter lets pass (TableViewControl.TRANSFER_TARGETS). */
const TRANSFER_TARGETS = 'transferTargets';

/** The command transferring the value of a cell (TableViewControl.CMD_TRANSFER_VALUE). */
const CMD_TRANSFER_VALUE = 'transferValue';

/** The argument of a {@link CMD_TRANSFER_VALUE} naming the column of the cell. */
const ARG_COLUMN = 'column';

/** A row whose editor cell transfers its value. */
function transferRow(index: number): Record<string, unknown> {
  return { ...row(index), transferCells: [COL_NAME] };
}

/** The transfer button of the cell of the given row and column, if the cell has one. */
function transferButton(rowId: string, column: string): HTMLButtonElement | null {
  return document.querySelector<HTMLButtonElement>(
    `[data-row="${rowId}"][data-col="${column}"] .tl-table__transfer button`);
}

describe('a table transferring values', () => {
  it('shows the button in the cells that transfer their value only', () => {
    mountTable({ rows: [transferRow(0), transferRow(1), transferRow(2)], selectionMode: 'multi',
      [TRANSFER_TARGETS]: 1, selectedRows: [1] });

    expect(transferButton('r0', COL_NAME)).not.toBeNull();
    expect(transferButton('r0', COL_INFO)).toBeNull();
    expect(document.querySelectorAll('.tl-table__transfer').length).toBe(3);
  });

  it('shows no button outside the mode', () => {
    mountTable({ selectedRows: [1] });

    expect(document.querySelector('.tl-table__transfer')).toBeNull();
  });

  it('disables the button without a target row', () => {
    mountTable({ rows: [transferRow(0), transferRow(1), transferRow(2)], selectionMode: 'multi',
      [TRANSFER_TARGETS]: 1, selectedRows: [1] });

    // The only selected row is the row of the cell itself.
    expect(transferButton('r1', COL_NAME)!.disabled).toBe(true);
    expect(transferButton('r0', COL_NAME)!.disabled).toBe(false);
    expect(transferButton('r0', COL_NAME)!.getAttribute('aria-label')).toBe('Transfer the value to the selected rows (1)');

    update({ [TRANSFER_TARGETS]: 0, selectedRows: [] });
    expect(transferButton('r0', COL_NAME)!.disabled).toBe(true);
    expect(transferButton('r0', COL_NAME)!.getAttribute('aria-label')).toBe('Select the rows to transfer the value to');
  });

  it('sends the transfer with row and column of the cell, without selecting the row', async () => {
    mountTable({ rows: [transferRow(0), transferRow(1), transferRow(2)], selectionMode: 'multi',
      [TRANSFER_TARGETS]: 2, selectedRows: [1, 2] });
    act(() => transferButton('r0', COL_NAME)!.click());
    await settle();

    expect(sent).toEqual([{ command: CMD_TRANSFER_VALUE, args: { [ARG_ROW_ID]: 'r0', [ARG_COLUMN]: COL_NAME } }]);
  });
});

describe('an input kept in its cell while the table is updated', () => {
  /** A row whose input has the given stored value; the control displaying the other column is given. */
  function editedRow(index: number, value: string, infoId: string): Record<string, unknown> {
    return {
      id: 'r' + index,
      index,
      cells: {
        [COL_NAME]: { controlId: editorId(index), module: 'TLTextInput',
          state: { value, editable: true, sendValueOnBlur: true } },
        [COL_INFO]: { controlId: infoId, module: 'TableTestText', state: {} },
      },
    };
  }

  function inputOf(index: number): HTMLInputElement {
    return document.getElementById(editorId(index))!.closest('[data-row]')!.querySelector('input')!;
  }

  it('keeps the focus and the typed text, which is sent once when the input is left', async () => {
    mountTable({ rows: [editedRow(0, 'a', 'i0'), editedRow(1, 'b', 'i1'), editedRow(2, 'c', 'i2')] });
    const input = inputOf(1);
    act(() => {
      input.focus();
      Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(input, 'typed');
      input.dispatchEvent(new Event('input', { bubbles: true }));
    });

    // The other cells are built again, the order of the rows changes, and so does the value of the cell.
    update({ rows: [editedRow(2, 'c', 'j2'), editedRow(1, 'foreign', 'j1'), editedRow(0, 'a', 'j0')]
      .map((changed, index) => ({ ...changed, index })) });
    await settle();
    expect(inputOf(1)).toBe(input);
    expect(document.activeElement).toBe(input);
    expect(input.value).toBe('typed');
    expect(document.getElementById('i1')).toBeNull();
    expect(document.getElementById('j1')).not.toBeNull();
    expect(sentByCells).toEqual([]);

    act(() => input.blur());
    await settle();
    expect(sentByCells).toEqual([{ command: 'valueChanged', args: { value: 'typed' } }]);
    expect(input.value).toBe('typed');
  });
});

describe('a table as high as its rows', () => {
  function table(): HTMLElement {
    return document.querySelector<HTMLElement>('.tl-table')!;
  }

  it('fills its container where the server asks for nothing', () => {
    mountTable({});
    expect(table().classList.contains('tl-fill')).toBe(true);
    expect(table().getAttribute('data-tl-state') ?? '').not.toContain('flowing');
  });

  it('takes the height of its rows instead of filling, as in a flow region', () => {
    mountTable({ naturalHeight: true });
    expect(table().classList.contains('tl-fill')).toBe(false);
    expect(table().getAttribute('data-tl-state')).toContain('flowing');
  });
});

describe('the keyboard move of a row', () => {
  /** Presses Alt and the given arrow key on the focused grid. */
  function altArrow(key: 'ArrowUp' | 'ArrowDown'): void {
    const grid = document.querySelector<HTMLElement>('.tl-table__grid')!;
    act(() => grid.focus());
    act(() => {
      grid.dispatchEvent(new KeyboardEvent('keydown', { key, altKey: true, bubbles: true, cancelable: true }));
    });
  }

  /** The state of a table dragging its rows as the given kind and taking them back in the given drop modes. */
  function dragging(modes: string[]): Record<string, unknown> {
    return {
      cursorIndex: 1, selectedRows: [1],
      dragEnabled: true, dragKind: 'own', dropAccepts: ['own'], dropModes: modes, dropModesByKind: { own: modes },
    };
  }

  it('moves the cursor row in a table taking its own rows back in an ordered drop', async () => {
    mountTable(dragging(['ordered']));
    await settle();

    altArrow('ArrowDown');
    altArrow('ArrowUp');
    await settle();

    expect(sent.filter(({ command }) => command === 'moveRow').map(({ args }) => args))
      .toEqual([{ direction: 'down' }, { direction: 'up' }]);
  });

  it('moves no row in a table that takes its rows only onto a row', async () => {
    mountTable(dragging(['onto']));
    await settle();

    altArrow('ArrowDown');
    await settle();

    expect(sent.filter(({ command }) => command === 'moveRow')).toEqual([]);
  });
});

describe('the density switch of a table scrolling its body', () => {
  /** The row height of each density, as the token gives it below the page root. */
  const ROW = { normal: 36, compact: 24 };

  /** The token of the row height follows the density of the page; jsdom does not cascade it. */
  function stubRowToken(): void {
    const original = window.getComputedStyle.bind(window);
    vi.spyOn(window, 'getComputedStyle').mockImplementation((element: Element, pseudo?: string | null) => {
      const style = original(element, pseudo);
      return new Proxy(style, {
        get(target, property) {
          if (property === 'getPropertyValue') {
            return (name: string) => name === '--tl-size-row'
              ? `${element.closest('[data-tl-density="compact"]') ? ROW.compact : ROW.normal}px`
              : target.getPropertyValue(name);
          }
          const value = Reflect.get(target, property);
          return typeof value === 'function' ? value.bind(target) : value;
        },
      });
    });
  }

  it('keeps the first visible row: the scroll position follows the row height', async () => {
    stubRowToken();
    try {
      const rows = Array.from({ length: 100 }, (_, index) => row(index));
      mountTable({ rows, totalRowCount: 100 });
      await settle();
      const body = document.querySelector<HTMLElement>(`#${TABLE_ID} .tl-table__body`)!;
      scrollable(body);
      body.scrollTop = 61 * ROW.normal;
      act(() => body.dispatchEvent(new Event('scroll')));

      act(() => document.documentElement.setAttribute('data-tl-density', 'compact'));
      await vi.waitFor(() => expect(body.scrollTop).toBe(61 * ROW.compact));

      act(() => document.documentElement.setAttribute('data-tl-density', 'normal'));
      await vi.waitFor(() => expect(body.scrollTop).toBe(61 * ROW.normal));
    } finally {
      act(() => unmount(TABLE_ID));
      document.documentElement.removeAttribute('data-tl-density');
      vi.restoreAllMocks();
    }
  });
});

describe('the keys of a table in the overview of the keyboard shortcuts', () => {
  /** The keys the overview lists for the table, with their names. */
  function tableShortcuts(): string[] | undefined {
    return activeShortcuts().find(group => group.scope.label?.() === 'Table')?.shortcuts.map(s => s.gestures.join(','));
  }

  afterEach(() => {
    act(() => unmount(TABLE_ID));
    findMountPoint(TABLE_ID)?.remove();
  });

  it('are listed while the table has the focus, under the name of the table', () => {
    mountTable({});
    expect(tableShortcuts()).toBeUndefined();

    act(() => document.querySelector<HTMLElement>(`#${TABLE_ID} [role="grid"]`)!.focus());

    // Without a cursor row, Space and Enter have no row to act on and are not listed.
    expect(tableShortcuts()).toEqual(['ArrowUp', 'ArrowDown', 'Home', 'End', 'PageUp', 'PageDown']);
  });

  it('include the keys of a multiple selection only in a table with one', () => {
    mountTable({ selectionMode: 'multi' });

    act(() => document.querySelector<HTMLElement>(`#${TABLE_ID} [role="grid"]`)!.focus());

    // The keys of one command form one entry, in the order they are bound.
    expect(tableShortcuts()).toEqual(expect.arrayContaining([
      'Shift+ArrowUp,Shift+ArrowDown,Shift+Home,Shift+End,Shift+PageUp,Shift+PageDown',
      'Ctrl+ArrowUp,Ctrl+ArrowDown',
      'Ctrl+A',
    ]));
  });

  it('include the keys moving a row only in a table whose rows are put into another order', () => {
    mountTable({
      cursorIndex: 1, selectedRows: [1],
      dragEnabled: true, dragKind: 'own', dropAccepts: ['own'], dropModes: ['ordered'], dropModesByKind: { own: ['ordered'] },
    });

    act(() => document.querySelector<HTMLElement>(`#${TABLE_ID} [role="grid"]`)!.focus());

    expect(tableShortcuts()).toEqual(expect.arrayContaining(['Alt+ArrowUp,Alt+ArrowDown']));
  });
});

describe('the column selection of a table', () => {
  /** The column holding a command per row, pinned to the end of the table. */
  const COL_ACTION = '_action';

  /** The button opening the column selection. */
  const COLUMNS_BUTTON = '.tl-table__columns';

  it('sits in the heading of an action column pinned to the end', () => {
    mountTable({
      columnSelect: true,
      columns: [
        { name: COL_NAME, label: 'Name', width: 100, sortable: false },
        { name: COL_ACTION, label: '', width: 48, sortable: false, pinnedEnd: true },
      ],
    });

    const buttons = document.querySelectorAll(COLUMNS_BUTTON);
    expect(buttons).toHaveLength(1);
    expect(buttons[0].closest('[role="columnheader"]')).not.toBeNull();
  });

  it('stays reachable beside the table without an action column at its end', () => {
    mountTable({ columnSelect: true });

    const buttons = document.querySelectorAll(COLUMNS_BUTTON);
    expect(buttons).toHaveLength(1);
    expect(buttons[0].closest('[role="columnheader"]')).toBeNull();
  });
});

describe('the grip of a column width under a finger', () => {
  /** The command resizing a column (TableViewControl), sent when the drag of the grip ends. */
  const CMD_COLUMN_RESIZE = 'columnResize';

  /** Dispatches a pointer event of a finger, as a touch screen reports it. */
  function touch(target: Element, type: string, clientX: number): void {
    const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientX, clientY: 10 });
    Object.assign(event, { pointerId: 7, pointerType: 'touch', isPrimary: true });
    act(() => { target.dispatchEvent(event); });
  }

  /**
   * Drags the handle found by the given selector in the heading of the given column with a finger from 100 to 160 px
   * and returns the resize commands sent; the heading of the first column is 100 px wide.
   */
  async function dragGrip(column: string, selector: string): Promise<Array<{ command: string; args: unknown }>> {
    // jsdom has no pointer capture and lays nothing out.
    const captured = new Set<number>();
    const proto = Element.prototype as unknown as Record<string, unknown>;
    const capture = {
      setPointerCapture: (id: number) => { captured.add(id); },
      hasPointerCapture: (id: number) => captured.has(id),
      releasePointerCapture: (id: number) => { captured.delete(id); },
    };
    const before = Object.fromEntries(Object.keys(capture).map(key => [key, proto[key]]));
    Object.assign(proto, capture);
    try {
      mountTable({});
      const first = document.querySelector<HTMLElement>(`.tl-table__header-cell[data-col="${COL_NAME}"]`)!;
      vi.spyOn(first, 'getBoundingClientRect').mockReturnValue(
        { x: 0, y: 0, left: 0, top: 0, right: 100, bottom: 44, width: 100, height: 44, toJSON: () => ({}) } as DOMRect);
      const grip = document.querySelector(`.tl-table__header-cell[data-col="${column}"] > ${selector}`)!;

      touch(grip, 'pointerdown', 100);
      expect(captured.has(7)).toBe(true);
      touch(grip, 'pointermove', 130);
      touch(grip, 'pointermove', 160);
      touch(grip, 'pointerup', 160);
      await settle();
      return sent.filter(command => command.command === CMD_COLUMN_RESIZE);
    } finally {
      Object.assign(proto, before);
      vi.restoreAllMocks();
    }
  }

  it('resizes the column by a touch drag of pointer events', async () => {
    expect(await dragGrip(COL_NAME, '.tl-table__resize'))
      .toEqual([{ command: CMD_COLUMN_RESIZE, args: { column: COL_NAME, width: 160 } }]);
  });

  it('resizes the column before by the start of its grip in the following heading', async () => {
    expect(await dragGrip(COL_INFO, '.tl-table__resize-lead'))
      .toEqual([{ command: CMD_COLUMN_RESIZE, args: { column: COL_NAME, width: 160 } }]);
  });

  it('starts no grip in the first heading, which has no column before', () => {
    mountTable({});
    expect(document.querySelector(`.tl-table__header-cell[data-col="${COL_NAME}"] > .tl-table__resize-lead`)).toBeNull();
    expect(document.querySelector(`.tl-table__header-cell[data-col="${COL_INFO}"] > .tl-table__resize-lead`)
      ?.getAttribute('aria-hidden')).toBe('true');
  });
});

describe('a value running a command', () => {
  /** The command a double click on a row sends. */
  const CMD_ACTIVATE = 'activate';

  /** The command a press on a button sends. */
  const CMD_CLICK = 'click';

  beforeAll(() => {
    register('TableTestCommand', TLButton);
  });

  function commandRow(index: number, state: Record<string, unknown> = {}): Record<string, unknown> {
    return {
      id: 'r' + index,
      index,
      cells: {
        [COL_NAME]: { controlId: 'value-' + index, module: 'TableTestText', state: {} },
        [COL_INFO]: {
          controlId: 'command-' + index,
          module: 'TableTestCommand',
          state: {
            label: '3 / 12, Info',
            content: { controlId: 'content-' + index, module: 'TableTestText', state: {} },
            ...state,
          },
        },
      },
    };
  }

  function command(index: number): HTMLButtonElement {
    return document.getElementById('command-' + index) as HTMLButtonElement;
  }

  function click(target: Element, init: MouseEventInit = {}): void {
    act(() => { target.dispatchEvent(new MouseEvent('click', { bubbles: true, detail: 1, ...init })); });
  }

  function doubleClick(target: Element): void {
    click(target);
    click(target, { detail: 2 });
    act(() => { target.dispatchEvent(new MouseEvent('dblclick', { bubbles: true, detail: 2 })); });
  }

  function commands(from: Sent[]): string[] {
    return from.map((entry) => entry.command);
  }

  for (const [name, init] of [['', {}], [' with Ctrl', { ctrlKey: true }], [' with Shift', { shiftKey: true }]] as const) {
    it('is pressed by a click' + name + ' without selecting the row', async () => {
      mountTable({ rows: [commandRow(0), commandRow(1)], totalRowCount: 2, selectionMode: 'multi' });
      click(command(1), init);
      await settle();

      expect(commands(sentByCells)).toEqual([CMD_CLICK]);
      expect(commands(sent)).not.toContain(CMD_SELECT);
    });
  }

  it('is pressed once by a double click, which does not activate the row', async () => {
    mountTable({ rows: [commandRow(0), commandRow(1)], totalRowCount: 2 });
    doubleClick(command(1));
    await settle();

    expect(commands(sentByCells)).toEqual([CMD_CLICK]);
    expect(commands(sent)).not.toContain(CMD_ACTIVATE);
    expect(commands(sent)).not.toContain(CMD_SELECT);
  });

  it('leaves the double click beside it to the row', async () => {
    mountTable({ rows: [commandRow(0), commandRow(1)], totalRowCount: 2 });
    doubleClick(command(1).closest('[data-col]')!);
    await settle();

    expect(commands(sentByCells)).toEqual([]);
    expect(commands(sent)).toContain(CMD_ACTIVATE);
  });

  it('does not select its row when a press focuses it in a table editing all rows', async () => {
    mountTable({ rows: [commandRow(0), commandRow(1)], totalRowCount: 2, [SELECT_ON_EDITOR_FOCUS]: true });
    act(() => command(1).focus());
    click(command(1));
    await settle();

    expect(commands(sentByCells)).toEqual([CMD_CLICK]);
    expect(commands(sent)).not.toContain(CMD_SELECT);
  });

  for (const key of ['Enter', ' ']) {
    it(`leaves the key "${key}" on it to the browser, which presses it`, async () => {
      mountTable({ rows: [commandRow(0), commandRow(1)], totalRowCount: 2 });
      act(() => command(1).focus());
      let native = false;
      act(() => {
        native = command(1).dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
      });
      await settle();

      expect(native).toBe(true);
      expect(command(1).tabIndex).toBe(0);
      expect(sent.filter(({ command: name }) => name !== 'displayClass')).toEqual([]);
    });
  }
});
