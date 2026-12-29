import { act } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import { isListCursorKey, listPageSize, moveListCursor, usePointerMoved } from './list-cursor';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

describe('moveListCursor', () => {
  it('moves by one row and stops at the first and the last row', () => {
    expect(moveListCursor('ArrowDown', 3, 10, 4)).toBe(4);
    expect(moveListCursor('ArrowDown', 9, 10, 4)).toBe(9);
    expect(moveListCursor('ArrowUp', 3, 10, 4)).toBe(2);
    expect(moveListCursor('ArrowUp', 0, 10, 4)).toBe(0);
  });

  it('moves by a page and stops at the first and the last row', () => {
    expect(moveListCursor('PageDown', 3, 10, 4)).toBe(7);
    expect(moveListCursor('PageDown', 7, 10, 4)).toBe(9);
    expect(moveListCursor('PageUp', 7, 10, 4)).toBe(3);
    expect(moveListCursor('PageUp', 3, 10, 4)).toBe(0);
  });

  it('goes to the first row with Home and to the last one with End', () => {
    expect(moveListCursor('Home', 5, 10, 4)).toBe(0);
    expect(moveListCursor('End', 5, 10, 4)).toBe(9);
  });

  it('starts without a cursor at the first row, with ArrowUp at the last one', () => {
    expect(moveListCursor('ArrowDown', -1, 10, 4)).toBe(0);
    expect(moveListCursor('PageDown', -1, 10, 4)).toBe(3);
    expect(moveListCursor('PageUp', -1, 10, 4)).toBe(0);
    expect(moveListCursor('ArrowUp', -1, 10, 4)).toBe(9);
  });

  it('has no cursor in an empty list', () => {
    expect(moveListCursor('ArrowDown', -1, 0, 4)).toBe(-1);
    expect(moveListCursor('End', -1, 0, 4)).toBe(-1);
  });

  it('knows the keys moving the cursor', () => {
    expect(isListCursorKey('PageDown')).toBe(true);
    expect(isListCursorKey('Enter')).toBe(false);
  });
});

describe('listPageSize', () => {
  function sized(property: 'clientHeight' | 'offsetHeight', height: number): HTMLElement {
    const element = document.createElement('div');
    Object.defineProperty(element, property, { value: height });
    return element;
  }

  it('is the number of fully visible rows less one', () => {
    expect(listPageSize(sized('clientHeight', 250), sized('offsetHeight', 32))).toBe(6);
  });

  it('is at least one row', () => {
    expect(listPageSize(sized('clientHeight', 40), sized('offsetHeight', 32))).toBe(1);
  });

  it('is a default where the rows cannot be measured', () => {
    expect(listPageSize(null, null)).toBe(10);
    expect(listPageSize(sized('clientHeight', 0), sized('offsetHeight', 0))).toBe(10);
  });
});

describe('usePointerMoved', () => {
  let root: Root | null = null;

  afterEach(() => {
    act(() => root?.unmount());
    root = null;
  });

  it('answers only for a pointer at another place than at the event before', () => {
    let moved: ((event: { clientX: number; clientY: number }) => boolean) | null = null;
    function Probe() {
      moved = usePointerMoved();
      return null;
    }
    root = createRoot(document.createElement('div'));
    act(() => root!.render(<Probe />));

    // The first event tells where the pointer rests.
    expect(moved!({ clientX: 10, clientY: 20 })).toBe(false);
    // The list scrolled under the resting pointer.
    expect(moved!({ clientX: 10, clientY: 20 })).toBe(false);
    expect(moved!({ clientX: 10, clientY: 21 })).toBe(true);
    expect(moved!({ clientX: 10, clientY: 21 })).toBe(false);
  });
});
