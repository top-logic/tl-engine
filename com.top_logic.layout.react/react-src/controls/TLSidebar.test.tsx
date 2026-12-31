// A click on the entry of the page that is shown already: in the drawer of a small window it must reach the server,
// which closes the drawer; in the rail of a wide window it is a request without an effect and is not sent.
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listeners the controls subscribed, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (patch: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (id: string, listener: (patch: Record<string, unknown>) => void) => { listeners.set(id, listener); },
  unsubscribe: (id: string) => { listeners.delete(id); },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLSidebar from './TLSidebar';
import type { SidebarItemData } from './sidebarItems';
import DisclosureTogglePart from './button/DisclosureTogglePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const SIDEBAR_ID = 'sidebar';

/** The commands the sidebar sent: their names and arguments. */
let sent: Array<{ command: string, args: Record<string, unknown> }> = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('DisclosureToggle', DisclosureTogglePart);
  register('TLSidebar', TLSidebar);
});

afterEach(async () => {
  act(() => unmount(SIDEBAR_ID));
  findMountPoint(SIDEBAR_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Lets the command channel hand the queued commands to fetch. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

const HOME_AND_REPORTS: SidebarItemData[] = [
  { id: 'home', type: 'nav', label: 'Home' },
  { id: 'reports', type: 'nav', label: 'Reports' },
];

/** A sidebar that shows the page of "home", in a window of the given display class. */
async function mountSidebar({ compact, drawerOpen, items = HOME_AND_REPORTS }:
    { compact: boolean, drawerOpen: boolean, items?: SidebarItemData[] }): Promise<void> {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: compact, media: query, addEventListener: () => {}, removeEventListener: () => {},
  }));
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === SIDEBAR_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, SIDEBAR_ID);
  document.body.appendChild(element);
  act(() => mount(SIDEBAR_ID, 'TLSidebar', {
    items,
    activeItemId: 'home',
    collapsed: false,
    drawerOpen,
  }, 'w', '/ctx'));
  await settle();
}

/** The entry of the page that is shown. */
function activeEntry(): HTMLButtonElement {
  return document.querySelector<HTMLButtonElement>(`#${SIDEBAR_ID} .tl-sidebar__item[aria-current="page"]`)!;
}

describe('a click on the active entry', () => {
  it('in the open drawer of a small window selects it, so that the server closes the drawer', async () => {
    await mountSidebar({ compact: true, drawerOpen: true });
    expect(activeEntry().closest('aside.tl-drawer')).not.toBeNull();

    act(() => activeEntry().click());
    await settle();

    expect(sent).toEqual([{ command: 'selectItem', args: { itemId: 'home' } }]);
  });

  it('in the rail of a wide window sends nothing', async () => {
    await mountSidebar({ compact: false, drawerOpen: false });

    act(() => activeEntry().click());
    await settle();

    expect(sent).toEqual([]);
  });
});

describe('a sidebar without an open entry', () => {
  it('marks no entry, draws no content without an empty content, and follows the entry the server opens', async () => {
    await mountSidebar({ compact: false, drawerOpen: false });
    const receive = (patch: Record<string, unknown>) => act(() => listeners.get(SIDEBAR_ID)!(patch));

    receive({ items: HOME_AND_REPORTS.map(item => ({ ...item, hidden: true })), activeItemId: null, activeContent: null });
    expect(document.querySelectorAll(`#${SIDEBAR_ID} .tl-sidebar__item`).length).toBe(0);
    expect(activeEntry()).toBeNull();

    receive({ items: HOME_AND_REPORTS, activeItemId: 'reports' });
    expect(activeEntry().textContent).toContain('Reports');
  });
});

describe('a command item', () => {
  it('runs its command once when it is chosen again before the answer', async () => {
    await mountSidebar({ compact: false, drawerOpen: false, items: [
      ...HOME_AND_REPORTS,
      { id: 'create', type: 'command', label: 'Create', commandId: 'command-1' },
    ] });
    const entry = [...document.querySelectorAll<HTMLElement>(`#${SIDEBAR_ID} .tl-sidebar__item`)]
      .find(element => element.textContent === 'Create')!;

    act(() => entry.click());
    act(() => entry.click());
    await settle();
    expect(sent).toEqual([{ command: 'executeCommand', args: { itemId: 'create' } }]);

    act(() => entry.click());
    await settle();
    expect(sent).toHaveLength(2);
  });
});

describe('the focus', () => {
  it('stays where it is when the sidebar mounts: a page load does not move it to the first entry', async () => {
    await mountSidebar({ compact: false, drawerOpen: false });

    expect(document.activeElement).toBe(document.body);
  });

  it('moves with the arrow keys', async () => {
    await mountSidebar({ compact: false, drawerOpen: false });
    const entries = document.querySelectorAll<HTMLButtonElement>(`#${SIDEBAR_ID} .tl-sidebar__item`);
    act(() => entries[0].focus());

    act(() => {
      entries[0].dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
    });

    expect(document.activeElement).toBe(entries[1]);
  });

  it('goes to the entry shown now when the entry having it disappears, never to a command', async () => {
    const command: SidebarItemData = { id: 'new', type: 'command', label: 'New' };
    await mountSidebar({ compact: false, drawerOpen: false, items: [command, ...HOME_AND_REPORTS] });
    const receive = async (patch: Record<string, unknown>) => {
      act(() => listeners.get(SIDEBAR_ID)!(patch));
      await settle();
    };
    const [home, reports] = HOME_AND_REPORTS;
    act(() => activeEntry().focus());

    await receive({ items: [command, { ...home, hidden: true }, reports], activeItemId: 'reports' });
    expect(document.activeElement).toBe(activeEntry());
    expect(activeEntry().textContent).toBe('Reports');

    await receive({ items: [command, { ...home, hidden: true }, { ...reports, hidden: true }], activeItemId: null });
    const content = document.querySelector<HTMLElement>('.tl-sidebar__content')!;
    expect(document.activeElement).toBe(content);

    // A later press on its background does not focus it.
    act(() => content.blur());
    act(() => { content.dispatchEvent(new MouseEvent('mousedown', { bubbles: true })); });
    expect(content.hasAttribute('tabindex')).toBe(false);
  });
});

describe('the expansion of a group', () => {
  const items = (expanded: boolean, label = 'Demos'): SidebarItemData[] => [
    { id: 'home', type: 'nav', label: 'Home' },
    { id: 'demos', type: 'group', label, expanded, children: [{ id: 'demo', type: 'nav', label: 'Demo' }] },
  ];
  const header = () =>
    document.querySelector<HTMLButtonElement>(`#${SIDEBAR_ID} .tl-sidebar__item[aria-expanded]`)!;
  const isExpanded = () => header().getAttribute('aria-expanded') === 'true';
  const receive = (patch: Record<string, unknown>) => act(() => listeners.get(SIDEBAR_ID)!(patch));

  it('follows the server, which expands the group around the entry it selects', async () => {
    await mountSidebar({ compact: false, drawerOpen: false, items: items(false) });
    expect(isExpanded()).toBe(false);

    receive({ items: items(true), activeItemId: 'demo' });
    expect(isExpanded()).toBe(true);

    // Collapsed by the user, which the server confirms, and expanded by the server again.
    act(() => header().click());
    await settle();
    expect(isExpanded()).toBe(false);
    expect(sent).toEqual([{ command: 'toggleGroup', args: { itemId: 'demos', expanded: false } }]);
    receive({ items: items(false) });
    receive({ items: items(true) });
    expect(isExpanded()).toBe(true);
  });

  it('keeps a click the server has not processed yet when other changes of the items arrive', async () => {
    await mountSidebar({ compact: false, drawerOpen: false, items: items(false) });
    act(() => header().click());

    receive({ items: items(false, 'Demos (1)') });

    expect(isExpanded()).toBe(true);
    await settle();
  });
});
