import React from 'react';
import { flushSync } from 'react-dom';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { STATE_ATTR } from './css';
import { hiddenContent, MORE_ABOVE, MORE_BELOW, useScrollArea } from './scroll-area';

/** Gives the element the geometry a browser would report; jsdom has no layout. */
function layout(element: HTMLElement, clientHeight: number, scrollHeight: number, scrollTop = 0): void {
  for (const [name, value] of Object.entries({ clientHeight, scrollHeight })) {
    Object.defineProperty(element, name, { value, configurable: true });
  }
  Object.defineProperty(element, 'scrollTop', { value: scrollTop, configurable: true, writable: true });
}

/** A scrolling element with the given geometry. */
function area(clientHeight: number, scrollHeight: number, scrollTop = 0, overflowY = 'auto'): HTMLElement {
  const element = document.createElement('div');
  element.style.overflowY = overflowY;
  document.body.append(element);
  layout(element, clientHeight, scrollHeight, scrollTop);
  return element;
}

afterEach(() => document.body.replaceChildren());

describe('hiddenContent', () => {
  it('tells on which side content is hidden', () => {
    expect(hiddenContent(area(100, 100))).toEqual({ above: false, below: false });
    expect(hiddenContent(area(100, 300))).toEqual({ above: false, below: true });
    expect(hiddenContent(area(100, 300, 50))).toEqual({ above: true, below: true });
    expect(hiddenContent(area(100, 300, 200))).toEqual({ above: true, below: false });
  });

  it('takes the rounding of a zoomed display at the end for no content', () => {
    expect(hiddenContent(area(100, 301, 200.4)).below).toBe(false);
    expect(hiddenContent(area(100, 101)).below).toBe(false);
  });

  it('hides nothing in an element that does not scroll', () => {
    expect(hiddenContent(area(100, 300, 0, 'visible'))).toEqual({ above: false, below: false });
  });
});

describe('useScrollArea', () => {
  let host: HTMLElement;
  let root: Root;
  let renders = 0;

  function Area({ shown = true, title }: { shown?: boolean; title?: string }) {
    renders++;
    const ref = useScrollArea();
    return shown ? <div ref={ref} title={title} id="area" style={{ overflowY: 'auto' }}><details><p>Text</p></details></div> : null;
  }

  const element = () => document.getElementById('area')!;
  const words = () => (element().getAttribute(STATE_ATTR) ?? '').split(' ').filter(Boolean).sort();
  /** Lets the mutation observers report and the next frame measure. */
  const settle = async () => {
    await new Promise(resolve => setTimeout(resolve));
    await new Promise(resolve => requestAnimationFrame(resolve));
  };

  beforeEach(() => {
    renders = 0;
    host = document.createElement('div');
    document.body.append(host);
    root = createRoot(host);
    flushSync(() => root.render(<Area />));
  });

  afterEach(() => flushSync(() => root.unmount()));

  it('follows the scrolling, without rendering the component', () => {
    expect(words()).toEqual([]);
    for (const [top, expected] of [[0, [MORE_BELOW]], [50, [MORE_ABOVE, MORE_BELOW]], [200, [MORE_ABOVE]]] as const) {
      layout(element(), 100, 300, top);
      element().dispatchEvent(new Event('scroll'));
      expect(words()).toEqual(expected);
    }
    expect(renders).toBe(1);
  });

  it('follows a detail that is opened, text that arrives and a picture that is loaded, a transition that ends', async () => {
    const changes = [
      () => element().querySelector('details')!.setAttribute('open', ''),
      () => { element().querySelector('p')!.firstChild!.nodeValue = 'A long text'; },
      () => element().querySelector('p')!.append(document.createElement('img')),
      () => element().querySelector('img')!.dispatchEvent(new Event('load')),
      () => element().querySelector('details')!.dispatchEvent(new Event('transitionend', { bubbles: true })),
    ];
    for (const change of changes) {
      layout(element(), 100, 100);
      element().dispatchEvent(new Event('scroll'));
      expect(words()).toEqual([]);
      layout(element(), 100, 300);
      change();
      await settle();
      expect(words()).toEqual([MORE_BELOW]);
    }
  });

  it('comes to rest: the state it writes is no change to measure again', async () => {
    let measured = 0;
    layout(element(), 100, 300);
    Object.defineProperty(element(), 'scrollHeight', { get: () => { measured++; return 300; }, configurable: true });
    element().querySelector('details')!.setAttribute('open', '');
    await settle();
    await settle();
    await settle();
    expect(words()).toEqual([MORE_BELOW]);
    expect(measured).toBe(1);
  });

  it('keeps the state when the component renders again, and stops with the element', async () => {
    layout(element(), 100, 300);
    element().dispatchEvent(new Event('scroll'));
    flushSync(() => root.render(<Area title="changed" />));
    expect(words()).toEqual([MORE_BELOW]);
    const gone = element();
    flushSync(() => root.render(<Area shown={false} />));
    layout(gone, 100, 100);
    gone.dispatchEvent(new Event('scroll'));
    expect(gone.getAttribute(STATE_ATTR)).toBe(MORE_BELOW);
  });
});
