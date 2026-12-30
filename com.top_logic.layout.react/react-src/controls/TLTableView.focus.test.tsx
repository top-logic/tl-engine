import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listeners of the state updates of the mounted controls, by control ID. */
const updates = vi.hoisted(() => new Map<string, Set<(patch: Record<string, unknown>) => void>>());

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
import TLTableView from './TLTableView';
import ButtonPart from './button/ButtonPart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import MenuTriggerPart from './button/MenuTriggerPart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import ChipPart from './chip/ChipPart';
import BadgePart from './chip/BadgePart';
import SkeletonPart from './skeleton/SkeletonPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';
const TABLE_ID = 'table';
const COLUMN = 'commands';

/** A page with a table over a field, and a modal question while there is one. */
const Page: React.FC<TLCellProps> = ({ controlId }) => {
  const state = useTLState();
  return (
    <div id={controlId}>
      <TLChild control={state.table} />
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

/** The button of a row. */
const RowButton: React.FC<TLCellProps> = ({ controlId }) => <button type="button" id={controlId}>Delete</button>;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('TextInput', TextInputPart);
  registerPart('Chip', ChipPart);
  registerPart('Badge', BadgePart);
  registerPart('Skeleton', SkeletonPart);
  register('TestRowButton', RowButton);
  register('TLTableView', TLTableView);
  register('TestPage', Page);
});

afterEach(async () => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  await settle();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Waits until what was deferred has happened. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** The rows of the given names, each with a button. */
function rows(...names: string[]): Record<string, unknown> {
  return {
    rows: names.map((name, index) => ({
      id: name, index, cells: { [COLUMN]: { controlId: name + '-button', module: 'TestRowButton', state: {} } },
    })),
    totalRowCount: names.length,
  };
}

/** Shows a table with the rows `first` and `second`, the button of the first having the focus. */
function mountFocused(): void {
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TestPage', {
    table: {
      controlId: TABLE_ID, module: 'TLTableView', state: {
        columns: [{ name: COLUMN, label: 'Commands', width: 100, sortable: false }],
        viewportStart: 0,
        selectionMode: 'single',
        ...rows('first', 'second'),
      },
    },
  }, 'w', '/ctx'));
  act(() => rowButton('first').focus());
  expect(document.activeElement).toBe(rowButton('first'));
}

function deliver(controlId: string, patch: Record<string, unknown>): void {
  for (const listener of [...updates.get(controlId) ?? []]) {
    listener(patch);
  }
}

function update(controlId: string, patch: Record<string, unknown>): void {
  act(() => deliver(controlId, patch));
}

const rowButton = (name: string) => document.getElementById(name + '-button')!;
const grid = () => document.querySelector<HTMLElement>('[role="grid"]')!;
const field = () => document.querySelector<HTMLElement>('.test-field')!;

describe('the focus on a button of a row', () => {
  it('goes to the grid when the confirmed command removes the row', async () => {
    mountFocused();
    update(ROOT_ID, { question: true });

    act(() => {
      deliver(ROOT_ID, { question: false });
      deliver(TABLE_ID, rows('second'));
    });
    await settle();

    expect(document.activeElement).toBe(grid());
  });

  it('goes to the grid when the row disappears after the question has closed', async () => {
    mountFocused();
    update(ROOT_ID, { question: true });
    update(ROOT_ID, { question: false });
    expect(document.activeElement).toBe(rowButton('first'));

    update(TABLE_ID, rows('second'));
    await settle();

    expect(document.activeElement).toBe(grid());
  });

  it('goes to the grid when the row disappears before the question closes', async () => {
    mountFocused();
    update(ROOT_ID, { question: true });
    update(TABLE_ID, rows('second'));
    await settle();
    expect(document.querySelector('.test-question')!.contains(document.activeElement)).toBe(true);

    update(ROOT_ID, { question: false });
    await settle();

    expect(document.activeElement).toBe(grid());
  });

  it('stays when another row disappears', async () => {
    mountFocused();

    update(TABLE_ID, rows('first'));
    await settle();

    expect(document.activeElement).toBe(rowButton('first'));
  });

  it('is left alone when the user has gone elsewhere', async () => {
    mountFocused();
    act(() => field().focus());

    update(TABLE_ID, rows('second'));
    await settle();

    expect(document.activeElement).toBe(field());
  });

  it('comes back from a question without scrolling', async () => {
    mountFocused();
    update(ROOT_ID, { question: true });
    const focus = vi.spyOn(rowButton('first'), 'focus');

    update(ROOT_ID, { question: false });
    await settle();

    expect(document.activeElement).toBe(rowButton('first'));
    expect(focus.mock.calls).toEqual([[{ preventScroll: true }]]);
  });
});
