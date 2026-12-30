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
import TLButton from './TLButton';
import ButtonPart from './button/ButtonPart';
import DividerPart from './divider/DividerPart';
import MenuTriggerPart from './button/MenuTriggerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';
const TOOLBAR_ID = 'commands';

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

/** A modal question. */
const Question: React.FC = () => {
  const ref = React.useRef<HTMLDivElement>(null);
  useFocusTrap(true, ref, 'container');
  return <div ref={ref} className="test-question"><button type="button">Yes</button></div>;
};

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
  register('TestPage', Page);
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

  it('is not taken by the toolbar of a page shown instead', async () => {
    mountFocused(button('show'));

    update(ROOT_ID, { toolbar: toolbar('other', button('delete')) });
    await settle();

    expect(byId('delete')).not.toBeNull();
    expect(document.activeElement).toBe(document.body);
  });
});
