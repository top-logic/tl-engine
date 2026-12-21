import { act, useState } from 'react';
import { createRoot } from 'react-dom/client';
import type { Root } from 'react-dom/client';
import { afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { markGestureOf, useListMarking } from './list-marking';
import type { ListMarking } from './list-marking';
import { APPLE_PLATFORM_NAME, WINDOWS_PLATFORM_NAME, setPlatform } from './platform-testing';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

/** What the hook handed back at the last render of the list under test. */
let latest: ListMarking;

/** Lists other items, as a list narrowed by a search does. */
let setListed: (keys: string[]) => void;

const ALL = ['a', 'b', 'c', 'd', 'e', 'f'];

/** A list keeping its marks with the hook. */
function List({ initial }: { initial: string[] }) {
  const [listed, setKeys] = useState(initial);
  setListed = setKeys;
  latest = useListMarking(listed);
  return null;
}

let container: HTMLElement;
let root: Root;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
});

beforeEach(() => {
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
  act(() => root.render(<List initial={ALL} />));
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
});

/** Runs the given operation as an event handler does, and renders. */
function run(operation: (marking: ListMarking) => void): void {
  act(() => operation(latest));
}

/** The marked keys in the order of all items. */
function marked(): string[] {
  return latest.markedIn(ALL);
}

describe('useListMarking', () => {
  it('starts without marks and without anchor', () => {
    expect(latest.count).toBe(0);
    expect(latest.anchor).toBeNull();
  });

  it('toggles a mark, the toggled item becoming the anchor', () => {
    run(m => m.toggle('c'));
    expect(marked()).toEqual(['c']);
    expect(latest.anchor).toBe('c');
    expect(latest.isMarked('c')).toBe(true);

    run(m => m.toggle('c'));
    expect(marked()).toEqual([]);
    expect(latest.anchor).toBe('c');
  });

  it('marks a range from the origin in both directions', () => {
    run(m => m.extend('d', 'b'));
    expect(marked()).toEqual(['b', 'c', 'd']);
    expect(latest.anchor).toBe('b');

    run(m => m.endRange());
    run(m => m.extend('a', 'c'));
    expect(marked()).toEqual(['a', 'b', 'c', 'd']);
  });

  it('extends a range on top of the marks before it, and unmarks what it marked when it shrinks', () => {
    run(m => m.toggle('f'));
    run(m => m.extend('c', 'b'));
    run(m => m.extend('d', 'ignored'));
    expect(marked()).toEqual(['b', 'c', 'd', 'f']);

    // Back past the origin: what the range marked after the origin is unmarked again.
    run(m => m.extend('c', 'ignored'));
    run(m => m.extend('a', 'ignored'));
    expect(marked()).toEqual(['a', 'b', 'f']);
  });

  it('keeps a mark of the range that existed before the range', () => {
    run(m => m.toggle('c'));
    run(m => m.endRange());
    run(m => m.extend('d', 'b'));
    run(m => m.extend('b', 'ignored'));
    expect(marked()).toEqual(['b', 'c']);
  });

  it('starts a new range after a toggle', () => {
    run(m => m.extend('c', 'a'));
    run(m => m.toggle('e'));
    run(m => m.extend('f', 'e'));
    expect(marked()).toEqual(['a', 'b', 'c', 'e', 'f']);
    run(m => m.extend('e', 'ignored'));
    expect(marked()).toEqual(['a', 'b', 'c', 'e']);
  });

  it('keeps the marks of items no longer listed, and ranges over the listed items only', () => {
    run(m => m.toggle('a'));
    act(() => setListed(['b', 'd', 'f']));
    expect(latest.count).toBe(1);

    run(m => m.extend('f', 'b'));
    expect(marked()).toEqual(['a', 'b', 'd', 'f']);
    expect(latest.isMarked('c')).toBe(false);
  });

  it('starts a new range when the listed items change', () => {
    run(m => m.extend('c', 'a'));
    act(() => setListed(['c', 'd', 'e']));
    run(m => m.extend('e', 'd'));
    expect(marked()).toEqual(['a', 'b', 'c', 'd', 'e']);
    run(m => m.extend('d', 'ignored'));
    expect(marked()).toEqual(['a', 'b', 'c', 'd']);
  });

  it('starts a range at the item reached if the origin is not listed, and marks nothing for an item not listed', () => {
    run(m => m.extend('c', 'x'));
    expect(marked()).toEqual(['c']);
    run(m => m.endRange());
    run(m => m.extend('x', 'a'));
    expect(marked()).toEqual(['c']);
  });

  it('sees the effect of one operation in the next of the same handler', () => {
    run(m => {
      m.toggle('a');
      m.toggle('b');
      expect(m.isMarked('a')).toBe(true);
    });
    expect(marked()).toEqual(['a', 'b']);
  });

  it('retains the marks a predicate accepts, and clears all with the anchor', () => {
    run(m => m.extend('d', 'a'));
    run(m => m.retain(key => key !== 'b'));
    expect(marked()).toEqual(['a', 'c', 'd']);

    run(m => m.clear());
    expect(latest.count).toBe(0);
    expect(latest.anchor).toBeNull();
  });

  it('lists the marked keys in the given order, leaving out those not among them', () => {
    run(m => m.toggle('e'));
    run(m => m.toggle('b'));
    run(m => m.toggle('x'));
    expect(latest.count).toBe(3);
    expect(latest.markedIn(['e', 'd', 'c', 'b', 'a'])).toEqual(['e', 'b']);
  });

  it.each([
    ['an Apple platform', APPLE_PLATFORM_NAME, 'metaKey', 'ctrlKey'],
    ['another platform', WINDOWS_PLATFORM_NAME, 'ctrlKey', 'metaKey'],
  ])('takes the gesture of a click from its modifier keys on %s', (_, platform, commandKey, otherKey) => {
    setPlatform(platform);
    try {
      const none = { ctrlKey: false, metaKey: false, shiftKey: false };
      expect(markGestureOf(none)).toBeNull();
      expect(markGestureOf({ ...none, [commandKey]: true })).toBe('toggle');
      expect(markGestureOf({ ...none, [otherKey]: true })).toBeNull();
      expect(markGestureOf({ ...none, shiftKey: true })).toBe('range');
    } finally {
      setPlatform(null);
    }
  });

  it('starts the range of a Shift click at the anchor, else at the cursor, else at the item clicked', () => {
    run(m => m.click('c', 'range', null));
    expect(marked()).toEqual(['c']);
    run(m => m.clear());
    run(m => m.click('d', 'range', 'b'));
    expect(marked()).toEqual(['b', 'c', 'd']);
    run(m => m.clear());
    run(m => m.click('e', 'toggle', null));
    run(m => m.click('c', 'range', 'a'));
    expect(marked()).toEqual(['c', 'd', 'e']);
  });

  it('marks while the cursor moves with Shift, and ends the range when it moves without', () => {
    run(m => m.move(null, 'b', true));
    run(m => m.move('b', 'c', true));
    expect(marked()).toEqual(['b', 'c']);
    run(m => m.move('c', 'd', false));
    run(m => m.move('d', null, true));
    expect(marked()).toEqual(['b', 'c']);
    run(m => m.move('d', 'e', true));
    expect(marked()).toEqual(['b', 'c', 'd', 'e']);
    run(m => m.move('e', 'd', true));
    expect(marked()).toEqual(['b', 'c', 'd']);
  });
});
