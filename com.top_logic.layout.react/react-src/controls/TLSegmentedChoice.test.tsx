import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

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
    sse.listeners.get(controlId)?.delete(listener);
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { CMD_VALUE_CHANGED, register, registerPart } from 'tl-react-bridge';
import FieldValuePart from './form/FieldValuePart';
import TLSegmentedChoice from './TLSegmentedChoice';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const FIELD_ID = 'segmented';

const OPTIONS = ['a', 'b', 'c', 'd', 'e'].map(value => ({ value, label: 'Option ' + value }));

/** Options a and b in the group "First", c and d in "Second", e in the trailing group without heading. */
const GROUPED = {
  groups: [{ label: 'First' }, { label: 'Second' }, {}],
  options: OPTIONS.map((option, index) => ({ ...option, group: index < 2 ? 0 : index < 4 ? 1 : 2 })),
};

/**
 * A layout for jsdom, which has none: the bar shows {@link barWidth} of its segments, each segment
 * is {@link SEGMENT_WIDTH} wide, side by side from the start of the bar. This is the bar on a
 * touch-only device, where the segments do not shrink and the bar scrolls (choice.css).
 */
const SEGMENT_WIDTH = 100;

/** The visible width of the bar; 200 shows two of the five segments. */
let barWidth = 200;

const scrollOffsets = new WeakMap<Element, number>();
const isBar = (e: Element) => e.classList.contains('tl-segmented');
const isSegment = (e: Element) => e.classList.contains('tl-segmented__segment');

/** Records each scroll of the bar, as the shared scroll logic (useScrollStrip) does it. */
const scrollTo = vi.fn(function (this: Element, options: ScrollToOptions) {
  this.scrollLeft = options.left ?? 0;
});

const saved: [string, PropertyDescriptor | undefined][] = [];
function stub(name: string, descriptor: PropertyDescriptor): void {
  saved.push([name, Object.getOwnPropertyDescriptor(Element.prototype, name)]);
  Object.defineProperty(Element.prototype, name, { configurable: true, ...descriptor });
}

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  registerPart('FieldValue', FieldValuePart);
  register('TLSegmentedChoice', TLSegmentedChoice);
  stub('clientWidth', { get(this: Element) { return isBar(this) ? barWidth : 0; } });
  stub('scrollWidth', {
    get(this: Element) { return isBar(this) ? Math.max(this.children.length * SEGMENT_WIDTH, barWidth) : 0; },
  });
  stub('scrollLeft', {
    get(this: Element) { return scrollOffsets.get(this) ?? 0; },
    set(this: Element, value: number) {
      scrollOffsets.set(this, value);
      this.dispatchEvent(new Event('scroll'));
    },
  });
  stub('scrollTo', { value: scrollTo });
  stub('getBoundingClientRect', {
    value(this: Element) {
      let left = 0;
      let width = 0;
      if (isBar(this)) {
        width = barWidth;
      } else if (isSegment(this)) {
        const bar = this.parentElement!;
        left = Array.from(bar.children).indexOf(this) * SEGMENT_WIDTH - bar.scrollLeft;
        width = SEGMENT_WIDTH;
      }
      return { left, right: left + width, top: 0, bottom: 0, width, height: 0, x: left, y: 0, toJSON: () => ({}) };
    },
  });
});

beforeEach(() => {
  barWidth = 200;
  scrollTo.mockClear();
});

afterEach(async () => {
  act(() => unmount(FIELD_ID));
  findMountPoint(FIELD_ID)?.remove();
  vi.unstubAllGlobals();
  await settle();
});

afterAll(() => {
  for (const [name, descriptor] of saved.reverse()) {
    if (descriptor) {
      Object.defineProperty(Element.prototype, name, descriptor);
    } else {
      delete (Element.prototype as unknown as Record<string, unknown>)[name];
    }
  }
  document.body.replaceChildren();
});

/** Mounts the segmented choice with the given state. */
function mountSegmented(state: Record<string, unknown>): void {
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, FIELD_ID);
  document.body.appendChild(element);
  act(() => mount(FIELD_ID, 'TLSegmentedChoice',
    { display: 'segmented', options: OPTIONS, value: [], ...state }, 'w', '/ctx'));
}

/** Sends the given selection as the server does after a change. */
function serverSelects(...values: string[]): void {
  act(() => sse.deliver(FIELD_ID, { value: OPTIONS.filter(option => values.includes(option.value)) }));
}

/** Waits until the command channel and the translation requests are idle. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

function bar(): HTMLElement {
  return document.querySelector<HTMLElement>('.tl-segmented')!;
}

function segment(index: number): HTMLButtonElement {
  return bar().querySelectorAll<HTMLButtonElement>('.tl-segmented__segment')[index];
}

/** The element of the field: the bar, the blocks of the grouped options, or the displayed values. */
function root(): HTMLElement {
  return document.getElementById(FIELD_ID)!;
}

/** The segments of all bars, in order. */
function allSegments(): HTMLButtonElement[] {
  return [...root().querySelectorAll<HTMLButtonElement>('.tl-segmented__segment')];
}

/** The offsets the bar was scrolled to, in order. */
function scrolledTo(): (number | undefined)[] {
  return scrollTo.mock.calls.map(([options]) => options.left);
}

describe('a segmented choice wider than its bar', () => {
  it('shows the selected segment when it appears', () => {
    mountSegmented({ value: [OPTIONS[3]] });

    // Segment 3 spans 300 to 400: the bar shows 200 to 400.
    expect(scrolledTo()).toEqual([200]);
    expect(bar().scrollLeft).toBe(200);
  });

  it('keeps the selection in view when it changes', () => {
    mountSegmented({ value: [OPTIONS[0]] });
    expect(scrolledTo()).toEqual([]);

    serverSelects('e');

    expect(scrolledTo()).toEqual([300]);
  });

  it('shows the segment the arrow key moves to at once, before the server answers', () => {
    mountSegmented({ value: [OPTIONS[1]] });

    act(() => {
      segment(1).dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true, cancelable: true }));
    });

    expect(document.activeElement).toBe(segment(2));
    expect(scrolledTo()).toEqual([100]);
  });

  it('shows a segment that gets the focus', () => {
    mountSegmented({ value: [], multiSelect: true });

    act(() => segment(4).focus());

    expect(scrolledTo()).toEqual([300]);
  });

  it('shows a tapped segment that gets no focus, as in iOS Safari', () => {
    mountSegmented({ value: [], multiSelect: true });

    // iOS Safari gives a tapped button no focus: only the click is there.
    act(() => segment(4).click());

    expect(document.activeElement).not.toBe(segment(4));
    expect(scrolledTo()).toEqual([300]);
  });

  it('of several values shows the first selected one when it appears, and stays where a change is made', () => {
    mountSegmented({ value: [OPTIONS[2]], multiSelect: true });
    expect(scrolledTo()).toEqual([100]);

    // A press on segment 4 adds it; the server confirms. Showing the first selected again would scroll
    // the pressed segment away.
    act(() => { bar().scrollLeft = 300; });
    serverSelects('c', 'e');

    expect(scrolledTo()).toEqual([100]);
    expect(bar().scrollLeft).toBe(300);
  });

  it('leaves a turn of the mouse wheel to the content around it', () => {
    mountSegmented({ value: [OPTIONS[0]] });
    const turn = new WheelEvent('wheel', { deltaY: 120, bubbles: true, cancelable: true });

    act(() => { bar().dispatchEvent(turn); });

    // The field sits in scrolled content: the page scrolls on, the bar stays.
    expect(turn.defaultPrevented).toBe(false);
    expect(bar().scrollLeft).toBe(0);
  });
});

describe('a segmented choice that fits its bar', () => {
  it('is never scrolled, as with a mouse, where the segments shrink to fit', () => {
    barWidth = OPTIONS.length * SEGMENT_WIDTH;
    mountSegmented({ value: [OPTIONS[4]] });
    serverSelects('a');
    act(() => segment(3).focus());

    expect(scrolledTo()).toEqual([]);
  });
});

describe('a segmented choice with grouped options', () => {
  it('shows one bar per group, each under its heading, the trailing group without heading', () => {
    barWidth = 1000;
    mountSegmented(GROUPED);

    expect(root().classList.contains('tl-option-groups')).toBe(true);
    expect(root().getAttribute('role')).toBe('radiogroup');
    const bars = [...root().querySelectorAll('.tl-segmented')];
    expect(bars.map((b) => b.querySelectorAll('.tl-segmented__segment').length)).toEqual([2, 2, 1]);
    expect([...root().querySelectorAll('.tl-option-groups__label')].map((h) => h.textContent))
      .toEqual(['First', 'Second']);
    const named = [...root().querySelectorAll<HTMLElement>('[role="group"]')];
    expect(named.map((g) => document.getElementById(g.getAttribute('aria-labelledby')!)!.textContent))
      .toEqual(['First', 'Second']);
  });

  it('lays the blocks side by side where the field is laid out horizontally', () => {
    barWidth = 1000;
    mountSegmented({ ...GROUPED, orientation: 'horizontal' });

    expect(root().classList.contains('tl-option-groups--horizontal')).toBe(true);
  });

  it('moves the selection with the arrow keys from the last segment of one bar to the first of the next', () => {
    barWidth = 1000;
    mountSegmented({ ...GROUPED, value: [OPTIONS[1]] });

    act(() => {
      allSegments()[1].dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', bubbles: true, cancelable: true }));
    });

    expect(document.activeElement).toBe(allSegments()[2]);
  });

  it('keeps the selected segment of each bar in view, as the bar without groups does', () => {
    // The first bar holds four segments and shows two of them.
    mountSegmented({
      groups: [{ label: 'First' }, {}],
      options: OPTIONS.map((option, index) => ({ ...option, group: index < 4 ? 0 : 1 })),
      value: [OPTIONS[3]],
    });

    // Segment 3 spans 300 to 400 of the first bar: the bar shows 200 to 400.
    expect(scrolledTo()).toEqual([200]);
    expect(root().querySelector<HTMLElement>('.tl-segmented')!.scrollLeft).toBe(200);
  });

  it('shows a tapped segment in its own bar', () => {
    mountSegmented({
      groups: [{ label: 'First' }, {}],
      options: OPTIONS.map((option, index) => ({ ...option, group: index < 4 ? 0 : 1 })),
      value: [],
      multiSelect: true,
    });

    act(() => allSegments()[2].click());

    expect(scrolledTo()).toEqual([100]);
  });
});

describe.each([
  {
    kind: 'one value', state: {}, before: ['b'], shownBefore: 'Option b',
    pressed: 3, after: ['d'], shownAfter: 'Option d',
  },
  {
    kind: 'several values', state: { multiSelect: true }, before: ['b', 'c'], shownBefore: 'Option b, Option c',
    pressed: 4, after: ['b', 'c', 'e'], shownAfter: 'Option b, Option c, Option e',
  },
  {
    kind: 'grouped options', state: GROUPED, before: ['b'], shownBefore: 'First: Option b',
    pressed: 3, after: ['d'], shownAfter: 'Second: Option d',
  },
  {
    kind: 'several values of grouped options', state: { ...GROUPED, multiSelect: true },
    before: ['b'], shownBefore: 'First: Option b',
    pressed: 3, after: ['b', 'd'], shownAfter: 'First: Option b; Second: Option d',
  },
])('a segmented choice of $kind in a form switching between display and edit mode', (
  { state, before, shownBefore, pressed, after, shownAfter }
) => {
  const options = (state as Partial<typeof GROUPED>).options ?? OPTIONS;
  const valuesOf = (ids: string[]) => options.filter(option => ids.includes(option.value));

  /** Sends the given change of the state as the server does. */
  function serverSends(patch: Record<string, unknown>): void {
    act(() => sse.deliver(FIELD_ID, patch));
  }

  /** The values whose segments are filled. */
  function filled(): string[] {
    return allSegments().flatMap((element, index) =>
      element.matches('[aria-checked="true"], [aria-pressed="true"]') ? [options[index].value] : []);
  }

  /** The values sent by the field, in order. */
  function sentValues(): unknown[] {
    return vi.mocked(fetch).mock.calls
      .map(([, init]) => JSON.parse(String(init?.body ?? '{}')))
      .filter(body => body.command === CMD_VALUE_CHANGED)
      .map(body => body.arguments.value);
  }

  /** The field displays its values as text, without any segment. */
  function expectDisplay(text: string): void {
    expect(allSegments()).toEqual([]);
    expect(root().textContent).toBe(text);
  }

  it('shows its value in each mode, sends a choice, and shows the chosen value afterwards', async () => {
    mountSegmented({ ...state, value: valuesOf(before), editable: false });
    expectDisplay(shownBefore);

    serverSends({ editable: true });
    expect(filled()).toEqual(before);

    act(() => allSegments()[pressed].click());
    expect(filled()).toEqual(after);
    await settle();
    expect(sentValues()).toEqual([after]);

    serverSends({ value: valuesOf(after), editable: false });
    expectDisplay(shownAfter);

    serverSends({ editable: true });
    expect(filled()).toEqual(after);
  });

  it('shows its value after a switch made while the field was hidden', async () => {
    mountSegmented({ ...state, value: valuesOf(before), editable: false });

    serverSends({ hidden: true });
    serverSends({ editable: true });
    serverSends({ hidden: false });
    expect(findMountPoint(FIELD_ID)!.style.display).toBe('');
    expect(filled()).toEqual(before);

    act(() => allSegments()[pressed].click());
    await settle();
    expect(sentValues()).toEqual([after]);

    serverSends({ hidden: true });
    serverSends({ value: valuesOf(after), editable: false });
    serverSends({ hidden: false });
    expectDisplay(shownAfter);
  });
});

describe('a segmented choice wider than its bar, switched to edit mode', () => {
  it('shows the selected segment, and one that gets the focus', () => {
    mountSegmented({ value: [OPTIONS[3]], editable: false });

    act(() => sse.deliver(FIELD_ID, { editable: true }));
    expect(scrolledTo()).toEqual([200]);

    act(() => segment(0).focus());
    expect(scrolledTo()).toEqual([200, 0]);
  });
});
