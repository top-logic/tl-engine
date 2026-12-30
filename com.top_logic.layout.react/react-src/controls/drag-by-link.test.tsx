import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// Grabbing a row or a card at the link of an object displayed in it drags the row or the card, and a
// click on the link still follows it - and does nothing else, whatever key is held.

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLCheckbox from './TLCheckbox';
import TLDataGrid from './TLDataGrid';
import TLLink from './TLLink';
import TLResourceCell from './TLResourceCell';
import TLTableView from './TLTableView';
import TLTreeView from './TLTreeView';
import ButtonPart from './button/ButtonPart';
import DisclosureTogglePart from './button/DisclosureTogglePart';
import MenuTriggerPart from './button/MenuTriggerPart';
import BadgePart from './chip/BadgePart';
import ChipPart from './chip/ChipPart';
import CheckboxPart from './form/CheckboxPart';
import FieldValuePart from './form/FieldValuePart';
import TextInputPart from './form/TextInputPart';
import SkeletonPart from './skeleton/SkeletonPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const CONTROL_ID = 'list';

/** The control displaying the object. */
const LINK_ID = 'object';

/** The command following the link of an object (ReactResourceCellControl.CMD_GOTO). */
const CMD_GOTO = 'goto';

let sent: { controlId: string; command: string }[] = [];

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // jsdom lays nothing out, and does not implement CSS.escape.
  Element.prototype.scrollIntoView = () => {};
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('Button', ButtonPart);
  registerPart('DisclosureToggle', DisclosureTogglePart);
  registerPart('MenuTrigger', MenuTriggerPart);
  registerPart('Badge', BadgePart);
  registerPart('Chip', ChipPart);
  registerPart('Checkbox', CheckboxPart);
  registerPart('FieldValue', FieldValuePart);
  registerPart('TextInput', TextInputPart);
  registerPart('Skeleton', SkeletonPart);
  registerPart('ProgressBar', () => null);
  register('TLResourceCell', TLResourceCell);
  register('TLLink', TLLink);
  register('TLTableView', TLTableView);
  register('TLDataGrid', TLDataGrid);
  register('TLTreeView', TLTreeView);
  register('TLCheckbox', TLCheckbox);
});

afterEach(() => {
  act(() => unmount(CONTROL_ID));
  findMountPoint(CONTROL_ID)?.remove();
  document.body.replaceChildren();
  vi.unstubAllGlobals();
});

function mountControl(module: string, state: Record<string, unknown>, parent: Element = document.body): void {
  sent = [];
  vi.stubGlobal('ResizeObserver', class {
    observe(): void {}
    unobserve(): void {}
    disconnect(): void {}
  });
  vi.stubGlobal('fetch', vi.fn(async (_url: string, init?: RequestInit) => {
    const body = JSON.parse(String(init?.body ?? '{}'));
    if (body.command !== undefined) {
      sent.push({ controlId: body.controlId, command: body.command });
    }
    return new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } });
  }));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, CONTROL_ID);
  parent.appendChild(element);
  act(() => mount(CONTROL_ID, module, state, 'w', '/ctx'));
}

/** An object displayed as a link with an image. */
const objectLink = () => ({
  controlId: LINK_ID, module: 'TLResourceCell', state: { label: 'Object', hasLink: true, iconSrc: '/icon.png' },
});

/** An address displayed as a link. */
const addressLink = () => ({
  controlId: LINK_ID, module: 'TLLink', state: { address: 'https://www.top-logic.com/' },
});

/** A table of draggable rows with the given control in its only cell. */
function mountTable(cell: object, state: object = {}): void {
  mountControl('TLTableView', {
    columns: [{ name: 'object', label: 'Object', width: 100, sortable: false }],
    rows: [{ id: 'r0', index: 0, cells: { object: cell } }],
    totalRowCount: 1,
    viewportStart: 0,
    dragEnabled: true,
    ...state,
  });
}

/** A tree with the given control as the content of its only node. */
function mountTree(content: object): void {
  mountControl('TLTreeView', {
    nodes: [{ id: 'n0', depth: 0, expandable: false, expanded: false, leaf: true, loading: false, selected: false, content }],
    selectionMode: 'multi',
  });
}

/** A grid of draggable cards with the given control as the content of its only card. */
function mountCard(content: object, parent?: Element): void {
  mountControl('TLDataGrid', {
    selected: [],
    columns: [{ key: 'a', label: 'A', count: 1, cards: [{ key: 'card', draggable: true, content }] }],
    rows: [],
    dragEnabled: true,
  }, parent);
}

/**
 * The element a browser drags when the mouse is pressed on the given one: the nearest draggable
 * ancestor. A link with an address and an image are draggable unless they are told otherwise.
 */
function dragSource(pressed: Element): Element | null {
  for (let element: Element | null = pressed; element !== null; element = element.parentElement) {
    const declared = element.getAttribute('draggable');
    if (declared === 'true' || (declared === null && element.matches('a[href], img'))) {
      return element;
    }
  }
  return null;
}

/** Starts dragging the element the browser would drag, and answers whether the control lets it. */
function startDrag(source: Element): boolean {
  const event = new Event('dragstart', { bubbles: true, cancelable: true });
  Object.assign(event, { dataTransfer: { setData: vi.fn(), setDragImage: vi.fn(), types: [] } });
  act(() => {
    source.dispatchEvent(event);
  });
  const started = !event.defaultPrevented;
  act(() => {
    source.dispatchEvent(new Event('dragend', { bubbles: true }));
  });
  return started;
}

const link = () => document.getElementById(LINK_ID)!;

describe('grabbing a link in a draggable element', () => {
  for (const [name, cell] of [['an object', objectLink], ['an address', addressLink]] as const) {
    it(`drags the row of a table, at the link of ${name}`, () => {
      mountTable(cell());
      expect(link().tagName).toBe('A');

      const source = dragSource(link())!;

      expect(source.getAttribute('role')).toBe('row');
      expect(startDrag(source)).toBe(true);
    });
  }

  it('drags the row also at the image of the object', () => {
    mountTable(objectLink());

    expect(dragSource(link().querySelector('img')!)!.getAttribute('role')).toBe('row');
  });

  it('drags the card, not the element the grid of cards lies in', () => {
    const outer = document.createElement('div');
    outer.setAttribute('draggable', 'true');
    document.body.appendChild(outer);
    mountCard(objectLink(), outer);

    const source = dragSource(link())!;

    expect(source).not.toBe(outer);
    expect(source.getAttribute('draggable')).toBe('true');
    expect(source.contains(link())).toBe(true);
    expect(startDrag(source)).toBe(true);
  });

  it('leaves the click to the link', async () => {
    mountTable(objectLink());

    await act(async () => {
      link().click();
    });

    expect(sent).toContainEqual({ controlId: LINK_ID, command: CMD_GOTO });
  });
});

/** Clicks as a browser does: focus by the press, then a click per count, then the double click. */
async function click(element: Element, count: number, keys: MouseEventInit = {}): Promise<void> {
  const init = { bubbles: true, cancelable: true, ...keys };
  await act(async () => {
    for (let detail = 1; detail <= count; detail++) {
      element.dispatchEvent(new MouseEvent('mousedown', { ...init, detail }));
      element.dispatchEvent(new MouseEvent('mouseup', { ...init, detail }));
      element.dispatchEvent(new MouseEvent('click', { ...init, detail }));
    }
    if (count > 1) {
      element.dispatchEvent(new MouseEvent('dblclick', { ...init, detail: count }));
    }
  });
}

describe('a click on a link', () => {
  const places = [
    ['the row of a table', () => mountTable(objectLink(), { selectionMode: 'multi' })],
    ['the node of a tree', () => mountTree(objectLink())],
  ] as const;

  for (const [place, show] of places) {
    it.each([['Ctrl', { ctrlKey: true }], ['Shift', { shiftKey: true }], ['no key', {}]])(
      `in ${place} with %s held follows the link alone`, async (_key, keys) => {
        show();
        await click(link(), 1, keys);
        expect(sent).toEqual([{ controlId: LINK_ID, command: CMD_GOTO }]);
      });

    it(`in ${place} is followed once by a double click`, async () => {
      show();
      await click(link(), 2);
      expect(sent).toEqual([{ controlId: LINK_ID, command: CMD_GOTO }]);
    });
  }

  it('with an address and Ctrl held is left to the browser', async () => {
    mountTable(addressLink(), { selectionMode: 'multi' });
    let prevented = true;
    const observe = (event: Event) => {
      prevented = event.defaultPrevented;
      // jsdom follows no link.
      event.preventDefault();
    };
    window.addEventListener('click', observe);
    await click(link(), 1, { ctrlKey: true });
    window.removeEventListener('click', observe);

    expect(prevented).toBe(false);
    expect(sent).toEqual([]);
  });

  it('selects the row of a table that selects on focus only when the link is reached by the keyboard', async () => {
    mountTable(objectLink(), { selectOnEditorFocus: true });
    const matches = Element.prototype.matches;
    let keyboard = false;
    vi.spyOn(Element.prototype, 'matches').mockImplementation(function (this: Element, selector: string) {
      return selector === ':focus-visible' ? keyboard : matches.call(this, selector);
    });

    act(() => link().focus());
    expect(sent).toEqual([]);

    act(() => link().blur());
    keyboard = true;
    await act(async () => link().focus());
    expect(sent.map(({ command }) => command)).toEqual(['select']);
    vi.restoreAllMocks();
  });
});

describe('the box of a yes/no value in a cell', () => {
  it('is named by the label of its column', () => {
    mountTable({ controlId: LINK_ID, module: 'TLCheckbox', state: { value: true, editable: false } },
      { columns: [{ name: 'by me', label: 'Commented by me', width: 100, sortable: true }],
        rows: [{ id: 'r0', index: 0, cells: { 'by me': {
          controlId: LINK_ID, module: 'TLCheckbox', state: { value: true, editable: false } } } }] });

    const named = link().getAttribute('aria-labelledby')!;
    expect(document.getElementById(named)!.textContent).toBe('Commented by me');
  });
});
