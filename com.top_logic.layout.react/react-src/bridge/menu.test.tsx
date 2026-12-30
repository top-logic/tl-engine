import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { Menu, MenuHeader, MenuItem, useMenuPages } from './menu';
import { registerPart } from './parts';
import { ButtonDefaults, useButtonDefaults } from './button-defaults';
import { initKeyboardDispatcher } from './keyboard-dispatcher';
import { initFocusTrap } from './focus-trap';
import { initOutsidePress } from './outside-press';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** What the menu stands at: the trigger button or a point (a context menu). */
type AnchorKind = 'trigger' | 'point';

let container: HTMLDivElement;
let root: Root;
let closes: number;
let setOpen: (open: boolean) => void = () => {};
let originalGetClientRects: typeof Element.prototype.getClientRects;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The menu is in the shell of every floating surface (usePopupSurface), which takes Escape through the keyboard
  // dispatcher.
  initKeyboardDispatcher();
  initFocusTrap();
  initOutsidePress();
  // The way back of a page stands above a separator.
  registerPart('Divider', () => <hr className="tl-divider" />);
  // jsdom lays nothing out; the menu only roves over and focuses entries that are rendered.
  originalGetClientRects = Element.prototype.getClientRects;
  Element.prototype.getClientRects = function () {
    return [{}] as unknown as DOMRectList;
  };
});

afterAll(() => {
  Element.prototype.getClientRects = originalGetClientRects;
});

beforeEach(() => {
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
  closes = 0;
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

/** A trigger button, a field the focus is in before opening, and the menu. */
const Harness: React.FC<{ anchorKind: AnchorKind; disabled: boolean }> = ({ anchorKind, disabled }) => {
  const [open, setOpenState] = React.useState(false);
  const [trigger, setTrigger] = React.useState<HTMLButtonElement | null>(null);
  setOpen = setOpenState;
  const close = () => {
    closes++;
    setOpenState(false);
  };
  return (
    <>
      <button type="button" id="trigger" ref={setTrigger}>Menu</button>
      <input id="origin" />
      <Menu open={open} anchor={anchorKind === 'trigger' ? trigger : { x: 10, y: 10 }} onClose={close}>
        <MenuItem id="first" label="First" disabled={disabled} onSelect={close} />
        <MenuItem id="second" label="Second" disabled={disabled} onSelect={close} />
      </Menu>
    </>
  );
};

function byId(id: string): HTMLElement {
  return document.getElementById(id)!;
}

/** Renders the harness, focuses the origin field, and opens the menu. */
function openMenu(anchorKind: AnchorKind, disabled = false): void {
  act(() => root.render(<Harness anchorKind={anchorKind} disabled={disabled} />));
  byId('origin').focus();
  act(() => setOpen(true));
}

function pressEscape(): void {
  const target = document.activeElement as HTMLElement;
  act(() => {
    target.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
  });
}

function menuOpen(): boolean {
  return document.querySelector('[role="menu"]') !== null;
}

describe('Menu', () => {
  it('moves the focus into the menu when it opens', () => {
    openMenu('trigger');
    expect(document.activeElement).toBe(byId('first'));
  });

  it('closes with Escape when all entries are disabled', () => {
    openMenu('trigger', true);
    expect(menuOpen()).toBe(true);
    expect(document.querySelector('[role="menu"]')!.contains(document.activeElement)).toBe(true);
    pressEscape();
    expect(closes).toBe(1);
    expect(menuOpen()).toBe(false);
  });

  it('gives the focus to the trigger when closed with Escape', () => {
    openMenu('trigger');
    pressEscape();
    expect(menuOpen()).toBe(false);
    expect(document.activeElement).toBe(byId('trigger'));
  });

  it('gives the focus to the trigger when closed with Escape although all entries are disabled', () => {
    openMenu('trigger', true);
    pressEscape();
    expect(document.activeElement).toBe(byId('trigger'));
  });

  it('gives the focus back to where it was when an entry is chosen', () => {
    openMenu('trigger');
    act(() => byId('first').click());
    expect(menuOpen()).toBe(false);
    expect(document.activeElement).toBe(byId('origin'));
  });

  it('gives the focus back to where it was when closed from outside', () => {
    openMenu('trigger');
    act(() => setOpen(false));
    expect(document.activeElement).toBe(byId('origin'));
  });

  it('gives the focus back to where it was after a close without Escape following one with Escape', () => {
    openMenu('trigger');
    pressEscape();
    byId('origin').focus();
    act(() => setOpen(true));
    act(() => setOpen(false));
    expect(document.activeElement).toBe(byId('origin'));
  });

  it('gives the focus back to where it was when a menu at a point is closed with Escape', () => {
    openMenu('point');
    expect(document.activeElement).toBe(byId('first'));
    pressEscape();
    expect(menuOpen()).toBe(false);
    expect(document.activeElement).toBe(byId('origin'));
  });
});

describe('MenuItem', () => {
  it('draws an entry with `checked` as a switch, on or off, without the mark of a choice', () => {
    act(() => root.render(
      <>
        <MenuItem id="on" label="On" checked onSelect={() => {}} />
        <MenuItem id="off" label="Off" checked={false} onSelect={() => {}} />
      </>));

    const on = byId('on');
    expect(on.getAttribute('role')).toBe('menuitemcheckbox');
    expect(on.getAttribute('aria-checked')).toBe('true');
    expect(on.getAttribute('aria-current')).toBeNull();
    expect(on.classList).toContain('tl-menu__item--check');
    expect(on.classList).toContain('tl-type-body');
    const mark = on.lastElementChild!;
    expect(mark.className).toBe('tl-checkbox tl-checkbox--switch');
    expect(mark.getAttribute('aria-hidden')).toBe('true');
    expect(byId('off').getAttribute('aria-checked')).toBe('false');
  });

  it('leaves an entry without `checked` an ordinary item', () => {
    act(() => root.render(<MenuItem id="plain" label="Plain" current onSelect={() => {}} />));

    const plain = byId('plain');
    expect(plain.getAttribute('role')).toBe('menuitem');
    expect(plain.hasAttribute('aria-checked')).toBe(false);
    expect(plain.getAttribute('aria-current')).toBe('true');
    expect(plain.classList).not.toContain('tl-menu__item--check');
    expect(plain.querySelector('.tl-checkbox')).toBeNull();
  });
});

/** The ID of the page with the models, whose second entry is in force. */
const PAGE_MODEL = 'model';

/** The ID of the page with the levels of detail, where nothing is in force. */
const PAGE_LEVEL = 'level';

/** A menu with a command and two rows opening a page. */
const PagesHarness: React.FC = () => {
  const [open, setOpenState] = React.useState(false);
  setOpen = setOpenState;
  const close = () => {
    closes++;
    setOpenState(false);
  };
  const pages = useMenuPages({ open, id: 'pages' });
  const entries = pages.page === PAGE_MODEL ? <>
    <MenuHeader label="Models" />
    <MenuItem id="a" label="A" description="model-a" onSelect={() => {}} />
    <MenuItem id="b" label="B" description="model-b" current onSelect={() => {}} />
  </> : pages.page === PAGE_LEVEL ? <>
    <MenuItem id="x" label="X" onSelect={() => {}} />
    <MenuItem id="y" label="Y" onSelect={() => {}} />
  </> : <>
    <MenuItem id="command" label="Command" onSelect={close} />
    <MenuItem {...pages.rowProps(PAGE_MODEL)} label="Model" />
    <MenuItem {...pages.rowProps(PAGE_LEVEL)} label="Level" />
  </>;
  return (
    <>
      <button type="button" id="trigger">Menu</button>
      <Menu open={open} anchor={{ x: 10, y: 10 }} onClose={close} {...pages.menuProps}>
        {pages.level(entries, pages.page === PAGE_MODEL ? 'Model' : 'Level')}
      </Menu>
    </>
  );
};

function openPagesMenu(): void {
  act(() => root.render(<PagesHarness />));
  byId('trigger').focus();
  act(() => setOpen(true));
}

function press(key: string): void {
  const target = document.activeElement as HTMLElement;
  act(() => {
    target.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
  });
}

/** The way back of the page shown. */
function wayBack(): HTMLElement {
  return document.querySelector<HTMLElement>('.tl-menu__item--back')!;
}

describe('useMenuPages', () => {
  it('marks a row opening a page and gives it the ID derived from the menu', () => {
    openPagesMenu();
    const row = byId('pages-' + PAGE_MODEL);
    expect(row.classList).toContain('tl-menu__item--nav');
    expect(row.getAttribute('role')).toBe('menuitem');
  });

  it('gives the focus to the entry in force when a page opens by a click', () => {
    openPagesMenu();
    act(() => byId('pages-' + PAGE_MODEL).click());
    expect(wayBack()).not.toBeNull();
    expect(document.activeElement).toBe(byId('b'));
    expect(byId('b').getAttribute('tabindex')).toBe('0');
  });

  it('gives the focus to the first entry, not the way back, when a page without an entry in force opens with ArrowRight', () => {
    openPagesMenu();
    byId('pages-' + PAGE_LEVEL).focus();
    press('ArrowRight');
    expect(document.activeElement).toBe(byId('x'));
  });

  it('leaves ArrowRight on an entry that opens no page to the menu', () => {
    openPagesMenu();
    expect(document.activeElement).toBe(byId('command'));
    press('ArrowRight');
    expect(wayBack()).toBeNull();
    expect(document.activeElement).toBe(byId('command'));
  });

  it('roves over the entries of the page shown, the way back included', () => {
    openPagesMenu();
    act(() => byId('pages-' + PAGE_LEVEL).click());
    press('ArrowDown');
    expect(document.activeElement).toBe(byId('y'));
    press('ArrowDown');
    expect(document.activeElement).toBe(wayBack());
  });

  it('gives the focus to the row of the page when going back by the way back', () => {
    openPagesMenu();
    act(() => byId('pages-' + PAGE_MODEL).click());
    act(() => wayBack().click());
    expect(wayBack()).toBeNull();
    expect(document.activeElement).toBe(byId('pages-' + PAGE_MODEL));
    expect(document.querySelector('.tl-menu__page')!.getAttribute('data-tl-state')).toBe('backward');
  });

  it('goes back with ArrowLeft, the focus on the row of the page', () => {
    openPagesMenu();
    byId('pages-' + PAGE_LEVEL).focus();
    press('ArrowRight');
    press('ArrowLeft');
    expect(wayBack()).toBeNull();
    expect(document.activeElement).toBe(byId('pages-' + PAGE_LEVEL));
  });

  it('goes back with Escape on a page and leaves the menu open', () => {
    openPagesMenu();
    act(() => byId('pages-' + PAGE_MODEL).click());
    press('Escape');
    expect(menuOpen()).toBe(true);
    expect(closes).toBe(0);
    expect(document.activeElement).toBe(byId('pages-' + PAGE_MODEL));
  });

  it('closes with Escape on the first level, the focus on the trigger', () => {
    openPagesMenu();
    press('Escape');
    expect(menuOpen()).toBe(false);
    expect(closes).toBe(1);
    expect(document.activeElement).toBe(byId('trigger'));
  });

  it('opens on the first level again after it was closed on a page', () => {
    openPagesMenu();
    act(() => byId('pages-' + PAGE_MODEL).click());
    act(() => setOpen(false));
    act(() => setOpen(true));
    expect(wayBack()).toBeNull();
    expect(document.activeElement).toBe(byId('command'));
  });
});

describe('an open menu whose entries change', () => {
  const show = (...ids: string[]) => act(() => root.render(
    <Menu open anchor={{ x: 0, y: 0 }} onClose={() => {}}>
      {ids.map(id => <MenuItem key={id} id={id} label={id} onSelect={() => {}} />)}
    </Menu>,
  ));

  it('hands the focus of a vanished entry to the first one left', () => {
    show('a', 'b', 'c');
    act(() => byId('a').focus());
    show('b', 'c');
    expect(document.activeElement).toBe(byId('b'));
    expect(byId('b').tabIndex).toBe(0);
  });

  it('leaves the focus where it is when another entry vanishes', () => {
    show('a', 'b', 'c');
    act(() => byId('c').focus());
    show('b', 'c');
    expect(document.activeElement).toBe(byId('c'));
  });
});

describe('MenuItem description', () => {
  it('stands as a second line below the label', () => {
    act(() => root.render(<MenuItem id="described" label="Model" description="model-id" onSelect={() => {}} />));

    const item = byId('described');
    const text = item.querySelector('.tl-menu__text')!;
    const description = text.lastElementChild!;
    expect(text.innerHTML).toBe('<span class="tl-menu__label">Model</span>'
      + `<span class="tl-menu__description tl-type-label" id="${description.id}" aria-hidden="true">model-id</span>`);
    // The description describes the entry and is no part of its name.
    expect(item.getAttribute('aria-describedby')).toBe(description.id);
  });

  it('is absent from an entry without one, whose label stands alone', () => {
    act(() => root.render(<MenuItem id="plain" label="Plain" onSelect={() => {}} />));

    expect(byId('plain').innerHTML).toBe('<span class="tl-menu__label">Plain</span>');
    expect(byId('plain').hasAttribute('aria-describedby')).toBe(false);
  });
});

describe('a menu opened from a compact toolbar in a table row', () => {
  it('leaves the look of its buttons to itself', () => {
    let seen: ReturnType<typeof useButtonDefaults> | undefined;
    const Probe = () => {
      seen = useButtonDefaults();
      return null;
    };

    act(() => root.render(
      <ButtonDefaults small iconOnly>
        <Menu open anchor={{ x: 0, y: 0 }} onClose={() => {}}><Probe /></Menu>
      </ButtonDefaults>,
    ));

    expect(seen).toMatchObject({ small: false, iconOnly: false });
  });
});
