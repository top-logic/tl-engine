import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listeners of every mounted control for the updates the server sends, by control ID. */
const sse = vi.hoisted(() => ({ listeners: new Map<string, Set<(state: Record<string, unknown>) => void>>() }));

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (state: Record<string, unknown>) => void) => {
    const set = sse.listeners.get(controlId) ?? new Set();
    sse.listeners.set(controlId, set.add(listener));
  },
  unsubscribe: (controlId: string, listener: (state: Record<string, unknown>) => void) => {
    sse.listeners.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart, TLChild } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLAdaptiveDetail from './TLAdaptiveDetail';
import TLCalendar from './TLCalendar';
import TLDashboard from './TLDashboard';
import TLDataGrid from './TLDataGrid';
import TLDataList from './TLDataList';
import TLStack from './TLStack';
import TLTableView from './TLTableView';
import TLTreeView from './TLTreeView';
import ButtonPart from './button/ButtonPart';
import MonthGridPart from './calendar/MonthGridPart';
import { readWall, writeWallTime } from './calendar/wallTime';

type State = Record<string, unknown>;

/** The adaptive detail, its list and the control showing the list. */
const HOST = 'host';
const DISPLAY = 'display';

/** The content of an object: a text and a button of its own. */
const Text: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text<button type="button">Close</button></span>;

/** A page with a link before the display, which is not where the user continues. */
const Page: React.FC<TLCellProps> = ({ controlId, state }) => (
  <div id={controlId}><a id="before" href="#x">New</a><TLChild control={state.display} /></div>
);

const Detail: React.FC<TLCellProps> = ({ controlId }) => (
  <div id={controlId}><button type="button" id="edit">Edit</button></div>
);

const DAY = readWall('2026-06-10');
const HOUR = 3600000;
const text = (n: number) => ({ controlId: 'text-' + n, module: 'EntryTestText', state: {} });
const keyOf = (n: number | null) => (n === null ? [] : ['e' + n]);
const ENTRIES = [0, 1, 2];

const calendar = (granularity: string, allDay = false) => (selected: number | null): State => ({
  granularity, rangeStart: granularity === 'YEAR' ? '2026-01-01' : '2026-06-10', anchor: '2026-06-10',
  events: [
    { id: 'other', title: 'Other', start: writeWallTime(DAY), end: writeWallTime(DAY + (allDay ? HOUR : 24 * HOUR)), allDay: !allDay },
    ...ENTRIES.map(n => ({
      id: 'e' + n, title: 'Event ' + n, start: writeWallTime(DAY + (allDay ? 0 : n * 2 * HOUR)),
      end: writeWallTime(DAY + (allDay ? 24 * HOUR : n * 2 * HOUR + HOUR)),
      allDay, selected: n === selected,
    })),
  ],
});

/** The module of a display, its state with the given entry selected, and what has the focus for the entry 1. */
const DISPLAYS: [string, string, (selected: number | null) => State, () => Element | null | undefined][] = [
  ['table', 'TLTableView', selected => ({
    columns: [{ name: 'name', label: 'Name', width: 100, sortable: false }],
    rows: ENTRIES.map(index => ({ id: 'e' + index, index, cells: { name: text(index) } })),
    totalRowCount: 3, viewportStart: 0, selectionMode: 'single', selectedRows: selected === null ? [] : [selected],
    cursorIndex: selected ?? 0, cursorId: 'e' + (selected ?? 0),
  }), () => document.querySelector('[role="grid"]')],
  ['tree table', 'TLTableView', selected => ({
    columns: [{ name: 'name', label: 'Name', width: 100, sortable: false }], treeMode: true,
    rows: ENTRIES.map(index => ({ id: 'e' + index, index, treeDepth: 0, expandable: false, cells: { name: text(index) } })),
    totalRowCount: 3, viewportStart: 0, selectionMode: 'single', selectedRows: selected === null ? [] : [selected],
    cursorIndex: selected ?? 0, cursorId: 'e' + (selected ?? 0),
  }), () => document.querySelector('[role="treegrid"]')],
  ['tree', 'TLTreeView', selected => ({
    nodes: ENTRIES.map(n => ({
      id: 'e' + n, depth: 0, expandable: false, expanded: false, leaf: true, loading: false, selected: n === selected, content: text(n),
    })), selectionMode: 'single',
  }), () => document.querySelector('[role="tree"]')],
  ['data list', 'TLDataList', selected => ({
    rows: ENTRIES.map(n => ({ id: 'e' + n, lines: [{ text: 'Entry ' + n }] })), selectedId: keyOf(selected)[0] ?? '',
  }), () => document.querySelectorAll('.tl-list__main')[1]],
  ['object list', 'TLStack', selected => ({
    children: ENTRIES.map(text), itemKeys: ENTRIES.map(n => 'e' + n), selectable: true, selected: keyOf(selected),
  }), () => document.querySelectorAll('[role="option"]')[1]],
  ['board', 'TLDataGrid', selected => ({
    columns: [
      { key: 'other', label: 'Other', count: 1, cards: [{ key: 'other', content: text(3) }] },
      { key: 'c', label: 'C', count: 3, cards: ENTRIES.map(n => ({ key: 'e' + n, content: text(n) })) },
    ],
    rows: [], selected: keyOf(selected),
  }), () => document.querySelectorAll('[role="option"]')[2]],
  ['board with rows', 'TLDataGrid', selected => ({
    columns: [{ key: 'c', label: 'C', count: 3 }],
    rows: ENTRIES.map(n => ({
      key: 'r' + n, label: 'R', count: 1, cells: [{ key: 'rc' + n, cards: [{ key: 'e' + n, content: text(n) }] }],
    })),
    selected: keyOf(selected),
  }), () => document.querySelectorAll('[role="option"]')[1]],
  ['week with timed events', 'TLCalendar', calendar('WEEK'), () => document.querySelector('.tl-calendar__time-body [role="option"][aria-label*="Event 1"]')],
  ['week with events of a day', 'TLCalendar', calendar('WEEK', true), () => document.querySelector('.tl-calendar__events [role="option"][aria-label*="Event 1"]')],
];

beforeAll(() => {
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('MonthGrid', MonthGridPart);
  for (const part of ['Avatar', 'Badge', 'Checkbox', 'Chip', 'DisclosureToggle', 'FieldValue', 'MenuTrigger',
    'ProgressBar', 'Skeleton', 'TextInput'] as const) {
    registerPart(part, () => null);
  }
  register('EntryTestText', Text);
  register('EntryTestPage', Page);
  register('EntryTestDetail', Detail);
  register('TLAdaptiveDetail', TLAdaptiveDetail);
  register('TLCalendar', TLCalendar);
  register('TLDashboard', TLDashboard);
  register('TLDataGrid', TLDataGrid);
  register('TLDataList', TLDataList);
  register('TLStack', TLStack);
  register('TLTableView', TLTableView);
  register('TLTreeView', TLTreeView);
});

beforeEach(() => {
  vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
});

afterEach(async () => {
  act(() => unmount(HOST));
  findMountPoint(HOST)?.remove();
  sse.listeners.clear();
  await settle();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

const deliver = (controlId: string, state: State) =>
  act(() => sse.listeners.get(controlId)!.forEach(listener => listener(state)));

/** Shows a detail that has replaced the display built with it, and goes back to the display. */
async function goBack(module: string, chosen: State, cleared: State): Promise<void> {
  const list = {
    controlId: 'page', module: 'EntryTestPage', state: { display: { controlId: DISPLAY, module, state: chosen } },
  };
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, HOST);
  document.body.appendChild(element);
  act(() => mount(HOST, 'TLAdaptiveDetail', {
    content: { controlId: 'detail', module: 'EntryTestDetail', state: {} }, parked: list, overlay: null,
    breadcrumb: null, back: 'Back', replacing: true,
  }, 'w', '/ctx'));
  act(() => document.getElementById('edit')!.focus());
  deliver(DISPLAY, cleared);
  deliver(HOST, { content: list, parked: null });
  await settle();
}

describe('after the way back from the detail, the keyboard continues', () => {
  it.each(DISPLAYS)('at the object chosen in a %s', async (_name, module, state, entry) => {
    await goBack(module, state(1), state(null));
    expect(entry()).toBeTruthy();
    expect(document.activeElement).toBe(entry());
  });

  it('at an event of the month', async () => {
    await goBack('TLCalendar', calendar('MONTH')(1), calendar('MONTH')(null));
    expect(document.activeElement?.closest('[role="listbox"]')).toBeTruthy();
  });

  it('in the first month of a year', async () => {
    await goBack('TLCalendar', calendar('YEAR')(1), calendar('YEAR')(null));
    expect(document.activeElement?.closest('.tl-calendar__year')).toBeTruthy();
  });

  it('at the first tile that opens something', async () => {
    const tiles: State = {
      children: ENTRIES.map(n => ({
        id: 't' + n, width: 'half', rowSpan: 1, control: text(n), action: n === 0 ? null : { commandId: 'open', label: 'Open ' + n, disabled: false },
      })),
    };
    await goBack('TLDashboard', tiles, {});
    expect(document.activeElement?.closest('.tl-dashboard')).toBeTruthy();
  });

  it('at the first entry of a data list whose chosen entry is gone', async () => {
    const [, module, state] = DISPLAYS.find(([name]) => name === 'data list')!;
    const rows = (state(null).rows as State[]).filter(row => row.id !== 'e1');
    await goBack(module, state(1), { rows, selectedId: '' });
    expect(document.activeElement).toBe(document.querySelector('.tl-list__main'));
  });

  it('at the body of a data list without entries', async () => {
    const [, module, state] = DISPLAYS.find(([name]) => name === 'data list')!;
    await goBack(module, state(1), { rows: [], selectedId: '' });
    expect(document.activeElement).toBe(document.querySelector('.tl-list__body'));
  });
});
