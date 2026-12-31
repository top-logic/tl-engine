import React, { act, useRef } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { useResizeGesture, RESIZE_EDGES } from './resize-gesture';
import type { ResizeEdge, ResizeGesture, ResizeGestureOptions, ResizeOffset, ResizeSize } from './resize-gesture';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** The size the surface under test is rendered at when a drag starts. */
const START = { width: 400, height: 300 };

/** What the hook handed back at the last render of the surface under test. */
let latest: ResizeGesture;

/** A surface with resize handles, as a control renders one. */
function Surface({ options }: { options: Partial<ResizeGestureOptions> }) {
  const ref = useRef<HTMLDivElement>(null);
  const gesture = useResizeGesture({
    surface: ref,
    edges: RESIZE_EDGES,
    minSize: { width: 200, height: 100 },
    maxSize: () => ({ width: 800, height: 600 }),
    onResize: () => {},
    onReset: () => {},
    ...options,
  });
  latest = gesture;
  return (
    <div ref={ref} data-surface="">
      {gesture.handles.map(({ edge, props }) => <div key={edge} data-handle="" {...props} />)}
    </div>
  );
}

let root: Root | null = null;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // jsdom implements no pointer capture.
  const captured = new Set<number>();
  HTMLElement.prototype.setPointerCapture = (id: number) => { captured.add(id); };
  HTMLElement.prototype.releasePointerCapture = (id: number) => { captured.delete(id); };
  HTMLElement.prototype.hasPointerCapture = (id: number) => captured.has(id);
});

afterEach(() => {
  act(() => root?.unmount());
  root = null;
  document.body.replaceChildren();
});

/** Renders a surface with the given options, laid out at {@link START}. */
function render(options: Partial<ResizeGestureOptions> = {}): void {
  const container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
  act(() => root!.render(<Surface options={options} />));
  const surface = container.querySelector<HTMLElement>('[data-surface]')!;
  surface.getBoundingClientRect = () => ({ x: 100, y: 100, left: 100, top: 100, right: 100 + START.width,
    bottom: 100 + START.height, width: START.width, height: START.height, toJSON: () => ({}) }) as DOMRect;
}

function handle(edge: ResizeEdge): HTMLElement {
  return document.querySelector<HTMLElement>(`[data-handle][data-tl-edge="${edge}"]`)!;
}

function pointer(type: string, clientX: number, clientY: number): Event {
  const event = new MouseEvent(type, { bubbles: true, cancelable: true, clientX, clientY });
  Object.defineProperty(event, 'pointerId', { value: 1 });
  return event;
}

/** Drags the handle of the given edge by the given distance and releases it. */
function drag(edge: ResizeEdge, dx: number, dy: number): void {
  const el = handle(edge);
  act(() => {
    el.dispatchEvent(pointer('pointerdown', 500, 500));
    el.dispatchEvent(pointer('pointermove', 500 + dx, 500 + dy));
    el.dispatchEvent(pointer('pointerup', 500 + dx, 500 + dy));
  });
}

describe('dragging an edge', () => {
  it('draws a handle for each given edge', () => {
    render({ edges: ['w', 'n', 'nw'] });
    expect([...document.querySelectorAll('[data-handle]')].map(el => el.getAttribute('data-tl-edge')))
      .toEqual(['w', 'n', 'nw']);
  });

  it('changes only the width at the left edge', () => {
    const onResize = vi.fn();
    render({ onResize });
    drag('w', -50, 30);
    expect(latest.size).toEqual({ width: 450, height: 300 });
    expect(onResize).toHaveBeenCalledWith({ width: 450, height: 300 });
  });

  it('changes only the height at the top edge', () => {
    render();
    drag('n', 40, -60);
    expect(latest.size).toEqual({ width: 400, height: 360 });
  });

  it('changes both at a corner', () => {
    render();
    drag('nw', -20, -10);
    expect(latest.size).toEqual({ width: 420, height: 310 });
  });

  it('stops at the minimum', () => {
    render();
    drag('nw', 1000, 1000);
    expect(latest.size).toEqual({ width: 200, height: 100 });
  });

  it('stops at the maximum', () => {
    render();
    drag('nw', -1000, -1000);
    expect(latest.size).toEqual({ width: 800, height: 600 });
  });

  it('takes the limits of the dragged edge', () => {
    render({
      minSize: edge => ({ width: edge === 'e' ? 350 : 200, height: 100 }),
      maxSize: edge => ({ width: edge === 'w' ? 450 : 800, height: 600 }),
    });
    drag('w', -1000, 0);
    expect(latest.size?.width).toBe(450);
    drag('e', -1000, 0);
    expect(latest.size?.width).toBe(350);
    drag('e', 1000, 0);
    expect(latest.size?.width).toBe(800);
  });

  it('keeps the opposite edge in place', () => {
    const offsets: ResizeOffset[] = [];
    render({ onMove: (_size: ResizeSize, offset: ResizeOffset) => offsets.push(offset) });
    drag('nw', -1000, 50);
    // Hit the maximum width: the left edge moves only as far as the size grows.
    expect(offsets).toEqual([{ x: -400, y: 50 }]);
  });

  it('keeps the center in place and grows on both sides', () => {
    const offsets: ResizeOffset[] = [];
    render({ anchor: 'center', onMove: (_size: ResizeSize, offset: ResizeOffset) => offsets.push(offset) });
    drag('e', 50, 0);
    expect(latest.size).toEqual({ width: 500, height: 300 });
    expect(offsets).toEqual([{ x: -50, y: 0 }]);
  });

  it('reports nothing for a press without a drag', () => {
    const onResize = vi.fn();
    render({ onResize });
    drag('w', 1, 1);
    expect(onResize).not.toHaveBeenCalled();
  });

  it('returns to the size of the start when the pointer goes away', () => {
    const onResize = vi.fn();
    const onCancel = vi.fn();
    render({ onResize, onCancel });
    const el = handle('w');
    act(() => {
      el.dispatchEvent(pointer('pointerdown', 500, 500));
      el.dispatchEvent(pointer('pointermove', 400, 500));
      el.dispatchEvent(pointer('pointercancel', 400, 500));
    });
    expect(latest.size).toEqual(START);
    expect(onCancel).toHaveBeenCalledOnce();
    expect(onResize).not.toHaveBeenCalled();
  });
});

describe('a double click on a handle', () => {
  it('drops the dragged size and asks to reset', () => {
    const onReset = vi.fn();
    render({ onReset });
    drag('w', -50, 0);
    expect(latest.size).not.toBeNull();

    act(() => { handle('n').dispatchEvent(new MouseEvent('dblclick', { bubbles: true })); });

    expect(latest.size).toBeNull();
    expect(onReset).toHaveBeenCalledOnce();
  });
});
