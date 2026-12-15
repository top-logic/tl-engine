// The fill contract through a deck pane: the deck has no box of its own, but it carries the fill class while the child
// it shows fills, so that its container sees filling content (a stacked split pane: #30628).
import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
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
    const set = sse.listeners.get(controlId);
    set?.delete(listener);
    if (set?.size === 0) {
      sse.listeners.delete(controlId);
    }
  },
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { React, register, useFill, FILL_CLASS } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLDeckPane from './TLDeckPane';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const DECK_ID = 'deck';

/** Module of a stand-in child that fills its container (a panel with a viewer, a table). */
const FILLING = 'DeckTestFilling';

/** Module of a stand-in child of its own height (a panel with a form). */
const OWN_HEIGHT = 'DeckTestOwnHeight';

const Filling: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className={useFill(true)} />;

const OwnHeight: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className={useFill(false)} />;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register(FILLING, Filling);
  register(OWN_HEIGHT, OwnHeight);
  register('TLDeckPane', TLDeckPane);
});

afterEach(async () => {
  act(() => unmount(DECK_ID));
  findMountPoint(DECK_ID)?.remove();
  await settle();
});

afterAll(async () => {
  // The bridge entry adds a tooltip host to the page. It goes while the test environment exists, so that the DOM
  // observer of the bridge does not see its removal by the teardown of the environment.
  document.body.replaceChildren();
  await settle();
});

/** Lets the DOM observer of the bridge see what changed. */
async function settle(): Promise<void> {
  for (let round = 0; round < 5; round++) {
    await new Promise<void>(resolve => setTimeout(resolve, 0));
  }
}

function child(controlId: string, module: string): Record<string, unknown> {
  return { controlId, module, state: {} };
}

/** Mounts a deck pane showing the given child. */
function mountDeck(activeChild: Record<string, unknown> | null): void {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, DECK_ID);
  document.body.appendChild(element);
  act(() => mount(DECK_ID, 'TLDeckPane', { activeIndex: 0, activeChild, childCount: 1 }, 'w', '/ctx'));
}

function deck(): HTMLElement {
  return document.getElementById(DECK_ID)!;
}

describe('a deck pane in the fill contract', () => {
  it('carries the fill class while it shows a filling child', () => {
    mountDeck(child('a', FILLING));

    expect(deck().classList).toContain('tl-deck');
    expect(deck().classList).toContain(FILL_CLASS);
  });

  it('carries no fill class while it shows a child of its own height', () => {
    mountDeck(child('a', OWN_HEIGHT));

    expect(deck().classList).not.toContain(FILL_CLASS);
  });

  it('carries no fill class while it shows nothing', () => {
    mountDeck(null);

    expect(deck().classList).not.toContain(FILL_CLASS);
  });

  it('follows the child it shows when it switches', () => {
    mountDeck(child('a', OWN_HEIGHT));
    expect(deck().classList).not.toContain(FILL_CLASS);

    act(() => sse.deliver(DECK_ID, { activeIndex: 1, activeChild: child('b', FILLING) }));
    expect(deck().classList).toContain(FILL_CLASS);

    act(() => sse.deliver(DECK_ID, { activeIndex: 0, activeChild: child('c', OWN_HEIGHT) }));
    expect(deck().classList).not.toContain(FILL_CLASS);
  });
});
