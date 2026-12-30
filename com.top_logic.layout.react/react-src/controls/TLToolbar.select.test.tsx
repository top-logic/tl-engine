// A select in the shape of a button among the commands of a toolbar, shown as an entry of a menu: the "Add" of a
// table of references in the overflow menu of its title bar.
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
import { register, registerPart } from 'tl-react-bridge';
import TLToolbar from './TLToolbar';
import TLButton from './TLButton';
import TLDropdownSelect from './TLDropdownSelect';
import ButtonPart from './button/ButtonPart';
import ChipPart from './chip/ChipPart';
import DividerPart from './divider/DividerPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import ProgressBarPart from './progress/ProgressBarPart';
import TextInputPart from './form/TextInputPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'commands';
const SELECT_ID = 'add';
const BUTTON_ID = 'remove';

const OPTIONS = [{ value: 'a', label: 'Alpha' }, { value: 'b', label: 'Beta' }];

/** The left edge of the button opening the menu, in px. */
const TRIGGER_LEFT = 200;

const originalRect = Element.prototype.getBoundingClientRect;
const originalRects = Element.prototype.getClientRects;

/** The commands the select sent. */
let sent: { command: string; args: Record<string, unknown> }[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  Element.prototype.scrollIntoView = () => {};
  // jsdom lays nothing out: an element has a box unless it is hidden, the trigger one of its own.
  Element.prototype.getClientRects = function (this: Element) {
    return (this.closest('[hidden]') === null ? [this.getBoundingClientRect()] : []) as unknown as DOMRectList;
  };
  Element.prototype.getBoundingClientRect = function (this: Element) {
    const left = this === menuTrigger() ? TRIGGER_LEFT : 0;
    return { x: left, y: 0, top: 0, left, right: left, bottom: 0, width: 0, height: 0, toJSON: () => ({}) } as DOMRect;
  };
  // The room a surface is placed in.
  Object.defineProperty(document.documentElement, 'clientWidth', { configurable: true, value: 1024 });
  Object.defineProperty(document.documentElement, 'clientHeight', { configurable: true, value: 900 });
  registerPart('Button', ButtonPart);
  registerPart('Chip', ChipPart);
  registerPart('Divider', DividerPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('ProgressBar', ProgressBarPart);
  registerPart('TextInput', TextInputPart);
  register('TLButton', TLButton);
  register('TLDropdownSelect', TLDropdownSelect);
  register('TLToolbar', TLToolbar);
});

afterAll(() => {
  Element.prototype.getBoundingClientRect = originalRect;
  Element.prototype.getClientRects = originalRects;
});

afterEach(async () => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  document.body.replaceChildren();
  vi.unstubAllGlobals();
  await settle();
});

/** Waits until what was deferred has happened. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Mounts a toolbar with a menu holding the select, in the given state, and a button. */
function mountMenu(state: Record<string, unknown> = {}): void {
  sent = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === SELECT_ID) {
      sent.push({ command: body.command, args: body.arguments });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  const items = [
    { controlId: SELECT_ID, module: 'TLDropdownSelect', state: {
      display: 'button', label: 'Add', buttonLabelShown: true, multiSelect: true, value: [], optionsLoaded: true,
      options: OPTIONS, ...state,
    } },
    { controlId: BUTTON_ID, module: 'TLButton', state: { label: 'Remove' } },
  ];
  const groups = [{ name: 'rows', display: 'menu', icon: 'css:bi bi-three-dots', items }];
  act(() => mount(ROOT_ID, 'TLToolbar', { overflow: 'trailing', groups }, 'w', '/ctx'));
}

const byId = (id: string) => document.getElementById(id)!;
function menuTrigger(): HTMLElement | null {
  return document.querySelector<HTMLElement>('.tl-toolbar button[aria-haspopup="menu"]');
}
const menu = () => document.querySelector<HTMLElement>('.tl-menu')!;
const popup = () => document.querySelector<HTMLElement>('.tl-select__popup');
const search = () => document.querySelector<HTMLInputElement>('.tl-select__search-group input');

/** Opens the menu and chooses the select in it. */
async function openList(): Promise<void> {
  act(() => menuTrigger()!.click());
  expect(menu().hidden).toBe(false);
  act(() => byId(SELECT_ID).click());
  await settle();
}

/** Presses the key on the element having the focus. */
function key(name: string): void {
  act(() => {
    document.activeElement!.dispatchEvent(new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true }));
  });
}

describe('a select drawn as a button in a menu of the toolbar', () => {
  it('closes the menu and opens its list at the button of the menu, the search focused', async () => {
    mountMenu();
    await openList();

    expect(menu().hidden).toBe(true);
    expect(popup()).not.toBeNull();
    expect(popup()!.style.transform).toContain(`translate(${TRIGGER_LEFT}px`);
    expect(document.activeElement).toBe(search());
  });

  it('takes the chosen option and gives the focus to the button of the menu', async () => {
    mountMenu();
    await openList();
    act(() => document.querySelectorAll<HTMLElement>('.tl-select__list [role="option"]')[1].click());
    await settle();

    expect(sent).toEqual([{ command: 'valueChanged', args: { value: ['b'] } }]);
    expect(popup()).toBeNull();
    expect(document.activeElement).toBe(menuTrigger());
  });

  it('gives the focus to the button of the menu when Escape closes the list', async () => {
    mountMenu();
    await openList();
    key('Escape');
    await settle();

    expect(popup()).toBeNull();
    expect(document.activeElement).toBe(menuTrigger());
  });

  it('closes the list with Escape while its options are still loading', async () => {
    mountMenu({ optionsLoaded: false, options: [] });
    await openList();
    expect(popup()).not.toBeNull();
    key('Escape');
    await settle();

    expect(popup()).toBeNull();
  });

  it('leaves the arrow keys on its entry to the menu', () => {
    mountMenu();
    act(() => menuTrigger()!.click());
    expect(document.activeElement).toBe(byId(SELECT_ID));
    key('ArrowDown');

    expect(popup()).toBeNull();
    expect(document.activeElement).toBe(byId(BUTTON_ID));
  });

  it('has its search field also where the field asks for none, the hidden entry taking no key', async () => {
    mountMenu({ noFilter: true });
    await openList();

    expect(search()).not.toBeNull();
    expect(document.activeElement).toBe(search());
  });
});
