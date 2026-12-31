import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';
import { act } from 'react';

vi.mock('../bridge/sse-client', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../bridge/sse-client')>()),
  connect: () => {},
  subscribe: () => {},
  unsubscribe: () => {},
}));

// The bridge first, as the page loads it.
import { MOUNT_ATTRIBUTE, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import TLHtml from './TLHtml';
import ButtonPart from './button/ButtonPart';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const ID = 'html';

beforeAll(() => {
  globalThis.IS_REACT_ACT_ENVIRONMENT = true;
  register('TLHtml', TLHtml);
  registerPart('Button', ButtonPart);
});

afterEach(() => {
  act(() => unmount(ID));
  document.body.replaceChildren();
  delete document.body.dataset.contextPath;
  window.history.replaceState(null, '', '/');
});

describe('TLHtml', () => {
  it('opens a link that leads out of the application in a tab of its own', () => {
    document.body.dataset.contextPath = '/demo';
    window.history.replaceState(null, '', '/demo/view/orders');
    const point = document.createElement('div');
    point.setAttribute(MOUNT_ATTRIBUTE, ID);
    document.body.append(point);
    act(() => mount(ID, 'TLHtml', {
      display: 'inline',
      html: '<a href="https://example.com">out</a><a href="/demo/view/customers">page</a>',
    }));

    const [out, page] = document.querySelectorAll('a');
    expect(out.target).toBe('_blank');
    expect(out.rel).toBe('noopener noreferrer');
    expect(page.hasAttribute('target')).toBe(false);
  });
});
