// The button opening the drawer of a sidebar.

import { describe, it, expect, vi, afterEach, beforeAll } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));
vi.mock('../bridge/display-class', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/display-class')>()),
  useDisplayClass: () => 'compact',
}));

// The bridge first, as the page loads it: these modules must see the mocked SSE client.
import { MOUNT_ATTRIBUTE, findMountPoint, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLDrawerToggle from './TLDrawerToggle';
import ButtonPart from './button/ButtonPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ROOT_ID = 'toggle';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  registerPart('Button', ButtonPart);
  register('TLDrawerToggle', TLDrawerToggle);
});

afterEach(() => {
  act(() => unmount(ROOT_ID));
  findMountPoint(ROOT_ID)?.remove();
});

function draw(state: Record<string, unknown>): HTMLElement {
  const element = document.createElement('div');
  element.setAttribute(MOUNT_ATTRIBUTE, ROOT_ID);
  document.body.appendChild(element);
  act(() => mount(ROOT_ID, 'TLDrawerToggle', state, 'w', '/ctx'));
  return element;
}

describe('TLDrawerToggle', () => {
  it('offers the drawer of a navigation with something to show', () => {
    expect(draw({ open: false }).querySelector('button')).not.toBeNull();
  });

  it('is left out while the navigation has nothing to show', () => {
    expect(draw({ open: false, hidden: true }).querySelector('button')).toBeNull();
  });
});
