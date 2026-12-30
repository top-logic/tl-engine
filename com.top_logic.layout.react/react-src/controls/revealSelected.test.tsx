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
import TLCalendar from './TLCalendar';
import TLDataGrid from './TLDataGrid';
import TLDataList from './TLDataList';
import TLStack from './TLStack';
import TLTableView from './TLTableView';

type State = Record<string, unknown>;

const ID = 'display';

/** The height and the number of the entries, and the height and the width of the box scrolling them. */
const ENTRY = 36;
const COUNT = 50;
const BOX = 5 * ENTRY;
const WIDTH = 100;

/** Where the entry 30 lies with its end at the end of the box. */
const REVEALED = 31 * ENTRY - BOX;

const Text: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

const content = (n: number) => ({ controlId: 'text-' + n, module: 'RevealTestText', state: {} });
const range = Array.from({ length: COUNT }, (_, n) => n);
const cards = () => range.map(n => ({ key: 'e' + n, content: content(n) }));

interface Display {
  module: string;
  /** Selects the entries and the box that scrolls them. */
  entries: string;
  box: string;
  state: (selected: number | null) => State;
}

const DISPLAYS: Record<string, Display> = {
  'data list': {
    module: 'TLDataList', entries: '.tl-list__main', box: '.tl-list__body',
    state: selected => ({
      rows: range.map(n => ({ id: 'e' + n, lines: [{ text: 'Entry ' + n }] })), selectedId: selected === null ? '' : 'e' + selected,
    }),
  },
  'object list': {
    module: 'TLStack', entries: '[role="option"]', box: '#outer',
    state: selected => ({
      children: range.map(content), itemKeys: range.map(n => 'e' + n), selectable: true,
      selected: selected === null ? [] : ['e' + selected],
    }),
  },
  board: {
    module: 'TLDataGrid', entries: '[role="option"]', box: '.tl-data-grid__cards',
    state: selected => ({
      columns: [{ key: 'c', label: 'C', count: COUNT, cards: cards() }], rows: [], selected: selected === null ? [] : ['e' + selected],
    }),
  },
  swimlanes: {
    module: 'TLDataGrid', entries: '[role="option"]', box: '.tl-data-grid__rows',
    state: selected => ({
      columns: [{ key: 'c', label: 'C', count: COUNT }],
      rows: [{ key: 'r', label: 'R', count: COUNT, cells: [{ key: 'rc', cards: cards() }] }],
      selected: selected === null ? [] : ['e' + selected],
    }),
  },
};

/** The place of an element, for a display whose entries do not stand one below the other. */
let layOutBy: ((this: Element) => DOMRect) | null = null;

/** The display under test, and the height of its box. */
let display: Display;
let boxHeight = BOX;
const observers = new Set<() => void>();

const box = () => document.querySelector<HTMLElement>(display.box)!;
const outer = () => document.getElementById('outer')!;

beforeAll(() => {
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  for (const part of ['Avatar', 'Badge', 'Button', 'Checkbox', 'Chip', 'DisclosureToggle', 'FieldValue', 'MenuTrigger',
    'ProgressBar', 'Skeleton', 'TextInput'] as const) {
    registerPart(part, () => null);
  }
  register('RevealTestText', Text);
  register('TLCalendar', TLCalendar);
  register('TLDataGrid', TLDataGrid);
  register('TLDataList', TLDataList);
  register('TLStack', TLStack);
  register('TLTableView', TLTableView);
});

afterEach(() => {
  act(() => unmount(ID));
  findMountPoint(ID)?.remove();
  document.body.replaceChildren();
  observers.clear();
  boxHeight = BOX;
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

/** jsdom lays nothing out: the entries stand one below the other in the box, which is at the top of the page. */
function layOut(): void {
  const isBox = (element: Element) => element.matches(display.box) || element.id === 'outer';
  const height = (element: Element) => (isBox(element) ? boxHeight : element.matches(display.entries) ? ENTRY : COUNT * ENTRY);
  vi.spyOn(Element.prototype, 'clientHeight', 'get').mockImplementation(function (this: Element) {
    return height(this);
  });
  vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockImplementation(function (this: Element) {
    return isBox(this) ? COUNT * ENTRY : height(this);
  });
  vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
    if (layOutBy) return layOutBy.call(this);
    if (isBox(this)) return new DOMRect(0, 0, WIDTH, boxHeight);
    if (this.id === 'heading') return new DOMRect(0, 0, WIDTH, ENTRY);
    const index = [...document.querySelectorAll(display.entries)].indexOf(this);
    return new DOMRect(0, (index < 0 ? 0 : index * ENTRY) - box().scrollTop, WIDTH, height(this));
  });
}

/** Mounts the display in a scrolling box, with a heading beside it if `embedded`. */
function show(shown: Display, state: State, embedded = false): void {
  display = shown;
  vi.stubGlobal('ResizeObserver', class {
    constructor(private readonly _callback: () => void) {}
    observe(): void { observers.add(this._callback); }
    unobserve(): void {}
    disconnect(): void { observers.delete(this._callback); }
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  document.body.innerHTML = `<div id="outer" style="overflow-y: auto">${embedded ? '<h1 id="heading">Page</h1>' : ''}</div>`;
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ID);
  outer().appendChild(element);
  layOut();
  act(() => mount(ID, shown.module, state, 'w', '/ctx'));
}

const update = (state: State) => act(() => listeners.get(ID)!(state));

function resize(height: number): void {
  boxHeight = height;
  act(() => [...observers].forEach(callback => callback()));
}

function scrollByUser(offset: number): void {
  act(() => {
    box().dispatchEvent(new WheelEvent('wheel', { bubbles: true }));
    box().scrollTop = offset;
  });
}

describe.each(Object.entries(DISPLAYS))('the selected entry of a %s', (_name, shown) => {
  it('is in view when the display is built, without taking the focus', () => {
    show(shown, shown.state(30));
    expect(box().scrollTop).toBe(REVEALED);
    expect(document.activeElement).toBe(document.body);
  });

  it('is shown once the container bounds the display', () => {
    boxHeight = COUNT * ENTRY;
    show(shown, shown.state(30));
    expect(box().scrollTop).toBe(0);
    resize(BOX);
    expect(box().scrollTop).toBe(REVEALED);
  });

  it('does not scroll a display showing it already', () => {
    show(shown, shown.state(3));
    expect(box().scrollTop).toBe(0);
  });

  it('is not returned to after the user has scrolled, on an update or another size', () => {
    show(shown, shown.state(30));
    scrollByUser(2 * ENTRY);
    update(shown.state(30));
    resize(4 * ENTRY);
    expect(box().scrollTop).toBe(2 * ENTRY);
  });

  it('does not scroll when the user selects a visible entry', () => {
    show(shown, shown.state(null));
    scrollByUser(10 * ENTRY + 5);
    act(() => document.querySelectorAll<HTMLElement>(shown.entries)[10].dispatchEvent(
      new MouseEvent('pointerdown', { bubbles: true })));
    update(shown.state(10));
    expect(box().scrollTop).toBe(10 * ENTRY + 5);
  });

  it('does not move the page around an embedded display', () => {
    show(shown, shown.state(30), true);
    expect(outer().scrollTop).toBe(0);
  });
});

describe('a board wider than its place', () => {
  it('shows the column of the selected card', () => {
    vi.spyOn(Element.prototype, 'clientWidth', 'get').mockReturnValue(WIDTH);
    vi.spyOn(Element.prototype, 'scrollWidth', 'get').mockImplementation(function (this: Element) {
      return this.classList.contains('tl-data-grid') ? 3 * WIDTH : WIDTH;
    });
    const column = (key: string) => ({ key, label: key, count: 1, cards: [{ key: 'card-' + key, content: content(0) }] });
    show(DISPLAYS.board, { columns: ['a', 'b', 'c'].map(column), rows: [], selected: [] });
    vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
      const root = document.querySelector('.tl-data-grid')!;
      const index = [...document.querySelectorAll('.tl-data-grid__column')].findIndex(c => c.contains(this));
      return new DOMRect(index < 0 ? 0 : index * WIDTH - root.scrollLeft, 0, WIDTH, ENTRY);
    });
    update({ selected: ['card-c'] });
    expect(document.querySelector('.tl-data-grid')!.scrollLeft).toBe(2 * WIDTH);
  });
});

describe('the selected event of the time grid of a calendar', () => {
  const CALENDAR: Display = { module: 'TLCalendar', entries: '[data-none]', box: '.tl-calendar__scroll', state: () => ({}) };

  /** The height of an hour in the grid (`HOUR_HEIGHT` of the calendar), and the start of the working day. */
  const HOUR = 44;
  const DAY_START = 8;

  /** A week in the past, which opens at the start of the working day, with an event of an hour. */
  const week = (hour: number, selected: boolean): State => {
    const at = (h: number) => new Date(2026, 5, 10, h).getTime();
    return {
      granularity: 'WEEK', rangeStart: new Date(2026, 5, 8).getTime(), dayStartHour: DAY_START, dayEndHour: 18,
      events: [{ id: 'e', title: 'Event', start: at(hour), end: at(hour + 1), selected }],
    };
  };

  function showWeek(hour: number, selected = true): void {
    show(CALENDAR, week(hour, selected));
  }

  beforeEach(() => {
    const top = (element: Element) => parseFloat((element as HTMLElement).style.top) || 0;
    layOutBy = function (this: Element) {
      return this.matches(CALENDAR.box) ? new DOMRect(0, 0, WIDTH, boxHeight)
        : new DOMRect(0, top(this) - box().scrollTop, WIDTH, HOUR);
    };
  });
  afterEach(() => { layOutBy = null; });

  it('is in view though the grid opens at the start of the working day', () => {
    showWeek(21);
    expect(box().scrollTop).toBe(22 * HOUR - BOX);
  });

  it('is in view when the grid gets its height later', () => {
    boxHeight = 0;
    showWeek(21);
    expect(box().scrollTop).toBe(0);
    resize(BOX);
    expect(box().scrollTop).toBe(22 * HOUR - BOX);
  });

  it('leaves the grid at the start of the working day where that shows the event', () => {
    showWeek(DAY_START + 1);
    expect(box().scrollTop).toBe(DAY_START * HOUR);
  });

  it('is not returned to after the user has scrolled, and a selection does not scroll', () => {
    showWeek(21, false);
    expect(box().scrollTop).toBe(DAY_START * HOUR);
    scrollByUser(3 * HOUR);
    update(week(21, true));
    resize(4 * HOUR);
    expect(box().scrollTop).toBe(3 * HOUR);
  });
});

describe('the selected row of a table built anew', () => {
  const TABLE: Display = { module: 'TLTableView', entries: '[data-none]', box: '.tl-table__body', state: () => ({}) };

  /** A table whose former body showed `count` rows from `start` on. */
  const table = (start: number, count: number, selected: number, state: State = {}): State => ({
    columns: [{ name: 'name', label: 'Name', width: 100, sortable: false }],
    rows: range.map(index => ({ id: 'e' + index, index, cells: { name: content(index) } })),
    totalRowCount: COUNT, viewportStart: 0, scrollStart: start, scrollRows: count, selectionMode: 'single',
    selectedRows: [selected], cursorIndex: selected, cursorId: 'e' + selected, ...state,
  });

  it('is shown as a whole where the former position cuts it off', () => {
    show(TABLE, table(26, 6, 31));
    expect(box().scrollTop).toBe(32 * ENTRY - BOX);
  });

  it('is shown by a body lower than the former one', () => {
    show(TABLE, table(20, 20, 35));
    expect(box().scrollTop).toBe(36 * ENTRY - BOX);
  });

  it('leaves the position alone where the row is in view', () => {
    show(TABLE, table(28, 6, 30));
    expect(box().scrollTop).toBe(28 * ENTRY);
  });

  it('stays out of view where the user had scrolled away from it', () => {
    show(TABLE, table(20, 6, 3));
    expect(box().scrollTop).toBe(20 * ENTRY);
  });

  it('is not returned to after the user has scrolled', () => {
    show(TABLE, table(26, 6, 31));
    scrollByUser(0);
    resize(4 * ENTRY);
    update({ rows: table(26, 6, 31).rows });
    expect(box().scrollTop).toBe(0);
  });

  it('does not move the page around a table as high as its rows', () => {
    vi.stubGlobal('innerHeight', 10 * ENTRY);
    show({ ...TABLE, box: '#outer' }, table(0, 50, 30), true);
    expect(outer().scrollTop).toBe(0);
  });
});
