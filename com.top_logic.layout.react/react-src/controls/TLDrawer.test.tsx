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
import { React, register, registerPart, TLChild, KeyboardScopeProvider, EscapeToClose, useFocusTrap } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLDrawer, { DrawerFocusFallbackContext } from './TLDrawer';
import TLButton from './TLButton';
import TLToolbar from './TLToolbar';
import ButtonPart from './button/ButtonPart';
import DividerPart from './divider/DividerPart';
import MenuTriggerPart from './button/MenuTriggerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const HOST_ID = 'host';
const DRAWER_ID = 'drawer';

/** The commands the drawer sent. */
let sent: string[] = [];

/** Content with a field and a button, so that the focus has somewhere to go. */
const Content: React.FC<TLCellProps> = ({ controlId }) => (
  <div id={controlId}>
    <input type="search" className="content-search" />
    <button type="button" className="content-button">Go</button>
  </div>
);

/** The IDs of the buttons that were pressed. */
let clicked: string[] = [];

/** The drawer the host renders, set per test. */
let drawerControl: Record<string, unknown> = {};

/** A host rendering the drawer beside a button outside of it, the opener. */
const Host: React.FC<TLCellProps> = () => (
  <div>
    <button type="button" className="opener">Open</button>
    <TLChild control={drawerControl} />
  </div>
);

/** A list with a button of its own for the command of the drawer, and the drawer over it. */
const ListHost: React.FC<TLCellProps> = () => {
  const listRef = React.useRef<HTMLDivElement>(null);
  return (
    <div>
      <div ref={listRef} className="list" tabIndex={-1}>
        <button type="button" className="opener">Row</button>
        <TLChild control={command('delete-in-list')} />
      </div>
      <DrawerFocusFallbackContext.Provider value={() => listRef.current}>
        <TLChild control={drawerControl} />
      </DrawerFocusFallbackContext.Provider>
    </div>
  );
};

/** A modal question. */
const Question: React.FC = () => {
  const ref = React.useRef<HTMLDivElement>(null);
  useFocusTrap(true, ref, 'container');
  return <div ref={ref}><button type="button">Yes</button></div>;
};

/** The control of a button deleting the shown object. */
function command(controlId: string, state: Record<string, unknown> = {}): Record<string, unknown> {
  return { controlId, module: 'TLButton', state: { label: 'Delete', keyGesture: 'Ctrl+D', ...state } };
}

/** The toolbar the server puts into the header of an open drawer. */
function toolbar(state: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    controlId: 'commands',
    module: 'TLToolbar',
    state: { overflow: 'trailing', groups: [{ name: 'g', display: 'inline', items: [command('delete', state)] }] },
  };
}

/** A toolbar whose commands are in a menu. */
function menuToolbar(): Record<string, unknown> {
  return {
    controlId: 'commands',
    module: 'TLToolbar',
    state: { groups: [{ name: 'More', display: 'menu', items: [command('delete'), command('copy')] }] },
  };
}

/** Presses the mouse button on the element; the trigger of a menu prevents that the press focuses it. */
function pressDown(element: HTMLElement): void {
  act(() => {
    element.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
  });
}

/** How often the Escape of the frame around the drawer closed that frame. */
let frameClosed = 0;

/**
 * A frame around the drawer that closes itself on Escape, as a dock does: a keyboard scope of its
 * own binding Escape.
 */
const Frame: React.FC<TLCellProps> = () => (
  <KeyboardScopeProvider>
    <EscapeToClose onClose={() => { frameClosed++; }} />
    <button type="button" className="opener">Open</button>
    <TLChild control={drawerControl} />
  </KeyboardScopeProvider>
);

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  registerPart('Divider', DividerPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  register('TLButton', TLButton);
  register('TLToolbar', TLToolbar);
  register('TLDrawer', TLDrawer);
  register('TestContent', Content);
  register('TestHost', Host);
  register('TestFrame', Frame);
  register('TestListHost', ListHost);
  register('TestQuestion', Question);
});

afterEach(() => {
  act(() => unmount(HOST_ID));
  findMountPoint(HOST_ID)?.remove();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
  document.body.replaceChildren();
});

/** Mounts a container-anchored drawer into a host, closed unless the given state says otherwise. */
function mountDrawer(modal: boolean, host = 'TestHost', state: Record<string, unknown> = {}): void {
  sent = [];
  clicked = [];
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === DRAWER_ID) {
      sent.push(body.command);
    } else if (body.command === 'click') {
      clicked.push(body.controlId);
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  drawerControl = {
    controlId: DRAWER_ID,
    module: 'TLDrawer',
    state: {
      open: false, position: 'left', size: 'narrow', anchor: 'container', modal,
      child: { controlId: 'content', module: 'TestContent', state: {} }, ...state,
    },
  };
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, HOST_ID);
  document.body.appendChild(element);
  act(() => mount(HOST_ID, host, {}, 'w', '/ctx'));
}

/** The server opens or closes the drawer. */
function setOpen(open: boolean): void {
  act(() => updates.get(DRAWER_ID)!({ open }));
}

function aside(): HTMLElement {
  return document.getElementById(DRAWER_ID)!;
}

function scrim(): HTMLElement | null {
  return document.querySelector<HTMLElement>('.tl-drawer__scrim');
}

function opener(): HTMLButtonElement {
  return document.querySelector<HTMLButtonElement>('.opener')!;
}

function key(element: Element, name: string): void {
  act(() => {
    element.dispatchEvent(new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true }));
  });
}

describe('a modal drawer', () => {
  it('puts a scrim before itself, is a dialog and takes the focus in', () => {
    mountDrawer(true);
    opener().focus();
    setOpen(true);

    expect(scrim()).not.toBeNull();
    expect(scrim()!.nextElementSibling).toBe(aside());
    expect(scrim()!.classList.contains('tl-drawer__scrim--viewport')).toBe(false);
    expect(aside().getAttribute('role')).toBe('dialog');
    expect(aside().getAttribute('aria-modal')).toBe('true');
    expect(aside().contains(document.activeElement)).toBe(true);
  });

  it('keeps the focus inside while it is open', () => {
    mountDrawer(true);
    setOpen(true);

    act(() => opener().focus());
    expect(aside().contains(document.activeElement)).toBe(true);
  });

  it('asks to close on a click on the scrim and on Escape', async () => {
    mountDrawer(true);
    setOpen(true);

    act(() => scrim()!.click());
    key(aside().querySelector('.content-button')!, 'Escape');
    await vi.waitFor(() => expect(sent).toEqual(['close', 'close']));
  });

  it('leaves Escape to a search field that still has text', async () => {
    mountDrawer(true);
    setOpen(true);
    const search = aside().querySelector<HTMLInputElement>('.content-search')!;
    search.value = 'abc';
    act(() => search.focus());

    key(search, 'Escape');
    search.value = '';
    key(search, 'Escape');
    await vi.waitFor(() => expect(sent).toEqual(['close']));
  });

  it('gives the focus back to the opener when it closes, and drops the scrim', () => {
    mountDrawer(true);
    opener().focus();
    setOpen(true);
    expect(document.activeElement).not.toBe(opener());

    setOpen(false);
    expect(scrim()).toBeNull();
    expect(document.activeElement).toBe(opener());
  });

  it('keeps the drawer element mounted when it opens', () => {
    mountDrawer(true);
    const closed = aside();
    setOpen(true);
    expect(aside()).toBe(closed);
  });
});

describe('a drawer that is not modal', () => {
  it('has no scrim, is no dialog and lets the focus leave', () => {
    mountDrawer(false);
    setOpen(true);

    expect(scrim()).toBeNull();
    expect(aside().getAttribute('role')).toBeNull();
    act(() => opener().focus());
    expect(document.activeElement).toBe(opener());
  });
});

describe('a modal drawer in a frame that closes on Escape', () => {
  it('takes Escape itself while it is open, and leaves the frame open', async () => {
    frameClosed = 0;
    mountDrawer(true, 'TestFrame');
    setOpen(true);

    key(aside().querySelector('.content-button')!, 'Escape');
    await vi.waitFor(() => expect(sent).toEqual(['close']));
    expect(frameClosed).toBe(0);
  });

  it('leaves Escape to the frame while it is closed', () => {
    frameClosed = 0;
    mountDrawer(true, 'TestFrame');
    opener().focus();

    key(opener(), 'Escape');
    expect(frameClosed).toBe(1);
    expect(sent).toEqual([]);
  });
});

/** Waits until the DOM observer of the bridge and the hand-overs of the focus have run. */
async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await act(async () => { await new Promise<void>(resolve => setTimeout(resolve, 0)); });
  }
}

describe('the commands in the header of a drawer', () => {
  const update = (state: Record<string, unknown>) => act(() => updates.get(DRAWER_ID)!(state));
  const titlebar = () => aside().querySelector<HTMLElement>('.tl-titlebar')!;
  const deleteButton = () => titlebar().querySelector<HTMLButtonElement>('.tl-titlebar__actions button')!;
  const classes = () => [...titlebar().children].map(child => child.classList[0]);

  it('stand between the title and the close button', () => {
    mountDrawer(false);
    update({ open: true, title: 'Ticket', toolbar: toolbar() });

    expect(classes()).toEqual(['tl-titlebar__title', 'tl-titlebar__actions', 'tl-button']);
    expect(titlebar().querySelector('.tl-titlebar__actions')!.textContent).toBe('Delete');
  });

  it('leave the header as it is when there are none', () => {
    mountDrawer(false);
    update({ open: true, title: 'Ticket', toolbar: null });
    expect(classes()).toEqual(['tl-titlebar__title', 'tl-button']);

    update({ title: null });
    expect(aside().querySelector('.tl-titlebar')).toBeNull();
  });

  it('take no room while all of them are hidden for the shown object', () => {
    mountDrawer(false);
    update({ open: true, title: 'Ticket', toolbar: toolbar({ hidden: true }) });
    expect(titlebar().querySelector('.tl-titlebar__actions')!.childNodes).toHaveLength(0);
  });

  it('are not reachable while the drawer is closed, neither by pointer nor by key', async () => {
    mountDrawer(false);
    update({ open: false, title: 'Ticket', toolbar: toolbar() });
    expect(document.getElementById('delete')).toBeNull();

    act(() => {
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'd', ctrlKey: true, bubbles: true, cancelable: true }));
    });
    await settle();
    expect(clicked).toEqual([]);
  });

  it('run once by their key, although the list beside the drawer has a button with the same key', async () => {
    mountDrawer(false, 'TestListHost');
    update({ open: true, title: 'Ticket', toolbar: toolbar() });
    expect(document.getElementById('delete-in-list')).not.toBeNull();

    act(() => {
      opener().dispatchEvent(new KeyboardEvent('keydown', { key: 'd', ctrlKey: true, bubbles: true, cancelable: true }));
    });
    await settle();
    expect(clicked).toHaveLength(1);
  });

  it('do not take the focus when the drawer opens: the close button does', () => {
    // jsdom lays nothing out, and an element without a box takes no focus.
    vi.spyOn(HTMLElement.prototype, 'getClientRects').mockReturnValue([{}] as unknown as DOMRectList);
    mountDrawer(false);
    update({ open: true, title: 'Ticket', toolbar: toolbar() });

    expect(document.activeElement).toBe(titlebar().lastElementChild);
  });

  it('give the focus back to the list when they close the drawer', () => {
    mountDrawer(false, 'TestListHost');
    opener().focus();
    update({ open: true, title: 'Ticket', toolbar: toolbar() });
    act(() => deleteButton().focus());

    update({ open: false, toolbar: null });
    expect(document.activeElement).toBe(opener());
  });

  it('keep the focus at the toolbar when one disables itself, and give it back to the list when one closes the drawer', async () => {
    mountDrawer(false, 'TestListHost');
    opener().focus();
    update({ open: true, title: 'Ticket', toolbar: toolbar() });
    act(() => deleteButton().focus());

    act(() => updates.get('delete')!({ disabled: true }));
    await act(settle);
    expect(document.activeElement).toBe(document.getElementById('commands'));

    update({ open: false, toolbar: null });
    await act(settle);
    expect(document.activeElement).toBe(opener());
  });

  it('give the focus to the list when the row the drawer was opened from is deleted', () => {
    mountDrawer(false, 'TestListHost');
    const row = document.querySelector('.list')!.appendChild(document.createElement('button'));
    row.focus();
    update({ open: true, title: 'Ticket', toolbar: toolbar() });
    act(() => deleteButton().focus());

    row.remove();
    update({ open: false, toolbar: null });
    expect(document.activeElement).toBe(document.querySelector('.list'));
  });

  it('give the focus to the list when the page was shown with the drawer open', () => {
    const navigation = document.body.appendChild(document.createElement('button'));
    navigation.focus();
    mountDrawer(false, 'TestListHost', { open: true, title: 'Ticket' });
    expect(aside().contains(document.activeElement)).toBe(true);

    update({ open: false });
    expect(document.activeElement).toBe(document.querySelector('.list'));

    act(() => opener().focus());
    update({ open: true });
    update({ open: false });
    expect(document.activeElement).toBe(opener());
  });

  it.each([
    ['first', true],
    ['last', false],
  ])('give the focus back to the list when the question about unsaved changes closes %s', async (_name, isQuestionFirst) => {
    // jsdom focuses inert elements, a browser does not.
    const focusElement = HTMLElement.prototype.focus;
    vi.spyOn(HTMLElement.prototype, 'focus').mockImplementation(function (this: HTMLElement, options) {
      if (!this.closest('[inert]')) focusElement.call(this, options);
    });
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, 'question');
    const ask = () => act(() => mount('question', 'TestQuestion', {}, 'w', '/ctx'));
    const answer = () => act(() => unmount('question'));
    mountDrawer(false, 'TestListHost');
    document.body.appendChild(element);
    opener().focus();
    update({ open: true, title: 'Ticket' });
    const close = titlebar().lastElementChild as HTMLElement;
    act(() => close.focus());
    ask();
    answer();
    await settle();
    expect(document.activeElement).toBe(close);

    element.setAttribute(MOUNT_ATTRIBUTE, 'question');
    ask();
    if (isQuestionFirst) {
      answer();
      update({ open: false });
    } else {
      update({ open: false });
      answer();
    }
    await settle();
    expect(document.activeElement).toBe(opener());
  });

  it('take the focus on a press from the close button, which only has it since the drawer opened', () => {
    mountDrawer(false);
    update({ open: true, title: 'Ticket', toolbar: menuToolbar() });
    const trigger = titlebar().querySelector<HTMLElement>('.tl-titlebar__actions [aria-haspopup]')!;
    act(() => (titlebar().lastElementChild as HTMLElement).focus());
    pressDown(trigger);
    expect(document.activeElement).toBe(trigger);

    const field = document.querySelector<HTMLElement>('.content-search')!;
    act(() => field.focus());
    pressDown(trigger);
    expect(document.activeElement).toBe(field);
  });

  it.each([
    ['the button of the command, which is gone', () => deleteButton()],
    ['the close button of the closed drawer', () => titlebar().lastElementChild as HTMLElement],
  ])('give the focus back to the list after a question asked from %s', async (_name, asking) => {
    mountDrawer(false, 'TestListHost');
    opener().focus();
    update({ open: true, title: 'Ticket', toolbar: toolbar() });
    act(() => asking().focus());
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, 'question');
    document.body.appendChild(element);
    act(() => mount('question', 'TestQuestion', {}, 'w', '/ctx'));

    update({ open: false, toolbar: null });
    expect(element.contains(document.activeElement)).toBe(true);

    act(() => unmount('question'));
    element.remove();
    await settle();
    expect(document.activeElement).toBe(opener());
  });
});
