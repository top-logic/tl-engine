import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/**
 * The SSE listeners subscribed by the bridge, by control ID: delivering an event to a control calls
 * its listeners like the SSE client does with a patch of the server.
 */
const sse = vi.hoisted(() => {
  const listeners = new Map<string, Set<(data: Record<string, unknown>) => void>>();
  return {
    listeners,
    deliver(controlId: string, data: Record<string, unknown>): void {
      for (const listener of listeners.get(controlId) ?? []) {
        listener(data);
      }
    },
  };
});

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    let set = sse.listeners.get(controlId);
    if (!set) {
      set = new Set();
      sse.listeners.set(controlId, set);
    }
    set.add(listener);
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    const set = sse.listeners.get(controlId);
    set?.delete(listener);
    if (set?.size === 0) {
      sse.listeners.delete(controlId);
    }
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, useFill } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLSplitPanel from './TLSplitPanel';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** A command the split panel sent: its name and its arguments. */
type Sent = { command: string; args: Record<string, unknown> };

const SPLIT_ID = 'split';

/** The stand-in for the content of a pane. */
const PaneContent: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} />;

/** The stand-in for content that fills and has no natural height of its own, like a PDF viewer. */
const FillingContent: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className={useFill(true)} />;

/** The stand-in for content that fills and has a natural height of its own, like a table. */
const TableContent: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className={useFill(true, true)} />;

/** The stand-in for content that can have the focus. */
const ButtonContent: React.FC<TLCellProps> = ({ controlId }) => <button id={controlId} />;

function content(controlId: string): Record<string, unknown> {
  return { controlId, module: 'SplitTestContent', state: {} };
}

/**
 * A pane in pixels, two panes in percent sharing the rest, and a collapsed pane at the end. Their widths in pixels
 * are given by {@link WIDTHS}.
 */
const CHILDREN = [
  { control: content('a'), size: 200, unit: 'px', minSize: 0, scrolling: 'auto', collapsed: false },
  { control: content('b'), size: 30, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
  { control: content('c'), size: 70, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
  { control: content('d'), size: 30, unit: 'px', minSize: 0, scrolling: 'auto', collapsed: true },
];

/** The widths the panes are laid out with (jsdom has no layout). */
const WIDTHS = [200, 240, 560, 30];

let sent: Sent[] = [];

/** The commands the split panel sent that the server answers with success once the panel is gone. */
let staleUiIgnored: string[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom implements no pointer capture.
  const captured = new Set<number>();
  HTMLElement.prototype.setPointerCapture = (id: number) => { captured.add(id); };
  HTMLElement.prototype.releasePointerCapture = (id: number) => { captured.delete(id); };
  HTMLElement.prototype.hasPointerCapture = (id: number) => captured.has(id);
  register('SplitTestContent', PaneContent);
  register('SplitTestFilling', FillingContent);
  register('SplitTestTable', TableContent);
  register('SplitTestButton', ButtonContent);
  register('TLSplitPanel', TLSplitPanel);
});

afterEach(async () => {
  act(() => unmount(SPLIT_ID));
  findMountPoint(SPLIT_ID)?.remove();
  vi.unstubAllGlobals();
  // Lets the DOM observer of the bridge see the removals while the test environment exists.
  await settle();
});

afterAll(async () => {
  // The bridge entry adds a tooltip host to the page. It goes while the test environment exists, so that the DOM
  // observer of the bridge does not see its removal by the teardown of the environment.
  document.body.replaceChildren();
  await settle();
});

/** Mounts the split panel, records the commands it sends, and gives its panes their {@link WIDTHS}. */
function mountSplit(state: Record<string, unknown> = { orientation: 'horizontal', resizable: true, children: CHILDREN }): void {
  sent = [];
  staleUiIgnored = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === SPLIT_ID) {
      sent.push({ command: body.command, args: body.arguments });
      if (body.ignoreStaleUi) {
        staleUiIgnored.push(body.command);
      }
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, SPLIT_ID);
  document.body.appendChild(element);
  act(() => mount(SPLIT_ID, 'TLSplitPanel', state, 'w', '/ctx'));
  panes().forEach((pane, i) => {
    Object.defineProperty(pane, 'offsetWidth', { configurable: true, get: () => WIDTHS[i] });
  });
}

function panes(): HTMLElement[] {
  return [...document.querySelectorAll<HTMLElement>(`#${SPLIT_ID} > .tl-split__pane`)];
}

function handle(): HTMLElement {
  return document.querySelector<HTMLElement>(`#${SPLIT_ID} .tl-split__handle`)!;
}

/** Waits until the command channel has handed all queued commands to fetch. */
async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await new Promise<void>(resolve => setTimeout(resolve, 0));
  }
}

function pointer(type: string, clientX: number): Event {
  const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientX, clientY: 0 });
  Object.defineProperty(event, 'pointerId', { value: 1 });
  return event;
}

function flexes(): string[] {
  return panes().map(pane => pane.style.flex);
}

describe('the sizes of a split panel', () => {
  it('keeps a pane in pixels at its size and lets the panes in percent share the rest', () => {
    mountSplit();
    expect(flexes()).toEqual(['0 1 200px', '30 1 0%', '70 1 0%', '0 0 auto']);
  });

  it('sends each open pane in its unit after a drag, and renders the panes as the sent sizes do', async () => {
    mountSplit();
    const separator = handle();
    act(() => {
      separator.dispatchEvent(pointer('pointerdown', 100));
      separator.dispatchEvent(pointer('pointermove', 150));
      separator.dispatchEvent(pointer('pointerup', 150));
    });
    await settle();

    expect(sent).toEqual([{
      command: 'updateSizes',
      args: { sizes: { a: 250, b: 25.33, c: 74.67 } },
    }]);
    expect(flexes()).toEqual(['0 1 250px', '25.33 1 0%', '74.67 1 0%', '0 0 auto']);

    // The server answers with the sizes it was sent.
    act(() => sse.deliver(SPLIT_ID, {
      children: CHILDREN.map(child => ({
        ...child,
        size: ({ a: 250, b: 25.33, c: 74.67 } as Record<string, number>)[(child.control as { controlId: string }).controlId]
          ?? child.size,
      })),
    }));
    expect(flexes()).toEqual(['0 1 250px', '25.33 1 0%', '74.67 1 0%', '0 0 auto']);
  });

  it('sends its sizes as a report that a disposed panel ignores', async () => {
    mountSplit();
    const separator = handle();
    act(() => {
      separator.dispatchEvent(pointer('pointerdown', 100));
      separator.dispatchEvent(pointer('pointermove', 150));
      separator.dispatchEvent(pointer('pointerup', 150));
    });
    await settle();

    expect(staleUiIgnored).toEqual(['updateSizes']);
  });

  it('gives a pane in percent its weight back when the drag ends at the sizes the panes had', async () => {
    mountSplit();
    const separator = handle();
    act(() => {
      separator.dispatchEvent(pointer('pointerdown', 100));
      separator.dispatchEvent(pointer('pointermove', 150));
      separator.dispatchEvent(pointer('pointermove', 100));
      separator.dispatchEvent(pointer('pointerup', 100));
    });
    await settle();

    expect(sent).toEqual([{ command: 'updateSizes', args: { sizes: { a: 200, b: 30, c: 70 } } }]);
    // The server state renders as before, so the rendering leaves the elements as they are: none of them may be left
    // at the pixel size the drag wrote onto it.
    act(() => sse.deliver(SPLIT_ID, { children: CHILDREN.map(child => ({ ...child })) }));
    expect(flexes()).toEqual(['0 1 200px', '30 1 0%', '70 1 0%', '0 0 auto']);
  });

  it('sends each open pane in its unit after a key move, and renders the panes as the sent sizes do', async () => {
    mountSplit();
    const separator = handle();
    act(() => {
      separator.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true, cancelable: true }));
      separator.dispatchEvent(new KeyboardEvent('keyup', { key: 'ArrowRight', bubbles: true, cancelable: true }));
    });
    await settle();

    expect(sent).toHaveLength(1);
    const sizes = sent[0].args.sizes as Record<string, number>;
    expect(Object.keys(sizes).sort()).toEqual(['a', 'b', 'c']);
    expect(sizes.a).toBeGreaterThan(200);
    expect(sizes.b + sizes.c).toBeCloseTo(100, 1);
    expect(flexes()).toEqual([`0 1 ${sizes.a}px`, `${sizes.b} 1 0%`, `${sizes.c} 1 0%`, '0 0 auto']);
  });
});

/** The callbacks of the resize observers the split panel set up. */
let observed: Array<() => void> = [];

/** Records the resize observers instead of the browser's (jsdom has none). */
function observeResizes(): void {
  observed = [];
  vi.stubGlobal('ResizeObserver', class {
    private readonly _callback: () => void;

    constructor(callback: () => void) {
      this._callback = callback;
    }

    observe(): void {
      observed.push(this._callback);
    }

    unobserve(): void {}

    disconnect(): void {
      observed = observed.filter(callback => callback !== this._callback);
    }
  });
}

function root(): HTMLElement {
  return document.querySelector<HTMLElement>('.tl-split')!;
}

/** Gives the split panel the given width, as the browser layout does, and reports the change to its observers. */
function resize(width: number): void {
  Object.defineProperty(root(), 'offsetWidth', { configurable: true, get: () => width });
  act(() => observed.forEach(callback => callback()));
}

function handles(): HTMLElement[] {
  return [...document.querySelectorAll<HTMLElement>(`#${SPLIT_ID} .tl-split__handle`)];
}

/**
 * Panes with minimum sizes: 150 + 100 + 200 px for the open ones, 2 handles of 8 px between them (the width of a handle
 * without a design system), together 466 px. The collapsed pane at the end needs no room.
 */
const MIN_CHILDREN = [
  { ...CHILDREN[0], minSize: 150 },
  { ...CHILDREN[1], minSize: 100 },
  { ...CHILDREN[2], minSize: 200 },
  { ...CHILDREN[3], minSize: 500 },
];

describe('a split panel too narrow for its panes side by side', () => {
  it('stacks its panes without handles and without minimum widths', () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: MIN_CHILDREN });
    expect(root().getAttribute('data-tl-state')).toBeNull();

    resize(465);

    expect(root().getAttribute('data-tl-state')).toBe('stacked');
    expect(handles()).toHaveLength(0);
    // No sizing of their own: the design system (split.css) gives a stacked pane its height. A collapsed pane is as
    // high as its content.
    expect(flexes()).toEqual(['', '', '', '0 0 auto']);
    expect(panes().map(pane => pane.style.minWidth)).toEqual(['', '', '', '']);
  });

  it('places its panes side by side with the sizes of its state when the width suffices', () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: MIN_CHILDREN });

    resize(466);

    expect(root().getAttribute('data-tl-state')).toBeNull();
    expect(handles()).toHaveLength(2);
    expect(flexes()).toEqual(['0 1 200px', '30 1 0%', '70 1 0%', '0 0 auto']);
    expect(panes().map(pane => pane.style.minWidth)).toEqual(['150px', '100px', '200px', '']);
  });

  it('keeps a collapsed pane collapsed', () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: MIN_CHILDREN });
    resize(1000);
    expect(panes()[3].getAttribute('data-tl-state')).toBe('collapsed');

    resize(300);
    // Below the others as high as its content, not a narrow column.
    expect(panes()[3].style.flex).toBe('0 0 auto');
    expect(panes()[3].getAttribute('data-tl-state')).toBe('collapsed-row');

    resize(1000);
    expect(panes()[3].style.flex).toBe('0 0 auto');
    expect(panes()[3].getAttribute('data-tl-state')).toBe('collapsed');
  });

  it('sends no sizes when it changes the arrangement, and gives the panes their sizes back', async () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: MIN_CHILDREN });
    resize(1000);
    resize(300);
    resize(1000);
    await settle();

    expect(sent).toEqual([]);
    expect(flexes()).toEqual(['0 1 200px', '30 1 0%', '70 1 0%', '0 0 auto']);
  });

  it('leaves a vertical split panel of unknown height as it is', () => {
    observeResizes();
    mountSplit({ orientation: 'vertical', resizable: true, children: MIN_CHILDREN });

    resize(100);

    expect(root().getAttribute('data-tl-state')).toBeNull();
    expect(root().classList.contains('tl-split--vertical')).toBe(true);
    expect(handles()).toHaveLength(2);
    expect(flexes()).toEqual(['0 1 200px', '30 1 0%', '70 1 0%', '0 0 auto']);
    expect(panes().map(pane => pane.style.minHeight)).toEqual(['150px', '100px', '200px', '']);
  });
});

/** The media queries the browser answers with yes, by a fake of `matchMedia` (jsdom has none). */
let matching: Set<string>;

/** The listeners for a change of a media query. */
let mediaListeners: Set<() => void>;

const COMPACT = '(max-width: 768px)';

const TOUCH_ONLY = '(hover: none) and (pointer: coarse)';

/** Lets the browser answer the given media queries with yes, and any other with no. */
function fakeMedia(...queries: string[]): void {
  matching = new Set(queries);
  mediaListeners = new Set();
  vi.stubGlobal('matchMedia', (query: string) => ({
    get matches() { return matching.has(query); },
    addEventListener: (_type: string, listener: () => void) => mediaListeners.add(listener),
    removeEventListener: (_type: string, listener: () => void) => mediaListeners.delete(listener),
  }));
}

/** Changes the answers of the browser, e.g. by a change of the window's width, and tells the listeners. */
function changeMedia(...queries: string[]): void {
  matching = new Set(queries);
  act(() => [...mediaListeners].forEach(listener => listener()));
}

/** Gives the split panel the given visible height, as the browser layout does, and reports the change. */
function resizeHeight(height: number): void {
  Object.defineProperty(root(), 'clientHeight', { configurable: true, get: () => height });
  act(() => observed.forEach(callback => callback()));
}

/** An open pane holding a button. */
function buttonPane(controlId: string, layout: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    control: { controlId, module: 'SplitTestButton', state: {} },
    size: 50, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false, ...layout,
  };
}

describe('a split panel in a compact window', () => {
  it.each(['horizontal', 'vertical'])('stacks its open panes without handles when it is %s', orientation => {
    observeResizes();
    fakeMedia(COMPACT);
    mountSplit({ orientation, resizable: true, children: MIN_CHILDREN });

    // Whatever room there is.
    resize(700);
    resizeHeight(2000);

    expect(root().getAttribute('data-tl-state')).toBe('stacked');
    expect(handles()).toHaveLength(0);
    expect(flexes()).toEqual(['', '', '', '0 0 auto']);
    expect(panes().map(pane => pane.style.minHeight)).toEqual(['', '', '', '']);
    expect(panes().map(pane => pane.getAttribute('data-tl-state'))).toEqual([null, null, null, 'collapsed-row']);
  });

  it('gives a single open pane the room the collapsed one leaves', () => {
    observeResizes();
    fakeMedia(COMPACT);
    mountSplit({ orientation: 'vertical', resizable: true, children: [CHILDREN[1], CHILDREN[3]] });
    resizeHeight(100);

    expect(root().getAttribute('data-tl-state')).toBeNull();
    expect(flexes()).toEqual(['30 1 0%', '0 0 auto']);

    act(() => sse.deliver(SPLIT_ID, { children: [CHILDREN[1], CHILDREN[2]] }));
    expect(root().getAttribute('data-tl-state')).toBe('stacked');
  });

  it('gives the panes their sizes back in a wide window, sends no sizes and keeps the content mounted', async () => {
    observeResizes();
    fakeMedia();
    mountSplit({ orientation: 'vertical', resizable: true, children: [buttonPane('a', { size: 30 }), buttonPane('b', { size: 70 })] });
    resizeHeight(800);
    const before = ['a', 'b'].map(id => document.getElementById(id)!);
    before[1].focus();
    expect(flexes()).toEqual(['30 1 0%', '70 1 0%']);

    changeMedia(COMPACT);
    expect(root().getAttribute('data-tl-state')).toBe('stacked');
    expect(['a', 'b'].map(id => document.getElementById(id))).toEqual(before);

    changeMedia();
    await settle();
    expect(root().getAttribute('data-tl-state')).toBeNull();
    expect(handles()).toHaveLength(1);
    expect(flexes()).toEqual(['30 1 0%', '70 1 0%']);
    expect(['a', 'b'].map(id => document.getElementById(id))).toEqual(before);
    expect(document.activeElement).toBe(before[1]);
    expect(sent).toEqual([]);
  });
});

describe('a vertical split panel too low for its panes', () => {
  /** Mounts a vertical split panel with the given panes in a wide window. */
  function mountVertical(...children: Record<string, unknown>[]): void {
    observeResizes();
    mountSplit({ orientation: 'vertical', resizable: true, children });
  }

  /** The least height at which the panes are not stacked. */
  function expectNeeds(height: number): void {
    resizeHeight(height - 1);
    expect(root().getAttribute('data-tl-state')).toBe('stacked');
    expect(handles()).toHaveLength(0);
    resizeHeight(height);
    expect(root().getAttribute('data-tl-state')).toBeNull();
  }

  it('stacks its panes, and gives them their sizes back when the height suffices', async () => {
    mountVertical(buttonPane('a', { size: 30 }), buttonPane('b', { size: 70 }));
    const before = document.getElementById('a');

    resizeHeight(300);
    expect(root().getAttribute('data-tl-state')).toBe('stacked');
    expect(handles()).toHaveLength(0);
    expect(flexes()).toEqual(['', '']);

    resizeHeight(800);
    expect(root().getAttribute('data-tl-state')).toBeNull();
    expect(handles()).toHaveLength(1);
    expect(flexes()).toEqual(['30 1 0%', '70 1 0%']);
    expect(document.getElementById('a')).toBe(before);
    await settle();
    expect(sent).toEqual([]);
  });

  it('needs the usable height of filling content per open pane, and the handle between them', () => {
    mountVertical(buttonPane('a'), buttonPane('b'));
    expectNeeds(160 + 8 + 160);
  });

  it('needs the minimum size of a pane where it is larger', () => {
    mountVertical(buttonPane('a', { minSize: 250 }), buttonPane('b', { minSize: 100 }));
    expectNeeds(250 + 8 + 160);
  });

  it('needs the size of a pane in pixels where it is smaller, at least its minimum size', () => {
    mountVertical(buttonPane('a', { unit: 'px', size: 60 }), buttonPane('b', { unit: 'px', size: 40, minSize: 90 }),
      buttonPane('c', { unit: 'px', size: 500 }));
    expectNeeds(60 + 8 + 90 + 8 + 160);
  });

  it('needs the height a collapsed pane is laid out with', () => {
    mountVertical(buttonPane('a'), buttonPane('b'), buttonPane('c', { collapsed: true, unit: 'px', size: 36 }));
    Object.defineProperty(panes()[2], 'offsetHeight', { configurable: true, get: () => 52 });
    expectNeeds(160 + 8 + 160 + 52);
  });

  it('needs higher handles where a finger is the only pointer', () => {
    fakeMedia(TOUCH_ONLY);
    mountVertical(buttonPane('a'), buttonPane('b'));
    expectNeeds(160 + 44 + 160);
  });

  it('does not stack a single open pane', () => {
    mountVertical(buttonPane('a'), buttonPane('b', { collapsed: true, unit: 'px', size: 36 }));
    resizeHeight(100);
    expect(root().getAttribute('data-tl-state')).toBeNull();
  });
});

describe('a horizontal split panel the server lays out vertically for a compact window', () => {
  /** The panes as the server sends them for a compact window: equal shares in percent, no minimum widths. */
  const STACKED = MIN_CHILDREN.map(child => (child.collapsed ? child : { ...child, size: 33.33, unit: '%', minSize: 0 }));

  it('stays stacked when the server follows the display class', async () => {
    observeResizes();
    fakeMedia();
    mountSplit({ orientation: 'horizontal', resizable: true, children: MIN_CHILDREN });
    resize(700);
    expect(root().getAttribute('data-tl-state')).toBeNull();

    changeMedia(COMPACT);
    expect(root().getAttribute('data-tl-state')).toBe('stacked');

    act(() => sse.deliver(SPLIT_ID, { orientation: 'vertical', children: STACKED }));

    expect(root().classList.contains('tl-split--vertical')).toBe(true);
    expect(root().getAttribute('data-tl-state')).toBe('stacked');
    expect(handles()).toHaveLength(0);
    await settle();
    expect(sent).toEqual([]);
  });

  it('places its panes side by side again with the sizes of its state when the server lays it out horizontally', () => {
    observeResizes();
    mountSplit({ orientation: 'vertical', resizable: true, children: STACKED });
    resize(1000);

    act(() => sse.deliver(SPLIT_ID, { orientation: 'horizontal', children: MIN_CHILDREN }));

    expect(root().classList.contains('tl-split--horizontal')).toBe(true);
    expect(flexes()).toEqual(['0 1 200px', '30 1 0%', '70 1 0%', '0 0 auto']);
    expect(panes().map(pane => pane.style.minWidth)).toEqual(['150px', '100px', '200px', '']);
    expect(panes().map(pane => pane.style.minHeight)).toEqual(['', '', '', '']);
  });
});

it('marks the collapsed pane of a vertical split panel as a row, and no open one', () => {
  mountSplit({ orientation: 'vertical', resizable: true, children: CHILDREN });

  expect(panes().map(pane => pane.getAttribute('data-tl-state'))).toEqual([null, null, null, 'collapsed-row']);
});

/** Panes that are all collapsed: the panels in them are minimized. */
const ALL_COLLAPSED = CHILDREN.map(child => ({ ...child, size: 36, unit: 'px', collapsed: true }));

describe('a split panel whose panes are all collapsed', () => {
  it('places the panes of a vertical split panel one below the other, as the parts of a strip', () => {
    mountSplit({ orientation: 'vertical', resizable: true, children: ALL_COLLAPSED });

    expect(root().getAttribute('data-tl-state')).toBe('all-collapsed');
    expect(root().classList.contains('tl-split--vertical')).toBe(true);
    expect(handles()).toHaveLength(0);
    expect(flexes()).toEqual(['1 0 0%', '1 0 0%', '1 0 0%', '1 0 0%']);
    // Whether a title is turned depends on the pane the split panel is collapsed in, not on its own panes.
    expect(panes().map(pane => pane.getAttribute('data-tl-state'))).toEqual(Array(4).fill('collapsed-row'));
  });

  it('places the panes of a horizontal split panel one below the other as well', () => {
    mountSplit({ orientation: 'horizontal', resizable: true, children: ALL_COLLAPSED });

    expect(root().getAttribute('data-tl-state')).toBe('all-collapsed');
    expect(handles()).toHaveLength(0);
    expect(flexes()).toEqual(['1 0 0%', '1 0 0%', '1 0 0%', '1 0 0%']);
    expect(panes().map(pane => pane.getAttribute('data-tl-state'))).toEqual(Array(4).fill('collapsed-row'));
  });
});

describe('a split panel in a pane of a stacked split panel', () => {
  /** A vertical split panel holding a table above content of its own size, its panes with handles between them. */
  const inner = {
    controlId: 'inner',
    module: 'TLSplitPanel',
    state: {
      orientation: 'vertical',
      resizable: true,
      children: [
        { control: { controlId: 'list', module: 'SplitTestTable', state: {} }, size: 65, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
        { control: content('props'), size: 35, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
      ],
    },
  };

  /** A horizontal split panel needing 780 px: the inner split panel left, content that fills right. */
  const OUTER = [
    { control: inner, size: 30, unit: '%', minSize: 220, scrolling: 'auto', collapsed: false },
    { control: { controlId: 'viewer', module: 'SplitTestFilling', state: {} }, size: 70, unit: '%', minSize: 560, scrolling: 'auto', collapsed: false },
  ];

  /** A horizontal split panel needing 780 px: a horizontal split panel left holding a filling viewer. */
  const NESTED_FILLING = [
    {
      control: {
        controlId: 'inner',
        module: 'TLSplitPanel',
        state: {
          orientation: 'horizontal',
          resizable: true,
          children: [
            { control: content('first'), size: 50, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
            { control: { controlId: 'viewer', module: 'SplitTestFilling', state: {} }, size: 50, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
          ],
        },
      },
      size: 30, unit: '%', minSize: 220, scrolling: 'auto', collapsed: false,
    },
    { control: content('other'), size: 70, unit: '%', minSize: 560, scrolling: 'auto', collapsed: false },
  ];

  function innerRoot(): HTMLElement {
    return document.getElementById('inner')!;
  }

  function innerPanes(): HTMLElement[] {
    return [...innerRoot().querySelectorAll<HTMLElement>(':scope > .tl-split__pane')];
  }

  function innerHandles(): HTMLElement[] {
    return [...innerRoot().querySelectorAll<HTMLElement>(':scope > .tl-split__handle')];
  }

  /** Gives the outer split panel a visible height, as the browser layout does. */
  function visibleHeight(height: number): void {
    Object.defineProperty(root(), 'clientHeight', { configurable: true, get: () => height });
  }

  it('stacks its panes as well, without handles, and neither fills nor scrolls', () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: OUTER });
    resize(1000);
    expect(innerRoot().getAttribute('data-tl-state')).toBeNull();
    expect(innerHandles()).toHaveLength(1);
    expect(innerRoot().classList.contains('tl-fill')).toBe(true);

    visibleHeight(600);
    resize(700);

    expect(root().getAttribute('data-tl-state')).toBe('stacked');
    expect(innerRoot().getAttribute('data-tl-state')).toBe('stacked flowing');
    expect(innerHandles()).toHaveLength(0);
    expect(innerPanes().map(pane => pane.style.flex)).toEqual(['', '']);
    // As high as its panes: the pane of the outer split panel holding it is as high as its content.
    expect(innerRoot().classList.contains('tl-fill')).toBe(false);
    // A table in the column takes the height of its rows.
    expect(document.getElementById('list')!.classList.contains('tl-fill')).toBe(false);
    // Content without a height of its own still fills: its pane takes the visible height (split.css).
    expect(document.getElementById('viewer')!.classList.contains('tl-fill')).toBe(true);
  });

  it('gives a pane with filling content the visible height of the scrolling column', () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: NESTED_FILLING });
    visibleHeight(600);
    resize(700);

    expect(innerRoot().getAttribute('data-tl-state')).toBe('stacked flowing');
    expect(innerPanes().map(pane => pane.style.flex)).toEqual(['', '0 0 600px']);

    visibleHeight(500);
    act(() => observed.forEach(callback => callback()));
    expect(innerPanes().map(pane => pane.style.flex)).toEqual(['', '0 0 500px']);
  });

  it('places its panes as before with their handles when the room suffices again', async () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: OUTER });
    resize(1000);
    visibleHeight(600);
    resize(700);
    resize(1000);
    await settle();

    expect(root().getAttribute('data-tl-state')).toBeNull();
    expect(innerRoot().getAttribute('data-tl-state')).toBeNull();
    expect(innerHandles()).toHaveLength(1);
    expect(innerPanes().map(pane => pane.style.flex)).toEqual(['65 1 0%', '35 1 0%']);
    expect(innerRoot().classList.contains('tl-fill')).toBe(true);
    expect(document.getElementById('list')!.classList.contains('tl-fill')).toBe(true);
    expect(sent).toEqual([]);
  });
});

describe('the content of a split panel whose panes stack and stand side by side again', () => {
  const button = (controlId: string) => ({ controlId, module: 'SplitTestButton', state: {} });

  const pane = (control: unknown, minSize: number) =>
    ({ control, size: 50, unit: '%', minSize, scrolling: 'auto', collapsed: false });

  const nested = {
    controlId: 'nested',
    module: 'TLSplitPanel',
    state: { orientation: 'horizontal', resizable: true, children: [pane(button('b'), 0), pane(button('c'), 0)] },
  };

  it('stays mounted and keeps the focus, also in a split panel inside', () => {
    observeResizes();
    mountSplit({ orientation: 'horizontal', resizable: true, children: [pane(button('a'), 200), pane(nested, 200)] });
    resize(1000);
    const before = ['a', 'b', 'c'].map(id => document.getElementById(id)!);

    for (const focused of before) {
      focused.focus();
      for (const width of [300, 1000]) {
        resize(width);
        expect(root().getAttribute('data-tl-state')).toBe(width === 300 ? 'stacked' : null);
        expect(['a', 'b', 'c'].map(id => document.getElementById(id))).toEqual(before);
        expect(document.activeElement).toBe(focused);
      }
    }
  });
});

describe('a pane that left the layout', () => {
  it('is not rendered, and the other panes share its room without a handle beside it', () => {
    const children = [
      { control: content('a'), size: 30, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
      { control: content('b'), size: 40, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false, hidden: true },
      { control: content('c'), size: 30, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false },
    ];
    mountSplit({ orientation: 'horizontal', resizable: true, children });

    expect(panes().map(pane => pane.querySelector('[id]')?.id)).toEqual(['a', 'c']);
    expect(flexes()).toEqual(['30 1 0%', '30 1 0%']);
    expect(document.querySelectorAll(`#${SPLIT_ID} > .tl-split__handle`)).toHaveLength(1);
  });

  it('takes no part in the collapse state of the split panel', () => {
    const children = [
      { control: content('a'), size: 36, unit: 'px', minSize: 0, scrolling: 'auto', collapsed: true },
      { control: content('b'), size: 40, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false, hidden: true },
    ];
    mountSplit({ orientation: 'horizontal', resizable: true, children });

    expect(document.getElementById(SPLIT_ID)!.getAttribute('data-tl-state')).toContain('all-collapsed');
  });

  it('hides a split panel whose panes all left', () => {
    const children = [
      { control: content('a'), size: 100, unit: '%', minSize: 0, scrolling: 'auto', collapsed: false, hidden: true },
    ];
    mountSplit({ orientation: 'horizontal', resizable: true, children, hidden: true });

    expect(panes()).toHaveLength(0);
    expect(document.getElementById(SPLIT_ID)!.style.display).toBe('none');
  });
});
