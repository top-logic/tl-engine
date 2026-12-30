import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listeners of the state updates of the mounted controls, by control ID. */
const updates = new Map<string, Set<(patch: Record<string, unknown>) => void>>();

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (patch: Record<string, unknown>) => void) => {
    updates.set(controlId, (updates.get(controlId) ?? new Set()).add(listener));
  },
  unsubscribe: (controlId: string, listener: (patch: Record<string, unknown>) => void) => {
    updates.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, registerPart, TLChild, useFocusTrap, useTLState } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLToolbar from './TLToolbar';
import TLAccordion from './TLAccordion';
import TLAppBar from './TLAppBar';
import TLButton from './TLButton';
import TLMenu from './TLMenu';
import TLPanel from './TLPanel';
import TLWindow from './TLWindow';
import ButtonPart from './button/ButtonPart';
import CardPart from './card/CardPart';
import DividerPart from './divider/DividerPart';
import MenuTriggerPart from './button/MenuTriggerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';
const TOOLBAR_ID = 'commands';
const BAR_ID = 'bar';
const MENU_ID = 'menu';

/** The content of a window. */
const CONTENT = { controlId: 'content', module: 'TLButton', state: { label: 'content' } };

/** A page with a toolbar over a field, and a modal question while there is one. */
const Page: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  return (
    <div id={controlId}>
      <TLChild control={state.toolbar} />
      <input className="test-field" />
      {state.question === true && <Question />}
    </div>
  );
};

/** An application shell: its app bar, and the menu opened from it. */
const Shell: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  return (
    <div id={controlId}>
      <TLChild control={state.bar} />
      <TLChild control={state.menu} />
    </div>
  );
};

/** A modal question. */
const Question: React.FC = () => {
  const ref = React.useRef<HTMLDivElement>(null);
  useFocusTrap(true, ref, 'container');
  return <div ref={ref} className="test-question"><button type="button">Yes</button></div>;
};

beforeAll(() => {
  vi.stubGlobal('ResizeObserver', class {
    observe() {}
    unobserve() {}
    disconnect() {}
  });
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  registerPart('Divider', DividerPart);
  registerPart('Card', CardPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  register('TLButton', TLButton);
  register('TLToolbar', TLToolbar);
  register('TestPage', Page);
  register('TLAppBar', TLAppBar);
  register('TLMenu', TLMenu);
  register('TLPanel', TLPanel);
  register('TLWindow', TLWindow);
  register('TLAccordion', TLAccordion);
  register('TestShell', Shell);
});

afterEach(async () => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  document.body.replaceChildren();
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

function button(controlId: string, state: Record<string, unknown> = {}): Record<string, unknown> {
  return { controlId, module: 'TLButton', state: { label: controlId, ...state } };
}

function groups(...items: unknown[]): Record<string, unknown>[] {
  return [{ name: 'g', display: 'inline', items }];
}

function toolbar(controlId: string, ...items: unknown[]): Record<string, unknown> {
  return { controlId, module: 'TLToolbar', state: { overflow: 'trailing', groups: groups(...items) } };
}

/** Shows the page with the given commands, the first of them having the focus. */
function mountFocused(...items: Record<string, unknown>[]): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TestPage', { toolbar: toolbar(TOOLBAR_ID, ...items) }, 'w', '/ctx'));
  focus(byId(items[0].controlId as string));
}

/** An app bar with the given commands and a button of its own beside them, and the menu of the page. */
function mountInBar(...items: Record<string, unknown>[]): void {
  mountShell({
    controlId: BAR_ID, module: 'TLAppBar',
    state: { title: 'App', actions: toolbar(TOOLBAR_ID, ...items), trailing: button('beside') },
  });
}

/** The given control and the menu of the page. */
function mountShell(bar: Record<string, unknown>): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TestShell', {
    bar,
    menu: { controlId: MENU_ID, module: 'TLMenu', state: { open: false } },
  }, 'w', '/ctx'));
}

function deliver(controlId: string, patch: Record<string, unknown>): void {
  for (const listener of [...updates.get(controlId) ?? []]) {
    listener(patch);
  }
}

function update(controlId: string, patch: Record<string, unknown>): void {
  act(() => deliver(controlId, patch));
}

const byId = (id: string) => document.getElementById(id)!;
const field = () => document.querySelector<HTMLElement>('.test-field')!;

function focus(element: HTMLElement): void {
  act(() => element.focus());
  expect(document.activeElement).toBe(element);
}

describe('the focus of a command of the toolbar', () => {
  it('goes to the toolbar when the command disables itself', async () => {
    mountFocused(button('detach'), button('delete'));

    update('detach', { disabled: true });
    await settle();

    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
  });

  it('goes to the toolbar when the command hides itself, not to the one shown instead', async () => {
    mountFocused(button('lock'), button('unlock', { hidden: true }), button('delete'));

    act(() => {
      deliver('lock', { hidden: true });
      deliver('unlock', { hidden: false });
    });
    await settle();

    expect(byId('unlock')).not.toBeNull();
    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
  });

  it.each(['save', 'cancel'])('goes to the toolbar when %s is replaced by Edit', async (pressed) => {
    mountFocused(button('save'), button('cancel'));
    focus(byId(pressed));

    update(TOOLBAR_ID, { groups: groups(button('edit')) });
    await settle();

    expect(byId('edit')).not.toBeNull();
    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
  });

  it('returns to the toolbar when a dialog opened over it closes', async () => {
    mountFocused(button('save'), button('delete'));
    update(TOOLBAR_ID, { groups: groups(button('edit')) });
    await settle();
    expect(document.activeElement).toBe(byId(TOOLBAR_ID));

    update(ROOT_ID, { question: true });
    await settle();
    expect(document.activeElement).toBe(document.querySelector('.test-question'));

    update(ROOT_ID, { question: false });
    await settle();
    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
  });

  it('is not moved to the toolbar by a press beside the commands once the focus has gone on', async () => {
    mountFocused(button('detach'), button('delete'));
    expect(byId(TOOLBAR_ID).hasAttribute('tabindex')).toBe(false);
    update('detach', { disabled: true });
    await settle();
    const press = () => act(() => {
      byId(TOOLBAR_ID).dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }));
    });
    press();
    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
    expect(byId(TOOLBAR_ID).getAttribute('tabindex')).toBe('-1');

    focus(byId('delete'));
    press();

    expect(byId(TOOLBAR_ID).hasAttribute('tabindex')).toBe(false);
  });

  it('stays in the dialog the command has opened, and returns to the command', async () => {
    mountFocused(button('edit'), button('delete'));

    update(ROOT_ID, { question: true });
    await settle();
    expect(document.activeElement).toBe(document.querySelector('.test-question'));

    update(ROOT_ID, { question: false });
    await settle();
    expect(document.activeElement).toBe(byId('edit'));
  });

  it('goes to the toolbar only after the dialog, when the command disables itself while it is open', async () => {
    mountFocused(button('lock'), button('delete'));
    update(ROOT_ID, { question: true });

    update('lock', { disabled: true });
    await settle();
    expect(document.activeElement).toBe(document.querySelector('.test-question'));

    update(ROOT_ID, { question: false });
    await settle();
    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
  });

  it('goes to the toolbar when the dialog closes together with the command that asked', async () => {
    mountFocused(button('lock'), button('delete'));
    update(ROOT_ID, { question: true });

    act(() => {
      deliver(ROOT_ID, { question: false });
      deliver('lock', { hidden: true });
    });
    await settle();

    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
  });

  it('stays where the command has moved it, before or after its own change', async () => {
    mountFocused(button('detach'), button('delete'));
    act(() => {
      field().focus();
      deliver('detach', { disabled: true });
    });
    await settle();
    expect(document.activeElement).toBe(field());

    focus(byId('delete'));
    act(() => deliver('delete', { disabled: true }));
    act(() => field().focus());
    await settle();
    expect(document.activeElement).toBe(field());
  });

  it.each([
    ['together with its own change', false],
    ['after the toolbar has taken it', true],
  ])('goes where the server asks for it %s', async (_name, isLater) => {
    // jsdom lays nothing out, and an element without a box takes no focus.
    const boxes = vi.spyOn(HTMLElement.prototype, 'getClientRects').mockReturnValue([{}] as unknown as DOMRectList);
    try {
      mountFocused(button('detach'), button('delete'));
      act(() => deliver('detach', { disabled: true }));
      if (isLater) {
        await settle();
        expect(document.activeElement).toBe(byId(TOOLBAR_ID));
      }
      act(() => deliver(ROOT_ID, { focus: isLater ? 2 : 1 }));
      await settle();
      expect(document.activeElement).toBe(field());
    } finally {
      boxes.mockRestore();
    }
  });

  it('is not taken when the user has left the command before', async () => {
    mountFocused(button('detach'), button('delete'));
    act(() => byId('detach').blur());

    update('detach', { disabled: true });
    await settle();

    expect(document.activeElement).toBe(document.body);
  });

  it('is not taken by a toolbar that has disappeared, nor when it is shown again', async () => {
    mountFocused(button('delete'));

    update(TOOLBAR_ID, { groups: [] });
    await settle();
    expect(document.activeElement).toBe(document.body);

    update(TOOLBAR_ID, { groups: groups(button('copy')) });
    await settle();
    expect(byId('copy')).not.toBeNull();
    expect(document.activeElement).toBe(document.body);
  });

  it('goes to the bar around the toolbar when the toolbar leaves with its last command', async () => {
    mountInBar(button('list'));
    focus(byId('list'));

    update(TOOLBAR_ID, { groups: [] });
    await settle();

    expect(document.activeElement).toBe(byId(BAR_ID));
    expect(byId('beside')).not.toBeNull();
  });

  it('goes to the bar when the last command hides itself, and when the bar drops the toolbar', async () => {
    mountInBar(button('list'));
    focus(byId('list'));
    update('list', { hidden: true });
    await settle();
    expect(document.activeElement).toBe(byId(BAR_ID));

    update('list', { hidden: false });
    focus(byId('list'));
    update(BAR_ID, { actions: null });
    await settle();
    expect(document.activeElement).toBe(byId(BAR_ID));
  });

  it.each([
    ['the title bar of a panel', 'TLPanel', { title: 'Panel' }, 'toolbar', '.tl-titlebar'],
    ['the button bar of a panel', 'TLPanel', { title: 'Panel' }, 'buttonBar', '.tl-button-bar'],
    ['the title bar of a window', 'TLWindow', { title: 'Window', child: CONTENT }, 'toolbar', '.tl-titlebar'],
    ['the button bar of a window', 'TLWindow', { title: 'Window', child: CONTENT }, 'footer', '.tl-button-bar'],
  ])('goes to %s', async (_name, module, state, slot, bar) => {
    mountShell({ controlId: BAR_ID, module, state: { ...state, [slot]: toolbar(TOOLBAR_ID, button('list')) } });
    focus(byId('list'));

    update(TOOLBAR_ID, { groups: [] });
    await settle();

    expect(document.activeElement).toBe(byId(BAR_ID).querySelector(bar));
  });

  it('goes to the panel when its title bar disappears together with the toolbar', async () => {
    mountShell({ controlId: BAR_ID, module: 'TLPanel', state: { toolbar: toolbar(TOOLBAR_ID, button('list')) } });
    focus(byId('list'));

    update(BAR_ID, { toolbar: null });
    await settle();

    expect(document.activeElement).toBe(byId(BAR_ID));
  });

  it('goes to the header of the section in an accordion', async () => {
    mountShell({
      controlId: BAR_ID, module: 'TLAccordion',
      state: { sections: ['a', 'b'].map(id => ({ id, label: id, actions: toolbar('actions-' + id, button('list-' + id)) })) },
    });
    focus(byId('list-b'));

    update('actions-b', { groups: [] });
    await settle();

    expect(document.activeElement).toBe(byId(BAR_ID).querySelectorAll('.tl-accordion__header')[1]);
  });

  it('goes to the header of the next section when the section of the command disappears', async () => {
    const section = (id: string, hidden = false) =>
      ({ id, label: id, hidden, actions: toolbar('actions-' + id, button('list-' + id)) });
    mountShell({ controlId: BAR_ID, module: 'TLAccordion', state: { sections: ['a', 'b', 'c'].map(id => section(id)) } });
    focus(byId('list-b'));

    update(BAR_ID, { sections: [section('a'), section('b', true), section('c')] });
    await settle();

    expect(document.activeElement).toBe(byId(BAR_ID).querySelectorAll('.tl-accordion__trigger')[1]);
    expect(document.activeElement!.textContent).toBe('c');
  });

  it('leaves the bar once a press beside the commands follows', async () => {
    mountInBar(button('list'));
    focus(byId('list'));
    update(TOOLBAR_ID, { groups: [] });
    await settle();
    focus(byId('beside'));

    byId(BAR_ID).dispatchEvent(new MouseEvent('mousedown', { bubbles: true }));

    expect(byId(BAR_ID).hasAttribute('tabindex')).toBe(false);
  });

  it('goes to the bar when the menu closes with its last command and its trigger is gone', async () => {
    mountInBar(button('list'));
    // Opened with the mouse: the trigger never had the focus.
    update(MENU_ID, { open: true, anchorId: 'list', items: [{ type: 'item', id: '0:0', label: 'Panel' }] });
    await settle();
    expect(document.activeElement?.closest('[role="menu"]')).not.toBeNull();

    act(() => {
      deliver(TOOLBAR_ID, { groups: [] });
      deliver(MENU_ID, { open: false, items: [] });
    });
    await settle();

    expect(document.activeElement).toBe(byId(BAR_ID));
  });

  it('goes to the toolbar when the menu closes and other commands stay', async () => {
    mountInBar(button('list'), button('help'));
    focus(byId('list'));
    update(MENU_ID, { open: true, anchorId: 'list', items: [{ type: 'item', id: '0:0', label: 'Panel' }] });
    await settle();

    act(() => {
      deliver(TOOLBAR_ID, { groups: groups(button('help')) });
      deliver(MENU_ID, { open: false, items: [] });
    });
    await settle();

    expect(document.activeElement).toBe(byId(TOOLBAR_ID));
  });

  it('returns from the closed menu to a trigger that stays, and to a table the menu was opened from', async () => {
    mountInBar(button('list'));
    focus(byId('list'));
    update(MENU_ID, { open: true, anchorId: 'list', items: [{ type: 'item', id: '0:0', label: 'Panel' }] });
    await settle();
    update(MENU_ID, { open: false });
    await settle();
    expect(document.activeElement).toBe(byId('list'));

    focus(byId('beside'));
    update(MENU_ID, { open: true, anchorId: 'list', items: [{ type: 'item', id: '0:0', label: 'Panel' }] });
    await settle();
    act(() => {
      deliver(TOOLBAR_ID, { groups: [] });
      deliver(MENU_ID, { open: false, items: [] });
    });
    await settle();
    expect(document.activeElement).toBe(byId('beside'));
  });

  it('is not taken by the toolbar of a page shown instead', async () => {
    mountFocused(button('show'));

    update(ROOT_ID, { toolbar: toolbar('other', button('delete')) });
    await settle();

    expect(byId('delete')).not.toBeNull();
    expect(document.activeElement).toBe(document.body);
  });
});
