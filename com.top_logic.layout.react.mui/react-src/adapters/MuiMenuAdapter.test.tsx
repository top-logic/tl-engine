// The wire contract of TLMenu, checked against the MUI adapter.

import { describe, it, expect, vi, afterEach, beforeEach } from 'vitest';
import React from 'react';
import { render, screen, cleanup, waitFor, act } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { ANCHORED_OVERLAY_ATTR, MENU_TRIGGER_ATTR, TOOLTIP_ATTR, pressClosedSurface, registerPart, runCommandOnce, useBarFocus } from 'tl-react-bridge';
import type { MenuStateJson } from 'tl-react-bridge';
import MuiMenuAdapter from './MuiMenuAdapter';
import MuiAvatarAdapter from './MuiAvatarAdapter';
import { CONTROL_ID, mountAdapter, patchState, settle } from './wire-test-support';
import type { MountOptions } from './wire-test-support';

/** Command choosing an item. */
const CMD_SELECT_ITEM = 'selectItem';

/** Argument of {@link CMD_SELECT_ITEM}: the ID of the chosen item. */
const ARG_ITEM_ID = 'itemId';

/** Command closing the menu without a choice. */
const CMD_CLOSE = 'close';

/** The ID of the element the menu hangs off. */
const ANCHOR_ID = 'trigger';

/** An icon font image in its encoded form. */
const IMAGE_COPY = 'css:fas fa-copy';

/** The overlay MUI's surface puts over the paper color in a dark scheme, inherited by its content. */
const PAPER_OVERLAY = 'var(--Paper-overlay)';

type Entry = Partial<MenuStateJson.Entry>;

const ITEMS: Entry[] = [
  { type: 'header', label: 'Bearbeiten' },
  { type: 'item', id: 'copy', label: 'Kopieren', icon: IMAGE_COPY },
  { type: 'item', id: 'paste', label: 'Einfügen', disabled: true },
  { type: 'item', id: 'bold', label: 'Fett', active: true, cssClasses: 'cmd-bold' },
  { type: 'separator' },
  { type: 'item', id: 'delete', label: 'Löschen', tone: 'danger' },
];

/** Called for a click on the trigger that would open the menu (it was not closed by the press). */
let triggerOpens = vi.fn();

function mountMenu(state: Partial<MenuStateJson>, options?: MountOptions) {
  // The trigger the menu hangs off, opening the menu on a click as TLMenuRegion does: unless the
  // press of the same gesture has closed it.
  const anchor = document.createElement('button');
  anchor.id = ANCHOR_ID;
  anchor.addEventListener('click', () => {
    if (!pressClosedSurface()) {
      triggerOpens();
    }
  });
  document.body.appendChild(anchor);
  return mountAdapter(MuiMenuAdapter,
    { open: true, anchorId: ANCHOR_ID, items: ITEMS as MenuStateJson.Entry[], ...state }, options);
}

function chosen(itemId: string) {
  return [CMD_SELECT_ITEM, { [ARG_ITEM_ID]: itemId }];
}

beforeEach(() => {
  triggerOpens = vi.fn();
  // The focus trap focuses only an element that is rendered, which jsdom, laying out nothing,
  // denies.
  vi.spyOn(Element.prototype, 'getClientRects').mockReturnValue([new DOMRect()] as unknown as DOMRectList);
});

afterEach(() => {
  cleanup();
  document.getElementById(ANCHOR_ID)?.remove();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

describe('TLMenu as MUI Menu', () => {
  it('renders an MUI menu item per item, with header, separator and the marks of the items', () => {
    mountMenu({ cssClass: 'my-menu' });

    const menu = screen.getByRole('menu');
    expect(menu.id).toBe(CONTROL_ID);
    expect(menu.classList).toContain('my-menu');
    expect(menu.closest(`[${ANCHORED_OVERLAY_ATTR}]`)).not.toBeNull();

    const items = screen.getAllByRole('menuitem');
    expect(items.map(item => item.textContent)).toEqual(['Kopieren', 'Einfügen', 'Fett', 'Löschen']);
    expect(items[0].classList).toContain('MuiMenuItem-root');
    expect(items[0].querySelector('.MuiListItemIcon-root i.fa-copy')).not.toBeNull();
    expect(items[1].getAttribute('aria-disabled')).toBe('true');
    expect(items[2].getAttribute('aria-current')).toBe('true');
    expect(items[2].classList).toContain('Mui-selected');
    expect(items[2].classList).toContain('cmd-bold');

    expect(screen.getByText('Bearbeiten').classList).toContain('MuiListSubheader-root');
    expect(menu.querySelector('.MuiDivider-root')).not.toBeNull();
  });

  it('opens the file chooser of an upload item within the choice, by click and by Enter', async () => {
    const opened: HTMLInputElement[] = [];
    vi.spyOn(HTMLInputElement.prototype, 'click').mockImplementation(function (this: HTMLInputElement) {
      opened.push(this);
    });
    const sent = mountMenu({
      items: [
        { type: 'item', id: 'upload', label: 'Upload', fileChooser: { accept: '.pdf', multiple: true } },
      ] as MenuStateJson.Entry[],
    });
    const item = screen.getByRole('menuitem');

    act(() => item.click());
    expect(opened).toHaveLength(1);
    expect(opened[0].accept).toBe('.pdf');
    expect(opened[0].multiple).toBe(true);
    await settle();
    expect(sent.mock.calls).toEqual([chosen('upload')]);

    act(() => item.focus());
    await userEvent.keyboard('{Enter}');
    expect(opened).toHaveLength(2);
    await settle();
  });

  it('does not choose an item whose command runs from another place', async () => {
    const sent = mountMenu({
      items: [{ type: 'item', id: 'create', label: 'Create', commandId: 'command-1' }] as MenuStateJson.Entry[],
    });
    const item = screen.getByRole('menuitem');
    let finish = () => {};
    const run = runCommandOnce('command-1', () => new Promise<void>(resolve => { finish = resolve; }));

    act(() => item.click());
    await settle();
    expect(sent).not.toHaveBeenCalled();

    finish();
    await run;
    act(() => item.click());
    await settle();
    expect(sent.mock.calls).toEqual([chosen('create')]);
  });

  it('renders a toggle as a menuitemcheckbox that is on or off, not as the choice in force', () => {
    mountMenu({
      items: [
        { type: 'item', id: 'on', label: 'Striped', toggle: true, active: true },
        { type: 'item', id: 'off', label: 'Lines', toggle: true },
      ] as MenuStateJson.Entry[],
    });

    const [on, off] = screen.getAllByRole('menuitemcheckbox');
    expect(on.getAttribute('aria-checked')).toBe('true');
    expect(off.getAttribute('aria-checked')).toBe('false');
    expect(on.getAttribute('aria-current')).toBeNull();
    expect(on.classList).not.toContain('Mui-selected');
  });

  it('paints a header with the background of the menu surface, including its elevation overlay', () => {
    mountMenu({});

    const header = screen.getByText('Bearbeiten');
    expect(getComputedStyle(header).backgroundImage).toBe(PAPER_OVERLAY);
  });

  it('opens at a point of the viewport for a context menu', () => {
    mountAdapter(MuiMenuAdapter, { open: true, anchorX: 120, anchorY: 80, items: ITEMS });

    expect(screen.getAllByRole('menuitem')).toHaveLength(4);
  });

  it('is at most as high as the side of its anchor with more room, and scrolls', () => {
    vi.stubGlobal('innerHeight', 900);
    mountAdapter(MuiMenuAdapter, { open: true, anchorX: 120, anchorY: 462, items: ITEMS });

    // 438px below the point, 462px above it; the space the placement keeps free is taken off.
    const surface = screen.getByRole('menu').parentElement!;
    expect(surface.style.maxHeight).toBe('446px');
    expect(getComputedStyle(surface).overflow).toBe('auto');
  });

  it('is not shown while closed, or while its anchor is missing', () => {
    mountMenu({ open: false });
    expect(screen.queryByRole('menu')).toBeNull();
    cleanup();

    mountAdapter(MuiMenuAdapter, { open: true, anchorId: 'nowhere', items: ITEMS });
    expect(screen.queryByRole('menu')).toBeNull();
  });

  it('sends selectItem with the ID of the item chosen', async () => {
    const sent = mountMenu({});

    await userEvent.click(screen.getByRole('menuitem', { name: 'Löschen' }));
    await settle();

    expect(sent.mock.calls).toEqual([chosen('delete')]);
  });

  it('moves the focus to the first item and sends selectItem for it on Enter', async () => {
    const sent = mountMenu({});

    await waitFor(() => expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Kopieren' })));
    await userEvent.keyboard('{Enter}');
    await settle();

    expect(sent.mock.calls).toEqual([chosen('copy')]);
  });

  it('moves the focus to the first item that can be chosen in a context menu at the pointer', async () => {
    mountAdapter(MuiMenuAdapter, {
      open: true, anchorX: 40, anchorY: 60,
      items: [
        { type: 'item', id: 'paste', label: 'Einfügen', disabled: true },
        { type: 'item', id: 'copy', label: 'Kopieren' },
        { type: 'item', id: 'delete', label: 'Löschen' },
      ] as MenuStateJson.Entry[],
    });

    const first = screen.getByRole('menuitem', { name: 'Kopieren' });
    await waitFor(() => expect(document.activeElement).toBe(first));
    expect(first.getAttribute('tabindex')).toBe('0');
    expect(screen.getByRole('menuitem', { name: 'Löschen' }).getAttribute('tabindex')).toBe('-1');
  });

  it('moves the focus to the first item once a menu placed only in a later frame is laid out', async () => {
    // Nothing is laid out when the menu opens, so the focus trap cannot focus an item yet.
    const rects = vi.spyOn(Element.prototype, 'getClientRects')
      .mockReturnValue([] as unknown as DOMRectList);
    mountAdapter(MuiMenuAdapter, {
      open: true, anchorX: 40, anchorY: 60,
      items: [
        { type: 'item', id: 'paste', label: 'Einfügen', disabled: true },
        { type: 'item', id: 'copy', label: 'Kopieren' },
      ] as MenuStateJson.Entry[],
    });
    rects.mockReturnValue([new DOMRect()] as unknown as DOMRectList);

    await waitFor(() => expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Kopieren' })));
  });

  it('gives the focus back to the trigger when it closes', async () => {
    const outer = document.createElement('button');
    document.body.appendChild(outer);
    outer.focus();
    try {
      mountMenu({});
      await waitFor(() => expect(screen.getByRole('menu').contains(document.activeElement)).toBe(true));

      patchState({ open: false });

      await waitFor(() => expect(document.activeElement).toBe(outer));
    } finally {
      outer.remove();
    }
  });

  it('gives the focus to its anchor when closed with Escape', async () => {
    const outer = document.createElement('button');
    document.body.appendChild(outer);
    outer.focus();
    try {
      const sent = mountMenu({});
      await waitFor(() => expect(screen.getByRole('menu').contains(document.activeElement)).toBe(true));

      await userEvent.keyboard('{Escape}');
      await settle();
      expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}]]);
      patchState({ open: false });

      await waitFor(() => expect(document.activeElement).toBe(document.getElementById(ANCHOR_ID)));
    } finally {
      outer.remove();
    }
  });

  it('gives the focus back to where it was when a menu at a point is closed with Escape', async () => {
    const outer = document.createElement('button');
    document.body.appendChild(outer);
    outer.focus();
    try {
      const sent = mountAdapter(MuiMenuAdapter, { open: true, anchorX: 40, anchorY: 60, items: ITEMS });
      await waitFor(() => expect(screen.getByRole('menu').contains(document.activeElement)).toBe(true));

      await userEvent.keyboard('{Escape}');
      await settle();
      expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}]]);
      patchState({ open: false });

      await waitFor(() => expect(document.activeElement).toBe(outer));
    } finally {
      outer.remove();
    }
  });

  it('sends nothing for a disabled item', async () => {
    const sent = mountMenu({});

    // MUI turns off pointer events on a disabled item; the click is dispatched anyway.
    await userEvent.setup({ pointerEventsCheck: 0 }).click(screen.getByRole('menuitem', { name: 'Einfügen' }));
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });

  it('sends close for Escape, which does not reach a binding around the menu (a window)', async () => {
    const outer = vi.fn();
    const sent = mountMenu({}, { outer: { gesture: 'ESCAPE', onGesture: outer } });

    await userEvent.keyboard('{Escape}');
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}]]);
    expect(outer).not.toHaveBeenCalled();
  });

  it('sends close for a press outside, which reaches the element below', async () => {
    const below = vi.fn();
    const outside = document.createElement('button');
    outside.addEventListener('click', below);
    document.body.appendChild(outside);
    try {
      const sent = mountMenu({});
      await screen.findByRole('menu');

      await userEvent.click(outside);
      await settle();

      expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}]]);
      expect(below).toHaveBeenCalledTimes(1);
    } finally {
      outside.remove();
    }
  });

  it('closes on a press on its trigger, which then does not open it again', async () => {
    const sent = mountMenu({});
    await screen.findByRole('menu');

    await userEvent.click(document.getElementById(ANCHOR_ID)!);
    await settle();

    expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}]]);
    expect(triggerOpens).not.toHaveBeenCalled();
  });

  it('sends nothing for a press inside the menu beside its items', async () => {
    const sent = mountMenu({});

    await userEvent.click(await screen.findByText('Bearbeiten'));
    await settle();

    expect(sent).not.toHaveBeenCalled();
  });
});

/** A menu with pages: a command, a choice row with a value and its page, a choice row without a value and its page. */
const PAGE_ITEMS: Entry[] = [
  { type: 'item', id: '0:logout', label: 'Abmelden' },
  { type: 'separator' },
  { type: 'page', id: 'page:0', label: 'Theme', value: 'System' },
  { type: 'page', id: 'page:1', label: 'Darstellung' },
  { type: 'item', id: '1:light', label: 'Hell', page: 'page:0' },
  { type: 'item', id: '1:system', label: 'System', page: 'page:0', active: true },
  { type: 'header', label: 'Dichte', page: 'page:1' },
  { type: 'item', id: '2:normal', label: 'Normal', page: 'page:1', active: true },
  { type: 'item', id: '3:zebra', label: 'Zebra', page: 'page:1', toggle: true },
];

/** The names of the items on the level shown. */
function shown(): string[] {
  return [...screen.getByRole('menu').querySelectorAll('[role^="menuitem"]')].map(item => item.textContent!.trim());
}

describe('TLMenu pages as MUI Menu', () => {
  const mountPages = () => mountMenu({ items: PAGE_ITEMS as MenuStateJson.Entry[] });

  it('shows the choice rows with their value on the first level, the items of a page only on the page', () => {
    mountPages();

    expect(shown()).toEqual(['Abmelden', 'Theme System', 'Darstellung']);
    expect(screen.getByRole('menuitem', { name: /^Theme/ }).textContent).toBe('Theme System');
  });

  it('opens a page on a click with its way back first and the focus on the alternative in force, sending nothing', async () => {
    const sent = mountPages();

    await userEvent.click(screen.getByRole('menuitem', { name: /^Theme/ }));
    await settle();

    expect(shown()).toEqual(['Theme', 'Hell', 'System']);
    expect(screen.getAllByRole('menuitem')[0].querySelector('i.fa-chevron-left')).not.toBeNull();
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'System' }));
    expect(screen.getByRole('menuitem', { name: 'System' }).getAttribute('tabindex')).toBe('0');
    expect(screen.getByRole('menuitem', { name: 'Hell' }).getAttribute('tabindex')).toBe('-1');
    expect(sent).not.toHaveBeenCalled();
  });

  it('puts the focus on the first item of a page when none is in force, and a switch is none', async () => {
    mountMenu({ items: PAGE_ITEMS.map(item => item.id === '1:system' || item.id === '2:normal'
      ? { ...item, active: false } : item.id === '3:zebra' ? { ...item, active: true } : item) as MenuStateJson.Entry[] });

    await userEvent.click(screen.getByRole('menuitem', { name: /^Theme/ }));
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Hell' }));
    await userEvent.keyboard('{Escape}');
    await userEvent.click(screen.getByRole('menuitem', { name: 'Darstellung' }));
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Normal' }));
  });

  it('keeps the space of an icon in front of the rows opening a page when an item of the first level has an icon', () => {
    mountMenu({ items: PAGE_ITEMS.map(item => item.id === '0:logout' ? { ...item, icon: IMAGE_COPY } : item) as MenuStateJson.Entry[] });

    for (const name of [/^Theme/, 'Darstellung']) {
      expect(screen.getByRole('menuitem', { name }).querySelector('.MuiListItemIcon-root')).not.toBeNull();
    }
  });

  it('shows the icon of a row opening a page', () => {
    mountMenu({ items: PAGE_ITEMS.map(item => item.id === 'page:0' ? { ...item, icon: IMAGE_COPY } : item) as MenuStateJson.Entry[] });

    expect(screen.getByRole('menuitem', { name: /^Theme/ }).querySelector('.MuiListItemIcon-root i, .MuiListItemIcon-root img, .MuiListItemIcon-root svg')).not.toBeNull();
    expect(screen.getByRole('menuitem', { name: 'Darstellung' }).querySelector('.MuiListItemIcon-root')).toBeNull();
  });

  it('keeps no space of an icon in front of a row opening a page when no item of the first level has one', () => {
    mountPages();

    expect(screen.getByRole('menuitem', { name: /^Theme/ }).querySelector('.MuiListItemIcon-root')).toBeNull();
  });

  it('opens a page with the right arrow on its row, and only there', async () => {
    mountPages();
    await waitFor(() => expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Abmelden' })));

    await userEvent.keyboard('{ArrowRight}');
    expect(shown()).toEqual(['Abmelden', 'Theme System', 'Darstellung']);

    await userEvent.keyboard('{ArrowDown}{ArrowDown}{ArrowRight}');
    expect(shown()).toEqual(['Darstellung', 'Normal', 'Zebra']);
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Normal' }));
  });

  it('goes back on a click on the way back, with the left arrow and with Escape, to the row it came from', async () => {
    const sent = mountPages();
    const theme = () => screen.getByRole('menuitem', { name: /^Theme/ });

    await userEvent.click(theme());
    await userEvent.click(screen.getByRole('menuitem', { name: 'Theme' }));
    expect(shown()).toEqual(['Abmelden', 'Theme System', 'Darstellung']);
    expect(document.activeElement).toBe(theme());

    await userEvent.click(theme());
    await userEvent.keyboard('{ArrowLeft}');
    expect(shown()).toEqual(['Abmelden', 'Theme System', 'Darstellung']);
    expect(document.activeElement).toBe(theme());

    await userEvent.click(theme());
    await userEvent.keyboard('{Escape}');
    await settle();
    expect(shown()).toEqual(['Abmelden', 'Theme System', 'Darstellung']);
    expect(document.activeElement).toBe(theme());
    expect(sent).not.toHaveBeenCalled();

    // On the first level Escape closes.
    await userEvent.keyboard('{Escape}');
    await settle();
    expect(sent.mock.calls).toEqual([[CMD_CLOSE, {}]]);
  });

  it('roves over the way back and the items of the page only', async () => {
    mountPages();
    await userEvent.click(screen.getByRole('menuitem', { name: 'Darstellung' }));

    await userEvent.keyboard('{ArrowUp}');
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Darstellung' }));
    await userEvent.keyboard('{End}');
    expect(document.activeElement).toBe(screen.getByRole('menuitemcheckbox', { name: 'Zebra' }));
    await userEvent.keyboard('{ArrowDown}');
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Darstellung' }));
  });

  it('sends selectItem for an item of a page, and stays on the page when the server sends the items again', async () => {
    const sent = mountPages();
    await userEvent.click(screen.getByRole('menuitem', { name: 'Darstellung' }));

    await userEvent.click(screen.getByRole('menuitemcheckbox', { name: 'Zebra' }));
    await settle();
    expect(sent.mock.calls).toEqual([chosen('3:zebra')]);

    patchState({ items: PAGE_ITEMS.map(item => item.id === '3:zebra' ? { ...item, active: true } : item) });
    expect(shown()).toEqual(['Darstellung', 'Normal', 'Zebra']);
    expect(screen.getByRole('menuitemcheckbox', { name: 'Zebra' }).getAttribute('aria-checked')).toBe('true');
  });

  it('opens on the first level again after it was closed', async () => {
    mountPages();
    await userEvent.click(screen.getByRole('menuitem', { name: /^Theme/ }));

    patchState({ open: false });
    patchState({ open: true });

    expect(shown()).toEqual(['Abmelden', 'Theme System', 'Darstellung']);
  });

  it('never gets narrower from level to level, and grows when a level needs more', async () => {
    let width = 200;
    vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
      return { top: 0, bottom: 0, width: this.classList.contains('MuiPaper-root') ? width : 0 } as DOMRect;
    });
    mountPages();
    const surface = () => screen.getByRole('menu').parentElement!;
    expect(surface().style.minWidth).toBe('200px');

    width = 120;
    await userEvent.click(screen.getByRole('menuitem', { name: /^Theme/ }));
    expect(surface().style.minWidth).toBe('200px');

    width = 260;
    await userEvent.click(screen.getByRole('menuitem', { name: 'Theme' }));
    await userEvent.click(screen.getByRole('menuitem', { name: 'Darstellung' }));
    expect(surface().style.minWidth).toBe('260px');
  });
});

/** Stubs the preference of the operating system for a dark appearance, with the listeners of its change. */
function stubSystemDark(dark: boolean) {
  const listeners = new Set<() => void>();
  const list = {
    matches: dark,
    media: '(prefers-color-scheme: dark)',
    addEventListener: (_type: string, listener: () => void) => listeners.add(listener),
    removeEventListener: (_type: string, listener: () => void) => listeners.delete(listener),
  };
  vi.stubGlobal('matchMedia', (query: string) => (query.includes('prefers-color-scheme: dark') ? list : { matches: false }));
  return (next: boolean) => act(() => { list.matches = next; listeners.forEach(listener => listener()); });
}

describe('TLMenu identity as MUI Menu', () => {
  const HEAD: Entry[] = [{ type: 'identity', label: 'Giulia Ferrante', value: 'gferrante' }, { type: 'separator' }];
  const mountWithHead = (head: Entry[] = HEAD) => {
    registerPart('Avatar', MuiAvatarAdapter);
    return mountMenu({ items: [...head, ...ITEMS.filter(item => item.type !== 'header')] as MenuStateJson.Entry[] });
  };

  it('heads the menu with an avatar, the name and the login name, which are no item', () => {
    mountWithHead();

    const menu = screen.getByRole('menu');
    const head = screen.getByText('Giulia Ferrante').closest('li')!;
    expect(menu.firstElementChild).toBe(head);
    expect(head.getAttribute('role')).toBe('presentation');
    expect(head.querySelector('.MuiAvatar-root')!.textContent).toBe('GF');
    expect(head.querySelector('.MuiAvatar-root')!.getAttribute('aria-hidden')).toBe('true');
    expect(screen.getByText('gferrante')).not.toBeNull();
    expect(head.querySelector('[role="menuitem"], [tabindex]')).toBeNull();
    expect(shown()).toEqual(['Kopieren', 'Einfügen', 'Fett', 'Löschen']);
  });

  it('leaves out the second line without a login name', () => {
    mountWithHead([{ type: 'identity', label: 'root' }]);

    expect(screen.getByText('root').closest('li')!.querySelector('.MuiTypography-caption')).toBeNull();
  });

  it('takes no focus: the first item has it, and the arrows pass over the head', async () => {
    mountWithHead();
    await settle();

    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Kopieren' }));
    await userEvent.keyboard('{ArrowUp}');
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Löschen' }));
    await userEvent.keyboard('{ArrowDown}');
    expect(document.activeElement).toBe(screen.getByRole('menuitem', { name: 'Kopieren' }));
  });
});

describe('TLMenu tooltip as MUI Menu', () => {
  const REASON = 'Die Tabelle enthält keine Zeilen.';

  it('says why an item cannot be chosen, taking the pointer but no choice', () => {
    const sent = mountMenu({ items: [
      { type: 'item', id: 'copy', label: 'Kopieren' },
      { type: 'item', id: 'transfer', label: 'Werte übertragen', disabled: true, tooltip: REASON },
    ] as MenuStateJson.Entry[] });

    const item = screen.getByRole('menuitem', { name: 'Werte übertragen' });
    expect(item.getAttribute(TOOLTIP_ATTR)).toBe(`text:${REASON}`);
    expect(getComputedStyle(item).pointerEvents).toBe('auto');
    act(() => item.click());
    expect(sent).not.toHaveBeenCalled();
    expect(screen.getByRole('menuitem', { name: 'Kopieren' }).hasAttribute(TOOLTIP_ATTR)).toBe(false);
  });
});

describe('TLMenu opened by a command in another menu, as MUI Menu', () => {
  it('gives the focus to the button of that menu once it has closed', async () => {
    const other = document.createElement('div');
    other.innerHTML = '<button id="more"></button><div hidden><button id="add"></button></div>';
    other.lastElementChild!.setAttribute(MENU_TRIGGER_ATTR, 'more');
    document.body.append(other);
    try {
      mountMenu({ anchorId: 'add' });
      await settle();
      await userEvent.keyboard('{Escape}');
      patchState({ open: false });
      await settle();
      expect(document.activeElement!.id).toBe('more');
    } finally {
      other.remove();
    }
  });
});

describe('TLMenu as MUI Menu whose trigger leaves with its last command', () => {
  const BAR_ID = 'bar';

  const Bar: React.FC = () => <header id={BAR_ID} ref={useBarFocus(BAR_ID)} />;

  it('hands the focus to the bar around the trigger', async () => {
    render(<Bar />);
    mountMenu({ open: false });
    const bar = document.getElementById(BAR_ID)!;
    bar.appendChild(document.getElementById(ANCHOR_ID)!);
    patchState({ open: true });
    await settle();
    expect(document.activeElement?.closest('[role="menu"]')).not.toBeNull();

    document.getElementById(ANCHOR_ID)!.remove();
    patchState({ open: false, items: [] });

    await waitFor(() => expect(document.activeElement).toBe(bar));
  });
});

describe('TLMenu description as MUI Menu', () => {
  const SYSTEM: Entry[] = [{
    type: 'item', id: 'system', label: 'System', active: true, description: 'Follows the system · Light',
    descriptionDark: 'Follows the system · Dark',
  }, { type: 'item', id: 'light', label: 'Light' }];

  it('is the secondary line of the item, the light one while the operating system prefers light', () => {
    stubSystemDark(false);
    mountMenu({ items: SYSTEM as MenuStateJson.Entry[] });

    const system = screen.getByRole('menuitem', { name: /^System/ });
    expect(system.querySelector('.MuiListItemText-secondary')!.textContent).toBe('Follows the system · Light');
    expect(screen.getByRole('menuitem', { name: 'Light' }).querySelector('.MuiListItemText-secondary')).toBeNull();
  });

  it('is the dark one while the operating system prefers dark, and follows a change of the preference', () => {
    const prefer = stubSystemDark(true);
    mountMenu({ items: SYSTEM as MenuStateJson.Entry[] });

    const secondary = () => screen.getByRole('menuitem', { name: /^System/ }).querySelector('.MuiListItemText-secondary')!.textContent;
    expect(secondary()).toBe('Follows the system · Dark');
    prefer(false);
    expect(secondary()).toBe('Follows the system · Light');
  });
});
