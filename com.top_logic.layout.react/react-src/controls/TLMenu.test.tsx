import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listeners of the state updates of the mounted controls, by control ID. */
const updates = new Map<string, (patch: Record<string, unknown>) => void>();

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (patch: Record<string, unknown>) => void) => updates.set(controlId, listener),
  unsubscribe: (controlId: string) => updates.delete(controlId),
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { initKeyboardDispatcher } from '../bridge/keyboard-dispatcher';
import { initFocusTrap } from '../bridge/focus-trap';
import { initOutsidePress } from '../bridge/outside-press';
import { MENU_TRIGGER_ATTR, register, registerPart } from 'tl-react-bridge';
import TLMenu from './TLMenu';
import DividerPart from './divider/DividerPart';
import AvatarPart from './AvatarPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const MENU_ID = 'menu';

/** A command the menu sent. */
type Sent = { command: string; args: Record<string, unknown> };

let sent: Sent[] = [];

/** The width the surface of the menu has at the moment, in px. */
let surfaceWidth = 100;

let originalGetClientRects: typeof Element.prototype.getClientRects;
let originalGetBoundingClientRect: typeof Element.prototype.getBoundingClientRect;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  initKeyboardDispatcher();
  initFocusTrap();
  initOutsidePress();
  registerPart('Divider', DividerPart);
  registerPart('Avatar', AvatarPart);
  register('TLMenu', TLMenu);
  // jsdom lays nothing out; the menu only roves over and focuses entries that are rendered.
  originalGetClientRects = Element.prototype.getClientRects;
  Element.prototype.getClientRects = function () {
    return [{}] as unknown as DOMRectList;
  };
  originalGetBoundingClientRect = Element.prototype.getBoundingClientRect;
  Element.prototype.getBoundingClientRect = function () {
    const width = this.getAttribute('role') === 'menu' ? surfaceWidth : 0;
    return { x: 0, y: 0, top: 0, left: 0, right: width, bottom: 0, width, height: 0, toJSON: () => ({}) } as DOMRect;
  };
});

afterEach(() => {
  act(() => unmount(MENU_ID));
  findMountPoint(MENU_ID)?.remove();
  vi.unstubAllGlobals();
  document.body.replaceChildren();
  surfaceWidth = 100;
});

/** The items of a user menu: a command, two choice rows (one with a value) and their pages. */
function items(overrides: Record<string, Record<string, unknown>> = {}): Record<string, unknown>[] {
  const base: Record<string, unknown>[] = [
    { type: 'item', id: '0:logout', label: 'Log out' },
    { type: 'separator', id: 'sep' },
    { type: 'page', id: 'page:0', label: 'Theme', value: 'System' },
    { type: 'page', id: 'page:1', label: 'Appearance' },
    { type: 'item', id: '1:light', label: 'Light', page: 'page:0' },
    { type: 'item', id: '1:system', label: 'System', page: 'page:0', active: true },
    { type: 'header', id: 'h', label: 'Density', page: 'page:1' },
    { type: 'item', id: '2:normal', label: 'Normal', page: 'page:1', active: true },
    { type: 'item', id: '3:zebra', label: 'Zebra', page: 'page:1', toggle: true, active: false },
  ];
  return base.map(item => ({ ...item, ...(overrides[item.id as string] ?? {}) }));
}

async function mountMenu(first: Record<string, unknown>[] = [],
    anchor: Record<string, unknown> = { anchorX: 10, anchorY: 10 }): Promise<void> {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (typeof body.command === 'string') {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, MENU_ID);
  document.body.appendChild(element);
  document.body.focus();
  await act(async () => mount(MENU_ID, 'TLMenu', { open: true, ...anchor, items: [...first, ...items()] }, 'w', '/ctx'));
}

function patch(values: Record<string, unknown>): void {
  act(() => updates.get(MENU_ID)!(values));
}

function surface(): HTMLElement | null {
  return document.querySelector<HTMLElement>('[role="menu"]');
}

/** The labels of the entries on the level shown. */
function shown(): string[] {
  return [...surface()!.querySelectorAll<HTMLElement>('[role^="menuitem"]')].map(el => el.textContent!.trim());
}

function row(label: string): HTMLElement {
  const found = [...surface()!.querySelectorAll<HTMLElement>('[role^="menuitem"]')]
    .find(el => el.querySelector('.tl-menu__label')!.textContent === label);
  expect(found, label).toBeDefined();
  return found!;
}

function key(name: string): void {
  act(() => {
    document.activeElement!.dispatchEvent(new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true }));
  });
}

function click(element: HTMLElement): void {
  act(() => element.click());
}

/** The commands sent so far, by name. */
function commands(): string[] {
  return sent.map(entry => entry.command);
}

describe('the first level', () => {
  it('shows a choice row with its value and a chevron, and a row without value without one', async () => {
    await mountMenu();
    expect(shown()).toEqual(['Log out', 'Theme System', 'Appearance']);
    const theme = row('Theme');
    expect([...theme.classList].sort()).toEqual(['tl-menu__item', 'tl-menu__item--nav', 'tl-type-body']);
    expect(theme.getAttribute('role')).toBe('menuitem');
    expect(theme.innerHTML).toBe('<span class="tl-menu__label">Theme</span> <span class="tl-menu__value tl-type-body">System</span>'
      + '<i class="fa-solid fa-chevron-right tl-menu__chevron tl-icon-sm" aria-hidden="true"></i>');
    expect(row('Appearance').querySelector('.tl-menu__value')).toBeNull();
    expect(row('Appearance').querySelector('.tl-menu__chevron')).not.toBeNull();
    // No wrapper: the first level is the menu itself.
    expect(surface()!.querySelector('.tl-menu__page')).toBeNull();
  });

  it('does not send a command when a choice row is chosen', async () => {
    await mountMenu();
    click(row('Theme'));
    expect(commands()).toEqual([]);
  });

  it('closes with Escape', async () => {
    await mountMenu();
    key('Escape');
    await vi.waitFor(() => expect(commands()).toEqual(['close']));
  });

  it('roves over the first level only', async () => {
    await mountMenu();
    row('Appearance').focus();
    key('ArrowDown');
    expect(document.activeElement).toBe(row('Log out'));
    key('End');
    expect(document.activeElement).toBe(row('Appearance'));
  });
});

describe('the space of an icon', () => {
  it('is kept in front of a choice row when an entry of the first level has an icon, and not otherwise', async () => {
    await mountMenu();
    expect(row('Theme').querySelector('.tl-menu__icon')).toBeNull();
    patch({ items: items({ '0:logout': { icon: 'fa-solid fa-right-from-bracket' } }) });
    for (const label of ['Theme', 'Appearance']) {
      const space = row(label).firstElementChild!;
      expect(space.outerHTML).toBe('<span class="tl-menu__icon tl-icon-sm" aria-hidden="true"></span>');
    }
    expect(row('Log out').querySelector('i.tl-menu__icon')).not.toBeNull();
    patch({ items: items({ '0:logout': { icon: 'none' } }) });
    expect(row('Theme').querySelector('.tl-menu__icon')).toBeNull();
  });

  it('gives way to the icon of a choice row, which stands where the icon of an entry does', async () => {
    await mountMenu();
    patch({ items: items({ '0:logout': { icon: 'fa-solid fa-right-from-bracket' }, 'page:0': { icon: 'fa-solid fa-palette' } }) });
    const icons = row('Theme').querySelectorAll('.tl-menu__icon');
    expect(icons.length).toBe(1);
    expect(icons[0].tagName).toBe('I');
    expect(row('Appearance').firstElementChild!.outerHTML).toBe('<span class="tl-menu__icon tl-icon-sm" aria-hidden="true"></span>');
  });

  it('is not kept for an icon on a page, which is no entry of the first level', async () => {
    await mountMenu();
    patch({ items: items({ '1:light': { icon: 'fa-solid fa-sun' } }) });
    expect(row('Theme').querySelector('.tl-menu__icon')).toBeNull();
  });
});

describe('a page', () => {
  it('opens on a click, with the way back first, a separator, and its entries; the focus is on the alternative in force', async () => {
    await mountMenu();
    click(row('Theme'));
    const page = surface()!.querySelector<HTMLElement>('.tl-menu__page')!;
    expect(page.hasAttribute('data-tl-state')).toBe(false);
    const back = page.firstElementChild as HTMLElement;
    expect([...back.classList].sort()).toEqual(['tl-menu__item', 'tl-menu__item--back', 'tl-type-body']);
    expect(back.innerHTML).toBe('<i class="fa-solid fa-chevron-left tl-menu__chevron tl-icon-sm" aria-hidden="true"></i>'
      + '<span class="tl-menu__label tl-type-body-strong">Theme</span>');
    expect(page.children[1].className).toBe('tl-menu__separator');
    expect(shown()).toEqual(['Theme', 'Light', 'System']);
    expect(document.activeElement).toBe(row('System'));
    expect(commands()).toEqual([]);
  });

  it('puts the focus on the first entry when none is in force, and a switch is none', async () => {
    await mountMenu();
    patch({ items: items({ '1:system': { active: false }, '2:normal': { active: false }, '3:zebra': { active: true } }) });
    click(row('Theme'));
    expect(document.activeElement).toBe(row('Light'));
    key('Escape');
    click(row('Appearance'));
    expect(document.activeElement).toBe(row('Normal'));
  });

  it('opens with the right arrow on the choice row, and only there', async () => {
    await mountMenu();
    row('Log out').focus();
    key('ArrowRight');
    expect(shown()).toEqual(['Log out', 'Theme System', 'Appearance']);
    row('Appearance').focus();
    key('ArrowRight');
    expect(shown()).toEqual(['Appearance', 'Normal', 'Zebra']);
    expect(document.activeElement).toBe(row('Normal'));
  });

  it('shows a header and a switch of its group as on the first level', async () => {
    await mountMenu();
    click(row('Appearance'));
    expect(surface()!.querySelector('.tl-menu__header')!.textContent).toBe('Density');
    expect(row('Normal').getAttribute('aria-current')).toBe('true');
    expect(row('Zebra').getAttribute('role')).toBe('menuitemcheckbox');
  });

  it('goes back on a click on the way back, to the row it came from, sliding in backward', async () => {
    await mountMenu();
    click(row('Appearance'));
    click(row('Appearance'));
    expect(shown()).toEqual(['Log out', 'Theme System', 'Appearance']);
    expect(document.activeElement).toBe(row('Appearance'));
    expect(surface()!.querySelector('.tl-menu__page')!.getAttribute('data-tl-state')).toBe('backward');
    expect(commands()).toEqual([]);
  });

  it('goes back with the left arrow, to the row it came from', async () => {
    await mountMenu();
    click(row('Theme'));
    key('ArrowLeft');
    expect(shown()).toEqual(['Log out', 'Theme System', 'Appearance']);
    expect(document.activeElement).toBe(row('Theme'));
  });

  it('goes back with Escape and does not close the menu; a second Escape closes it', async () => {
    await mountMenu();
    click(row('Theme'));
    key('Escape');
    expect(shown()).toEqual(['Log out', 'Theme System', 'Appearance']);
    expect(document.activeElement).toBe(row('Theme'));
    expect(commands()).toEqual([]);
    key('Escape');
    await vi.waitFor(() => expect(commands()).toEqual(['close']));
  });

  it('roves over the way back and its entries only', async () => {
    await mountMenu();
    click(row('Theme'));
    key('ArrowUp');
    expect(document.activeElement).toBe(row('Light'));
    key('ArrowUp');
    expect(document.activeElement).toBe(row('Theme'));
    key('End');
    expect(document.activeElement).toBe(row('System'));
    key('ArrowDown');
    expect(document.activeElement).toBe(row('Theme'));
  });

  it('chooses an entry on it by its ID', async () => {
    await mountMenu();
    click(row('Theme'));
    click(row('Light'));
    await vi.waitFor(() => expect(sent).toEqual([{ command: 'selectItem', args: { itemId: '1:light' } }]));
  });

  it('stays on the page, the focus on the chosen entry, when the choice of an alternative comes back as new items', async () => {
    await mountMenu();
    click(row('Theme'));
    // jsdom does not turn Enter into the click of a button: the entry is focused, then chosen.
    row('Light').focus();
    click(row('Light'));
    await vi.waitFor(() => expect(sent).toEqual([{ command: 'selectItem', args: { itemId: '1:light' } }]));
    patch({ items: items({ '1:light': { active: true }, '1:system': { active: false }, 'page:0': { value: 'Light' } }) });
    expect(shown()).toEqual(['Theme', 'Light', 'System']);
    expect(row('Light').getAttribute('aria-current')).toBe('true');
    expect(row('System').hasAttribute('aria-current')).toBe(false);
    expect(document.activeElement).toBe(row('Light'));
    key('Escape');
    expect(row('Theme').textContent).toBe('Theme Light');
  });

  it('stays on the page when the server sends the items again, a switch turned', async () => {
    await mountMenu();
    click(row('Appearance'));
    patch({ items: items({ '3:zebra': { active: true } }) });
    expect(shown()).toEqual(['Appearance', 'Normal', 'Zebra']);
    expect(row('Zebra').getAttribute('aria-checked')).toBe('true');
  });

  it('falls back to the first level when the server drops the page', async () => {
    await mountMenu();
    click(row('Appearance'));
    patch({ items: items().filter(item => item.id !== 'page:1' && item.page !== 'page:1') });
    expect(shown()).toEqual(['Log out', 'Theme System']);
  });

  it('opens on the first level again after the menu was closed', async () => {
    await mountMenu();
    click(row('Theme'));
    patch({ open: false });
    expect(surface()).toBeNull();
    patch({ open: true });
    expect(shown()).toEqual(['Log out', 'Theme System', 'Appearance']);
    expect(surface()!.querySelector('.tl-menu__page')).toBeNull();
  });
});

describe('the width', () => {
  it('never shrinks from level to level, and grows when a level needs more; closing resets it', async () => {
    surfaceWidth = 200;
    await mountMenu();
    expect(surface()!.style.minWidth).toBe('200px');
    surfaceWidth = 120;
    click(row('Theme'));
    expect(surface()!.style.minWidth).toBe('200px');
    surfaceWidth = 260;
    key('ArrowLeft');
    click(row('Appearance'));
    expect(surface()!.style.minWidth).toBe('260px');
    patch({ open: false });
    surfaceWidth = 90;
    patch({ open: true });
    expect(surface()!.style.minWidth).toBe('90px');
  });
});

/** Stubs the preference of the operating system for a dark appearance, and the listeners to its change. */
function stubSystemDark(dark: boolean): { change: (dark: boolean) => void } {
  const listeners = new Set<() => void>();
  const list = {
    matches: dark,
    addEventListener: (_type: string, listener: () => void) => listeners.add(listener),
    removeEventListener: (_type: string, listener: () => void) => listeners.delete(listener),
  };
  vi.stubGlobal('matchMedia', (query: string) => (query.includes('prefers-color-scheme: dark') ? list : { matches: false }));
  return { change: next => act(() => { list.matches = next; listeners.forEach(listener => listener()); }) };
}

const IDENTITY = { type: 'identity', label: 'Giulia Ferrante', value: 'gferrante' };

describe('the head with the identity', () => {
  it('shows an avatar with the name and the login name before the entries, and is no entry', async () => {
    await mountMenu([IDENTITY, { type: 'separator', id: 'head-sep' }]);
    const head = surface()!.querySelector<HTMLElement>('.tl-menu__identity')!;
    expect(surface()!.firstElementChild).toBe(head);
    expect(head.getAttribute('role')).toBe('presentation');
    expect(head.querySelector('.tl-avatar')!.getAttribute('aria-hidden')).toBe('true');
    expect(head.querySelector('.tl-avatar')!.textContent).toBe('GF');
    expect(head.querySelector('.tl-menu__name')!.textContent).toBe('Giulia Ferrante');
    expect(head.querySelector('.tl-menu__description')!.textContent).toBe('gferrante');
    expect(head.querySelector('[role], [tabindex], button')).toBeNull();
    expect(shown()).toEqual(['Log out', 'Theme System', 'Appearance']);
  });

  it('leaves out the second line without a login name', async () => {
    await mountMenu([{ type: 'identity', label: 'root' }]);
    expect(surface()!.querySelector('.tl-menu__name')!.textContent).toBe('root');
    expect(surface()!.querySelector('.tl-menu__identity .tl-menu__description')).toBeNull();
  });

  it('takes no focus: the first entry has it, and the arrows pass over the head', async () => {
    await mountMenu([IDENTITY, { type: 'separator', id: 'head-sep' }]);
    expect(document.activeElement).toBe(row('Log out'));
    key('ArrowUp');
    expect(document.activeElement).toBe(row('Appearance'));
    key('ArrowDown');
    expect(document.activeElement).toBe(row('Log out'));
    key('Home');
    expect(document.activeElement).toBe(row('Log out'));
  });

  it('is not on a page', async () => {
    await mountMenu([IDENTITY, { type: 'separator', id: 'head-sep' }]);
    click(row('Theme'));
    expect(surface()!.querySelector('.tl-menu__identity')).toBeNull();
    key('Escape');
    expect(surface()!.querySelector('.tl-menu__identity')).not.toBeNull();
  });
});

describe('the description of an entry', () => {
  const described = (overrides: Record<string, unknown> = {}) => items({
    '1:system': { description: 'Follows the system · Light', descriptionDark: 'Follows the system · Dark', ...overrides },
  });

  async function openThemePage(): Promise<void> {
    await mountMenu();
    click(row('Theme'));
  }

  it('is a second line under the label, which the entry names as its description', async () => {
    await mountMenu();
    patch({ items: described() });
    click(row('Theme'));
    const system = row('System');
    const text = system.querySelector<HTMLElement>('.tl-menu__text')!;
    expect([...text.children].map(child => child.className)).toEqual(['tl-menu__label', 'tl-menu__description tl-type-label']);
    const description = text.querySelector<HTMLElement>('.tl-menu__description')!;
    expect(description.textContent).toBe('Follows the system · Light');
    expect(description.getAttribute('aria-hidden')).toBe('true');
    expect(description.id).not.toBe('');
    expect(system.getAttribute('aria-describedby')).toBe(description.id);
    // The row keeps its label for the lookups of the focus: the description is no part of it.
    expect(system.querySelector('.tl-menu__label')!.textContent).toBe('System');
  });

  it('leaves the markup of an entry without description as it was', async () => {
    await openThemePage();
    expect(row('Light').outerHTML).toBe('<button type="button" class="tl-menu__item tl-type-body" role="menuitem" tabindex="-1">'
      + '<span class="tl-menu__label">Light</span></button>');
  });

  it('is the one of the light appearance while the operating system prefers light, whatever the page is', async () => {
    stubSystemDark(false);
    document.documentElement.setAttribute('data-tl-mode', 'dark');
    try {
      await mountMenu();
      patch({ items: described() });
      click(row('Theme'));
      expect(row('System').querySelector('.tl-menu__description')!.textContent).toBe('Follows the system · Light');
    } finally {
      document.documentElement.removeAttribute('data-tl-mode');
    }
  });

  it('is the dark one while the operating system prefers dark, whatever the page is', async () => {
    stubSystemDark(true);
    await mountMenu();
    patch({ items: described() });
    click(row('Theme'));
    expect(document.documentElement.hasAttribute('data-tl-mode')).toBe(false);
    expect(row('System').querySelector('.tl-menu__description')!.textContent).toBe('Follows the system · Dark');
  });

  it('follows a change of the preference while the menu is open', async () => {
    const system = stubSystemDark(false);
    await mountMenu();
    patch({ items: described() });
    click(row('Theme'));
    system.change(true);
    expect(row('System').querySelector('.tl-menu__description')!.textContent).toBe('Follows the system · Dark');
    system.change(false);
    expect(row('System').querySelector('.tl-menu__description')!.textContent).toBe('Follows the system · Light');
  });

  it('is the same in both appearances where no dark one is sent', async () => {
    stubSystemDark(true);
    await mountMenu();
    patch({ items: described({ descriptionDark: undefined }) });
    click(row('Theme'));
    expect(row('System').querySelector('.tl-menu__description')!.textContent).toBe('Follows the system · Light');
  });
});

describe('closing the menu', () => {
  /** Opens the menu from a focused trigger, which `focus` is observed on. */
  async function openFromTrigger() {
    const trigger = document.createElement('button');
    document.body.appendChild(trigger);
    trigger.focus();
    await mountMenu();
    expect(surface()!.contains(document.activeElement)).toBe(true);
    return { trigger, focus: vi.spyOn(trigger, 'focus') };
  }

  // The command chosen may have moved the trigger, e.g. with its list entry to another group: what the user sees stays.
  it('gives the focus back to the trigger without scrolling after a choice', async () => {
    const { trigger, focus } = await openFromTrigger();
    click(row('Log out'));
    await vi.waitFor(() => expect(commands()).toEqual(['selectItem']));
    patch({ open: false });
    await act(async () => {});
    expect(document.activeElement).toBe(trigger);
    expect(focus.mock.calls).toEqual([[{ preventScroll: true }]]);
  });

  it('gives the focus back to the trigger without scrolling after Escape', async () => {
    const { trigger, focus } = await openFromTrigger();
    key('Escape');
    await vi.waitFor(() => expect(commands()).toEqual(['close']));
    patch({ open: false });
    await act(async () => {});
    expect(document.activeElement).toBe(trigger);
    expect(focus.mock.calls).toEqual([[{ preventScroll: true }]]);
  });
});

describe('a menu opened by a command in another menu', () => {
  /** A menu with a command, closed or open, and the button opening it. */
  function otherMenu(closed: boolean): void {
    const button = document.createElement('button');
    button.id = 'more';
    const menu = document.createElement('div');
    menu.hidden = closed;
    menu.setAttribute(MENU_TRIGGER_ATTR, button.id);
    menu.innerHTML = '<button id="add"></button>';
    document.body.append(button, menu);
  }

  /** The element that gets the focus when the menu at the command is closed with Escape. */
  async function focusedAfterEscape(): Promise<Element | null> {
    await mountMenu([], { anchorId: 'add' });
    key('Escape');
    await vi.waitFor(() => expect(commands()).toEqual(['close']));
    patch({ open: false });
    await act(async () => {});
    return document.activeElement;
  }

  it('belongs to the button of that menu once it has closed', async () => {
    otherMenu(true);
    expect((await focusedAfterEscape())!.id).toBe('more');
  });

  it('belongs to the command while that menu is open', async () => {
    otherMenu(false);
    expect((await focusedAfterEscape())!.id).toBe('add');
  });
});
