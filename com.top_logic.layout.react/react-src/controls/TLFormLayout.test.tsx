import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act, createElement } from 'react';

// A form showing its message instead of its fields while it has no model keeps its fields following
// the server, so that they show their live state when they are shown again.
//
// The automatic label position of a form follows the width of the columns the form shows.

/**
 * The SSE listeners subscribed by the bridge, by control ID: delivering an event to a control calls
 * its listeners like the SSE client does with a patch of the server.
 */
const sse = vi.hoisted(() => {
  const listeners = new Map<string, Set<(data: Record<string, unknown>) => void>>();
  return {
    listeners,
    deliver(controlId: string, data: Record<string, unknown>): void {
      for (const listener of listeners.get(controlId) ?? []) {
        listener(data);
      }
    },
  };
});

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    let set = sse.listeners.get(controlId);
    if (!set) {
      set = new Set();
      sse.listeners.set(controlId, set);
    }
    set.add(listener);
  },
  unsubscribe: (controlId: string, listener: (data: Record<string, unknown>) => void) => {
    const set = sse.listeners.get(controlId);
    set?.delete(listener);
    if (set?.size === 0) {
      sse.listeners.delete(controlId);
    }
  },
}));

// The bridge first, as the page loads it, so that the modules it imports see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { FlowRegion, TLChild, register, registerPart, useTLState } from 'tl-react-bridge';
import { FakeResizeObserver, reportResize } from '../bridge/resize-observer-testing';
import TLFormField from './TLFormField';
import TLFormLayout from './TLFormLayout';
import TLImageField from './TLImageField';
import ButtonPart from './button/ButtonPart';
import SpinnerPart from './progress/SpinnerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const FORM_ID = 'form';

const IMAGES_ID = 'images';

/** The image field of the form, as the form was serialized: showing the image of key 0. */
const IMAGES = {
  controlId: IMAGES_ID,
  module: 'TLImageField',
  state: { editable: false, multiple: true, images: [{ key: '0', name: 'old.png' }] },
};

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  vi.stubGlobal('ResizeObserver', FakeResizeObserver);
  registerPart('Button', ButtonPart);
  registerPart('Spinner', SpinnerPart);
  register('TLFormLayout', TLFormLayout);
  register('TLImageField', TLImageField);
  register('TLFormField', TLFormField);
});

afterEach(() => {
  act(() => unmount(FORM_ID));
  findMountPoint(FORM_ID)?.remove();
});

afterAll(() => {
  document.body.replaceChildren();
  vi.unstubAllGlobals();
});

/** Mounts the form holding the image field and answers the element it is mounted in. */
function mountForm(): HTMLElement {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, FORM_ID);
  document.body.appendChild(element);
  act(() => mount(FORM_ID, 'TLFormLayout', { children: [IMAGES] }, 'w', '/ctx'));
  return element;
}

/** The keys the previews of the given element fetch their images by. */
function previewKeys(element: HTMLElement): (string | null)[] {
  return Array.from(element.querySelectorAll('img'))
    .map(img => new URL(img.getAttribute('src')!, 'http://host/').searchParams.get('key'));
}

describe('form without model', () => {
  it('shows its fields again in their live state, not in the state they were serialized with', () => {
    const element = mountForm();
    expect(previewKeys(element)).toEqual(['0']);

    act(() => sse.deliver(FORM_ID, { noModelMessage: 'Nothing selected.' }));
    expect(element.querySelector('img')).toBeNull();

    // The image of key 0 is gone while the form shows its message.
    act(() => sse.deliver(IMAGES_ID, { images: [{ key: '1', name: 'new.png' }] }));

    // The previews the form creates when it shows its fields again: each fetches its image.
    const observer = new MutationObserver(() => {});
    observer.observe(element, { childList: true, subtree: true });
    act(() => sse.deliver(FORM_ID, { noModelMessage: null }));
    const fetched = observer.takeRecords()
      .flatMap(record => Array.from(record.addedNodes))
      .filter((node): node is Element => node instanceof Element)
      .flatMap(node => [node, ...Array.from(node.querySelectorAll('*'))])
      .filter(node => node.tagName === 'IMG')
      .map(img => new URL(img.getAttribute('src')!, 'http://host/').searchParams.get('key'));
    observer.disconnect();

    expect(previewKeys(element)).toEqual(['1']);
    expect(fetched).not.toContain('0');
  });
});

const FIELD_ID = 'field';

/** A field that states no label position of its own. */
const FIELD = { controlId: FIELD_ID, module: 'TLFormField', state: { label: 'Name', field: IMAGES } };

describe('height of the message of a form without model', () => {
  const COLUMN_ID = 'column';

  const EMPTY_FORM = {
    controlId: FORM_ID,
    module: 'TLFormLayout',
    state: { children: [], noModelMessage: 'Nothing selected.' },
  };

  beforeAll(() => {
    register('TestColumn', () => {
      const state = useTLState();
      return createElement(FlowRegion, { flowing: state.flowing === true },
        createElement(TLChild, { control: state.child }));
    });
  });

  afterEach(() => {
    act(() => unmount(COLUMN_ID));
    findMountPoint(COLUMN_ID)?.remove();
  });

  /** Mounts the form in a container that is a scrolling column or offers a height; answers the form. */
  function emptyForm(flowing: boolean): Element {
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, COLUMN_ID);
    document.body.appendChild(element);
    act(() => mount(COLUMN_ID, 'TestColumn', { flowing, child: EMPTY_FORM }, 'w', '/ctx'));
    expect(element.textContent).toBe('Nothing selected.');
    return element.querySelector('.tl-form-layout')!;
  }

  it('fills the height it is offered', () => {
    expect(emptyForm(false).classList.contains('tl-fill')).toBe(true);
  });

  it('is as high as the message in a scrolling column', () => {
    const form = emptyForm(true);
    expect(form.classList.contains('tl-fill')).toBe(false);
    expect(form.classList.contains('tl-form-layout--fill')).toBe(false);
  });
});

describe('greatest number of columns', () => {
  const NESTED_ID = 'nested';

  /** The column template of a form showing at most the given number of columns. */
  const template = (repeat: string, minWidth: string, maxColumns: number) =>
    `repeat(${repeat}, minmax(max(min(${minWidth}, 100%), `
      + `calc((100% - ${maxColumns - 1} * var(--tl-space-md)) / ${maxColumns})), 1fr))`;

  it.each([
    [1, 'max(400px, 64rem)'], [2, 'max(400px, 32rem)'], [3, 'max(400px, 21rem)'], [4, '16rem'],
  ])('bounds the columns to %i', (maxColumns, minWidth) => {
    const nested = { controlId: NESTED_ID, module: 'TLFormLayout', state: { maxColumns, children: [] } };
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, FORM_ID);
    document.body.appendChild(element);
    act(() => mount(FORM_ID, 'TLFormLayout', { maxColumns, children: [nested] }, 'w', '/ctx'));

    const columns = (id: string) => document.getElementById(id)!.style.gridTemplateColumns;
    expect(columns(FORM_ID)).toBe(template('auto-fit', minWidth, maxColumns));
    expect(columns(NESTED_ID)).toBe(template('auto-fill', minWidth, maxColumns));
  });
});

describe('label position', () => {
  /** The layout of the form (jsdom has none): its width and the column tracks the browser resolves. */
  let layout: { width: number; tracks: string };

  beforeEach(() => {
    layout = { width: 0, tracks: 'none' };
    // Only an element of the document is laid out.
    vi.spyOn(HTMLElement.prototype, 'offsetWidth', 'get').mockImplementation(function (this: HTMLElement) {
      return this.id === FORM_ID && this.isConnected ? layout.width : 0;
    });
    const computedStyle = window.getComputedStyle.bind(window);
    vi.spyOn(window, 'getComputedStyle').mockImplementation((element, pseudo) => {
      if (element.id !== FORM_ID) {
        return computedStyle(element, pseudo);
      }
      return { display: 'grid', gridTemplateColumns: layout.tracks } as CSSStyleDeclaration;
    });
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  /** Mounts a form with one field; its observers report the first size, as a browser does. */
  function mountFields(state: Record<string, unknown> = {}): void {
    const element = document.createElement('div');
    element.setAttribute(MOUNT_ATTRIBUTE, FORM_ID);
    document.body.appendChild(element);
    act(() => mount(FORM_ID, 'TLFormLayout', { children: [FIELD], ...state }, 'w', '/ctx'));
    act(() => reportResize(form()));
  }

  const form = () => document.getElementById(FORM_ID)!;

  /** The label position the field is rendered with. */
  function position(): string | undefined {
    const classes = document.getElementById(FIELD_ID)!.classList;
    return ['side', 'top'].find(name => classes.contains(`tl-form-field--${name}`));
  }

  function resize(width: number, tracks: string): void {
    layout = { width, tracks };
    act(() => reportResize(form()));
  }

  it('follows the column width of the fields shown after the message for a missing model', () => {
    layout = { width: 800, tracks: '800px' };
    mountFields({ noModelMessage: 'Nothing selected.' });
    const messageElement = form();

    act(() => sse.deliver(FORM_ID, { noModelMessage: null }));
    // The browser reports the removed element with the width 0.
    act(() => reportResize(messageElement));
    act(() => reportResize(form()));
    expect(position()).toBe('side');

    resize(300, '300px');
    expect(position()).toBe('top');
  });

  it('stands above the inputs in narrow columns shown after the message', () => {
    layout = { width: 300, tracks: '300px' };
    mountFields({ noModelMessage: 'Nothing selected.' });
    act(() => sse.deliver(FORM_ID, { noModelMessage: null }));
    expect(position()).toBe('top');
  });

  it('changes with the width of the form', () => {
    layout = { width: 500, tracks: '500px' };
    mountFields({ maxColumns: 1 });
    expect(position()).toBe('side');
    resize(399, '399px');
    expect(position()).toBe('top');
    resize(400, '400px');
    expect(position()).toBe('side');
  });

  it('is decided by the columns shown, not by the greatest number of columns', () => {
    layout = { width: 900, tracks: '442px 442px' };
    mountFields({ maxColumns: 3 });
    expect(position()).toBe('side');
  });

  it('ignores collapsed columns', () => {
    layout = { width: 800, tracks: '800px 0px 0px' };
    mountFields({ maxColumns: 3 });
    expect(position()).toBe('side');
  });

  it('follows the number of columns in a form of the same width', () => {
    layout = { width: 600, tracks: '600px 0px' };
    mountFields({ maxColumns: 4 });
    expect(position()).toBe('side');

    layout = { width: 600, tracks: '292px 292px' };
    act(() => sse.deliver(FORM_ID, { children: [FIELD, { ...FIELD, controlId: 'second' }] }));
    expect(position()).toBe('top');
  });

  it.each([['side', 300], ['top', 800]])('stays "%s" as stated, whatever the width', (stated, width) => {
    layout = { width, tracks: `${width}px` };
    mountFields({ labelPosition: stated });
    expect(position()).toBe(stated);
  });

  it('is beside the input while the form is not laid out', () => {
    mountFields();
    expect(position()).toBe('side');
  });
});
