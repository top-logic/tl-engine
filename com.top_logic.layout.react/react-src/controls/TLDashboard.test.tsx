import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The SSE listeners subscribed by the bridge, by control ID. */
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
    const set = sse.listeners.get(controlId) ?? new Set();
    sse.listeners.set(controlId, set.add(listener));
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    sse.listeners.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLDashboard from './TLDashboard';
import TLPanel from './TLPanel';
import TLStack from './TLStack';
import TLTileStack from './TLTileStack';
import CardPart from './card/CardPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const DASHBOARD_ID = 'dashboard';

/** The columns of the grid and the place of its tile, each time a tile's content was mounted. */
let mounted: { columns: string; tile: string }[] = [];

/** The width the dashboard is measured with (jsdom has no layout). */
let dashboardWidth = 0;

/** The callbacks of the observers of the dashboard's size. */
let resized: (() => void)[] = [];

function columns(): string {
  return document.querySelector<HTMLElement>('.tl-dashboard__grid')!.style.gridTemplateColumns;
}

/** The stand-in for the content of a tile: content measuring itself when it is mounted, like a diagram. */
const TileContent: React.FC<TLCellProps> = ({ controlId }) => {
  const ref = React.useRef<HTMLDivElement>(null);
  React.useLayoutEffect(() => {
    const tile = ref.current!.closest<HTMLElement>('.tl-dashboard__tile')!;
    mounted.push({ columns: columns(), tile: tile.style.gridColumn });
  }, []);
  return <div id={controlId} ref={ref} />;
};

/** How often a {@link CountedText} was rendered. */
let textRenders = 0;

/** A text, as the title content of a panel. */
const CountedText: React.FC<TLCellProps> = ({ controlId, state }) => {
  textRenders++;
  return <span id={controlId}>{state.text as string}</span>;
};

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  Object.defineProperty(HTMLElement.prototype, 'clientWidth', {
    configurable: true,
    get(this: HTMLElement) { return this.id === DASHBOARD_ID ? dashboardWidth : 0; },
  });
  registerPart('Button', ({ label }) => <button>{label}</button>);
  register('DashboardTestContent', TileContent);
  register('TLDashboard', TLDashboard);
  register('TLPanel', TLPanel);
  register('TLStack', TLStack);
  register('TLTileStack', TLTileStack);
  register('CountedText', CountedText);
  registerPart('Card', CardPart);
});

afterEach(async () => {
  act(() => unmount(DASHBOARD_ID));
  findMountPoint(DASHBOARD_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(async () => {
  delete (HTMLElement.prototype as unknown as Record<string, unknown>).clientWidth;
  document.body.replaceChildren();
  await settle();
});

async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await new Promise<void>(resolve => setTimeout(resolve, 0));
  }
}

/** Mounts a dashboard of the given width with two tiles of half the width. */
function mountDashboard(width: number): void {
  mounted = [];
  resized = [];
  dashboardWidth = width;
  vi.stubGlobal('ResizeObserver', class {
    constructor(callback: () => void) { resized.push(callback); }
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, DASHBOARD_ID);
  document.body.appendChild(element);
  const tile = (id: string) => ({
    id, width: 'half', rowSpan: 1, control: { controlId: id, module: 'DashboardTestContent', state: {} },
  });
  act(() => mount(DASHBOARD_ID, 'TLDashboard', { children: [tile('a'), tile('b')] }, 'w', '/ctx'));
}

describe('the columns of a dashboard', () => {
  it('are known when the content of the tiles is mounted', () => {
    mountDashboard(1300);
    expect(mounted).toEqual([
      { columns: 'repeat(4, 1fr)', tile: '1 / 3' },
      { columns: 'repeat(4, 1fr)', tile: '3 / 5' },
    ]);
  });

  it('follow the size of the dashboard without mounting the tiles again', () => {
    mountDashboard(1300);
    dashboardWidth = 300;
    act(() => resized.forEach(callback => callback()));
    expect(columns()).toBe('repeat(1, 1fr)');
    expect(mounted).toHaveLength(2);
  });

  it('are one for a dashboard that has no size yet, which shows its tiles nevertheless', () => {
    mountDashboard(0);
    expect(columns()).toBe('repeat(1, 1fr)');
    expect(mounted).toHaveLength(2);
  });
});

/** The name of the action of a tile, for which the server knows no name of the tile. */
const GENERAL = { label: 'Open', disabled: false, tooltip: null, namedByContent: true };

type Descriptor = { controlId: string; module: string; state: Record<string, unknown> };

function control(controlId: string, module: string, state: Record<string, unknown>): Descriptor {
  return { controlId, module, state };
}

function panel(controlId: string, state: Record<string, unknown>): Descriptor {
  return control(controlId, 'TLPanel', state);
}

function text(controlId: string, value: string): Descriptor {
  return control(controlId, 'CountedText', { text: value });
}

function stack(controlId: string, ...children: Descriptor[]): Descriptor {
  return control(controlId, 'TLStack', { children });
}

/** Mounts a dashboard of one tile with the given content, which the server offers to open under the given action. */
function mountTile(content: Descriptor, tile: Record<string, unknown> = {}, state: Record<string, unknown> = {}): void {
  dashboardWidth = 1300;
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, DASHBOARD_ID);
  document.body.appendChild(element);
  act(() => mount(DASHBOARD_ID, 'TLDashboard', {
    children: [{ id: 't', width: 'half', rowSpan: 1, control: content, action: GENERAL, ...tile }], ...state,
  }, 'w', '/ctx'));
}

/** Delivers an update of the server and lets the observers of the document run. */
async function deliver(controlId: string, patch: Record<string, unknown>): Promise<void> {
  await act(async () => {
    sse.deliver(controlId, patch);
    await Promise.resolve();
  });
}

/** The name a tile is announced under to be opened: the texts its button refers to, else its own text. */
function tileName(): string {
  const button = document.querySelector('.tl-dashboard__tile > .tl-activatable__action')!;
  const ids = button.getAttribute('aria-labelledby');
  if (ids === null) {
    return button.textContent!;
  }
  return ids.split(' ').map(id => {
    const element = document.getElementById(id);
    expect(element, `the element '${id}' the name refers to`).not.toBeNull();
    return element!.textContent;
  }).join(' ');
}

describe('the name of a tile to be opened', () => {
  it('is completed by the title of the panel inside and follows it', async () => {
    mountTile(panel('p', { title: 'Issues' }));
    expect(tileName()).toBe('Open Issues');

    await deliver('p', { title: 'Open issues' });
    expect(tileName()).toBe('Open Open issues');

    await deliver('p', { title: '' });
    expect(tileName()).toBe('Open');

    await deliver('p', { title: 'Issues' });
    expect(tileName()).toBe('Open Issues');
  });

  it('takes the title content of a panel without title, never its header content', async () => {
    mountTile(panel('p', { titleContent: text('tc', 'Release 5'), headerContent: text('hc', 'Planned') }));
    expect(tileName()).toBe('Open Release 5');

    await deliver('tc', { text: 'Release 6' });
    expect(tileName()).toBe('Open Release 6');

    await deliver('p', { title: 'Milestone' });
    expect(tileName()).toBe('Open Milestone');
  });

  it('is the one the server gives, where it knows one', () => {
    mountTile(panel('p', { title: 'Issues' }), { action: { label: 'Open tickets', disabled: false } });
    expect(tileName()).toBe('Open tickets');
  });

  it('is the general one for content without a title', () => {
    mountTile(panel('p', { headerContent: text('hc', 'Planned') }));
    expect(tileName()).toBe('Open');
  });

  it('takes the first of several panels in the document, also after they were reordered', async () => {
    const first = panel('p1', { title: 'One' });
    const second = panel('p2', { title: 'Two' });
    mountTile(stack('s', panel('p0', {}), second));
    expect(tileName()).toBe('Open Two');

    // The panel mounted last stands first.
    await deliver('p0', { child: first });
    expect(tileName()).toBe('Open One');

    await deliver('p1', { hidden: true });
    expect(tileName()).toBe('Open Two');

    await deliver('p1', { hidden: false });
    expect(tileName()).toBe('Open One');

    // Moved in the page without any panel being mounted anew.
    await act(async () => {
      const stackElement = document.getElementById('s')!;
      stackElement.append(document.getElementById('p0')!);
      await Promise.resolve();
    });
    expect(tileName()).toBe('Open Two');
  });

  it('takes the outermost titled panel, and the one inside once that has no title', async () => {
    mountTile(panel('outer', { title: 'Outer', child: panel('inner', { title: 'Inner' }) }));
    expect(tileName()).toBe('Open Outer');

    await deliver('outer', { title: null });
    expect(tileName()).toBe('Open Inner');

    await deliver('outer', { title: 'Outer' });
    expect(tileName()).toBe('Open Outer');
  });

  it('does not take a panel that is not displayed', async () => {
    mountTile(control('frames', 'TLTileStack', {
      frames: [panel('p1', { title: 'One' }), panel('p2', { title: 'Two' })], activeIndex: 1,
    }));
    expect(tileName()).toBe('Open Two');

    await deliver('frames', { activeIndex: 0 });
    expect(tileName()).toBe('Open One');
  });

  it('goes with a panel that is hidden or leaves for a window of its own, and stays with a minimized one', async () => {
    mountTile(panel('p', { title: 'Issues' }));

    await deliver('p', { expansionState: 'MINIMIZED' });
    expect(tileName()).toBe('Open Issues');

    await deliver('p', { expansionState: 'HIDDEN' });
    expect(tileName()).toBe('Open');

    await deliver('p', { expansionState: 'NORMALIZED' });
    expect(tileName()).toBe('Open Issues');

    await deliver('p', { hidden: true });
    expect(tileName()).toBe('Open');
  });

  it('goes to the tile of the innermost dashboard', () => {
    mountTile(control('nested', 'TLDashboard', {
      children: [{ id: 'n', width: 'full', rowSpan: 1, control: panel('p', { title: 'Issues' }) }],
    }));
    expect(tileName()).toBe('Open');
  });

  it('does not render the rest of the content when a title appears or goes', async () => {
    mountTile(stack('s', text('other', 'Other'), panel('p', { title: 'Issues' })));
    textRenders = 0;

    await deliver('p', { hidden: true });
    expect(tileName()).toBe('Open');
    await deliver('p', { hidden: false });
    expect(tileName()).toBe('Open Issues');

    expect(textRenders).toBe(0);
  });
});

describe('the name of a tile to be moved', () => {
  function group(): string {
    return document.querySelector('.tl-dashboard__tile[role="group"]')!.getAttribute('aria-label')!;
  }

  it('is the title the tile displays, following it', async () => {
    mountTile(panel('p', { titleContent: text('tc', 'Release 5'), headerContent: text('hc', 'Planned') }),
      {}, { editMode: true });
    expect(group()).toContain('Release 5');
    expect(group()).not.toContain('Planned');

    await deliver('tc', { text: 'Release 6' });
    expect(group()).toContain('Release 6');

    await deliver('p', { hidden: true });
    expect(group()).toContain('Tile 1');
  });

  it('is the one the server gives, where it knows one', () => {
    mountTile(panel('p', { title: 'Issues' }), { label: 'Tickets' }, { editMode: true });
    expect(group()).toContain('Tickets');
    expect(group()).not.toContain('Issues');
  });

  it('is announced after a move', async () => {
    mountTile(panel('p', { title: 'Issues' }), {}, { editMode: true });
    const other = { id: 'u', width: 'half', rowSpan: 1, control: panel('q', { title: 'Releases' }), action: GENERAL };
    const tile = { id: 't', width: 'half', rowSpan: 1, control: panel('p', { title: 'Issues' }), action: GENERAL };
    await deliver(DASHBOARD_ID, { children: [tile, other] });

    await act(async () => {
      document.querySelector('.tl-dashboard__tile')!.dispatchEvent(
        new KeyboardEvent('keydown', { key: 'ArrowRight', altKey: true, bubbles: true, cancelable: true }));
      await Promise.resolve();
    });
    expect(document.querySelector('[role="status"]')!.textContent).toContain('Issues');
  });
});
