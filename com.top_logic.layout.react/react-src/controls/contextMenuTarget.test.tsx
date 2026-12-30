import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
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
import TLMenuRegion from './TLMenuRegion';
import TLTableView from './TLTableView';
import TLTreeView from './TLTreeView';
import TLDataList from './TLDataList';
import AvatarPart from './AvatarPart';
import ButtonPart from './button/ButtonPart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import MenuTriggerPart from './button/MenuTriggerPart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import ChipPart from './chip/ChipPart';
import BadgePart from './chip/BadgePart';
import ProgressBarPart from './progress/ProgressBarPart';
import SkeletonPart from './skeleton/SkeletonPart';
import { initKeyboardDispatcher } from '../bridge/keyboard-dispatcher';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

type Sent = { controlId: string; command: string; args: Record<string, unknown> };

const REGION = 'region';
const TABLE = 'table';
const TREE = 'tree';
const LIST = 'list';

const EditorCell: React.FC<TLCellProps> = ({ controlId }) => <input id={controlId} />;
const PlainNode: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>node</span>;

let sent: Sent[] = [];
let mounted: string | null = null;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('TextInput', TextInputPart);
  registerPart('Chip', ChipPart);
  registerPart('Badge', BadgePart);
  registerPart('ProgressBar', ProgressBarPart);
  registerPart('Skeleton', SkeletonPart);
  register('TLMenuRegion', TLMenuRegion);
  register('TLTableView', TLTableView);
  register('TLTreeView', TLTreeView);
  register('TLDataList', TLDataList);
  registerPart('Avatar', AvatarPart);
  register('MenuTestEditor', EditorCell);
  register('MenuTestNode', PlainNode);
  initKeyboardDispatcher();
});

afterEach(async () => {
  if (mounted) {
    const id = mounted;
    act(() => unmount(id));
    findMountPoint(id)?.remove();
    mounted = null;
  }
  vi.unstubAllGlobals();
  await settle();
});

/** Waits until the command channel has handed all queued commands to fetch. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

interface Child { controlId: string; module: string; state: Record<string, unknown> }

function show({ controlId, module, state }: Child): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    // A command without a control is one of the page: the report of its display class.
    if (body.command !== undefined && body.controlId !== '') {
      sent.push({ controlId: body.controlId, command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, controlId);
  document.body.appendChild(element);
  mounted = controlId;
  act(() => mount(controlId, module, state, 'w', '/ctx'));
}

function region(child: Child, controlId = REGION): Child {
  return { controlId, module: 'TLMenuRegion', state: { trigger: 'contextmenu', menuOpen: false, child } };
}

function table(state: Record<string, unknown> = {}): Child {
  const row = (index: number) => ({
    id: 'r' + index,
    index,
    cells: { name: { controlId: 'editor-' + index, module: 'MenuTestEditor', state: {} } },
  });
  return {
    controlId: TABLE,
    module: 'TLTableView',
    state: {
      columns: [{ name: 'name', label: 'Name', width: 100, sortable: false, groupable: true }],
      rows: [row(0), row(1), { ...row(2), groupCount: 4 }],
      totalRowCount: 3,
      viewportStart: 0,
      selectionMode: 'single',
      reportsContextMenu: true,
      ...state,
    },
  };
}

function tree(state: Record<string, unknown> = {}): Child {
  const node = (id: string, selected = false) => ({
    id, depth: 0, expandable: false, expanded: false, leaf: true, loading: false, selected,
    content: { controlId: 'content-' + id, module: 'MenuTestNode', state: {} },
  });
  return { controlId: TREE, module: 'TLTreeView', state: { nodes: [node('n1'), node('n2', true)], reportsContextMenu: true, ...state } };
}

function list(state: Record<string, unknown> = {}): Child {
  const row = (id: string) => ({ id, lines: [{ text: id }] });
  return {
    controlId: LIST,
    module: 'TLDataList',
    state: { rows: [row('l1'), row('l2')], selectedId: 'l1', hasRowMenu: true, reportsContextMenu: true, ...state },
  };
}

function update(controlId: string, state: Record<string, unknown>): void {
  act(() => listeners.get(controlId)!(state));
}

/** Sends a right click to the element, and answers whether the browser would open its own menu. */
function rightClick(element: Element): boolean {
  let browserMenu = true;
  act(() => {
    browserMenu = element.dispatchEvent(
      new MouseEvent('contextmenu', { bubbles: true, cancelable: true, button: 2, clientX: 10, clientY: 20 }));
  });
  return browserMenu;
}

function menuKey(element: Element, init: KeyboardEventInit = { key: 'ContextMenu' }): boolean {
  let unhandled = true;
  act(() => {
    unhandled = element.dispatchEvent(new KeyboardEvent('keydown', { ...init, bubbles: true, cancelable: true }));
  });
  return unhandled;
}

function rowOf(id: string): HTMLElement {
  return document.querySelector<HTMLElement>(`[data-drop-row="${id}"]`)!;
}

function nodeOf(id: string): HTMLElement {
  return document.querySelector<HTMLElement>(`[data-drop-node="${id}"]`)!;
}

function marked(): (string | undefined)[] {
  return [...document.querySelectorAll<HTMLElement>('[data-tl-state~="menu-target"]')]
    .map(element => element.dataset.dropRow ?? element.dataset.dropNode);
}

const commands = () => sent.map(({ controlId, command }) => controlId + '.' + command);

describe('a table within a context menu', () => {
  it('names the row before the menu is opened, and selects nothing', async () => {
    show(region(table()));

    expect(rightClick(document.getElementById('editor-1')!)).toBe(false);
    await settle();

    expect(sent).toEqual([
      { controlId: TABLE, command: 'contextMenu', args: { rowId: 'r1' } },
      { controlId: REGION, command: 'openMenu', args: { x: 10, y: 20 } },
    ]);
  });

  it('marks the row while the menu is open', async () => {
    show(region(table()));
    rightClick(rowOf('r1'));
    await settle();
    expect(marked()).toEqual([]);

    update(REGION, { menuOpen: true });
    expect(marked()).toEqual(['r1']);

    update(REGION, { menuOpen: false });
    expect(marked()).toEqual([]);
  });

  it('names and marks no row for the empty area, also after a row', async () => {
    show(region(table()));
    rightClick(rowOf('r1'));
    await settle();
    sent = [];

    rightClick(document.querySelector('.tl-table__body')!);
    await settle();
    update(REGION, { menuOpen: true });

    expect(commands()).toEqual([REGION + '.openMenu']);
    expect(marked()).toEqual([]);
  });

  it('names no row for a group row', async () => {
    show(region(table()));

    rightClick(rowOf('r2'));
    await settle();

    expect(commands()).toEqual([REGION + '.openMenu']);
  });

  it('leaves the heading to the menu of its column', async () => {
    show(region(table()));

    rightClick(document.querySelector('.tl-table__header-cell[data-col="name"]')!);
    await settle();

    expect(commands()).toEqual([]);
    expect(document.querySelector('[role=menuitem]')).not.toBeNull();
  });

  it.each([{ key: 'ContextMenu' }, { key: 'F10', shiftKey: true }])('acts on the cursor row for $key', async (init) => {
    show(region(table({ cursorIndex: 1, cursorId: 'r1' })));
    const body = document.querySelector('.tl-table__body')!;
    body.getBoundingClientRect = () => new DOMRect(5, 100, 300, 400);
    Object.defineProperty(body, 'clientHeight', { value: 400 });
    body.scrollTop = 0;

    expect(menuKey(document.querySelector('.tl-table__grid')!, init)).toBe(false);
    await settle();

    // Below the second row of 36 px.
    expect(sent).toEqual([
      { controlId: TABLE, command: 'contextMenu', args: { rowId: 'r1' } },
      { controlId: REGION, command: 'openMenu', args: { x: 5, y: 172 } },
    ]);
  });

  it('brings a cursor row scrolled away back for the menu key', async () => {
    show(region(table({ cursorIndex: 1, cursorId: 'r1' })));
    const body = document.querySelector('.tl-table__body')!;
    body.getBoundingClientRect = () => new DOMRect(5, 100, 300, 400);
    Object.defineProperty(body, 'clientHeight', { value: 400 });
    body.scrollTop = 300;

    menuKey(document.querySelector('.tl-table__grid')!);
    await settle();

    // The row stands at the top of the body.
    expect(body.scrollTop).toBe(36);
    expect(sent[1].args).toEqual({ x: 5, y: 136 });
  });

  it('acts on the row of the focused editor for the menu key', async () => {
    show(region(table({ cursorIndex: 1, cursorId: 'r1' })));

    menuKey(document.getElementById('editor-0')!);
    await settle();

    expect(sent[0]).toEqual({ controlId: TABLE, command: 'contextMenu', args: { rowId: 'r0' } });
  });

  it('gives an editor of another row no focus by the right button', () => {
    show(region(table({ selectOnEditorFocus: true, selectedRows: [0] })));
    const press = (id: string, button: number) => {
      let focuses = true;
      act(() => {
        focuses = document.getElementById(id)!.dispatchEvent(
          new MouseEvent('mousedown', { bubbles: true, cancelable: true, button }));
      });
      return focuses;
    };

    expect(press('editor-1', 2)).toBe(false);
    expect(press('editor-0', 2)).toBe(true);
    expect(press('editor-1', 0)).toBe(true);
  });

  it('tells the innermost of nested menus only', async () => {
    show(region(region(table(), 'inner'), 'outer'));

    rightClick(rowOf('r0'));
    await settle();
    update('inner', { menuOpen: true });

    expect(commands()).toEqual([TABLE + '.contextMenu', 'inner.openMenu']);
    expect(marked()).toEqual(['r0']);
  });
});

describe('a table that reports to no context menu', () => {
  it('sends nothing and leaves the gesture to the browser', async () => {
    show(table({ reportsContextMenu: false, cursorIndex: 1, cursorId: 'r1' }));

    expect(rightClick(rowOf('r1'))).toBe(true);
    expect(menuKey(document.querySelector('.tl-table__grid')!)).toBe(true);
    await settle();

    expect(sent).toEqual([]);
  });

  it('opens the menu around it without a row', async () => {
    show(region(table({ reportsContextMenu: false })));

    rightClick(rowOf('r1'));
    await settle();
    update(REGION, { menuOpen: true });

    expect(commands()).toEqual([REGION + '.openMenu']);
    expect(marked()).toEqual([]);
  });
});

describe('a tree', () => {
  it('names the node before the menu around it is opened, and marks it', async () => {
    show(region(tree()));

    expect(rightClick(document.getElementById('content-n1')!)).toBe(false);
    await settle();
    update(REGION, { menuOpen: true });

    expect(sent).toEqual([
      { controlId: TREE, command: 'contextMenu', args: { nodeId: 'n1', x: 10, y: 20 } },
      { controlId: REGION, command: 'openMenu', args: { x: 10, y: 20 } },
    ]);
    expect(marked()).toEqual(['n1']);
  });

  it('acts on the cursor node for the menu key', async () => {
    show(region(tree()));
    nodeOf('n2').getBoundingClientRect = () => new DOMRect(7, 40, 100, 30);

    expect(menuKey(document.getElementById(TREE)!)).toBe(false);
    await settle();

    expect(sent).toEqual([
      { controlId: TREE, command: 'contextMenu', args: { nodeId: 'n2', x: 7, y: 70 } },
      { controlId: REGION, command: 'openMenu', args: { x: 7, y: 70 } },
    ]);
  });

  it('with a menu of its own keeps the one around it closed', async () => {
    show(region(tree({ ownContextMenu: true })));

    expect(rightClick(nodeOf('n1'))).toBe(false);
    expect(menuKey(document.getElementById(TREE)!)).toBe(false);
    await settle();

    expect(commands()).toEqual([TREE + '.contextMenu', TREE + '.contextMenu']);
  });

  it('without any menu leaves the gesture to the browser', async () => {
    show(tree({ reportsContextMenu: false }));

    expect(rightClick(nodeOf('n1'))).toBe(true);
    expect(menuKey(document.getElementById(TREE)!)).toBe(true);
    await settle();

    expect(sent).toEqual([]);
  });
});

describe('a list', () => {
  const entry = (index: number) => document.querySelectorAll<HTMLElement>('.tl-list__item')[index];
  const main = (index: number) => entry(index).querySelector<HTMLElement>('.tl-list__main')!;
  const markedEntries = () => [...document.querySelectorAll<HTMLElement>('.tl-list__item')]
    .map(element => element.dataset.tlState ?? null);

  it('names the entry before the menu around it is opened, marks it, and selects nothing', async () => {
    show(region(list()));

    expect(rightClick(main(1))).toBe(false);
    await settle();
    update(REGION, { menuOpen: true });

    expect(sent).toEqual([
      { controlId: LIST, command: 'contextMenu', args: { id: 'l2' } },
      { controlId: REGION, command: 'openMenu', args: { x: 10, y: 20 } },
    ]);
    expect(markedEntries()).toEqual([null, 'menu-target']);
    expect(main(0).getAttribute('aria-current')).toBe('true');

    update(REGION, { menuOpen: false });
    expect(markedEntries()).toEqual([null, null]);
  });

  it('names no entry beside the entries', async () => {
    show(region(list()));

    rightClick(document.querySelector('.tl-list__body')!);
    await settle();
    update(REGION, { menuOpen: true });

    expect(commands()).toEqual([REGION + '.openMenu']);
    expect(markedEntries()).toEqual([null, null]);
  });

  it.each([{ key: 'ContextMenu' }, { key: 'F10', shiftKey: true }])('acts on the focused entry for $key', async (init) => {
    show(region(list()));
    main(1).getBoundingClientRect = () => new DOMRect(7, 40, 100, 30);

    expect(menuKey(main(1), init)).toBe(false);
    await settle();

    expect(sent).toEqual([
      { controlId: LIST, command: 'contextMenu', args: { id: 'l2' } },
      { controlId: REGION, command: 'openMenu', args: { x: 7, y: 70 } },
    ]);
  });

  it('keeps the menu of an entry behind its trigger', async () => {
    show(region(list()));

    act(() => entry(1).querySelector<HTMLElement>('.tl-button')!.click());
    await settle();

    expect(commands()).toEqual([LIST + '.rowMenu']);
  });

  it('without any menu leaves the gesture to the browser', async () => {
    show(list({ reportsContextMenu: false }));

    expect(rightClick(main(1))).toBe(true);
    expect(menuKey(main(1))).toBe(true);
    await settle();

    expect(sent).toEqual([]);
  });
});

describe('a region around other content', () => {
  it('opens at the active descendant of the focused element for the menu key', async () => {
    show(region(tree({ reportsContextMenu: false })));
    nodeOf('n2').getBoundingClientRect = () => new DOMRect(7, 40, 100, 30);

    menuKey(document.getElementById(TREE)!);
    await settle();

    expect(sent).toEqual([{ controlId: REGION, command: 'openMenu', args: { x: 7, y: 70 } }]);
  });
});
