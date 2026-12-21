import { afterAll, afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it: the bridge entry reaches it through modules that the SSE client imports
// as well, and these must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLInset from './TLInset';
import TLPanel from './TLPanel';
import ButtonPart from './button/ButtonPart';
import CardPart from './card/CardPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';

const INSET_ID = 'inset';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register('TLInset', TLInset);
  register('TLPanel', TLPanel);
  registerPart('Button', ButtonPart);
  registerPart('Card', CardPart);
  // A panel fetches the labels of its buttons; the server answers with none.
  vi.stubGlobal('fetch', vi.fn(async () =>
    new Response('{}', { status: 200, headers: { 'Content-Type': 'application/json' } })));
});

afterEach(async () => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
  await settle();
});

afterAll(async () => {
  // The bridge entry adds a tooltip host to the page. It goes while the test environment exists, so that the DOM
  // observer of the bridge does not see its removal by the teardown of the environment.
  document.body.replaceChildren();
  await settle();
});

/** Lets the DOM observer of the bridge and the translations a panel asked for settle. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Mounts the given control and returns the classes of the inset in it. */
async function insetClasses(module: string, state: Record<string, unknown>): Promise<string[]> {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, module, state, 'w', '/ctx'));
  await settle();
  return [...document.querySelector('.tl-inset')!.classList];
}

/** The state of a panel around an inset of the given state. */
function panel(appearance: string, inset: Record<string, unknown>): Record<string, unknown> {
  return { appearance, child: { controlId: INSET_ID, module: 'TLInset', state: inset } };
}

describe('the size of an inset', () => {
  it('is that of the page outside a panel', async () => {
    expect(await insetClasses('TLInset', { size: 'default' })).toEqual(['tl-inset']);
  });

  it.each(['default', 'card', 'elevated-card'])('is the same in a panel of appearance %s', async appearance => {
    expect(await insetClasses('TLPanel', panel(appearance, { size: 'default' }))).toEqual(['tl-inset', 'tl-inset--panel']);
  });

  it('is compact in a card asking for it', async () => {
    expect(await insetClasses('TLPanel', panel('card', { size: 'compact' }))).toEqual(['tl-inset', 'tl-inset--compact']);
  });

  it('is compact on the page as well', async () => {
    expect(await insetClasses('TLInset', { size: 'compact' })).toEqual(['tl-inset', 'tl-inset--compact']);
  });
});
