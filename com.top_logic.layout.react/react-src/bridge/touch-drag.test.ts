import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { ATTR_ARMED, LONG_PRESS_MS, installTouchDrag } from './touch-drag';

beforeAll(() => {
  // jsdom implements no drag and drop; its presence is what installs the gesture.
  vi.stubGlobal('DataTransfer', class {});
  installTouchDrag();
});

beforeEach(() => {
  vi.useFakeTimers();
});

afterEach(() => {
  dispatch('touchcancel', document.body);
  document.body.replaceChildren();
  vi.useRealTimers();
});

function dispatch(type: string, target: Element): void {
  const touch = { identifier: 1, clientX: 0, clientY: 0 };
  target.dispatchEvent(Object.assign(new Event(type, { bubbles: true, cancelable: true }), {
    touches: [touch],
    changedTouches: [touch],
  }));
}

/**
 * Rests a finger on the element with the ID `target` of the given markup, and answers the ID of the
 * element it picks up.
 */
function pickedUp(html: string): string | null {
  // Ends the gesture of a call before.
  dispatch('touchcancel', document.body);
  document.body.innerHTML = html;
  dispatch('touchstart', document.getElementById('target')!);
  vi.advanceTimersByTime(LONG_PRESS_MS);
  return document.querySelector(`[${ATTR_ARMED}]`)?.id ?? null;
}

describe('a finger resting within a draggable element', () => {
  it('picks the element up at its text', () => {
    expect(pickedUp('<div id="row" draggable="true"><span id="target">x</span></div>')).toBe('row');
  });

  it('picks the element up at a link that is not draggable itself', () => {
    expect(pickedUp('<div id="row" draggable="true"><a href="#" draggable="false"><i id="target"></i></a></div>'))
      .toBe('row');
    expect(pickedUp('<div id="row" draggable="true"><button id="target" draggable="false">x</button></div>'))
      .toBe('row');
  });

  it('picks up the nearest draggable element', () => {
    expect(pickedUp('<div id="list" draggable="true"><div id="card" draggable="true">'
      + '<a id="target" href="#" draggable="false">x</a></div></div>')).toBe('card');
  });

  it('picks up nothing at a button, an input, or another link', () => {
    for (const inner of ['<button id="target">x</button>', '<input id="target">', '<a id="target" href="#">x</a>']) {
      expect(pickedUp(`<div id="row" draggable="true">${inner}</div>`), inner).toBeNull();
    }
  });

  it('picks up nothing at a link within a button', () => {
    expect(pickedUp('<div id="row" draggable="true"><span role="button">'
      + '<a id="target" href="#" draggable="false">x</a></span></div>')).toBeNull();
  });
});
