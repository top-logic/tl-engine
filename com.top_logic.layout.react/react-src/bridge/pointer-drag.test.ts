import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { DRAG_SHIELD_CLASS, startPointerDrag } from './pointer-drag';
import type { PointerDragOptions } from './pointer-drag';

let handle: HTMLElement;

/** A pointer event of the pointer 1 at the given point (jsdom has no PointerEvent). */
function pointer(type: string, x: number, y: number): PointerEvent {
  const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientX: x, clientY: y });
  Object.defineProperty(event, 'pointerId', { value: 1 });
  return event as PointerEvent;
}

function key(name: string): KeyboardEvent {
  const event = new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true });
  handle.dispatchEvent(event);
  return event;
}

/** Presses the handle and reports what the gesture calls. */
function press(options: Partial<PointerDragOptions> = {}) {
  const calls = { onMove: vi.fn(), onEnd: vi.fn(), onCancel: vi.fn() };
  startPointerDrag(pointer('pointerdown', 100, 100), { captureOn: handle, ...calls, ...options });
  return calls;
}

function move(x: number, y: number): void {
  handle.dispatchEvent(pointer('pointermove', x, y));
}

function release(x: number, y: number): void {
  handle.dispatchEvent(pointer('pointerup', x, y));
}

const shield = () => document.querySelector(`.${DRAG_SHIELD_CLASS}`);

beforeEach(() => {
  let captured = false;
  handle = document.createElement('div');
  handle.setPointerCapture = () => { captured = true; };
  handle.releasePointerCapture = () => { captured = false; };
  handle.hasPointerCapture = () => captured;
  document.body.append(handle);
});

afterEach(() => {
  // A gesture a test left running ends with its pointer.
  handle.dispatchEvent(pointer('pointercancel', 0, 0));
  document.body.replaceChildren();
});

describe('what makes a press a drag', () => {
  it('is a move of three pixels in any direction', () => {
    const calls = press();
    move(100, 102);
    expect(calls.onMove).toHaveBeenLastCalledWith(expect.anything(), false);
    expect(shield()).toBeNull();
    move(100, 103);
    expect(calls.onMove).toHaveBeenLastCalledWith(expect.anything(), true);
    expect(shield()).not.toBeNull();
    release(100, 103);
    expect(calls.onEnd).toHaveBeenCalledWith(expect.anything(), true);
    expect(shield()).toBeNull();
  });

  it('is only a move along the given axis', () => {
    const calls = press({ axis: 'x' });
    move(102, 400);
    release(102, 400);
    expect(calls.onEnd).toHaveBeenCalledWith(expect.anything(), false);
  });

  it('is a move as far as the given threshold', () => {
    const calls = press({ threshold: 8 });
    move(107, 100);
    expect(calls.onMove).toHaveBeenLastCalledWith(expect.anything(), false);
    move(92, 100);
    expect(calls.onMove).toHaveBeenLastCalledWith(expect.anything(), true);
  });
});

describe('cancelling a drag', () => {
  it('happens on Escape, which nothing else on the page sees', () => {
    const page = vi.fn();
    handle.addEventListener('keydown', page);
    const calls = press();
    move(150, 100);
    const escape = key('Escape');
    expect(calls.onCancel).toHaveBeenCalledTimes(1);
    expect(escape.defaultPrevented).toBe(true);
    expect(page).not.toHaveBeenCalled();
    expect(shield()).toBeNull();

    move(200, 100);
    release(200, 100);
    expect(calls.onMove).toHaveBeenCalledTimes(1);
    expect(calls.onEnd).not.toHaveBeenCalled();
    key('Escape');
    expect(page).toHaveBeenCalledTimes(1);
  });

  it('leaves Escape to the page before the press is a drag, and every other key', () => {
    const page = vi.fn();
    handle.addEventListener('keydown', page);
    const calls = press();
    key('Escape');
    move(150, 100);
    key('a');
    expect(page).toHaveBeenCalledTimes(2);
    expect(calls.onCancel).not.toHaveBeenCalled();
  });

  it('happens when the browser takes the pointer over', () => {
    const calls = press();
    move(150, 100);
    handle.dispatchEvent(pointer('pointercancel', 150, 100));
    expect(calls.onCancel).toHaveBeenCalledTimes(1);
    expect(shield()).toBeNull();
  });

  it('happens when the handle leaves the document, which reports the loss of the pointer in its place', () => {
    const calls = press();
    move(150, 100);
    handle.remove();
    document.dispatchEvent(pointer('lostpointercapture', 150, 100));
    expect(calls.onCancel).toHaveBeenCalledTimes(1);
    expect(shield()).toBeNull();
  });
});
