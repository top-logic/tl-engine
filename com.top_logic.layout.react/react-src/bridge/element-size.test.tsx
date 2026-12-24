import React, { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';
import { useColumnWidth, useElementHeight, useElementWidth, useScrollsVertically } from './element-size';
import { FakeResizeObserver, isObserved, reportResize } from './resize-observer-testing';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** The attribute giving an element its size in pixels, in both directions (jsdom has no layout). */
const SIZE = 'data-size';

/** The attribute giving an element the height of its content in pixels. */
const CONTENT = 'data-content';

const pixels = (element: Element, attribute: string) => Number(element.getAttribute(attribute) ?? 0);

/** The element rendered into the measured ref: a key naming it, and its size. */
interface Shown {
  readonly name: string;
  readonly size: number;
  readonly content?: number;
}

/** A hook under test, with the measured value as text. */
type Measuring = (ref: React.RefObject<HTMLElement | null>, active: boolean) => number | boolean;

let host: HTMLElement;
let root: Root;
let value: number | boolean;
let renders: number;

function Probe({ use, shown, active }: { use: Measuring; shown: Shown | null; active: boolean }) {
  const ref = React.useRef<HTMLDivElement>(null);
  value = use(ref, active);
  renders++;
  return shown && (
    <div key={shown.name} id={shown.name} ref={ref} {...{ [SIZE]: shown.size, [CONTENT]: shown.content ?? 0 }} />
  );
}

function show(use: Measuring, shown: Shown | null, active = true): void {
  act(() => root.render(<Probe use={use} shown={shown} active={active} />));
}

const byId = (id: string): HTMLElement => document.getElementById(id)!;

function resize(element: HTMLElement, size: number): void {
  element.setAttribute(SIZE, String(size));
  act(() => reportResize(element));
}

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

beforeEach(() => {
  vi.stubGlobal('ResizeObserver', FakeResizeObserver);
  for (const property of ['offsetWidth', 'clientHeight'] as const) {
    vi.spyOn(HTMLElement.prototype, property, 'get').mockImplementation(function (this: HTMLElement) {
      return pixels(this, SIZE);
    });
  }
  vi.spyOn(HTMLElement.prototype, 'scrollHeight', 'get').mockImplementation(function (this: HTMLElement) {
    return pixels(this, CONTENT);
  });
  host = document.createElement('div');
  document.body.appendChild(host);
  root = createRoot(host);
  renders = 0;
  FakeResizeObserver.created = 0;
});

afterEach(() => {
  act(() => root.unmount());
  host.remove();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  FakeResizeObserver.all.clear();
});

describe.each<[string, Measuring]>([
  ['useElementWidth', ref => useElementWidth(ref)],
  ['useElementHeight', (ref, active) => useElementHeight(ref, active)],
])('%s', (_name, use) => {
  it('measures the element and reports its size changes', () => {
    show(use, { name: 'a', size: 100 });
    expect(value).toBe(100);

    resize(byId('a'), 70);
    expect(value).toBe(70);
  });

  it('follows the element that replaces the measured one', () => {
    show(use, { name: 'a', size: 100 });
    const former = byId('a');

    show(use, { name: 'b', size: 200 });
    expect(value).toBe(200);
    expect(isObserved(former)).toBe(false);

    resize(byId('b'), 250);
    expect(value).toBe(250);
  });

  it('measures and observes an element mounted later', () => {
    show(use, null);
    expect(value).toBe(0);

    show(use, { name: 'a', size: 100 });
    expect(value).toBe(100);
    resize(byId('a'), 70);
    expect(value).toBe(70);
  });

  it('measures 0 when the element goes, and releases it', () => {
    show(use, { name: 'a', size: 100 });
    show(use, null);
    expect(value).toBe(0);
    expect(FakeResizeObserver.all.size).toBe(0);
  });

  it('keeps its observer while the element stays', () => {
    show(use, { name: 'a', size: 100 });
    show(use, { name: 'a', size: 120 });
    show(use, { name: 'a', size: 120 });
    expect(value).toBe(120);
    expect(FakeResizeObserver.created).toBe(1);
  });

  it('disconnects when the component goes', () => {
    show(use, { name: 'a', size: 100 });
    act(() => root.render(null));
    expect(FakeResizeObserver.all.size).toBe(0);
  });

  it('measures without a ResizeObserver', () => {
    vi.stubGlobal('ResizeObserver', undefined);
    show(use, { name: 'a', size: 100 });
    expect(value).toBe(100);
    show(use, { name: 'b', size: 200 });
    expect(value).toBe(200);
  });
});

describe('useElementHeight', () => {
  const use: Measuring = (ref, active) => useElementHeight(ref, active);

  it('neither measures nor observes while not active', () => {
    show(use, { name: 'a', size: 100 }, false);
    expect(value).toBe(0);
    expect(FakeResizeObserver.created).toBe(0);

    show(use, { name: 'a', size: 100 }, true);
    expect(value).toBe(100);
    expect(isObserved(byId('a'))).toBe(true);

    show(use, { name: 'a', size: 100 }, false);
    expect(value).toBe(0);
    expect(isObserved(byId('a'))).toBe(false);
  });
});

describe('an arrangement changing the size it is chosen by', () => {
  it('does not render without end', () => {
    // Below 100 the element is laid out with 150, from 100 on with 50.
    const Restless = () => {
      const ref = React.useRef<HTMLDivElement>(null);
      const width = useElementWidth(ref);
      renders++;
      return <div ref={ref} {...{ [SIZE]: width < 100 ? 150 : 50 }} />;
    };
    act(() => root.render(<Restless />));
    expect(renders).toBe(2);
  });
});

describe('useScrollsVertically', () => {
  const use: Measuring = ref => useScrollsVertically(ref);

  it('tells whether the current element has more content than it shows', () => {
    show(use, { name: 'a', size: 100, content: 300 });
    expect(value).toBe(true);
    resize(byId('a'), 300);
    expect(value).toBe(false);

    show(use, { name: 'b', size: 100, content: 300 });
    expect(value).toBe(true);
    // Other content in an element of the same size.
    show(use, { name: 'b', size: 100, content: 80 });
    expect(value).toBe(false);
  });
});

describe('useColumnWidth', () => {
  const use: Measuring = (ref, active) => useColumnWidth(ref, active);

  /** Lets the computed style report the given display and column tracks. */
  function laidOut(display: string, gridTemplateColumns: string): void {
    vi.spyOn(window, 'getComputedStyle').mockReturnValue({ display, gridTemplateColumns } as CSSStyleDeclaration);
  }

  it.each([
    ['the widest track', 'grid', '300px 400.5px', 400.5],
    ['the tracks beside collapsed ones', 'grid', '392px 392px 0px', 392],
    ['the tracks between line names', 'grid', '[start] 392px [middle] 392px [end]', 392],
    ['the element without tracks', 'grid', 'none', 800],
    ['the element that is no grid', 'flex', 'repeat(2, 100px 1fr)', 800],
  ])('measures %s', (_case, display, tracks, expected) => {
    laidOut(display, tracks);
    show(use, { name: 'a', size: 800 });
    expect(value).toBe(expected);
  });

  it('measures 0 while the element is not laid out', () => {
    laidOut('grid', '400px');
    show(use, { name: 'a', size: 0 });
    expect(value).toBe(0);
  });

  it('sees with a render that the number of columns changed in an element of the same size', () => {
    laidOut('grid', '800px 0px');
    show(use, { name: 'a', size: 800 });
    expect(value).toBe(800);

    laidOut('grid', '392px 392px');
    show(use, { name: 'a', size: 800 });
    expect(value).toBe(392);
  });
});
