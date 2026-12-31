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
import { FlowRegion, register, registerPart, TLChild, useFill, useTLState } from 'tl-react-bridge';
import type { TLCellProps } from 'tl-react-bridge';
import TLAnchor from './TLAnchor';
import TLInset from './TLInset';
import TLMenuRegion from './TLMenuRegion';
import MenuTriggerPart from './button/MenuTriggerPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'root';

const WRAPPER_ID = 'wrapper';

/** Content that fills, e.g. a table. */
const Filling: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className={useFill(true)} />;

/** Content with a height of its own, e.g. a table as high as its rows, which fills outside a flow region. */
const Rows: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} className={useFill(true, true)} />;

/** Content of its own size. */
const Sized: React.FC<TLCellProps> = ({ controlId }) => <div id={controlId} />;

/** A flow region around the control given as child. */
const Flowing: React.FC<TLCellProps> = () => <FlowRegion flowing><TLChild control={useTLState().child} /></FlowRegion>;

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  // The DOM observer of the bridge looks for mounts below a removed element with CSS.escape, which jsdom does not
  // implement. The control IDs of the tests need no escaping.
  if (typeof globalThis.CSS === 'undefined') {
    globalThis.CSS = { escape: (value: string) => value } as unknown as typeof CSS;
  }
  register('TLAnchor', TLAnchor);
  register('TLInset', TLInset);
  register('TLMenuRegion', TLMenuRegion);
  registerPart('MenuTrigger', MenuTriggerPart);
  register('WrapperTestFilling', Filling);
  register('WrapperTestSized', Sized);
  register('WrapperTestRows', Rows);
  register('WrapperTestFlowing', Flowing);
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

/** Lets the DOM observer of the bridge settle. */
async function settle(): Promise<void> {
  await act(async () => {
    for (let round = 0; round < 5; round++) {
      await new Promise<void>(resolve => setTimeout(resolve, 0));
    }
  });
}

/** Mounts the given wrapper around the given content, itself in the given container. */
async function mountWrapper(module: string, state: Record<string, unknown>, content: string,
    outer = 'TLInset'): Promise<void> {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  const child = { controlId: 'content', module: content, state: {} };
  act(() => mount(ROOT_ID, outer,
    { child: { controlId: WRAPPER_ID, module, state: { ...state, child } } }, 'w', '/ctx'));
  await settle();
  expect(document.getElementById(WRAPPER_ID)!.contains(document.getElementById('content'))).toBe(true);
}

/** The classes of the wrapper. */
function wrapper(): DOMTokenList {
  return document.getElementById(WRAPPER_ID)!.classList;
}

/** The classes of the container the wrapper stands in. */
function container(): DOMTokenList {
  return document.querySelector('.tl-inset')!.classList;
}

const WRAPPERS: [string, Record<string, unknown>][] = [
  ['TLAnchor', { anchor: 'here' }],
  ['TLMenuRegion', { trigger: 'contextmenu' }],
];

describe.each(WRAPPERS)('%s in the fill contract', (module, state) => {
  it('fills with a content that fills, and passes the request on', async () => {
    await mountWrapper(module, state, 'WrapperTestFilling');
    expect(wrapper()).toContain('tl-fill');
    expect(container()).toContain('tl-fill');
  });

  it('does not fill with a content of its own size', async () => {
    await mountWrapper(module, state, 'WrapperTestSized');
    expect(wrapper()).not.toContain('tl-fill');
    expect(container()).not.toContain('tl-fill');
  });
});

it('an anchor is a column as high as a content that takes its own height in a flow region', async () => {
  await mountWrapper('TLAnchor', { anchor: 'here' }, 'WrapperTestRows', 'WrapperTestFlowing');
  expect([...wrapper()]).toEqual(['tl-anchor', 'tl-stack', 'tl-stack--column']);
  expect(document.getElementById(WRAPPER_ID)!.getAttribute('data-tl-anchor')).toBe('here');
});
