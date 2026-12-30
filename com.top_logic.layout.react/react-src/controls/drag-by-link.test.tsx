import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

// Grabbing a row or a card at the link of an object displayed in it drags the row or the card, and a
// click on the link still follows it.

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLDataGrid from './TLDataGrid';
import TLLink from './TLLink';
import TLResourceCell from './TLResourceCell';
import TLTableView from './TLTableView';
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
  register('TLResourceCell', TLResourceCell);
  register('TLLink', TLLink);
  register('TLTableView', TLTableView);
  register('TLDataGrid', TLDataGrid);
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
    sent.push({ controlId: body.controlId, command: body.command });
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
function mountTable(cell: object): void {
  mountControl('TLTableView', {
    columns: [{ name: 'object', label: 'Object', width: 100, sortable: false }],
    rows: [{ id: 'r0', index: 0, cells: { object: cell } }],
    totalRowCount: 1,
    viewportStart: 0,
    dragEnabled: true,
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
