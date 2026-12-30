import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart } from 'tl-react-bridge';
import type { ActivationAction, TLCellProps } from 'tl-react-bridge';
import TLDashboard from './TLDashboard';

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
function mountDashboard(width: number, action?: ActivationAction): void {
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
    id, width: 'half', rowSpan: 1, action, control: { controlId: id, module: 'DashboardTestContent', state: {} },
  });
  act(() => mount(DASHBOARD_ID, 'TLDashboard', { children: [tile('a'), tile('b')] }, 'w', '/ctx'));
}

describe('the command of a tile', () => {
  it('runs once when the tile is opened again before the answer', async () => {
    const sent: string[] = [];
    vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
      const { command, arguments: args } = JSON.parse(String(init?.body ?? '{}'));
      if (args?.tileId) sent.push(`${command} ${args.tileId}`);
      return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
    }));
    mountDashboard(1300, { label: 'Create', disabled: false, commandId: 'command-1' });
    const open = document.querySelectorAll<HTMLElement>('.tl-activatable__action')[0];

    act(() => open.click());
    act(() => open.click());
    await act(settle);
    expect(sent).toHaveLength(1);

    act(() => open.click());
    await act(settle);
    expect(sent).toHaveLength(2);
  });
});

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
