import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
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
import { React, register, registerPart, useFocusTrap, wayBackProps } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import { initKeyboardDispatcher } from '../bridge/keyboard-dispatcher';
import TLAdaptiveDetail from './TLAdaptiveDetail';
import TLTileStack from './TLTileStack';
import TLTreeView from './TLTreeView';
import TLTableView from './TLTableView';
import ButtonPart from './button/ButtonPart';
import BadgePart from './chip/BadgePart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import MenuTriggerPart from './button/MenuTriggerPart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import FieldValuePart from './form/FieldValuePart';
import ChipPart from './chip/ChipPart';
import SkeletonPart from './skeleton/SkeletonPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** The control around the selector: the adaptive detail or the stack. */
const HOST = 'host';

const TREE = 'tree';
const TABLE = 'table';
const DETAIL = 'detail';
const FIELD = 'field';

const Text: React.FC<TLCellProps> = ({ controlId }) => <span id={controlId}>text</span>;

const Detail: React.FC<TLCellProps> = ({ controlId }) =>
  <div id={controlId}><button type="button" id={controlId + '-button'}>Edit</button></div>;

/** A detail with a field that takes the focus when it is shown. */
const Field: React.FC<TLCellProps> = ({ controlId }) => {
  const ref = React.useRef<HTMLInputElement>(null);
  React.useEffect(() => ref.current?.focus(), []);
  return <div id={controlId}><input id={controlId + '-input'} ref={ref} /></div>;
};

const Dialog: React.FC = () => {
  const ref = React.useRef<HTMLDivElement>(null);
  useFocusTrap(true, ref, 'first');
  return <div ref={ref}><button type="button">Yes</button></div>;
};

const detail = { controlId: DETAIL, module: 'ChoiceTestDetail', state: {} };

function tree(selectionMode = 'single'): Record<string, unknown> {
  const nodes = [0, 1, 2].map(index => ({
    id: 'n' + index, depth: 0, expandable: false, expanded: false, leaf: true, loading: false, selected: false,
    content: { controlId: 'node-' + index, module: 'ChoiceTestText', state: {} },
  }));
  return { controlId: TREE, module: 'TLTreeView', state: { nodes, selectionMode } };
}

function table(selectionMode = 'single'): Record<string, unknown> {
  const rows = [0, 1, 2].map(index => ({
    id: 'r' + index, index, cells: { name: { controlId: 'cell-' + index, module: 'ChoiceTestText', state: {} } },
  }));
  return {
    controlId: TABLE, module: 'TLTableView',
    state: {
      columns: [{ name: 'name', label: 'Name', width: 100, sortable: false }],
      rows, totalRowCount: 3, viewportStart: 0, selectionMode, cursorIndex: 0, cursorId: 'r0',
    },
  };
}

/** The commands the selectors sent. */
let sent: { command: string; args: Record<string, unknown> }[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('Badge', BadgePart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('TextInput', TextInputPart);
  registerPart('FieldValue', FieldValuePart);
  registerPart('Chip', ChipPart);
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Skeleton', SkeletonPart);
  registerPart('ProgressBar', () => null);
  register('ChoiceTestText', Text);
  register('ChoiceTestDetail', Detail);
  register('ChoiceTestField', Field);
  register('ChoiceTestDialog', Dialog);
  register('TLTreeView', TLTreeView);
  register('TLTableView', TLTableView);
  register('TLAdaptiveDetail', TLAdaptiveDetail);
  register('TLTileStack', TLTileStack);
  initKeyboardDispatcher();
});

afterEach(async () => {
  act(() => unmount(HOST));
  document.body.replaceChildren();
  sse.listeners.clear();
  await settle();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

afterAll(async () => {
  document.body.replaceChildren();
  await settle();
});

async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

function show(module: string, state: Record<string, unknown>): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === TREE || body.controlId === TABLE) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, HOST);
  document.body.appendChild(element);
  act(() => mount(HOST, module, state, 'w', '/ctx'));
}

function update(state: Record<string, unknown>): void {
  act(() => sse.listeners.get(HOST)!.forEach(listener => listener(state)));
}

const selector = () => document.querySelector<HTMLElement>('[role="tree"], [role="grid"]')!;

async function press(...keys: [string, KeyboardEventInit?][]): Promise<void> {
  act(() => selector().focus());
  for (const [key, init] of keys) {
    act(() => {
      selector().dispatchEvent(new KeyboardEvent('keydown',
        { key, code: key === ' ' ? 'Space' : key, bubbles: true, cancelable: true, ...init }));
    });
  }
  await settle();
}

const commands = () => sent.map(({ command }) => command);

/** The containers that replace a selector by the detail, and the same ones showing both. */
const CONTAINERS: [string, string, (content: unknown, replaces: boolean) => Record<string, unknown>][] = [
  ['an adaptive detail', 'TLAdaptiveDetail', (content, replaces) => ({ content, replacing: replaces })],
  ['a tile stack', 'TLTileStack', (content, replaces) => ({ frames: [content], activeIndex: 0, replaced: [replaces] })],
];

describe.each(CONTAINERS)('a selector in %s', (_name, module, state) => {
  it.each(['single', 'multi'])('lets the keys move only the cursor of a tree (%s), and Enter and Space choose', async (mode) => {
    show(module, state(tree(mode), true));
    await press(['ArrowDown'], ['End'], ['ArrowUp', { shiftKey: true }], ['ArrowDown', { ctrlKey: true }]);
    expect(new Set(commands())).toEqual(new Set(['moveCursor']));

    sent = [];
    await press([' '], ['Enter']);
    expect(commands()).toEqual(['select', 'activate']);
  });

  it.each(['single', 'multi'])('lets the keys move only the cursor of a table (%s), and Enter and Space choose', async (mode) => {
    show(module, state(table(mode), true));
    await press(['ArrowDown'], ['End'], ['ArrowUp', { shiftKey: true }], ['PageDown']);
    expect(sent.map(({ command, args }) => [command, args.extend, args.move]))
      .toEqual(Array.from({ length: 4 }, () => ['moveSelection', false, true]));

    sent = [];
    await press([' '], ['Enter']);
    expect(commands()).toEqual(['select', 'activate']);
  });

  it('lets the selection follow the cursor where the detail stands beside it', async () => {
    show(module, state(tree(), false));
    await press(['ArrowDown']);
    expect(sent).toEqual([{ command: 'select', args: { nodeId: 'n0', ctrlKey: false, shiftKey: false, cursorMove: true } }]);
    act(() => unmount(HOST));
    document.body.replaceChildren();

    show(module, state(table(), false));
    await press(['ArrowDown']);
    expect(sent).toEqual([{ command: 'moveSelection', args: { direction: 'down', extend: false, move: false } }]);
  });
});

describe('a selector in the detail that replaces the list', () => {
  it('is replaced by nothing itself', async () => {
    show('TLAdaptiveDetail', { content: tree(), parked: detail, replacing: true });
    await press(['ArrowDown']);
    expect(commands()).toEqual(['select']);
  });
});

describe('the focus of a tile stack', () => {
  const frame = (controlId: string, module = 'ChoiceTestDetail') => ({ controlId, module, state: {} });

  /** A navigation trail beside the stack, leading back from as many levels. */
  function trail(...levels: string[]): void {
    const nav = document.querySelector('nav') ?? document.body.insertBefore(document.createElement('nav'), document.body.firstChild);
    for (const [name, value] of Object.entries(wayBackProps(levels.length + 1))) nav.setAttribute(name, value);
    nav.innerHTML = levels.map(level => `<button type="button" id="${level}">${level}</button>`).join('');
  }

  it('goes to the link back of the trail when a frame covers the one with the focus', async () => {
    show('TLTileStack', { frames: [table()], activeIndex: 0, replaced: [true] });
    trail('start');
    act(() => selector().focus());
    update({ frames: [table(), detail], activeIndex: 1, replaced: [true, false] });
    expect(document.activeElement?.id).toBe('start');
  });

  it('follows a trail drawn a moment later', async () => {
    show('TLTileStack', { frames: [table()], activeIndex: 0 });
    trail();
    act(() => selector().focus());
    update({ frames: [table(), detail], activeIndex: 1 });
    trail('start');
    await act(async () => vi.waitFor(() => expect(document.activeElement?.id).toBe('start')));
  });

  it('goes into the frame where there is no trail', () => {
    // jsdom lays nothing out: every element counts as visible.
    vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
    show('TLTileStack', { frames: [table()], activeIndex: 0 });
    act(() => selector().focus());
    update({ frames: [table(), detail], activeIndex: 1 });
    expect(document.activeElement?.id).toBe(DETAIL + '-button');
  });

  it('stays in a field of the frame, and outside the stack', () => {
    show('TLTileStack', { frames: [table()], activeIndex: 0 });
    trail('start');
    act(() => selector().focus());
    update({ frames: [table(), frame(FIELD, 'ChoiceTestField')], activeIndex: 1 });
    expect(document.activeElement?.id).toBe(FIELD + '-input');

    const outside = document.body.appendChild(document.createElement('button'));
    act(() => outside.focus());
    update({ frames: [table(), frame('other')], activeIndex: 1 });
    expect(document.activeElement).toBe(outside);
  });

  it('returns to where it was when the frame is uncovered', () => {
    show('TLTileStack', { frames: [table()], activeIndex: 0 });
    trail('start');
    const table1 = selector();
    act(() => table1.focus());
    update({ frames: [table(), detail], activeIndex: 1 });
    update({ frames: [table()], activeIndex: 0 });
    expect(document.activeElement).toBe(table1);
  });
});

describe('a closing dialog', () => {
  it('gives the focus back to the button that opened it, also when that was drawn anew', () => {
    show('TLTileStack', { frames: [], activeIndex: 0 });
    const opener = document.body.appendChild(document.createElement('button'));
    opener.id = 'opener';
    opener.focus();
    const element = document.body.appendChild(document.createElement('div'));
    element.setAttribute(MOUNT_ATTRIBUTE, 'dialog');
    act(() => mount('dialog', 'ChoiceTestDialog', {}, 'w', '/ctx'));

    const anew = opener.cloneNode(true) as HTMLElement;
    opener.replaceWith(anew);
    act(() => unmount('dialog'));
    findMountPoint('dialog')?.remove();
    expect(document.activeElement).toBe(anew);
  });
});
