import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

/** The listener of every mounted control for the updates the server sends, by control ID. */
const listeners = vi.hoisted(() => new Map<string, (state: Record<string, unknown>) => void>());

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (state: Record<string, unknown>) => void) => {
    listeners.set(controlId, listener);
  },
  unsubscribe: (controlId: string) => {
    listeners.delete(controlId);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLTableView from './TLTableView';
import ButtonPart from './button/ButtonPart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import CheckboxPart from './form/CheckboxPart';
import TextInputPart from './form/TextInputPart';
import ChipPart from './chip/ChipPart';
import SkeletonPart from './skeleton/SkeletonPart';
import MenuTriggerPart from './button/MenuTriggerPart';
import BadgePart from './chip/BadgePart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const TABLE_ID = 'search-table';

/** The command searching the table (TableViewControl.CMD_SEARCH). */
const CMD_SEARCH = 'search';

/** The terms the table sent. */
let sent: string[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  // jsdom lays nothing out.
  Element.prototype.scrollIntoView = () => {};
  registerPart('Button', ButtonPart);
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('TextInput', TextInputPart);
  registerPart('Chip', ChipPart);
  registerPart('Skeleton', SkeletonPart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Badge', BadgePart);
  register('TLTableView', TLTableView);
});

afterEach(() => {
  act(() => unmount(TABLE_ID));
  findMountPoint(TABLE_ID)?.remove();
  vi.unstubAllGlobals();
});

afterAll(() => {
  document.body.replaceChildren();
});

/** Mounts an empty table searching for the given term, and records the terms it sends. */
function mountTable(search: string): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.controlId === TABLE_ID && body.command === CMD_SEARCH) {
      sent.push(body.arguments.term);
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, TABLE_ID);
  document.body.appendChild(element);
  act(() => mount(TABLE_ID, 'TLTableView', {
    columns: [],
    rows: [],
    totalRowCount: 0,
    viewportStart: 0,
    filterBar: true,
    search,
  }, 'w', '/ctx'));
}

/** The search box. */
function searchBox(): HTMLInputElement {
  return document.querySelector<HTMLInputElement>('.tl-table__search input, input.tl-table__search')!;
}

/** Enters the given term and leaves the box. */
function enter(term: string): void {
  const box = searchBox();
  act(() => box.focus());
  act(() => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(box, term);
    box.dispatchEvent(new Event('input', { bubbles: true }));
  });
  act(() => box.blur());
}

describe('the search box', () => {
  it('shows the former term again when the server refuses the entered one', async () => {
    mountTable('old');
    enter('new');
    await vi.waitFor(() => expect(sent).toEqual(['new']));
    expect(searchBox().value).toBe('new');

    act(() => listeners.get(TABLE_ID)!({ search: 'old' }));
    expect(searchBox().value).toBe('old');

    enter('new');
    await vi.waitFor(() => expect(sent).toEqual(['new', 'new']));
  });
});
