import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import {
  EDGE_END, EDGE_START, PAGE_FRACTION, WHEEL_LINE_WIDTH, pageScrollStart, revealScrollStart, stripOverflow, wheelScrollDelta,
} from './scroll-strip';
import { TabStrip } from './TabStrip';

// The labels as given: no server to translate them.
vi.mock('./i18n', () => ({ useI18N: (keys: Record<string, string>) => keys }));

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

describe('stripOverflow', () => {
  it('reports no hidden content when the content fits', () => {
    expect(stripOverflow({ scrollStart: 0, clientWidth: 300, scrollWidth: 300 }))
      .toEqual({ overflows: false, canScrollStart: false, canScrollEnd: false });
    expect(stripOverflow({ scrollStart: 0, clientWidth: 300, scrollWidth: 120 }))
      .toEqual({ overflows: false, canScrollStart: false, canScrollEnd: false });
  });

  it('reports hidden content in each direction separately', () => {
    expect(stripOverflow({ scrollStart: 0, clientWidth: 300, scrollWidth: 800 }))
      .toEqual({ overflows: true, canScrollStart: false, canScrollEnd: true });
    expect(stripOverflow({ scrollStart: 200, clientWidth: 300, scrollWidth: 800 }))
      .toEqual({ overflows: true, canScrollStart: true, canScrollEnd: true });
    expect(stripOverflow({ scrollStart: 500, clientWidth: 300, scrollWidth: 800 }))
      .toEqual({ overflows: true, canScrollStart: true, canScrollEnd: false });
  });

  it('ignores sub-pixel remainders at the ends', () => {
    expect(stripOverflow({ scrollStart: 0.3, clientWidth: 300, scrollWidth: 800.4 }))
      .toEqual({ overflows: true, canScrollStart: false, canScrollEnd: true });
    expect(stripOverflow({ scrollStart: 499.8, clientWidth: 300, scrollWidth: 800 }))
      .toEqual({ overflows: true, canScrollStart: true, canScrollEnd: false });
    expect(stripOverflow({ scrollStart: 0, clientWidth: 300, scrollWidth: 300.4 }).overflows).toBe(false);
  });

});

describe('revealScrollStart', () => {
  const g = { scrollStart: 200, clientWidth: 300, scrollWidth: 1000 };

  it('keeps the offset for an element already in view', () => {
    expect(revealScrollStart(g, { start: 200, end: 300 })).toBe(200);
    expect(revealScrollStart(g, { start: 400, end: 500 })).toBe(200);
  });

  it('moves a hidden element to the edge it was hidden behind', () => {
    expect(revealScrollStart(g, { start: 50, end: 150 })).toBe(50);
    expect(revealScrollStart(g, { start: 150, end: 250 })).toBe(150);
    expect(revealScrollStart(g, { start: 600, end: 700 })).toBe(400);
    expect(revealScrollStart(g, { start: 450, end: 550 })).toBe(250);
  });

  it('shows an element wider than the strip from its start', () => {
    expect(revealScrollStart(g, { start: 300, end: 700 })).toBe(300);
  });

  it('stays inside the scroll range', () => {
    expect(revealScrollStart(g, { start: 900, end: 1000 })).toBe(700);
    expect(revealScrollStart({ scrollStart: 0, clientWidth: 300, scrollWidth: 300 }, { start: 0, end: 100 })).toBe(0);
  });

  describe('with ends covered by overlays', () => {
    const insets = { start: 30, end: 20 };

    it('keeps an element clear of the overlays in view', () => {
      expect(revealScrollStart(g, { start: 230, end: 330 }, insets)).toBe(200);
      expect(revealScrollStart(g, { start: 380, end: 480 }, insets)).toBe(200);
    });

    it('moves an element out from under an overlay', () => {
      // Under the start overlay (200..230).
      expect(revealScrollStart(g, { start: 210, end: 310 }, insets)).toBe(180);
      // Under the end overlay (480..500).
      expect(revealScrollStart(g, { start: 400, end: 490 }, insets)).toBe(210);
    });

    it('moves a hidden element next to the overlay of the edge it was hidden behind', () => {
      expect(revealScrollStart(g, { start: 50, end: 150 }, insets)).toBe(20);
      expect(revealScrollStart(g, { start: 600, end: 700 }, insets)).toBe(420);
    });

    it('goes no further than the scroll range at an end', () => {
      expect(revealScrollStart(g, { start: 0, end: 100 }, insets)).toBe(0);
      expect(revealScrollStart(g, { start: 900, end: 1000 }, insets)).toBe(700);
    });
  });
});

describe('pageScrollStart', () => {
  const g = { scrollStart: 500, clientWidth: 400, scrollWidth: 1500 };

  it('moves by a share of the visible width', () => {
    expect(pageScrollStart(g, EDGE_END)).toBe(500 + 400 * PAGE_FRACTION);
    expect(pageScrollStart(g, EDGE_START)).toBe(500 - 400 * PAGE_FRACTION);
  });

  it('stops at the ends', () => {
    expect(pageScrollStart({ ...g, scrollStart: 50 }, EDGE_START)).toBe(0);
    expect(pageScrollStart({ ...g, scrollStart: 1000 }, EDGE_END)).toBe(1100);
  });
});

describe('wheelScrollDelta', () => {
  const overflowing = { scrollStart: 100, clientWidth: 300, scrollWidth: 800 };
  const turn = (deltaY: number, more: Partial<WheelEvent> = {}) =>
    ({ deltaX: 0, deltaY, deltaMode: WheelEvent.DOM_DELTA_PIXEL, ctrlKey: false, ...more });

  it('scrolls by the vertical turn in pixels', () => {
    expect(wheelScrollDelta(turn(53), overflowing)).toBe(53);
    expect(wheelScrollDelta(turn(-120), overflowing)).toBe(-120);
  });

  it('converts lines and pages to pixels', () => {
    expect(wheelScrollDelta(turn(3, { deltaMode: WheelEvent.DOM_DELTA_LINE }), overflowing)).toBe(3 * WHEEL_LINE_WIDTH);
    expect(wheelScrollDelta(turn(-1, { deltaMode: WheelEvent.DOM_DELTA_PAGE }), overflowing)).toBe(-300);
  });

  it('takes a turn at an end as well', () => {
    expect(wheelScrollDelta(turn(50), { ...overflowing, scrollStart: 500 })).toBe(50);
    expect(wheelScrollDelta(turn(-50), { ...overflowing, scrollStart: 0 })).toBe(-50);
  });

  it('leaves zoom, horizontal movements and fitting content to the browser', () => {
    expect(wheelScrollDelta(turn(50, { ctrlKey: true }), overflowing)).toBeNull();
    expect(wheelScrollDelta(turn(50, { deltaX: 60 }), overflowing)).toBeNull();
    expect(wheelScrollDelta(turn(50, { deltaX: -50 }), overflowing)).toBeNull();
    expect(wheelScrollDelta(turn(0), overflowing)).toBeNull();
    expect(wheelScrollDelta(turn(50), { scrollStart: 0, clientWidth: 300, scrollWidth: 300 })).toBeNull();
  });
});

/**
 * A layout for jsdom, which has none: the tab list is as wide as the strip, {@link stripWidth}. Each
 * tab is {@link TAB_WIDTH} wide, side by side from the start of the list. A scroll button not hidden
 * lies over its end of the list, {@link BUTTON_GAP} from the edge and {@link BUTTON_WIDTH} wide; it
 * takes no width of the list. With {@link rightToLeft} the start is the right end, and the scroll
 * offset counts from 0 at the start down to negative values, as browsers report it.
 */
const STRIP_WIDTH = 250;
const TAB_WIDTH = 100;
const BUTTON_GAP = 4;
const BUTTON_WIDTH = 24;

/** The width a shown scroll button covers at its end of the list. */
const COVERED = BUTTON_GAP + BUTTON_WIDTH;

/** The current width of the strip; a test changes it to imitate a resize of the container. */
let stripWidth = STRIP_WIDTH;

/** Whether the strip lays out from right to left; a test sets it together with the attribute dir="rtl". */
let rightToLeft = false;

/**
 * A resize observer for jsdom, which has none: delivers a resize of an element only when a test
 * calls {@link resized}, to every observer watching the element.
 */
class FakeResizeObserver {
  static readonly all = new Set<FakeResizeObserver>();

  private readonly _observed = new Set<Element>();

  constructor(private readonly _callback: ResizeObserverCallback) {
    FakeResizeObserver.all.add(this);
  }

  observe(element: Element): void { this._observed.add(element); }

  unobserve(element: Element): void { this._observed.delete(element); }

  disconnect(): void { this._observed.clear(); }

  deliver(element: Element): void {
    if (this._observed.has(element)) {
      this._callback([{ target: element } as ResizeObserverEntry], this as unknown as ResizeObserver);
    }
  }
}

/** Reports a size change of the given element to the resize observers watching it. */
function resized(element: Element): void {
  act(() => {
    for (const observer of FakeResizeObserver.all) {
      observer.deliver(element);
    }
  });
}

const scrollOffsets = new WeakMap<Element, number>();
const isList = (e: Element) => e.getAttribute('role') === 'tablist';
const edgeOf = (e: Element) => e.getAttribute('data-tl-edge');
const tabsOf = (list: Element) => list.querySelectorAll('[role="tab"]').length;

/** The width of a tab list: the whole strip. */
function listWidthOf(): number {
  return stripWidth;
}

const saved: [string, PropertyDescriptor | undefined][] = [];
function stub(name: string, descriptor: PropertyDescriptor): void {
  saved.push([name, Object.getOwnPropertyDescriptor(Element.prototype, name)]);
  Object.defineProperty(Element.prototype, name, { configurable: true, ...descriptor });
}

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  globalThis.ResizeObserver = FakeResizeObserver as unknown as typeof ResizeObserver;
  stub('clientWidth', { get(this: Element) { return isList(this) ? listWidthOf() : 0; } });
  stub('scrollWidth', {
    get(this: Element) { return isList(this) ? Math.max(tabsOf(this) * TAB_WIDTH, listWidthOf()) : 0; },
  });
  stub('scrollLeft', {
    get(this: Element) { return scrollOffsets.get(this) ?? 0; },
    set(this: Element, value: number) {
      scrollOffsets.set(this, value);
      this.dispatchEvent(new Event('scroll'));
    },
  });
  stub('scrollTo', {
    value(this: Element, options: ScrollToOptions) { this.scrollLeft = options.left ?? 0; },
  });
  stub('getBoundingClientRect', {
    value(this: Element) {
      let left = 0;
      let width = 0;
      if (isList(this)) {
        width = listWidthOf();
      } else if (edgeOf(this) && !(this as HTMLElement).hidden) {
        left = (edgeOf(this) === EDGE_START) !== rightToLeft ? BUTTON_GAP : listWidthOf() - COVERED;
        width = BUTTON_WIDTH;
      } else if (this.getAttribute('role') === 'tab') {
        const list = this.parentElement!;
        const fromStart = Array.from(list.children).indexOf(this) * TAB_WIDTH;
        left = rightToLeft ? listWidthOf() - fromStart - TAB_WIDTH - list.scrollLeft : fromStart - list.scrollLeft;
        width = TAB_WIDTH;
      }
      return { left, right: left + width, top: 0, bottom: 0, width, height: 0, x: left, y: 0, toJSON: () => ({}) };
    },
  });
});

afterAll(() => {
  delete (globalThis as { ResizeObserver?: unknown }).ResizeObserver;
  for (const [name, descriptor] of saved.reverse()) {
    if (descriptor) {
      Object.defineProperty(Element.prototype, name, descriptor);
    } else {
      delete (Element.prototype as unknown as Record<string, unknown>)[name];
    }
  }
});

describe('TabStrip', () => {
  let container: HTMLDivElement;
  let root: Root;

  function mount(): void {
    container = document.createElement('div');
    document.body.appendChild(container);
    root = createRoot(container);
  }

  function render(count: number, selected: string): void {
    act(() => {
      root.render(
        <TabStrip selected={selected} onKeyDown={() => {}}>
          {Array.from({ length: count }, (_, i) => (
            <button key={i} type="button" role="tab" aria-selected={'t' + i === selected}>{'Tab ' + i}</button>
          ))}
        </TabStrip>,
      );
    });
  }

  const list = () => container.querySelector<HTMLElement>('[role="tablist"]')!;
  const scrollButton = (edge: string) => container.querySelector<HTMLElement>(`[data-tl-edge="${edge}"]`)!;
  /** The edges with a scroll button shown over them, because tabs are hidden behind them. */
  const shown = () => [EDGE_START, EDGE_END].filter(edge => !scrollButton(edge).hidden);
  /** Presses the scroll button of the given edge. */
  const press = (edge: string) => act(() => scrollButton(edge).querySelector('button')!.click());

  /** Whether the selected tab lies completely inside the visible part of the list, clear of the scroll buttons. */
  function selectedFullyVisible(): boolean {
    const tab = list().querySelector('[aria-selected="true"]')!.getBoundingClientRect();
    const box = list().getBoundingClientRect();
    const start = scrollButton(EDGE_START).hidden ? box.left : scrollButton(EDGE_START).getBoundingClientRect().right;
    const end = scrollButton(EDGE_END).hidden ? box.right : scrollButton(EDGE_END).getBoundingClientRect().left;
    return tab.left >= start && tab.right <= end;
  }

  afterEach(() => {
    act(() => root.unmount());
    container.remove();
    FakeResizeObserver.all.clear();
    stripWidth = STRIP_WIDTH;
    rightToLeft = false;
  });

  it('shows no scroll button while the tabs fit', () => {
    mount();
    render(2, 't1');
    expect(shown()).toEqual([]);
    expect(list().clientWidth).toBe(STRIP_WIDTH);
    expect(list().scrollLeft).toBe(0);
  });

  it('shows a button only over an end with hidden tabs, without narrowing the list', () => {
    mount();
    render(6, 't0');
    const max = 600 - STRIP_WIDTH;
    // At the start only the end button: the first tab is free.
    expect(shown()).toEqual([EDGE_END]);
    expect(list().clientWidth).toBe(STRIP_WIDTH);

    // In the middle both.
    act(() => { list().scrollLeft = 150; });
    expect(shown()).toEqual([EDGE_START, EDGE_END]);
    expect(list().clientWidth).toBe(STRIP_WIDTH);

    // At the end only the start button: the last tab is free.
    act(() => { list().scrollLeft = max; });
    expect(shown()).toEqual([EDGE_START]);

    act(() => { list().scrollLeft = 0; });
    expect(shown()).toEqual([EDGE_END]);
  });

  it('labels the buttons and keeps them out of the tab order', () => {
    mount();
    render(6, 't0');
    const button = scrollButton(EDGE_END).querySelector('button')!;
    expect(button.getAttribute('aria-label')).toBe('Show next tabs');
    expect(button.tabIndex).toBe(-1);
    expect(scrollButton(EDGE_START).querySelector('button')!.getAttribute('aria-label')).toBe('Show previous tabs');
  });

  it('pages to both ends, the button of a reached end disappearing', () => {
    mount();
    render(6, 't0');
    const max = 600 - STRIP_WIDTH;

    press(EDGE_END);
    expect(list().scrollLeft).toBeCloseTo(STRIP_WIDTH * PAGE_FRACTION);
    expect(shown()).toEqual([EDGE_START, EDGE_END]);
    press(EDGE_END);
    expect(list().scrollLeft).toBe(max);
    expect(shown()).toEqual([EDGE_START]);
    expect(list().clientWidth).toBe(STRIP_WIDTH);

    press(EDGE_START);
    expect(list().scrollLeft).toBeCloseTo(max - STRIP_WIDTH * PAGE_FRACTION);
    expect(shown()).toEqual([EDGE_START, EDGE_END]);
    press(EDGE_START);
    expect(list().scrollLeft).toBe(0);
    expect(shown()).toEqual([EDGE_END]);
  });

  it('hides the buttons when the tabs fit again', () => {
    mount();
    render(6, 't0');
    expect(shown()).toEqual([EDGE_END]);
    stripWidth = 600;
    resized(list());
    expect(shown()).toEqual([]);
  });

  it('reveals the last tab completely when the overflow starts with it selected', () => {
    mount();
    render(6, 't5');
    expect(selectedFullyVisible()).toBe(true);
    expect(list().scrollLeft).toBe(600 - STRIP_WIDTH);
    expect(shown()).toEqual([EDGE_START]);
  });

  it('keeps the selected tab in view and clear of the buttons by scrolling the list only', () => {
    mount();
    render(6, 't0');
    expect(list().scrollLeft).toBe(0);

    // Tab 4 (400..500) is hidden behind the end: it moves next to the end button.
    render(6, 't4');
    expect(list().scrollLeft).toBe(500 - STRIP_WIDTH + COVERED);
    expect(selectedFullyVisible()).toBe(true);
    expect(shown()).toEqual([EDGE_START, EDGE_END]);

    // Tab 3 (300..400) lies partly under the start button: it moves next to it.
    render(6, 't3');
    expect(list().scrollLeft).toBe(300 - COVERED);
    expect(selectedFullyVisible()).toBe(true);

    render(6, 't5');
    expect(list().scrollLeft).toBe(600 - STRIP_WIDTH);
    expect(selectedFullyVisible()).toBe(true);
    expect(shown()).toEqual([EDGE_START]);
  });

  /** Turns the mouse wheel over the tab list; whether the list took the event (cancelled it). */
  function wheel(init: WheelEventInit): boolean {
    const event = new WheelEvent('wheel', { bubbles: true, cancelable: true, ...init });
    act(() => { list().dispatchEvent(event); });
    return event.defaultPrevented;
  }

  it('scrolls the overflowing tabs sideways by the turn of the wheel', () => {
    mount();
    render(6, 't0');
    expect(wheel({ deltaY: 50 })).toBe(true);
    expect(list().scrollLeft).toBe(50);
    expect(shown()).toEqual([EDGE_START, EDGE_END]);

    expect(wheel({ deltaY: 2, deltaMode: WheelEvent.DOM_DELTA_LINE })).toBe(true);
    expect(list().scrollLeft).toBe(50 + 2 * WHEEL_LINE_WIDTH);

    expect(wheel({ deltaY: -1, deltaMode: WheelEvent.DOM_DELTA_PAGE })).toBe(true);
    expect(list().scrollLeft).toBe(0);
    expect(shown()).toEqual([EDGE_END]);
  });

  it('takes the wheel at the ends of overflowing tabs, without scrolling past them', () => {
    mount();
    render(6, 't0');
    const max = 600 - STRIP_WIDTH;
    expect(wheel({ deltaY: -40 })).toBe(true);
    expect(list().scrollLeft).toBe(0);

    expect(wheel({ deltaY: 1000 })).toBe(true);
    expect(list().scrollLeft).toBe(max);
    expect(wheel({ deltaY: 40 })).toBe(true);
    expect(list().scrollLeft).toBe(max);
    expect(shown()).toEqual([EDGE_START]);
  });

  it('leaves the wheel to the browser while the tabs fit', () => {
    mount();
    render(2, 't0');
    expect(wheel({ deltaY: 50 })).toBe(false);
    expect(list().scrollLeft).toBe(0);
  });

  it('leaves zoom and horizontal movements to the browser', () => {
    mount();
    render(6, 't0');
    expect(wheel({ deltaY: 50, ctrlKey: true })).toBe(false);
    expect(wheel({ deltaX: 50, deltaY: 20 })).toBe(false);
    expect(list().scrollLeft).toBe(0);
  });

  it('reveals the selected tab again when the container resizes', () => {
    mount();
    render(6, 't0');
    act(() => { list().scrollLeft = 150; });
    stripWidth = 230;
    resized(list());
    expect(list().scrollLeft).toBe(0);
    expect(shown()).toEqual([EDGE_END]);
  });

  it('reveals the selected tab again when a tab changes its size', () => {
    mount();
    render(6, 't1');
    act(() => { list().scrollLeft = 300; });
    resized(list().children[3]);
    // Clear of the start button, which stays: tabs remain hidden before.
    expect(list().scrollLeft).toBe(TAB_WIDTH - COVERED);
    expect(shown()).toEqual([EDGE_START, EDGE_END]);
  });

  describe('from right to left', () => {
    /** Mounts the strip in a container with dir="rtl": the start is the right end, the scroll offset negative. */
    function mountRtl(): void {
      rightToLeft = true;
      mount();
      container.setAttribute('dir', 'rtl');
    }

    /** Whether the selected tab lies completely inside the visible part, clear of the buttons (start right, end left). */
    function selectedFullyVisibleRtl(): boolean {
      const tab = list().querySelector('[aria-selected="true"]')!.getBoundingClientRect();
      const box = list().getBoundingClientRect();
      const right = scrollButton(EDGE_START).hidden ? box.right : scrollButton(EDGE_START).getBoundingClientRect().left;
      const left = scrollButton(EDGE_END).hidden ? box.left : scrollButton(EDGE_END).getBoundingClientRect().right;
      return tab.left >= left && tab.right <= right;
    }

    it('shows the button of the start over the right end once the tabs are scrolled towards the end', () => {
      mountRtl();
      render(6, 't0');
      const max = 600 - STRIP_WIDTH;
      expect(shown()).toEqual([EDGE_END]);

      act(() => { list().scrollLeft = -150; });
      expect(shown()).toEqual([EDGE_START, EDGE_END]);

      act(() => { list().scrollLeft = -max; });
      expect(shown()).toEqual([EDGE_START]);
    });

    it('pages towards the end into negative offsets', () => {
      mountRtl();
      render(6, 't0');
      press(EDGE_END);
      expect(list().scrollLeft).toBeCloseTo(-STRIP_WIDTH * PAGE_FRACTION);
      press(EDGE_END);
      expect(list().scrollLeft).toBe(-(600 - STRIP_WIDTH));
      press(EDGE_START);
      press(EDGE_START);
      expect(list().scrollLeft).toBe(0);
    });

    it('keeps the selected tab clear of the buttons', () => {
      mountRtl();
      render(6, 't0');
      render(6, 't4');
      expect(list().scrollLeft).toBe(-(500 - STRIP_WIDTH + COVERED));
      expect(selectedFullyVisibleRtl()).toBe(true);
      render(6, 't3');
      expect(list().scrollLeft).toBe(-(300 - COVERED));
      expect(selectedFullyVisibleRtl()).toBe(true);
    });

    it('scrolls towards the end on a downward turn of the wheel', () => {
      mountRtl();
      render(6, 't0');
      const event = new WheelEvent('wheel', { bubbles: true, cancelable: true, deltaY: 50 });
      act(() => { list().dispatchEvent(event); });
      expect(list().scrollLeft).toBe(-50);
      expect(shown()).toEqual([EDGE_START, EDGE_END]);
    });
  });
});
