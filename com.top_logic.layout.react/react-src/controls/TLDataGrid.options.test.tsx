import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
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
import { React, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import BadgePart from './chip/BadgePart';
import TLDataGrid from './TLDataGrid';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

type State = Record<string, unknown>;

/** A command the grid sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const CONTROL_ID = 'options-grid';

/** The command applying a drop (ReactDataGridControl.CMD_DROP). */
const CMD_DROP = 'drop';

const FILL = 'minmax(var(--tl-size-12), var(--tl-size-13))';
const GAP = 'var(--tl-space-md)';
const REST = 'minmax(0, 1fr)';

/** The stand-in for the content of a card: an input. */
const Content: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}><input /></span>;

let sent: Sent[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Badge', BadgePart);
  register('OptionsContent', Content);
  register('TLDataGrid', TLDataGrid);
});

afterEach(() => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  vi.unstubAllGlobals();
});

function mountGrid(state: State): void {
  sent = [];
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
  act(() => mount(CONTROL_ID, 'TLDataGrid', { selected: [], ...state }, 'w', '/ctx'));
}

const card = (key: string) =>
  ({ key, draggable: true, content: { controlId: 'c-' + key, module: 'OptionsContent', state: {} } });

/** Two columns, the first one with the given extra properties, and two rows with a card per cell. */
const withRows = (state: State = {}, first: State = {}) => mountGrid({
  columns: [{ key: 'a', label: 'A', count: 2, ...first }, { key: 'b', label: 'B', count: 2 }],
  rows: ['r', 's'].map((row) => ({
    key: row, label: row.toUpperCase(), count: 2,
    cells: ['a', 'b'].map((column) => ({ key: row + column, cards: [card(row + column + '1')] })),
  })),
  ...state,
});

/** The same columns without rows. */
const withoutRows = (state: State = {}, first: State = {}) => mountGrid({
  columns: [
    { key: 'a', label: 'A', count: 1, cards: [card('a1')], ...first },
    { key: 'b', label: 'B', count: 1, cards: [card('b1')] },
  ],
  rows: [],
  ...state,
});

const all = (selector: string) => Array.from(document.querySelectorAll<HTMLElement>(selector));

/** The texts of the elements the given element is named by. */
const nameOf = (element: HTMLElement) => element.getAttribute('aria-labelledby')!.split(' ')
  .map((id) => document.getElementById(id)?.textContent);

const template = () => document.querySelector<HTMLElement>('.tl-data-grid__rows')!.style.gridTemplateColumns;

const GRIDS: [string, (state?: State, first?: State) => void, number][] = [
  ['with rows', withRows, 4],
  ['without rows', withoutRows, 2],
];

describe.each(GRIDS)('a grid %s', (name, mountIt, headers) => {
  const rows = name === 'with rows';

  it('shows its headers with counts and shares the width without the options', () => {
    mountIt();
    expect(all('header')).toHaveLength(headers);
    expect(all('header .tl-badge')).toHaveLength(headers);
    expect(all('.tl-visually-hidden:not([role="status"])')).toHaveLength(0);
    if (rows) {
      expect(template()).toBe(`${FILL} ${GAP} ${FILL} ${REST}`);
    } else {
      all('.tl-data-grid__column').forEach((column) => {
        expect(column.className).toBe('tl-data-grid__column');
        expect(column.hasAttribute('style')).toBe(false);
      });
    }
  });

  it('shows its headers without counts', () => {
    mountIt({ showCounts: false });
    expect(all('header')).toHaveLength(headers);
    expect(all('.tl-badge')).toHaveLength(0);
  });

  it('keeps the labels of hidden headers as the names of its cells', () => {
    mountIt({ showColumnHeaders: false, showRowHeaders: false });
    expect(all('header')).toHaveLength(0);
    expect(all('.tl-badge')).toHaveLength(0);
    expect(all('.tl-visually-hidden:not([role="status"])').map((label) => label.textContent))
      .toEqual(rows ? ['A', 'B', 'R', 'S'] : ['A', 'B']);
    expect(all('[role="listbox"]').map(nameOf))
      .toEqual(rows ? [['A', 'R'], ['B', 'R'], ['A', 'S'], ['B', 'S']] : [['A'], ['B']]);
    expect(all('section').map(nameOf)).toEqual(rows ? [['R'], ['S']] : [['A'], ['B']]);
  });

  it('gives a column its own width and the others the column sizing', () => {
    mountIt({ columnSizing: 'content' }, { width: 80 });
    if (rows) {
      expect(template()).toBe(`80px ${GAP} max-content ${REST}`);
    } else {
      const [fixed, content] = all('.tl-data-grid__column');
      expect(fixed.classList).toContain('tl-data-grid__column--fixed');
      expect(fixed.style.width).toBe('80px');
      expect(content.classList).toContain('tl-data-grid__column--content');
      expect(content.hasAttribute('style')).toBe(false);
    }
  });

  it('moves a card to the neighbour cell by Alt + arrow also without headers', async () => {
    mountIt({
      showColumnHeaders: false, showRowHeaders: false, columnSizing: 'content',
      dragEnabled: true, dragKind: 'k', dropAccepts: ['k'],
    }, { width: 80 });
    const first = all('[role="option"]')[0];
    act(() => {
      first.focus();
      first.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', altKey: true, bubbles: true, cancelable: true }));
    });
    await vi.waitFor(() => expect(sent.filter(({ command }) => command === CMD_DROP)).toHaveLength(1));
    const drop = sent.find(({ command }) => command === CMD_DROP)!;
    expect(drop.args).toMatchObject({ keys: [rows ? 'ra1' : 'a1'], targetKey: rows ? 'rb' : 'b' });
  });
});

describe('a grid with rows', () => {
  it('places the headers and the cells of all rows in the tracks of their columns', () => {
    withRows();
    const places = (selector: string) => all(selector).map((element) => element.style.gridColumn);
    expect(places('.tl-data-grid__heads > header')).toEqual(['1', '3']);
    expect(places('.tl-data-grid__cell')).toEqual(['1', '3', '1', '3']);
  });

  it('hides the headers of the columns and of the rows on their own', () => {
    withRows({ showColumnHeaders: false });
    expect(all('.tl-data-grid__heads')).toHaveLength(0);
    expect(all('.tl-data-grid__row-header')).toHaveLength(2);
    act(() => unmount(CONTROL_ID));
    findMountPoint(CONTROL_ID)?.remove();

    withRows({ showRowHeaders: false });
    expect(all('.tl-data-grid__heads > header')).toHaveLength(2);
    expect(all('.tl-data-grid__row-header')).toHaveLength(0);
  });

  it('holds the label and the count of a row together in the title that stays in view', () => {
    withRows();
    expect(all('.tl-data-grid__row-header').map((header) => header.children.length)).toEqual([1, 1]);
    expect(all('.tl-data-grid__row-header > .tl-data-grid__row-title').map((title) =>
      Array.from(title.children).map((child) => child.textContent))).toEqual([['R', '2'], ['S', '2']]);
  });

  it('has only the track of the rest without a column', () => {
    mountGrid({ columns: [], rows: [{ key: 'r', label: 'R', count: 0, cells: [] }] });
    expect(template()).toBe(REST);
  });
});
