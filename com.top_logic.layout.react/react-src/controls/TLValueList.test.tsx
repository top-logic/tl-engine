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
import { MOUNT_ATTRIBUTE, mount, unmount } from '../bridge/tl-react-bridge';
import { register, registerPart } from 'tl-react-bridge';
import ButtonPart from './button/ButtonPart';
import TLValueList from './TLValueList';

declare global {
  // eslint-disable-next-line no-var
  var IS_REACT_ACT_ENVIRONMENT: boolean;
}

const FIELD_ID = 'values';

const PLACEHOLDER = '[data-tl-tone="placeholder"]';

function render(state: Record<string, unknown>): HTMLElement {
  const point = document.createElement('div');
  point.setAttribute(MOUNT_ATTRIBUTE, FIELD_ID);
  document.body.appendChild(point);
  act(() => mount(FIELD_ID, 'TLValueList', state, 'main', '/ctx'));
  return document.body;
}

describe('the placeholder of a value list', () => {
  beforeAll(() => {
    globalThis.IS_REACT_ACT_ENVIRONMENT = true;
    registerPart('Button', ButtonPart);
    register('TLValueList', TLValueList);
  });

  afterAll(() => {
    globalThis.IS_REACT_ACT_ENVIRONMENT = false;
  });

  afterEach(() => {
    act(() => unmount(FIELD_ID));
    document.body.innerHTML = '';
  });

  it('stands for the values of an empty list', () => {
    expect(render({ elements: [], editable: true, placeholder: 'a, b' }).querySelector(PLACEHOLDER)?.textContent)
      .toBe('a, b');
  });

  it('is absent without a text', () => {
    expect(render({ elements: [], editable: true }).querySelector(PLACEHOLDER)).toBeNull();
  });

  it('is absent beside a value', () => {
    const elements = [{ controlId: 'v1', module: 'TLValueList', state: { elements: [], editable: false } }];
    expect(render({ elements, editable: true, placeholder: 'a, b' }).querySelector(PLACEHOLDER)).toBeNull();
  });

  it('is absent while the list is only displayed', () => {
    expect(render({ elements: [], editable: false, placeholder: 'a, b' }).querySelector(PLACEHOLDER)).toBeNull();
  });
});
